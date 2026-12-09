// LiteDoge web wallet.
//
// A small local HTTP server. It serves a browser page and forwards JSON-RPC
// requests to litedoged. It runs on Linux and Windows and binds to localhost
// only. The RPC password never goes to the browser.

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include <bcrypt.h>
#ifdef _MSC_VER
#pragma comment(lib, "ws2_32.lib")
#pragma comment(lib, "bcrypt.lib")
#endif
#else
#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>
#include <fcntl.h>
#include <signal.h>
#endif

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <random>
#include <sstream>
#include <string>
#include <vector>

namespace fs = std::filesystem;

#ifdef _WIN32
using Socket = SOCKET;
static const Socket kInvalidSocket = INVALID_SOCKET;
#else
using Socket = int;
static const Socket kInvalidSocket = -1;
#endif

static volatile bool g_running = true;

struct Options {
    int port = 8080;
    fs::path dataDir;
    fs::path nodePath;
    fs::path webDir;
    bool startNode = true;
};

struct RpcConfig {
    int port = 17015;
    std::string user;
    std::string password;
    fs::path configPath;
};

static std::string Trim(const std::string& value) {
    size_t first = value.find_first_not_of(" \t\r\n");
    if (first == std::string::npos) return "";
    size_t last = value.find_last_not_of(" \t\r\n");
    return value.substr(first, last - first + 1);
}

static std::string JsonEscape(const std::string& value) {
    std::string out;
    out.reserve(value.size() + 8);
    for (unsigned char c : value) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out += static_cast<char>(c);
                }
        }
    }
    return out;
}

static std::string Base64(const std::string& input) {
    static const char table[] =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string out;
    unsigned int value = 0;
    int bits = -6;
    for (unsigned char c : input) {
        value = (value << 8) + c;
        bits += 8;
        while (bits >= 0) {
            out += table[(value >> bits) & 0x3F];
            bits -= 6;
        }
    }
    if (bits > -6) out += table[(value << (-bits)) & 0x3F];
    while (out.size() % 4 != 0) out += '=';
    return out;
}

static void CloseSocket(Socket s) {
    if (s == kInvalidSocket) return;
#ifdef _WIN32
    closesocket(s);
#else
    close(s);
#endif
}

static bool SendAll(Socket s, const std::string& data) {
    size_t sent = 0;
    while (sent < data.size()) {
        int n = static_cast<int>(send(s, data.data() + sent,
                                      static_cast<int>(data.size() - sent), 0));
        if (n <= 0) return false;
        sent += static_cast<size_t>(n);
    }
    return true;
}

static void SetSocketTimeout(Socket s, int seconds) {
#ifdef _WIN32
    DWORD timeout = static_cast<DWORD>(seconds * 1000);
    setsockopt(s, SOL_SOCKET, SO_RCVTIMEO,
               reinterpret_cast<const char*>(&timeout), sizeof(timeout));
#else
    timeval tv = {};
    tv.tv_sec = seconds;
    setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));
#endif
}

static std::string HttpPostJson(const RpcConfig& config, const std::string& body,
                                bool& answered, std::string& error) {
    answered = false;
    error.clear();

    Socket s = socket(AF_INET, SOCK_STREAM, 0);
    if (s == kInvalidSocket) {
        error = "Cannot create a socket";
        return "";
    }

    sockaddr_in address = {};
    address.sin_family = AF_INET;
    address.sin_port = htons(static_cast<unsigned short>(config.port));
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);

    if (connect(s, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0) {
        error = "Cannot connect to the node. Start litedoged first.";
        CloseSocket(s);
        return "";
    }
    answered = true;
    SetSocketTimeout(s, 10);

    const std::string auth = Base64(config.user + ":" + config.password);
    std::ostringstream request;
    request << "POST / HTTP/1.1\r\n"
            << "Host: 127.0.0.1\r\n"
            << "Authorization: Basic " << auth << "\r\n"
            << "Content-Type: application/json\r\n"
            << "Content-Length: " << body.size() << "\r\n"
            << "Connection: close\r\n\r\n"
            << body;
    if (!SendAll(s, request.str())) {
        error = "Cannot send the RPC request";
        CloseSocket(s);
        return "";
    }

    std::string response;
    char buffer[8192];
    for (;;) {
        int n = static_cast<int>(recv(s, buffer, sizeof(buffer), 0));
        if (n <= 0) break;
        response.append(buffer, static_cast<size_t>(n));
        if (response.size() > 16 * 1024 * 1024) {
            error = "The RPC reply is too large";
            CloseSocket(s);
            return "";
        }
    }
    CloseSocket(s);

    size_t split = response.find("\r\n\r\n");
    if (split == std::string::npos) {
        error = "The node returned an invalid HTTP reply";
        return "";
    }
    return response.substr(split + 4);
}

static std::string RpcBody(const RpcConfig& config, const std::string& method,
                           const std::string& params, std::string& error) {
    std::string body = "{\"jsonrpc\":\"1.0\",\"id\":\"litedoge-web\",\"method\":\"";
    body += JsonEscape(method);
    body += "\",\"params\":";
    body += params.empty() ? "[]" : params;
    body += "}";
    bool answered = false;
    return HttpPostJson(config, body, answered, error);
}

static bool ReplyOk(const std::string& body) {
    return body.find("\"error\":null") != std::string::npos;
}

static bool NodeAnswered(const RpcConfig& config) {
    std::string error;
    bool answered = false;
    HttpPostJson(config, "{\"jsonrpc\":\"1.0\",\"id\":\"web\",\"method\":\"getblockchaininfo\",\"params\":[]}",
                 answered, error);
    return answered;
}

static std::string RandomHex(size_t bytes) {
    std::vector<unsigned char> data(bytes);
    bool ok = false;
#ifdef _WIN32
    ok = BCryptGenRandom(nullptr, data.data(), static_cast<ULONG>(data.size()),
                         BCRYPT_USE_SYSTEM_PREFERRED_RNG) == 0;
#else
    std::ifstream urandom("/dev/urandom", std::ios::binary);
    if (urandom) {
        urandom.read(reinterpret_cast<char*>(data.data()), static_cast<std::streamsize>(data.size()));
        ok = urandom.good() || urandom.gcount() == static_cast<std::streamsize>(data.size());
    }
#endif
    if (!ok) {
        std::random_device random;
        for (unsigned char& byte : data) byte = static_cast<unsigned char>(random());
    }
    static const char hex[] = "0123456789abcdef";
    std::string out;
    out.reserve(data.size() * 2);
    for (unsigned char byte : data) {
        out += hex[byte >> 4];
        out += hex[byte & 0x0f];
    }
    return out;
}

static fs::path DefaultDataDir() {
#ifdef _WIN32
    const char* appData = std::getenv("APPDATA");
    return fs::path(appData ? appData : ".") / "LiteDoge";
#else
    const char* home = std::getenv("HOME");
    return fs::path(home ? home : ".") / ".litedoge";
#endif
}

static fs::path ExecutableDir(const char* argv0) {
#ifdef _WIN32
    wchar_t buffer[MAX_PATH] = {};
    DWORD length = GetModuleFileNameW(nullptr, buffer, MAX_PATH);
    if (length > 0 && length < MAX_PATH) return fs::path(buffer).parent_path();
    return fs::path(argv0).parent_path();
#else
    char buffer[4096] = {};
    ssize_t length = readlink("/proc/self/exe", buffer, sizeof(buffer) - 1);
    if (length > 0) {
        buffer[length] = '\0';
        return fs::path(buffer).parent_path();
    }
    return fs::path(argv0).parent_path();
#endif
}

static bool ParseConfig(const fs::path& path, RpcConfig& config, std::string& error) {
    std::ifstream file(path);
    if (!file) {
        error = "Cannot read the config file: " + path.string();
        return false;
    }

    config = RpcConfig();
    config.configPath = path;
    std::string line;
    while (std::getline(file, line)) {
        line = Trim(line);
        if (line.empty() || line[0] == '#') continue;
        size_t eq = line.find('=');
        if (eq == std::string::npos) continue;
        std::string key = Trim(line.substr(0, eq));
        std::string value = Trim(line.substr(eq + 1));
        if (value.size() >= 2 && value.front() == '"' && value.back() == '"') {
            value = value.substr(1, value.size() - 2);
        }
        if (key == "rpcuser") config.user = value;
        else if (key == "rpcpassword") config.password = value;
        else if (key == "rpcport") {
            char* end = nullptr;
            long port = std::strtol(value.c_str(), &end, 10);
            if (end && *end == '\0' && port > 0 && port < 65536) {
                config.port = static_cast<int>(port);
            }
        }
    }
    if (config.password.empty()) {
        error = "litedoge.conf has no rpcpassword: " + path.string();
        return false;
    }
    return true;
}

static bool EnsureConfig(const fs::path& dataDir, RpcConfig& config, std::string& error) {
    std::error_code ec;
    fs::create_directories(dataDir, ec);
    fs::path path = dataDir / "litedoge.conf";
    bool empty = false;
    if (fs::exists(path, ec)) {
        empty = fs::file_size(path, ec) == 0;
    }
    if (!fs::exists(path, ec) || empty) {
        std::string password = RandomHex(24);
        std::ofstream file(path, std::ios::binary | std::ios::trunc);
        if (!file) {
            error = "Cannot create the config file: " + path.string();
            return false;
        }
        file << "# Created by the LiteDoge web wallet. Keep this file private.\r\n"
             << "server=1\r\n"
             << "rpcuser=litedogerpc\r\n"
             << "rpcpassword=" << password << "\r\n"
             << "rpcallowip=127.0.0.1\r\n"
             << "rpcport=17015\r\n"
             << "listen=1\r\n";
        file.close();
#ifndef _WIN32
        chmod(path.c_str(), 0600);
#endif
    }
    return ParseConfig(path, config, error);
}

static bool StartNode(const Options& options, const RpcConfig& config, std::string& error) {
    if (NodeAnswered(config)) return true;

    std::error_code ec;
    if (!fs::exists(options.nodePath, ec)) {
        error = "The node program is not in the package: " + options.nodePath.string();
        return false;
    }
    fs::create_directories(options.dataDir, ec);

#ifdef _WIN32
    std::wstring command = L"\"" + options.nodePath.wstring() + L"\" -server -datadir=\"" +
                           options.dataDir.wstring() + L"\"";
    std::vector<wchar_t> commandLine(command.begin(), command.end());
    commandLine.push_back(L'\0');
    STARTUPINFOW startup = {};
    startup.cb = sizeof(startup);
    PROCESS_INFORMATION process = {};
    std::wstring working = options.nodePath.parent_path().wstring();
    BOOL ok = CreateProcessW(options.nodePath.c_str(), commandLine.data(), nullptr, nullptr,
                             FALSE, CREATE_NO_WINDOW, nullptr, working.c_str(),
                             &startup, &process);
    if (!ok) {
        error = "Cannot start the node (Windows error " + std::to_string(GetLastError()) + ")";
        return false;
    }
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    return true;
#else
    pid_t pid = fork();
    if (pid < 0) {
        error = "Cannot fork to start the node";
        return false;
    }
    if (pid == 0) {
        setsid();
        int nullFd = open("/dev/null", O_RDWR);
        if (nullFd >= 0) {
            dup2(nullFd, STDIN_FILENO);
            dup2(nullFd, STDOUT_FILENO);
            dup2(nullFd, STDERR_FILENO);
            if (nullFd > STDERR_FILENO) close(nullFd);
        }
        std::string node = options.nodePath.string();
        std::string data = "-datadir=" + options.dataDir.string();
        std::vector<std::string> args = { node, "-server", data };
        std::vector<char*> argv;
        for (std::string& arg : args) argv.push_back(arg.data());
        argv.push_back(nullptr);
        execv(node.c_str(), argv.data());
        _exit(127);
    }
    return true;
#endif
}

static bool EnsureWallet(const RpcConfig& config, const fs::path& dataDir, std::string& error) {
    std::string body = RpcBody(config, "loadwallet", "[\"wallet\",true]", error);
    if (ReplyOk(body)) return true;
    if (body.find("already loaded") != std::string::npos) return true;

    fs::path legacy = dataDir / "wallet.dat";
    std::error_code ec;
    if (fs::exists(legacy, ec)) {
        std::string params = "[\"" + JsonEscape(legacy.string()) + "\"]";
        body = RpcBody(config, "loadwallet", params, error);
        if (ReplyOk(body)) return true;
        error = "The old wallet.dat could not be loaded. " + body;
        return false;
    }

    body = RpcBody(config, "createwallet",
                   "[\"wallet\",false,false,\"\",false,true,true]", error);
    if (ReplyOk(body)) return true;
    error = "The wallet could not be created. " + body;
    return false;
}

static bool ReadFile(const fs::path& path, std::string& out) {
    std::ifstream file(path, std::ios::binary);
    if (!file) return false;
    std::ostringstream data;
    data << file.rdbuf();
    out = data.str();
    return true;
}

static void SendResponse(Socket client, int code, const std::string& reason,
                         const std::string& type, const std::string& body) {
    std::ostringstream response;
    response << "HTTP/1.1 " << code << " " << reason << "\r\n"
             << "Content-Type: " << type << "\r\n"
             << "Content-Length: " << body.size() << "\r\n"
             << "Cache-Control: no-store\r\n"
             << "Connection: close\r\n\r\n"
             << body;
    SendAll(client, response.str());
}

static std::string ErrorJson(const std::string& message) {
    return "{\"result\":null,\"error\":{\"code\":-1,\"message\":\"" +
           JsonEscape(message) + "\"},\"id\":\"litedoge-web\"}";
}

// The public API has a small JSON reader. The node replies are flat JSON-RPC
// objects, so a full parser is not needed to read result/error or simple form
// fields.
static size_t SkipJsonSpace(const std::string& text, size_t pos) {
    while (pos < text.size() && (text[pos] == ' ' || text[pos] == '\t' ||
                                 text[pos] == '\r' || text[pos] == '\n')) {
        ++pos;
    }
    return pos;
}

static size_t JsonValueEnd(const std::string& text, size_t start) {
    if (start >= text.size()) return start;
    if (text[start] == '"') {
        size_t pos = start + 1;
        while (pos < text.size()) {
            if (text[pos] == '\\') { pos += 2; continue; }
            if (text[pos] == '"') return pos + 1;
            ++pos;
        }
        return text.size();
    }
    if (text[start] == '{' || text[start] == '[') {
        int depth = 0;
        bool inString = false;
        for (size_t pos = start; pos < text.size(); ++pos) {
            char c = text[pos];
            if (inString) {
                if (c == '\\') { ++pos; continue; }
                if (c == '"') inString = false;
                continue;
            }
            if (c == '"') { inString = true; continue; }
            if (c == '{' || c == '[') ++depth;
            if (c == '}' || c == ']') {
                --depth;
                if (depth == 0) return pos + 1;
            }
        }
        return text.size();
    }
    size_t pos = start;
    while (pos < text.size() && text[pos] != ',' && text[pos] != '}' && text[pos] != ']') ++pos;
    return pos;
}

static std::string JsonValueAfterKey(const std::string& text, const std::string& key, bool& found) {
    found = false;
    const std::string needle = "\"" + key + "\":";
    size_t pos = text.find(needle);
    if (pos == std::string::npos) return "";
    pos += needle.size();
    pos = SkipJsonSpace(text, pos);
    if (pos >= text.size()) return "";
    size_t end = JsonValueEnd(text, pos);
    found = true;
    return text.substr(pos, end - pos);
}

static std::string JsonUnquote(const std::string& value) {
    if (value.size() < 2 || value.front() != '"' || value.back() != '"') return value;
    std::string out;
    for (size_t i = 1; i + 1 < value.size(); ++i) {
        char c = value[i];
        if (c == '\\' && i + 2 < value.size()) {
            char next = value[++i];
            if (next == 'n') out += '\n';
            else if (next == 'r') out += '\r';
            else if (next == 't') out += '\t';
            else out += next;
        } else {
            out += c;
        }
    }
    return out;
}

static std::string JsonStringField(const std::string& body, const std::string& key) {
    bool found = false;
    std::string value = JsonValueAfterKey(body, key, found);
    return found ? JsonUnquote(value) : "";
}

static std::string JsonNumberField(const std::string& body, const std::string& key) {
    bool found = false;
    std::string value = JsonValueAfterKey(body, key, found);
    if (!found) return "";
    return JsonUnquote(value);
}

static std::string ApiOk(const std::string& result) {
    return "{\"ok\":true,\"result\":" + (result.empty() ? "null" : result) + "}";
}

static std::string ApiError(const std::string& code, const std::string& message) {
    return "{\"ok\":false,\"error\":{\"code\":\"" + JsonEscape(code) +
           "\",\"message\":\"" + JsonEscape(message) + "\"}}";
}

static bool ApiRpc(const RpcConfig& config, const std::string& method,
                   const std::string& params, std::string& result, std::string& error,
                   bool allowNullResult = false) {
    std::string raw = RpcBody(config, method, params, error);
    if (!error.empty() || raw.empty()) {
        if (error.empty()) error = "The node returned no reply";
        return false;
    }
    bool found = false;
    std::string errorValue = JsonValueAfterKey(raw, "error", found);
    if (found && errorValue != "null" && !errorValue.empty()) {
        bool messageFound = false;
        std::string message = JsonValueAfterKey(errorValue, "message", messageFound);
        error = messageFound ? JsonUnquote(message) : JsonUnquote(errorValue);
        return false;
    }
    result = JsonValueAfterKey(raw, "result", found);
    if (!found || (result == "null" && !allowNullResult)) {
        error = "The node returned no result";
        return false;
    }
    return true;
}

static void ReplySimpleApi(Socket client, const RpcConfig& config, const std::string& method,
                           const std::string& params, const std::string& errorCode) {
    std::string result, error;
    if (!ApiRpc(config, method, params, result, error)) {
        SendResponse(client, 502, "Bad Gateway", "application/json",
                     ApiError(errorCode, error));
    } else {
        SendResponse(client, 200, "OK", "application/json", ApiOk(result));
    }
}

static bool BackupWalletFile(const Options& options, const RpcConfig& config,
                             fs::path& destination, std::string& error) {
    std::time_t now = std::time(nullptr);
    std::tm local = {};
#ifdef _WIN32
    localtime_s(&local, &now);
#else
    localtime_r(&now, &local);
#endif
    char name[96];
    std::strftime(name, sizeof(name), "wallet-backup-%Y%m%d-%H%M%S.dat", &local);
    destination = options.dataDir / name;
    std::string params = "[\"" + JsonEscape(destination.string()) + "\"]";
    std::string reply = RpcBody(config, "backupwallet", params, error);
    if (!ReplyOk(reply)) {
        if (error.empty()) error = "The wallet backup failed: " + reply;
        return false;
    }
    return true;
}

static std::string HeaderValue(const std::string& headers, const std::string& name) {
    std::string wanted = name;
    std::transform(wanted.begin(), wanted.end(), wanted.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    size_t lineStart = 0;
    while (lineStart < headers.size()) {
        size_t lineEnd = headers.find("\r\n", lineStart);
        if (lineEnd == std::string::npos) lineEnd = headers.size();
        std::string line = headers.substr(lineStart, lineEnd - lineStart);
        size_t colon = line.find(':');
        if (colon != std::string::npos) {
            std::string key = Trim(line.substr(0, colon));
            std::string lower = key;
            std::transform(lower.begin(), lower.end(), lower.begin(),
                           [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
            if (lower == wanted) return Trim(line.substr(colon + 1));
        }
        lineStart = lineEnd + 2;
    }
    return "";
}

static std::string LowerText(const std::string& value) {
    std::string lower = value;
    std::transform(lower.begin(), lower.end(), lower.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return lower;
}

// A browser page must be on this exact local origin. A missing Origin is
// allowed for a local curl/backend client. The Host check also blocks DNS
// rebinding attacks.
static bool SameOriginRequest(const Options& options, const std::string& headers) {
    const std::string host = LowerText(HeaderValue(headers, "Host"));
    const std::string localHost = "127.0.0.1:" + std::to_string(options.port);
    const std::string localName = "localhost:" + std::to_string(options.port);
    if (host != localHost && host != localName) return false;

    const std::string site = LowerText(HeaderValue(headers, "Sec-Fetch-Site"));
    if (!site.empty() && site != "same-origin" && site != "none") return false;

    const std::string origin = LowerText(HeaderValue(headers, "Origin"));
    if (!origin.empty()) {
        if (origin != "http://" + localHost && origin != "http://" + localName) return false;
    }

    const std::string referer = LowerText(HeaderValue(headers, "Referer"));
    if (!referer.empty()) {
        const std::string p1 = "http://" + localHost + "/";
        const std::string p2 = "http://" + localName + "/";
        if (referer.rfind(p1, 0) != 0 && referer.rfind(p2, 0) != 0) return false;
    }
    return true;
}

static bool ReadRequest(Socket client, std::string& method, std::string& path,
                        std::string& body, std::string& headersOut) {
    std::string data;
    char buffer[8192];
    size_t headerEnd = std::string::npos;
    while (headerEnd == std::string::npos) {
        int n = static_cast<int>(recv(client, buffer, sizeof(buffer), 0));
        if (n <= 0) return false;
        data.append(buffer, static_cast<size_t>(n));
        headerEnd = data.find("\r\n\r\n");
        if (data.size() > 1024 * 1024) return false;
    }

    std::string headers = data.substr(0, headerEnd);
    size_t firstSpace = headers.find(' ');
    size_t secondSpace = firstSpace == std::string::npos ? std::string::npos
                                                         : headers.find(' ', firstSpace + 1);
    if (firstSpace == std::string::npos || secondSpace == std::string::npos) return false;
    method = headers.substr(0, firstSpace);
    path = headers.substr(firstSpace + 1, secondSpace - firstSpace - 1);
    size_t query = path.find('?');
    if (query != std::string::npos) path = path.substr(0, query);
    headersOut = headers;

    size_t contentLength = 0;
    std::string lower = headers;
    std::transform(lower.begin(), lower.end(), lower.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    size_t lengthPos = lower.find("\r\ncontent-length:");
    if (lengthPos != std::string::npos) {
        lengthPos += std::strlen("\r\ncontent-length:");
        size_t lineEnd = headers.find("\r\n", lengthPos);
        std::string text = Trim(headers.substr(lengthPos, lineEnd - lengthPos));
        char* end = nullptr;
        unsigned long parsed = std::strtoul(text.c_str(), &end, 10);
        if (end && *end == '\0') contentLength = static_cast<size_t>(parsed);
    }
    if (contentLength > 1024 * 1024) return false;

    while (data.size() < headerEnd + 4 + contentLength) {
        int n = static_cast<int>(recv(client, buffer, sizeof(buffer), 0));
        if (n <= 0) return false;
        data.append(buffer, static_cast<size_t>(n));
    }
    body = data.substr(headerEnd + 4, contentLength);
    return true;
}

static void HandleClient(Socket client, const Options& options, const RpcConfig& config) {
    std::string method;
    std::string path;
    std::string body;
    std::string headers;
    if (!ReadRequest(client, method, path, body, headers)) return;
    if (!SameOriginRequest(options, headers)) {
        SendResponse(client, 403, "Forbidden", "text/plain",
                     "Cross-site request blocked. Use the local wallet page.\n");
        return;
    }

    if (method == "GET" && (path == "/" || path == "/index.html")) {
        std::string html;
        if (!ReadFile(options.webDir / "index.html", html)) {
            SendResponse(client, 500, "Internal Server Error", "text/plain",
                         "Cannot read the web page. Keep the web folder next to the program.\n");
            return;
        }
        SendResponse(client, 200, "OK", "text/html; charset=utf-8", html);
        return;
    }

    if (method == "GET" && path == "/favicon.ico") {
        SendResponse(client, 204, "No Content", "text/plain", "");
        return;
    }

    if (method == "GET" && path.rfind("/assets/", 0) == 0) {
        std::string name = path.substr(std::strlen("/assets/"));
        if (name.empty() || name.find('/') != std::string::npos ||
            name.find('\\') != std::string::npos || name.find("..") != std::string::npos) {
            SendResponse(client, 404, "Not Found", "text/plain", "Not found\n");
            return;
        }
        std::string data;
        if (!ReadFile(options.webDir / "assets" / name, data)) {
            SendResponse(client, 404, "Not Found", "text/plain", "Not found\n");
            return;
        }
        std::string type = "application/octet-stream";
        if (name.size() >= 4 && name.substr(name.size() - 4) == ".jpg") type = "image/jpeg";
        else if (name.size() >= 4 && name.substr(name.size() - 4) == ".png") type = "image/png";
        else if (name.size() >= 4 && name.substr(name.size() - 4) == ".svg") type = "image/svg+xml";
        SendResponse(client, 200, "OK", type, data);
        return;
    }

    if (method == "GET" && path == "/api/v1/openapi.json") {
        std::string spec;
        if (!ReadFile(options.webDir / "api" / "openapi.json", spec)) {
            SendResponse(client, 404, "Not Found", "application/json",
                         ApiError("not_found", "The API spec is missing from the package."));
        } else {
            SendResponse(client, 200, "OK", "application/json", spec);
        }
        return;
    }

    if (method == "GET" && path == "/api/v1/health") {
        std::string result = "{\"name\":\"LiteDoge Desktop Wallet\",\"api\":\"v1\",\"config\":\"" +
                             JsonEscape(config.configPath.string()) + "\",\"dataDir\":\"" +
                             JsonEscape(options.dataDir.string()) + "\"}";
        SendResponse(client, 200, "OK", "application/json", ApiOk(result));
        return;
    }

    if (method == "GET" && path == "/api/v1/status") {
        std::string chain, network, wallet, error;
        if (!ApiRpc(config, "getblockchaininfo", "[]", chain, error)) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("node_unavailable", error));
            return;
        }
        if (!ApiRpc(config, "getnetworkinfo", "[]", network, error)) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("node_unavailable", error));
            return;
        }
        bool hasWallet = ApiRpc(config, "getwalletinfo", "[]", wallet, error);
        std::string result = "{\"chain\":" + chain + ",\"network\":" + network +
                             ",\"wallet\":" + (hasWallet ? wallet : "null") + "}";
        SendResponse(client, 200, "OK", "application/json", ApiOk(result));
        return;
    }

    if (method == "GET" && path == "/api/v1/balance") {
        ReplySimpleApi(client, config, "getwalletinfo", "[]", "wallet_unavailable");
        return;
    }

    if (method == "GET" && path == "/api/v1/transactions") {
        ReplySimpleApi(client, config, "listtransactions", "[\"*\",100]", "wallet_unavailable");
        return;
    }

    if (method == "GET" && path == "/api/v1/staking") {
        ReplySimpleApi(client, config, "listminting", "[100]", "wallet_unavailable");
        return;
    }

    if (method == "POST" && path == "/api/v1/wallet/ensure") {
        std::string error;
        if (!EnsureWallet(config, options.dataDir, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json", ApiError("wallet_error", error));
        } else {
            SendResponse(client, 200, "OK", "application/json", ApiOk("{\"ready\":true}"));
        }
        return;
    }

    if (method == "POST" && path == "/api/v1/address") {
        ReplySimpleApi(client, config, "getnewaddress", "[\"\",\"legacy\"]", "wallet_unavailable");
        return;
    }

    if (method == "POST" && path == "/api/v1/send") {
        std::string address = JsonStringField(body, "address");
        std::string amountText = JsonNumberField(body, "amount");
        std::string passphrase = JsonStringField(body, "passphrase");
        if (address.empty() || amountText.empty()) {
            SendResponse(client, 400, "Bad Request", "application/json",
                         ApiError("invalid_request", "address and amount are required"));
            return;
        }
        char* end = nullptr;
        double value = std::strtod(amountText.c_str(), &end);
        if (!end || *end != '\0' || value <= 0 || value > 1000000000000.0) {
            SendResponse(client, 400, "Bad Request", "application/json",
                         ApiError("invalid_amount", "amount must be a positive number"));
            return;
        }
        std::string error;
        if (!passphrase.empty()) {
            std::string ignored;
            if (!ApiRpc(config, "walletpassphrase", "[\"" + JsonEscape(passphrase) + "\",120,true]", ignored, error, true)) {
                SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("wallet_locked", error));
                return;
            }
        }
        std::string result;
        std::string params = "[\"" + JsonEscape(address) + "\"," + amountText + "]";
        bool ok = ApiRpc(config, "sendtoaddress", params, result, error);
        if (!passphrase.empty()) {
            std::string ignored;
            ApiRpc(config, "walletlock", "[]", ignored, error, true);
        }
        if (!ok) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("send_failed", error));
        } else {
            SendResponse(client, 200, "OK", "application/json", ApiOk(result));
        }
        return;
    }

    if (method == "POST" && path == "/api/v1/staking/unlock") {
        std::string passphrase = JsonStringField(body, "passphrase");
        std::string daysText = JsonNumberField(body, "days");
        int days = daysText.empty() ? 7 : std::atoi(daysText.c_str());
        if (passphrase.empty() || days < 1 || days > 365) {
            SendResponse(client, 400, "Bad Request", "application/json",
                         ApiError("invalid_request", "passphrase and days (1-365) are required"));
            return;
        }
        std::string result, error;
        std::string params = "[\"" + JsonEscape(passphrase) + "\"," + std::to_string(days * 86400) + ",true]";
        if (!ApiRpc(config, "walletpassphrase", params, result, error, true)) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("unlock_failed", error));
        } else {
            SendResponse(client, 200, "OK", "application/json", ApiOk("{\"unlocked\":true}"));
        }
        return;
    }

    if (method == "POST" && path == "/api/v1/staking/lock") {
        std::string result, error;
        if (!ApiRpc(config, "walletlock", "[]", result, error, true)) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ApiError("lock_failed", error));
        } else {
            SendResponse(client, 200, "OK", "application/json", ApiOk("{\"locked\":true}"));
        }
        return;
    }

    if (method == "POST" && path == "/api/v1/backup") {
        fs::path destination;
        std::string error;
        if (!BackupWalletFile(options, config, destination, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json", ApiError("backup_failed", error));
        } else {
            SendResponse(client, 200, "OK", "application/json",
                         ApiOk("{\"path\":\"" + JsonEscape(destination.string()) + "\"}"));
        }
        return;
    }

    if (method == "POST" && path == "/api/v1/node/start") {
        std::string error;
        if (!StartNode(options, config, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json", ApiError("node_start_failed", error));
        } else {
            SendResponse(client, 200, "OK", "application/json", ApiOk("{\"started\":true}"));
        }
        return;
    }

    if (method == "GET" && path == "/health") {
        std::string result = "{\"ok\":true,\"config\":\"" +
                             JsonEscape(config.configPath.string()) +
                             "\",\"dataDir\":\"" + JsonEscape(options.dataDir.string()) +
                             "\",\"node\":\"" + JsonEscape(options.nodePath.string()) + "\"}";
        SendResponse(client, 200, "OK", "application/json", result);
        return;
    }

    if (method == "POST" && path == "/rpc") {
        if (body.empty()) {
            SendResponse(client, 400, "Bad Request", "application/json",
                         ErrorJson("Empty RPC request"));
            return;
        }
        bool answered = false;
        std::string error;
        std::string reply = HttpPostJson(config, body, answered, error);
        if (!answered) {
            SendResponse(client, 502, "Bad Gateway", "application/json", ErrorJson(error));
        } else {
            SendResponse(client, 200, "OK", "application/json", reply);
        }
        return;
    }

    if (method == "POST" && path == "/start-node") {
        std::string error;
        if (!StartNode(options, config, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json",
                         ErrorJson(error));
        } else {
            SendResponse(client, 200, "OK", "application/json", "{\"result\":true}");
        }
        return;
    }

    if (method == "POST" && path == "/ensure-wallet") {
        std::string error;
        if (!EnsureWallet(config, options.dataDir, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json",
                         ErrorJson(error));
        } else {
            SendResponse(client, 200, "OK", "application/json", "{\"result\":true}");
        }
        return;
    }

    if (method == "POST" && path == "/backup") {
        fs::path destination;
        std::string error;
        if (!BackupWalletFile(options, config, destination, error)) {
            SendResponse(client, 500, "Internal Server Error", "application/json", ErrorJson(error));
        } else {
            SendResponse(client, 200, "OK", "application/json",
                         "{\"result\":\"" + JsonEscape(destination.string()) + "\"}");
        }
        return;
    }

    SendResponse(client, 404, "Not Found", "text/plain", "Not found\n");
}

static bool Serve(const Options& options, const RpcConfig& config) {
#ifdef _WIN32
    WSADATA data = {};
    if (WSAStartup(MAKEWORD(2, 2), &data) != 0) {
        std::cerr << "Cannot start Winsock\n";
        return false;
    }
#endif

    Socket listener = socket(AF_INET, SOCK_STREAM, 0);
    if (listener == kInvalidSocket) {
        std::cerr << "Cannot create the web server socket\n";
        return false;
    }
    int reuse = 1;
    setsockopt(listener, SOL_SOCKET, SO_REUSEADDR,
               reinterpret_cast<const char*>(&reuse), sizeof(reuse));

    sockaddr_in address = {};
    address.sin_family = AF_INET;
    address.sin_port = htons(static_cast<unsigned short>(options.port));
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(listener, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0) {
        std::cerr << "Cannot bind the web server to 127.0.0.1:" << options.port << "\n";
        CloseSocket(listener);
        return false;
    }
    if (listen(listener, 8) != 0) {
        std::cerr << "Cannot listen on the web server port\n";
        CloseSocket(listener);
        return false;
    }

    std::cout << "LiteDoge web wallet: http://127.0.0.1:" << options.port << "/\n";
    std::cout << "Data folder: " << options.dataDir.string() << "\n";
    std::cout.flush();

    while (g_running) {
        Socket client = accept(listener, nullptr, nullptr);
        if (client == kInvalidSocket) {
            if (!g_running) break;
            continue;
        }
        SetSocketTimeout(client, 10);
        HandleClient(client, options, config);
        CloseSocket(client);
    }

    CloseSocket(listener);
#ifdef _WIN32
    WSACleanup();
#endif
    return true;
}

#ifndef _WIN32
static void HandleSignal(int) {
    g_running = false;
}
#endif

static void PrintHelp() {
    std::cout <<
        "LiteDoge web wallet\n"
        "Usage: litedoge-web [options]\n"
        "  --port <port>       Web port (default 8080)\n"
        "  --datadir <path>    Node data folder\n"
        "  --node <path>       litedoged program\n"
        "  --web-dir <path>    Folder that contains index.html\n"
        "  --no-start          Do not start the node\n"
        "  --help              Show this help\n";
}

int main(int argc, char** argv) {
    Options options;
    options.dataDir = DefaultDataDir();
    const fs::path exeDir = ExecutableDir(argv[0]);
    options.nodePath = exeDir / "litedoged";
#ifdef _WIN32
    options.nodePath += ".exe";
#endif
    options.webDir = exeDir / "web";

    for (int i = 1; i < argc; ++i) {
        std::string arg = argv[i];
        auto next = [&](const char* name) -> std::string {
            if (i + 1 >= argc) {
                std::cerr << "Missing value for " << name << "\n";
                std::exit(2);
            }
            return argv[++i];
        };
        if (arg == "--help" || arg == "-h") {
            PrintHelp();
            return 0;
        } else if (arg == "--port") {
            options.port = std::atoi(next("--port").c_str());
        } else if (arg.rfind("--port=", 0) == 0) {
            options.port = std::atoi(arg.c_str() + 7);
        } else if (arg == "--datadir") {
            options.dataDir = next("--datadir");
        } else if (arg.rfind("--datadir=", 0) == 0) {
            options.dataDir = arg.substr(10);
        } else if (arg == "--node") {
            options.nodePath = next("--node");
        } else if (arg.rfind("--node=", 0) == 0) {
            options.nodePath = arg.substr(7);
        } else if (arg == "--web-dir") {
            options.webDir = next("--web-dir");
        } else if (arg.rfind("--web-dir=", 0) == 0) {
            options.webDir = arg.substr(10);
        } else if (arg == "--no-start") {
            options.startNode = false;
        } else {
            std::cerr << "Unknown option: " << arg << "\n";
            PrintHelp();
            return 2;
        }
    }
    if (options.port < 1 || options.port > 65535) {
        std::cerr << "Invalid web port\n";
        return 2;
    }

#ifndef _WIN32
    signal(SIGPIPE, SIG_IGN);
    signal(SIGINT, HandleSignal);
    signal(SIGTERM, HandleSignal);
#endif

    std::string error;
    RpcConfig config;
    if (!EnsureConfig(options.dataDir, config, error)) {
        std::cerr << error << "\n";
        return 1;
    }

    if (options.startNode) {
        std::string nodeError;
        if (!StartNode(options, config, nodeError)) {
            std::cerr << "Node start: " << nodeError << "\n";
        }
    }

    if (!Serve(options, config)) {
#ifdef _WIN32
        WSACleanup();
#endif
        return 1;
    }
    return 0;
}
