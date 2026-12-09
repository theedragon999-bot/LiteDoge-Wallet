// LiteDoge Wallet - simple native Windows GUI over local RPC.
//
// The wallet talks to litedoged.exe on 127.0.0.1. It does not link the old
// Qt code. Use build-wallet-win.sh to build it with MinGW-w64.
//
// This file also contains two test modes:
//   litedoge-wallet.exe --self-test       JSON, URL and money formatting
//   litedoge-wallet.exe --self-test-gui   create and destroy the main window
//
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif

#include <windows.h>
#include <commctrl.h>
#include <winhttp.h>
#include <shlobj.h>
#include <shellapi.h>
#include <bcrypt.h>

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <cwchar>
#include <cwctype>
#include <map>
#include <sstream>
#include <string>
#include <vector>

#ifndef RT_MANIFEST
#define RT_MANIFEST 24
#endif

// ---------------------------------------------------------------------------
// Small JSON reader. It is enough for the LiteDoge RPC replies.
// ---------------------------------------------------------------------------

struct Json {
    enum Type { Null, Bool, Number, String, Array, Object };

    Type type = Null;
    bool boolean = false;
    double number = 0.0;
    std::string text;
    std::vector<Json> items;
    std::map<std::string, Json> fields;

    bool IsNull() const { return type == Null; }
    bool IsObject() const { return type == Object; }
    bool IsArray() const { return type == Array; }
    bool IsString() const { return type == String; }

    const Json& Get(const std::string& key) const {
        static const Json empty;
        if (type != Object) return empty;
        auto it = fields.find(key);
        return it == fields.end() ? empty : it->second;
    }

    const Json& At(size_t index) const {
        static const Json empty;
        return index < items.size() ? items[index] : empty;
    }

    std::string AsString() const {
        switch (type) {
            case String: return text;
            case Number: {
                char buf[64];
                std::snprintf(buf, sizeof(buf), "%.8f", number);
                std::string s(buf);
                while (s.size() > 1 && s.back() == '0') s.pop_back();
                if (!s.empty() && s.back() == '.') s.pop_back();
                return s;
            }
            case Bool: return boolean ? "true" : "false";
            default: return "";
        }
    }

    double AsDouble() const {
        if (type == Number) return number;
        if (type == String) return std::strtod(text.c_str(), nullptr);
        if (type == Bool) return boolean ? 1.0 : 0.0;
        return 0.0;
    }

    bool AsBool() const {
        if (type == Bool) return boolean;
        if (type == Number) return number != 0.0;
        if (type == String) return text == "true" || text == "1";
        return false;
    }
};

class JsonParser {
public:
    JsonParser(const std::string& input) : s(input) {}

    bool Parse(Json& out, std::string& error) {
        SkipSpace();
        if (!ParseValue(out, error)) return false;
        SkipSpace();
        if (pos != s.size()) {
            error = "Unexpected data after JSON value";
            return false;
        }
        return true;
    }

private:
    const std::string& s;
    size_t pos = 0;

    void SkipSpace() {
        while (pos < s.size()) {
            char c = s[pos];
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') ++pos;
            else break;
        }
    }

    bool Fail(std::string& error, const char* message) {
        std::ostringstream os;
        os << message << " at byte " << pos;
        error = os.str();
        return false;
    }

    bool ParseValue(Json& out, std::string& error) {
        SkipSpace();
        if (pos >= s.size()) return Fail(error, "Unexpected end of JSON");
        char c = s[pos];
        if (c == '{') return ParseObject(out, error);
        if (c == '[') return ParseArray(out, error);
        if (c == '"') {
            out.type = Json::String;
            return ParseString(out.text, error);
        }
        if (c == 't') {
            if (s.compare(pos, 4, "true") == 0) {
                pos += 4;
                out.type = Json::Bool;
                out.boolean = true;
                return true;
            }
            return Fail(error, "Invalid JSON literal");
        }
        if (c == 'f') {
            if (s.compare(pos, 5, "false") == 0) {
                pos += 5;
                out.type = Json::Bool;
                out.boolean = false;
                return true;
            }
            return Fail(error, "Invalid JSON literal");
        }
        if (c == 'n') {
            if (s.compare(pos, 4, "null") == 0) {
                pos += 4;
                out.type = Json::Null;
                return true;
            }
            return Fail(error, "Invalid JSON literal");
        }
        return ParseNumber(out, error);
    }

    bool ParseObject(Json& out, std::string& error) {
        ++pos; // {
        out.type = Json::Object;
        out.fields.clear();
        SkipSpace();
        if (pos < s.size() && s[pos] == '}') { ++pos; return true; }
        while (pos < s.size()) {
            SkipSpace();
            if (pos >= s.size() || s[pos] != '"') return Fail(error, "Expected object key");
            std::string key;
            if (!ParseString(key, error)) return false;
            SkipSpace();
            if (pos >= s.size() || s[pos] != ':') return Fail(error, "Expected ':' after key");
            ++pos;
            Json value;
            if (!ParseValue(value, error)) return false;
            out.fields[key] = value;
            SkipSpace();
            if (pos < s.size() && s[pos] == ',') { ++pos; continue; }
            if (pos < s.size() && s[pos] == '}') { ++pos; return true; }
            return Fail(error, "Expected ',' or '}' in object");
        }
        return Fail(error, "Unterminated object");
    }

    bool ParseArray(Json& out, std::string& error) {
        ++pos; // [
        out.type = Json::Array;
        out.items.clear();
        SkipSpace();
        if (pos < s.size() && s[pos] == ']') { ++pos; return true; }
        while (pos < s.size()) {
            Json value;
            if (!ParseValue(value, error)) return false;
            out.items.push_back(value);
            SkipSpace();
            if (pos < s.size() && s[pos] == ',') { ++pos; continue; }
            if (pos < s.size() && s[pos] == ']') { ++pos; return true; }
            return Fail(error, "Expected ',' or ']' in array");
        }
        return Fail(error, "Unterminated array");
    }

    static void AppendUtf8(std::string& out, unsigned int cp) {
        if (cp <= 0x7F) {
            out.push_back(static_cast<char>(cp));
        } else if (cp <= 0x7FF) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp <= 0xFFFF) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }

    bool ParseHex4(unsigned int& value, std::string& error) {
        if (pos + 4 > s.size()) return Fail(error, "Short unicode escape");
        value = 0;
        for (int i = 0; i < 4; ++i) {
            char c = s[pos++];
            value <<= 4;
            if (c >= '0' && c <= '9') value |= static_cast<unsigned int>(c - '0');
            else if (c >= 'a' && c <= 'f') value |= static_cast<unsigned int>(c - 'a' + 10);
            else if (c >= 'A' && c <= 'F') value |= static_cast<unsigned int>(c - 'A' + 10);
            else return Fail(error, "Bad unicode escape");
        }
        return true;
    }

    bool ParseString(std::string& out, std::string& error) {
        if (pos >= s.size() || s[pos] != '"') return Fail(error, "Expected string");
        ++pos;
        out.clear();
        while (pos < s.size()) {
            unsigned char c = static_cast<unsigned char>(s[pos++]);
            if (c == '"') return true;
            if (c == '\\') {
                if (pos >= s.size()) return Fail(error, "Bad escape");
                char e = s[pos++];
                switch (e) {
                    case '"': out.push_back('"'); break;
                    case '\\': out.push_back('\\'); break;
                    case '/': out.push_back('/'); break;
                    case 'b': out.push_back('\b'); break;
                    case 'f': out.push_back('\f'); break;
                    case 'n': out.push_back('\n'); break;
                    case 'r': out.push_back('\r'); break;
                    case 't': out.push_back('\t'); break;
                    case 'u': {
                        unsigned int cp = 0;
                        if (!ParseHex4(cp, error)) return false;
                        if (cp >= 0xD800 && cp <= 0xDBFF) {
                            if (pos + 2 > s.size() || s[pos] != '\\' || s[pos + 1] != 'u')
                                return Fail(error, "Missing low surrogate");
                            pos += 2;
                            unsigned int low = 0;
                            if (!ParseHex4(low, error)) return false;
                            if (low < 0xDC00 || low > 0xDFFF)
                                return Fail(error, "Bad low surrogate");
                            cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00);
                        }
                        AppendUtf8(out, cp);
                        break;
                    }
                    default: return Fail(error, "Unknown escape");
                }
                continue;
            }
            if (c < 0x20) return Fail(error, "Control character in string");
            out.push_back(static_cast<char>(c));
        }
        return Fail(error, "Unterminated string");
    }

    bool ParseNumber(Json& out, std::string& error) {
        size_t start = pos;
        if (pos < s.size() && s[pos] == '-') ++pos;
        while (pos < s.size() && std::isdigit(static_cast<unsigned char>(s[pos]))) ++pos;
        if (pos < s.size() && s[pos] == '.') {
            ++pos;
            while (pos < s.size() && std::isdigit(static_cast<unsigned char>(s[pos]))) ++pos;
        }
        if (pos < s.size() && (s[pos] == 'e' || s[pos] == 'E')) {
            ++pos;
            if (pos < s.size() && (s[pos] == '+' || s[pos] == '-')) ++pos;
            while (pos < s.size() && std::isdigit(static_cast<unsigned char>(s[pos]))) ++pos;
        }
        if (start == pos) return Fail(error, "Expected a value");
        std::string token = s.substr(start, pos - start);
        char* end = nullptr;
        double value = std::strtod(token.c_str(), &end);
        if (!end || *end != '\0') return Fail(error, "Bad number");
        out.type = Json::Number;
        out.number = value;
        return true;
    }
};

static bool ParseJson(const std::string& input, Json& out, std::string& error) {
    JsonParser parser(input);
    return parser.Parse(out, error);
}

static std::string EscapeJson(const std::string& value) {
    std::string out;
    out.reserve(value.size() + 8);
    for (unsigned char c : value) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

// ---------------------------------------------------------------------------
// Text helpers.
// ---------------------------------------------------------------------------

static std::wstring Utf8ToWide(const std::string& value) {
    if (value.empty()) return std::wstring();
    UINT codePage = CP_UTF8;
    int n = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, value.c_str(),
                                static_cast<int>(value.size()), nullptr, 0);
    if (n <= 0) {
        codePage = CP_ACP;
        n = MultiByteToWideChar(codePage, 0, value.c_str(),
                                static_cast<int>(value.size()), nullptr, 0);
    }
    if (n <= 0) return std::wstring();
    std::wstring out(static_cast<size_t>(n), L'\0');
    if (MultiByteToWideChar(codePage, 0, value.c_str(),
                            static_cast<int>(value.size()), &out[0], n) <= 0) {
        return std::wstring();
    }
    return out;
}

static std::string WideToUtf8(const std::wstring& value) {
    if (value.empty()) return std::string();
    int n = WideCharToMultiByte(CP_UTF8, 0, value.c_str(),
                                static_cast<int>(value.size()), nullptr, 0, nullptr, nullptr);
    if (n <= 0) return std::string();
    std::string out(static_cast<size_t>(n), '\0');
    WideCharToMultiByte(CP_UTF8, 0, value.c_str(), static_cast<int>(value.size()),
                        &out[0], n, nullptr, nullptr);
    return out;
}

static std::wstring Trim(const std::wstring& s) {
    size_t a = 0;
    size_t b = s.size();
    while (a < b && std::iswspace(s[a])) ++a;
    while (b > a && std::iswspace(s[b - 1])) --b;
    return s.substr(a, b - a);
}

static std::string TrimAscii(const std::string& s) {
    size_t a = 0;
    size_t b = s.size();
    while (a < b && std::isspace(static_cast<unsigned char>(s[a]))) ++a;
    while (b > a && std::isspace(static_cast<unsigned char>(s[b - 1]))) --b;
    return s.substr(a, b - a);
}

static std::wstring FormatAmount(double value) {
    if (!std::isfinite(value)) return L"\u2014";
    wchar_t buf[64];
    std::swprintf(buf, 64, L"%.8f", value);
    return buf;
}

static std::wstring FormatInt(long long value) {
    wchar_t buf[32];
    size_t pos = 31;
    buf[pos] = L'\0';
    bool negative = value < 0;
    unsigned long long magnitude = negative
        ? 0ULL - static_cast<unsigned long long>(value)
        : static_cast<unsigned long long>(value);
    do {
        buf[--pos] = static_cast<wchar_t>(L'0' + (magnitude % 10));
        magnitude /= 10;
    } while (magnitude != 0);
    if (negative) buf[--pos] = L'-';
    return std::wstring(&buf[pos]);
}

static std::wstring FormatTime(long long seconds) {
    time_t t = static_cast<time_t>(seconds);
    struct tm* local = std::localtime(&t);
    if (!local) return L"\u2014";
    struct tm copy = *local;
    wchar_t buf[64];
    if (std::wcsftime(buf, 64, L"%Y-%m-%d %H:%M", &copy) == 0) return L"\u2014";
    return buf;
}

// ---------------------------------------------------------------------------
// RPC client.
// ---------------------------------------------------------------------------

struct RpcConfig {
    std::wstring url = L"http://127.0.0.1:17015";
    std::wstring user;
    std::wstring password;
};

struct RpcUrl {
    std::wstring host;
    std::wstring path = L"/";
    INTERNET_PORT port = 80;
    bool secure = false;
};

static bool ParseRpcUrl(const std::wstring& input, RpcUrl& out) {
    std::wstring s = Trim(input);
    if (s.empty()) return false;
    bool secure = false;
    if (s.rfind(L"https://", 0) == 0) {
        secure = true;
        s = s.substr(8);
    } else if (s.rfind(L"http://", 0) == 0) {
        s = s.substr(7);
    } else if (s.find(L"://") != std::wstring::npos) {
        return false;
    }

    size_t slash = s.find(L'/');
    std::wstring authority = (slash == std::wstring::npos) ? s : s.substr(0, slash);
    std::wstring path = (slash == std::wstring::npos) ? L"/" : s.substr(slash);
    if (authority.empty()) return false;
    if (path.empty() || path[0] != L'/') path = L"/" + path;

    std::wstring host;
    std::wstring portText;
    if (authority[0] == L'[') {
        size_t close = authority.find(L']');
        if (close == std::wstring::npos) return false;
        host = authority.substr(1, close - 1);
        if (close + 1 < authority.size()) {
            if (authority[close + 1] != L':') return false;
            portText = authority.substr(close + 2);
        }
    } else {
        size_t colon = authority.rfind(L':');
        if (colon != std::wstring::npos && authority.find(L':') == colon) {
            host = authority.substr(0, colon);
            portText = authority.substr(colon + 1);
        } else {
            host = authority;
        }
    }

    if (host.empty()) return false;
    long port = secure ? 443 : 80;
    if (!portText.empty()) {
        wchar_t* end = nullptr;
        port = std::wcstol(portText.c_str(), &end, 10);
        if (!end || *end != L'\0' || port < 1 || port > 65535) return false;
    }

    out.host = host;
    out.path = path;
    out.port = static_cast<INTERNET_PORT>(port);
    out.secure = secure;
    return true;
}

struct HttpHandles {
    HINTERNET session = nullptr;
    HINTERNET connect = nullptr;
    HINTERNET request = nullptr;
    ~HttpHandles() {
        if (request) WinHttpCloseHandle(request);
        if (connect) WinHttpCloseHandle(connect);
        if (session) WinHttpCloseHandle(session);
    }
};

static bool HttpPostJson(const RpcConfig& config, const std::string& body,
                         std::string& response, std::string& error,
                         DWORD& httpStatus, bool* nodeAnswered) {
    httpStatus = 0;
    if (nodeAnswered) *nodeAnswered = false;

    RpcUrl url;
    if (!ParseRpcUrl(config.url, url)) {
        error = "Invalid RPC URL. Use http://127.0.0.1:17015";
        return false;
    }

    HttpHandles h;
    h.session = WinHttpOpen(L"LiteDogeWallet/1.0", WINHTTP_ACCESS_TYPE_NO_PROXY,
                            WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0);
    if (!h.session) {
        error = "Cannot start WinHTTP";
        return false;
    }
    WinHttpSetTimeouts(h.session, 3000, 3000, 5000, 15000);

    h.connect = WinHttpConnect(h.session, url.host.c_str(), url.port, 0);
    if (!h.connect) {
        error = "Cannot connect to the node. Check the RPC URL in Settings.";
        return false;
    }

    h.request = WinHttpOpenRequest(h.connect, L"POST", url.path.c_str(), nullptr,
                                   WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES,
                                   url.secure ? WINHTTP_FLAG_SECURE : 0);
    if (!h.request) {
        error = "Cannot create the RPC request";
        return false;
    }

    if (!config.user.empty() || !config.password.empty()) {
        if (!WinHttpSetCredentials(h.request, WINHTTP_AUTH_TARGET_SERVER,
                                   WINHTTP_AUTH_SCHEME_BASIC, config.user.c_str(),
                                   config.password.c_str(), nullptr)) {
            error = "Cannot set the RPC credentials";
            return false;
        }
    }

    const wchar_t* headers = L"Content-Type: application/json\r\n";
    if (!WinHttpSendRequest(h.request, headers, static_cast<DWORD>(-1L),
                            const_cast<char*>(body.data()),
                            static_cast<DWORD>(body.size()),
                            static_cast<DWORD>(body.size()), 0)) {
        error = "Cannot reach the node. Is litedoged running? Check the RPC URL in Settings.";
        return false;
    }

    if (!WinHttpReceiveResponse(h.request, nullptr)) {
        error = "No reply from the node. Is litedoged running?";
        return false;
    }
    if (nodeAnswered) *nodeAnswered = true;

    DWORD statusSize = sizeof(httpStatus);
    if (!WinHttpQueryHeaders(h.request,
                            WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                            WINHTTP_HEADER_NAME_BY_INDEX, &httpStatus, &statusSize,
                            WINHTTP_NO_HEADER_INDEX)) {
        error = "Cannot read the HTTP status from the node";
        return false;
    }

    if (httpStatus == 401) {
        error = "RPC authentication failed. Check rpcuser and rpcpassword in litedoge.conf.";
        return false;
    }
    if (httpStatus == 403) {
        error = "RPC access denied. Check rpcallowip in litedoge.conf.";
        return false;
    }

    response.clear();
    for (;;) {
        DWORD available = 0;
        if (!WinHttpQueryDataAvailable(h.request, &available)) {
            error = "Cannot read the RPC reply from the node";
            return false;
        }
        if (available == 0) break;
        std::string chunk(available, '\0');
        DWORD read = 0;
        if (!WinHttpReadData(h.request, &chunk[0], available, &read)) {
            error = "Cannot read the RPC reply from the node";
            return false;
        }
        if (read == 0) break;
        chunk.resize(read);
        response += chunk;
        if (response.size() > 16 * 1024 * 1024) {
            error = "The RPC reply is too large";
            return false;
        }
    }

    if (response.empty()) {
        error = "The node returned an empty reply";
        return false;
    }
    return true;
}

static bool RpcCall(const RpcConfig& config, const std::string& method,
                    const std::string& params, Json& result, std::string& error,
                    bool* nodeAnswered = nullptr) {
    std::string body = "{\"jsonrpc\":\"1.0\",\"id\":\"litedoge-wallet\",\"method\":\"";
    body += EscapeJson(method);
    body += "\",\"params\":";
    body += params.empty() ? "[]" : params;
    body += "}";

    std::string response;
    DWORD httpStatus = 0;
    if (!HttpPostJson(config, body, response, error, httpStatus, nodeAnswered)) return false;

    Json root;
    if (!ParseJson(response, root, error)) {
        if (httpStatus >= 400) {
            error = "The node returned HTTP " + std::to_string(httpStatus) + ". " + error;
        }
        return false;
    }
    if (!root.IsObject()) {
        error = "The node returned an invalid RPC reply";
        return false;
    }

    const Json& rpcError = root.Get("error");
    if (!rpcError.IsNull()) {
        if (rpcError.IsObject()) {
            error = rpcError.Get("message").AsString();
            if (error.empty()) error = "RPC call failed";
        } else {
            error = rpcError.AsString();
            if (error.empty()) error = "RPC call failed";
        }
        return false;
    }

    result = root.Get("result");
    return true;
}

// ---------------------------------------------------------------------------
// Configuration.
// ---------------------------------------------------------------------------

static std::wstring GetAppDataDir() {
    wchar_t path[MAX_PATH] = {};
    if (FAILED(SHGetFolderPathW(nullptr, CSIDL_APPDATA, nullptr, 0, path))) {
        return L".";
    }
    std::wstring dir = path;
    dir += L"\\LiteDoge";
    CreateDirectoryW(dir.c_str(), nullptr);
    return dir;
}

static std::wstring ConfigPath() {
    return GetAppDataDir() + L"\\litedoge.conf";
}

static std::string ReadFileBytes(const std::wstring& path) {
    FILE* file = _wfopen(path.c_str(), L"rb");
    if (!file) return std::string();
    std::string data;
    char buf[4096];
    size_t got = 0;
    while ((got = std::fread(buf, 1, sizeof(buf), file)) > 0) data.append(buf, got);
    std::fclose(file);
    return data;
}

static bool EnsureDefaultConfig(std::wstring& error) {
    error.clear();
    std::wstring path = ConfigPath();
    DWORD attributes = GetFileAttributesW(path.c_str());
    if (attributes != INVALID_FILE_ATTRIBUTES) {
        if (attributes & FILE_ATTRIBUTE_DIRECTORY) {
            error = L"The config path is a folder: " + path;
            return false;
        }
        HANDLE existing = CreateFileW(path.c_str(), GENERIC_READ,
                                      FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                                      OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        if (existing == INVALID_HANDLE_VALUE) return true;
        LARGE_INTEGER size = {};
        bool empty = GetFileSizeEx(existing, &size) && size.QuadPart == 0;
        CloseHandle(existing);
        if (!empty) return true;
        if (!DeleteFileW(path.c_str())) {
            error = L"Cannot replace the empty config file: " + path +
                    L" (error " + FormatInt(GetLastError()) + L").";
            return false;
        }
    }

    unsigned char randomBytes[24] = {};
    if (BCryptGenRandom(nullptr, reinterpret_cast<PUCHAR>(randomBytes),
                        static_cast<ULONG>(sizeof(randomBytes)),
                        BCRYPT_USE_SYSTEM_PREFERRED_RNG) != 0) {
        error = L"Cannot generate a random RPC password.";
        return false;
    }
    static const char hex[] = "0123456789abcdef";
    std::string password;
    password.reserve(sizeof(randomBytes) * 2);
    for (unsigned char byte : randomBytes) {
        password.push_back(hex[byte >> 4]);
        password.push_back(hex[byte & 0x0f]);
    }

    std::string content;
    content += "# Created by LiteDoge Wallet. Keep this file private.\r\n";
    content += "server=1\r\n";
    content += "rpcuser=litedogerpc\r\n";
    content += "rpcpassword=" + password + "\r\n";
    content += "rpcallowip=127.0.0.1\r\n";
    content += "rpcport=17015\r\n";
    content += "listen=1\r\n";

    HANDLE file = CreateFileW(path.c_str(), GENERIC_WRITE, 0, nullptr,
                              CREATE_NEW, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) {
        DWORD code = GetLastError();
        if (code == ERROR_FILE_EXISTS) return true;
        error = L"Cannot create " + path + L" (error " + FormatInt(code) + L").";
        return false;
    }
    DWORD written = 0;
    BOOL ok = WriteFile(file, content.data(), static_cast<DWORD>(content.size()),
                        &written, nullptr);
    DWORD code = GetLastError();
    CloseHandle(file);
    if (!ok || static_cast<size_t>(written) != content.size()) {
        DeleteFileW(path.c_str());
        error = L"Cannot write " + path + L" (error " + FormatInt(code) + L").";
        return false;
    }
    return true;
}

static void LoadRpcConfig(RpcConfig& config, bool& found) {
    found = false;
    config = RpcConfig();
    std::string data = ReadFileBytes(ConfigPath());
    if (data.size() >= 3 &&
        static_cast<unsigned char>(data[0]) == 0xEF &&
        static_cast<unsigned char>(data[1]) == 0xBB &&
        static_cast<unsigned char>(data[2]) == 0xBF) {
        data.erase(0, 3);
    }
    if (data.empty()) return;
    found = true;

    int port = 17015;
    std::istringstream input(data);
    std::string line;
    while (std::getline(input, line)) {
        line = TrimAscii(line);
        if (line.empty() || line[0] == '#') continue;
        size_t eq = line.find('=');
        if (eq == std::string::npos) continue;
        std::string key = TrimAscii(line.substr(0, eq));
        std::string value = TrimAscii(line.substr(eq + 1));
        if (value.size() >= 2 && value.front() == '"' && value.back() == '"') {
            value = value.substr(1, value.size() - 2);
        }
        if (key == "rpcuser") config.user = Utf8ToWide(value);
        else if (key == "rpcpassword") config.password = Utf8ToWide(value);
        else if (key == "rpcport") {
            char* end = nullptr;
            long parsed = std::strtol(value.c_str(), &end, 10);
            if (end && *end == '\0' && parsed >= 1 && parsed <= 65535) {
                port = static_cast<int>(parsed);
            }
        }
    }

    config.url = L"http://127.0.0.1:" + std::to_wstring(port);
}

// ---------------------------------------------------------------------------
// GUI.
// ---------------------------------------------------------------------------

static HINSTANCE g_instance = nullptr;
static HWND g_main = nullptr;
static HWND g_tab = nullptr;
static HWND g_status = nullptr;
static HFONT g_font = nullptr;
static HFONT g_bold = nullptr;
static HFONT g_title = nullptr;
static HBRUSH g_bgBrush = nullptr;
static RpcConfig g_config;
static bool g_configFound = false;
static bool g_connected = false;
static int g_page = 0;
static std::vector<HWND> g_pages;
static std::map<int, HWND> g_controls;
static bool g_duplicateControlId = false;

struct NodeStatus {
    double balance = 0.0;
    double stake = 0.0;
    long long blocks = 0;
    long long connections = 0;
    std::wstring version;
};

// The modern node does not create a wallet at startup. Load the wallet that
// this wallet created before, or create one on the first run. An old
// wallet.dat is loaded when it exists; it is never replaced by a new wallet.
static bool EnsureWallet(std::string& error) {
    Json wallets;
    if (!RpcCall(g_config, "listwallets", "[]", wallets, error)) return false;
    if (wallets.IsArray() && !wallets.items.empty()) return true;

    Json result;
    if (RpcCall(g_config, "loadwallet", "[\"wallet\",true]", result, error)) return true;

    std::wstring legacy = GetAppDataDir() + L"\\wallet.dat";
    if (GetFileAttributesW(legacy.c_str()) != INVALID_FILE_ATTRIBUTES) {
        std::string params = "[\"" + EscapeJson(WideToUtf8(legacy)) + "\"]";
        std::string loadError;
        if (RpcCall(g_config, "loadwallet", params, result, loadError)) return true;
        error = "The old wallet.dat cannot be loaded: " + loadError;
        return false;
    }

    if (RpcCall(g_config, "createwallet",
                "[\"wallet\",false,false,\"\",false,true,true]", result, error)) {
        return true;
    }
    error = "The node has no wallet, and the wallet file could not be created. " + error;
    return false;
}

static bool GetNodeStatus(NodeStatus& status, std::string& error) {
    Json chain;
    if (!RpcCall(g_config, "getblockchaininfo", "[]", chain, error)) return false;
    if (!chain.IsObject()) {
        error = "The node returned an unexpected blockchain reply.";
        return false;
    }

    Json network;
    if (!RpcCall(g_config, "getnetworkinfo", "[]", network, error)) return false;
    if (!network.IsObject()) {
        error = "The node returned an unexpected network reply.";
        return false;
    }

    if (!EnsureWallet(error)) return false;

    Json wallet;
    if (!RpcCall(g_config, "getwalletinfo", "[]", wallet, error)) return false;
    if (!wallet.IsObject()) {
        error = "The node returned an unexpected wallet reply.";
        return false;
    }

    status.balance = wallet.Get("balance").AsDouble();
    status.stake = wallet.Get("immature_balance").AsDouble();
    status.blocks = static_cast<long long>(chain.Get("blocks").AsDouble());
    status.connections = static_cast<long long>(network.Get("connections").AsDouble());
    status.version = Utf8ToWide(network.Get("subversion").AsString());
    if (status.version.empty()) status.version = Utf8ToWide(network.Get("version").AsString());
    if (status.version.size() >= 2 && status.version.front() == L'/' &&
        status.version.back() == L'/') {
        status.version = status.version.substr(1, status.version.size() - 2);
    }
    return true;
}

static const COLORREF kBackground = RGB(245, 246, 248);
static const COLORREF kText = RGB(28, 32, 38);

enum ControlId {
    ID_TAB = 100,
    ID_REFRESH = 200,
    ID_START_NODE,
    ID_OPEN_DATA,
    ID_SEND_ADDRESS,
    ID_SEND_AMOUNT,
    ID_SEND_PASS,
    ID_SEND_BUTTON,
    ID_SEND_STATUS,
    ID_NEW_ADDRESS,
    ID_ADDRESS,
    ID_COPY_ADDRESS,
    ID_BACKUP,
    ID_RECEIVE_STATUS,
    ID_TX_LIST,
    ID_TX_REFRESH,
    ID_TX_STATUS,
    ID_STAKE_ENABLED,
    ID_STAKE_ACTIVE,
    ID_STAKE_WEIGHT,
    ID_STAKE_NETWEIGHT,
    ID_STAKE_ETA,
    ID_STAKE_PASS,
    ID_UNLOCK,
    ID_LOCK,
    ID_STAKE_STATUS,
    ID_SETTINGS_URL,
    ID_SETTINGS_USER,
    ID_SETTINGS_PASS,
    ID_SETTINGS_TEST,
    ID_SETTINGS_APPLY,
    ID_SETTINGS_RELOAD,
    ID_SETTINGS_PATH,
    ID_SETTINGS_STATUS,
    ID_OV_BALANCE,
    ID_OV_STAKE,
    ID_OV_CONNECTIONS,
    ID_OV_HEIGHT,
    ID_OV_VERSION,
    ID_OV_STATUS,
    ID_OV_URL
};

static void RegisterControl(int id, HWND hwnd) {
    if (id == 0 || !hwnd) return;
    if (g_controls.find(id) != g_controls.end()) g_duplicateControlId = true;
    g_controls[id] = hwnd;
}

static HWND MakeLabel(HWND parent, const std::wstring& text, int x, int y,
                      int w, int h, bool bold = false, int id = 0) {
    HWND hwnd = CreateWindowExW(0, L"STATIC", text.c_str(),
                                WS_CHILD | WS_VISIBLE | SS_LEFT,
                                x, y, w, h, parent, nullptr, g_instance, nullptr);
    if (hwnd) SendMessageW(hwnd, WM_SETFONT,
                           reinterpret_cast<WPARAM>(bold ? g_bold : g_font), TRUE);
    RegisterControl(id, hwnd);
    return hwnd;
}

static HWND MakeTitle(HWND parent, const std::wstring& text, int x, int y) {
    HWND hwnd = CreateWindowExW(0, L"STATIC", text.c_str(),
                                WS_CHILD | WS_VISIBLE | SS_LEFT,
                                x, y, 700, 30, parent, nullptr, g_instance, nullptr);
    if (hwnd) SendMessageW(hwnd, WM_SETFONT, reinterpret_cast<WPARAM>(g_title), TRUE);
    return hwnd;
}

static HWND MakeEdit(HWND parent, int id, const std::wstring& text,
                     int x, int y, int w, int h, bool password = false,
                     bool readOnly = false) {
    DWORD style = WS_CHILD | WS_VISIBLE | WS_BORDER | ES_AUTOHSCROLL;
    if (password) style |= ES_PASSWORD;
    if (readOnly) style |= ES_READONLY;
    HWND hwnd = CreateWindowExW(WS_EX_CLIENTEDGE, L"EDIT", text.c_str(), style,
                                x, y, w, h, parent,
                                reinterpret_cast<HMENU>(static_cast<INT_PTR>(id)),
                                g_instance, nullptr);
    if (hwnd) SendMessageW(hwnd, WM_SETFONT, reinterpret_cast<WPARAM>(g_font), TRUE);
    RegisterControl(id, hwnd);
    return hwnd;
}

static HWND MakeButton(HWND parent, int id, const std::wstring& text,
                       int x, int y, int w, int h) {
    HWND hwnd = CreateWindowExW(0, L"BUTTON", text.c_str(),
                                WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_PUSHBUTTON,
                                x, y, w, h, parent,
                                reinterpret_cast<HMENU>(static_cast<INT_PTR>(id)),
                                g_instance, nullptr);
    if (hwnd) SendMessageW(hwnd, WM_SETFONT, reinterpret_cast<WPARAM>(g_font), TRUE);
    RegisterControl(id, hwnd);
    return hwnd;
}

static void SetText(int id, const std::wstring& text) {
    auto it = g_controls.find(id);
    if (it != g_controls.end() && it->second) SetWindowTextW(it->second, text.c_str());
}

static std::wstring GetText(int id) {
    auto it = g_controls.find(id);
    if (it == g_controls.end() || !it->second) return std::wstring();
    wchar_t buf[2048] = {};
    GetWindowTextW(it->second, buf, 2047);
    return std::wstring(buf);
}

static void SetStatus(const std::wstring& text) {
    if (g_status) SendMessageW(g_status, SB_SETTEXTW, 0, reinterpret_cast<LPARAM>(text.c_str()));
}

static void ClearOverview() {
    SetText(ID_OV_BALANCE, L"\u2014");
    SetText(ID_OV_STAKE, L"\u2014");
    SetText(ID_OV_CONNECTIONS, L"\u2014");
    SetText(ID_OV_HEIGHT, L"\u2014");
    SetText(ID_OV_VERSION, L"\u2014");
    SetText(ID_OV_STATUS, L"Offline");
}

static void ClearStaking() {
    SetText(ID_STAKE_ENABLED, L"\u2014");
    SetText(ID_STAKE_ACTIVE, L"\u2014");
    SetText(ID_STAKE_WEIGHT, L"\u2014");
    SetText(ID_STAKE_NETWEIGHT, L"\u2014");
    SetText(ID_STAKE_ETA, L"\u2014");
    SetText(ID_STAKE_STATUS, L"");
}

static HWND TxList() {
    auto it = g_controls.find(ID_TX_LIST);
    return it == g_controls.end() ? nullptr : it->second;
}

static void ClearTransactions(const std::wstring& status) {
    HWND list = TxList();
    if (list) ListView_DeleteAllItems(list);
    SetText(ID_TX_STATUS, status);
}

static std::wstring ModuleDir() {
    wchar_t path[MAX_PATH] = {};
    GetModuleFileNameW(nullptr, path, MAX_PATH);
    std::wstring result = path;
    size_t pos = result.find_last_of(L"\\/");
    if (pos != std::wstring::npos) result.erase(pos);
    return result;
}

static void SelectPage(int index) {
    if (index < 0 || index >= static_cast<int>(g_pages.size())) return;
    g_page = index;
    for (int i = 0; i < static_cast<int>(g_pages.size()); ++i) {
        ShowWindow(g_pages[i], i == index ? SW_SHOW : SW_HIDE);
    }
}

static void RefreshAll();
static void FillSettings();

static void LoadStaking() {
    if (!g_connected) {
        ClearStaking();
        SetText(ID_STAKE_STATUS, L"Offline.");
        return;
    }

    std::string error;
    if (!EnsureWallet(error)) {
        ClearStaking();
        SetText(ID_STAKE_STATUS, Utf8ToWide(error));
        return;
    }

    Json minting;
    if (!RpcCall(g_config, "listminting", "[100]", minting, error)) {
        ClearStaking();
        SetText(ID_STAKE_STATUS, Utf8ToWide(error));
        return;
    }
    if (!minting.IsArray()) {
        ClearStaking();
        SetText(ID_STAKE_STATUS, L"The node returned an unexpected minting reply.");
        return;
    }

    long long mature = 0;
    long long weight = 0;
    double amount = 0.0;
    double chance24 = 0.0;
    for (const Json& item : minting.items) {
        if (item.Get("status").AsString() == "mature") ++mature;
        weight += static_cast<long long>(item.Get("coin-day-weight").AsDouble());
        amount += item.Get("amount").AsDouble();
        chance24 = std::max(chance24, item.Get("minting-probability-24h").AsDouble());
    }

    bool enabled = true;
    Json wallet;
    if (RpcCall(g_config, "getwalletinfo", "[]", wallet, error) && wallet.IsObject()) {
        const Json& unlocked = wallet.Get("unlocked_until");
        if (!unlocked.IsNull() && unlocked.AsDouble() <= static_cast<double>(std::time(nullptr))) {
            enabled = false;
        }
    }

    SetText(ID_STAKE_ENABLED, enabled ? L"Yes" : L"No");
    SetText(ID_STAKE_ACTIVE, mature > 0 ? L"Yes" : L"No");
    SetText(ID_STAKE_WEIGHT, FormatInt(weight));
    SetText(ID_STAKE_NETWEIGHT, FormatAmount(amount) + L" LDOGE");
    SetText(ID_STAKE_ETA, FormatAmount(chance24 * 100.0) + L"%");
    SetText(ID_STAKE_STATUS, FormatInt(static_cast<long long>(minting.items.size())) +
                              L" outputs, " + FormatInt(mature) + L" mature.");
}

static void LoadTransactions() {
    if (!g_connected) {
        ClearTransactions(L"Offline.");
        return;
    }
    std::string walletError;
    if (!EnsureWallet(walletError)) {
        ClearTransactions(Utf8ToWide(walletError));
        return;
    }
    Json transactions;
    std::string error;
    if (!RpcCall(g_config, "listtransactions", "[\"*\",50]", transactions, error)) {
        ClearTransactions(Utf8ToWide(error));
        return;
    }
    if (!transactions.IsArray()) {
        ClearTransactions(L"The node returned an unexpected transaction reply.");
        return;
    }

    HWND list = TxList();
    if (!list) return;
    ListView_DeleteAllItems(list);

    struct TxRow {
        long long time = 0;
        std::wstring timeText;
        std::wstring category;
        std::wstring address;
        std::wstring amount;
        std::wstring confirmations;
    };
    std::vector<TxRow> rows;
    rows.reserve(transactions.items.size());
    for (const Json& tx : transactions.items) {
        TxRow row;
        row.time = static_cast<long long>(tx.Get("time").AsDouble());
        row.timeText = FormatTime(row.time);
        row.category = Utf8ToWide(tx.Get("category").AsString());
        row.address = Utf8ToWide(tx.Get("address").AsString());
        double amount = tx.Get("amount").AsDouble();
        row.amount = (amount > 0 ? L"+" : L"") + FormatAmount(amount);
        row.confirmations = FormatInt(static_cast<long long>(tx.Get("confirmations").AsDouble()));
        rows.push_back(row);
    }
    std::stable_sort(rows.begin(), rows.end(),
                     [](const TxRow& a, const TxRow& b) { return a.time > b.time; });

    for (const TxRow& row : rows) {
        LVITEMW item = {};
        item.mask = LVIF_TEXT;
        item.iItem = ListView_GetItemCount(list);
        item.iSubItem = 0;
        item.pszText = const_cast<LPWSTR>(row.timeText.c_str());
        int index = ListView_InsertItem(list, &item);
        if (index < 0) continue;
        ListView_SetItemText(list, index, 1, const_cast<LPWSTR>(row.category.c_str()));
        ListView_SetItemText(list, index, 2, const_cast<LPWSTR>(row.address.c_str()));
        ListView_SetItemText(list, index, 3, const_cast<LPWSTR>(row.amount.c_str()));
        ListView_SetItemText(list, index, 4, const_cast<LPWSTR>(row.confirmations.c_str()));
    }
    SetText(ID_TX_STATUS, FormatInt(static_cast<long long>(rows.size())) +
                          (rows.size() == 1 ? L" entry" : L" entries"));
}

static void ShowError(const std::wstring& message) {
    MessageBoxW(g_main, message.c_str(), L"LiteDoge Wallet", MB_ICONERROR | MB_OK);
}

static void RefreshAll() {
    NodeStatus info;
    std::string error;
    if (!GetNodeStatus(info, error)) {
        g_connected = false;
        ClearOverview();
        SetStatus(L"Offline: " + Utf8ToWide(error));
        return;
    }

    g_connected = true;
    SetText(ID_OV_BALANCE, FormatAmount(info.balance));
    SetText(ID_OV_STAKE, FormatAmount(info.stake));
    SetText(ID_OV_CONNECTIONS, FormatInt(info.connections));
    SetText(ID_OV_HEIGHT, FormatInt(info.blocks));
    SetText(ID_OV_VERSION, info.version.empty() ? L"\u2014" : info.version);
    SetText(ID_OV_STATUS, L"Connected");
    SetStatus(L"Connected to " + g_config.url);
}

static void DoNewAddress() {
    std::string walletError;
    if (!EnsureWallet(walletError)) {
        SetText(ID_RECEIVE_STATUS, Utf8ToWide(walletError));
        return;
    }
    Json result;
    std::string error;
    if (!RpcCall(g_config, "getnewaddress", "[\"\",\"legacy\"]", result, error)) {
        SetText(ID_RECEIVE_STATUS, Utf8ToWide(error));
        return;
    }
    std::wstring address = Utf8ToWide(result.AsString());
    if (address.empty()) {
        SetText(ID_RECEIVE_STATUS, L"The node did not return an address.");
        return;
    }
    SetText(ID_ADDRESS, address);
    SetText(ID_RECEIVE_STATUS, L"New address created. Back up the wallet.");
}

static void DoBackup() {
    std::string walletError;
    if (!EnsureWallet(walletError)) {
        SetText(ID_RECEIVE_STATUS, Utf8ToWide(walletError));
        return;
    }
    SYSTEMTIME st = {};
    GetLocalTime(&st);
    wchar_t name[128];
    std::swprintf(name, 128, L"wallet-backup-%04d%02d%02d-%02d%02d%02d.dat",
                  st.wYear, st.wMonth, st.wDay, st.wHour, st.wMinute, st.wSecond);
    std::wstring path = GetAppDataDir() + L"\\" + name;
    std::string params = "[\"" + EscapeJson(WideToUtf8(path)) + "\"]";
    Json result;
    std::string error;
    if (!RpcCall(g_config, "backupwallet", params, result, error)) {
        SetText(ID_RECEIVE_STATUS, Utf8ToWide(error));
        return;
    }
    if (GetFileAttributesW(path.c_str()) == INVALID_FILE_ATTRIBUTES) {
        SetText(ID_RECEIVE_STATUS, L"The node reported success, but the backup file was not created.");
        return;
    }
    SetText(ID_RECEIVE_STATUS, L"Backup created: " + path);
}

static void CopyAddress() {
    std::wstring address = GetText(ID_ADDRESS);
    if (address.empty()) {
        SetText(ID_RECEIVE_STATUS, L"Create a receiving address first.");
        return;
    }
    if (!OpenClipboard(g_main)) {
        SetText(ID_RECEIVE_STATUS, L"Cannot open the clipboard.");
        return;
    }

    bool copied = false;
    if (EmptyClipboard()) {
        size_t bytes = (address.size() + 1) * sizeof(wchar_t);
        HGLOBAL memory = GlobalAlloc(GMEM_MOVEABLE, bytes);
        if (memory) {
            void* data = GlobalLock(memory);
            if (data) {
                std::memcpy(data, address.c_str(), bytes);
                GlobalUnlock(memory);
                if (SetClipboardData(CF_UNICODETEXT, memory)) copied = true;
                else GlobalFree(memory);
            } else {
                GlobalFree(memory);
            }
        }
    }
    CloseClipboard();
    SetText(ID_RECEIVE_STATUS, copied ? L"Address copied." : L"Cannot copy the address.");
}

static void DoSend() {
    std::wstring address = Trim(GetText(ID_SEND_ADDRESS));
    std::wstring amountText = Trim(GetText(ID_SEND_AMOUNT));
    std::wstring passphrase = GetText(ID_SEND_PASS);
    if (address.empty() || amountText.empty()) {
        SetText(ID_SEND_STATUS, L"Enter an address and an amount.");
        return;
    }

    wchar_t* end = nullptr;
    double amount = std::wcstod(amountText.c_str(), &end);
    if (!end || *end != L'\0' || amount <= 0.0 || !std::isfinite(amount)) {
        SetText(ID_SEND_STATUS, L"Enter a valid amount.");
        return;
    }

    std::wstring question = L"Send " + FormatAmount(amount) + L" LDOGE to:\n\n" +
                            address + L"\n\nThis cannot be undone.";
    if (MessageBoxW(g_main, question.c_str(), L"Confirm send",
                    MB_ICONWARNING | MB_YESNO | MB_DEFBUTTON2) != IDYES) {
        return;
    }

    std::string walletError;
    if (!EnsureWallet(walletError)) {
        SetText(ID_SEND_STATUS, Utf8ToWide(walletError));
        return;
    }

    std::string error;
    Json result;
    if (!passphrase.empty()) {
        std::string unlockParams = "[\"" + EscapeJson(WideToUtf8(passphrase)) + "\",60,false]";
        if (!RpcCall(g_config, "walletpassphrase", unlockParams, result, error)) {
            SetText(ID_SEND_STATUS, Utf8ToWide(error));
            return;
        }
    }

    std::ostringstream amountStream;
    amountStream.setf(std::ios::fixed);
    amountStream.precision(8);
    amountStream << amount;
    std::string params = "[\"" + EscapeJson(WideToUtf8(address)) + "\"," +
                         amountStream.str() + "]";
    if (!RpcCall(g_config, "sendtoaddress", params, result, error)) {
        SetText(ID_SEND_STATUS, Utf8ToWide(error));
        return;
    }

    std::wstring txid = Utf8ToWide(result.AsString());
    SetText(ID_SEND_AMOUNT, L"");
    SetText(ID_SEND_PASS, L"");
    SetText(ID_SEND_STATUS, txid.empty()
        ? L"Sent. The node did not return a transaction ID."
        : L"Sent. Transaction: " + txid);
    RefreshAll();
}

static void DoUnlockStaking() {
    std::string walletError;
    if (!EnsureWallet(walletError)) {
        SetText(ID_STAKE_STATUS, Utf8ToWide(walletError));
        return;
    }
    std::wstring passphrase = GetText(ID_STAKE_PASS);
    if (passphrase.empty()) {
        SetText(ID_STAKE_STATUS, L"Enter the wallet passphrase.");
        return;
    }
    std::string params = "[\"" + EscapeJson(WideToUtf8(passphrase)) + "\",604800,true]";
    Json result;
    std::string error;
    if (!RpcCall(g_config, "walletpassphrase", params, result, error)) {
        SetText(ID_STAKE_STATUS, Utf8ToWide(error));
        return;
    }
    SetText(ID_STAKE_PASS, L"");
    LoadStaking();
    SetText(ID_STAKE_STATUS, L"Unlocked for staking for 7 days. Spending stays locked.");
}

static void DoLock() {
    Json result;
    std::string error;
    if (!RpcCall(g_config, "walletlock", "[]", result, error)) {
        SetText(ID_STAKE_STATUS, Utf8ToWide(error));
        return;
    }
    LoadStaking();
    SetText(ID_STAKE_STATUS, L"Wallet locked.");
}

static void StartNode() {
    Json info;
    std::string error;
    bool answered = false;
    if (RpcCall(g_config, "getblockchaininfo", "[]", info, error, &answered)) {
        SetStatus(L"The node is already running.");
        RefreshAll();
        return;
    }
    if (answered) {
        std::wstring message = L"The node is running, but the wallet cannot use it.\n\n" +
                               Utf8ToWide(error) + L"\n\nCheck rpcuser and rpcpassword in:\n" +
                               ConfigPath();
        SetStatus(L"RPC error: " + Utf8ToWide(error));
        ShowError(message);
        return;
    }

    RpcUrl url;
    if (!ParseRpcUrl(g_config.url, url)) {
        ShowError(L"Invalid RPC URL. Use http://127.0.0.1:17015");
        return;
    }
    if (url.secure ||
        (url.host != L"127.0.0.1" &&
         _wcsicmp(url.host.c_str(), L"localhost") != 0 &&
         url.host != L"::1")) {
        ShowError(L"Start node works only with a local RPC URL (127.0.0.1).");
        return;
    }

    if (g_config.password.empty()) {
        std::wstring configError;
        if (EnsureDefaultConfig(configError)) {
            LoadRpcConfig(g_config, g_configFound);
            FillSettings();
        } else if (!configError.empty()) {
            ShowError(configError);
            return;
        }
        if (g_config.password.empty()) {
            ShowError(L"litedoge.conf has no rpcpassword.\n\nFile: " + ConfigPath() +
                      L"\n\nAdd rpcuser and rpcpassword, then click Reload config.");
            return;
        }
    }

    std::wstring dir = ModuleDir();
    std::wstring exe = dir + L"\\litedoged.exe";
    DWORD attrs = GetFileAttributesW(exe.c_str());
    if (attrs == INVALID_FILE_ATTRIBUTES) {
        ShowError(L"litedoged.exe is not in the same folder as this wallet.");
        return;
    }

    std::wstring command = L"\"" + exe + L"\" -server";
    std::vector<wchar_t> commandLine(command.begin(), command.end());
    commandLine.push_back(L'\0');
    STARTUPINFOW startup = {};
    startup.cb = sizeof(startup);
    PROCESS_INFORMATION process = {};
    if (!CreateProcessW(exe.c_str(), commandLine.data(), nullptr, nullptr, FALSE,
                        CREATE_NO_WINDOW, nullptr, dir.c_str(), &startup, &process)) {
        ShowError(L"Cannot start the node (error " + FormatInt(GetLastError()) + L").");
        return;
    }

    DWORD wait = WaitForSingleObject(process.hProcess, 800);
    if (wait == WAIT_OBJECT_0) {
        DWORD code = 0;
        GetExitCodeProcess(process.hProcess, &code);
        CloseHandle(process.hThread);
        CloseHandle(process.hProcess);
        SetStatus(L"The node stopped. Check debug.log.");
        ShowError(L"The node stopped at once (code " + FormatInt(code) +
                  L").\n\nCheck the log:\n" + GetAppDataDir() + L"\\debug.log");
        return;
    }
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    SetStatus(L"Node starting. Wait for it to sync.");
}

static void OpenDataFolder() {
    std::wstring dir = GetAppDataDir();
    ShellExecuteW(g_main, L"open", dir.c_str(), nullptr, nullptr, SW_SHOWNORMAL);
}

static void FillSettings() {
    SetText(ID_SETTINGS_URL, g_config.url);
    SetText(ID_SETTINGS_USER, g_config.user);
    SetText(ID_SETTINGS_PASS, g_config.password);
    SetText(ID_SETTINGS_PATH, ConfigPath());
    SetText(ID_OV_URL, L"The wallet reads the node at " + g_config.url + L".");
}

static bool ReadSettings(RpcConfig& config, std::wstring& error) {
    config.url = Trim(GetText(ID_SETTINGS_URL));
    RpcUrl parsed;
    if (!ParseRpcUrl(config.url, parsed)) {
        error = L"Invalid RPC URL. Use http://127.0.0.1:17015";
        return false;
    }
    config.user = Trim(GetText(ID_SETTINGS_USER));
    config.password = GetText(ID_SETTINGS_PASS);
    return true;
}

static void ApplySettings() {
    RpcConfig config;
    std::wstring error;
    if (!ReadSettings(config, error)) {
        SetText(ID_SETTINGS_STATUS, error);
        return;
    }
    g_config = config;
    FillSettings();
    SetText(ID_SETTINGS_STATUS, L"Settings applied for this session.");
    RefreshAll();
}

static void TestConnection() {
    RpcConfig config;
    std::wstring error;
    if (!ReadSettings(config, error)) {
        SetText(ID_SETTINGS_STATUS, error);
        return;
    }
    Json info;
    std::string rpcError;
    if (!RpcCall(config, "getblockchaininfo", "[]", info, rpcError)) {
        SetText(ID_SETTINGS_STATUS, Utf8ToWide(rpcError));
        return;
    }
    if (!info.IsObject()) {
        SetText(ID_SETTINGS_STATUS, L"The node returned an unexpected blockchain reply.");
        return;
    }
    Json network;
    if (!RpcCall(config, "getnetworkinfo", "[]", network, rpcError)) {
        SetText(ID_SETTINGS_STATUS, Utf8ToWide(rpcError));
        return;
    }
    std::wstring version = Utf8ToWide(network.Get("subversion").AsString());
    if (version.empty()) version = Utf8ToWide(network.Get("version").AsString());
    SetText(ID_SETTINGS_STATUS, L"Connected. Version " + version +
                                L", " + FormatInt(static_cast<long long>(info.Get("blocks").AsDouble())) +
                                L" blocks.");
}

static void ReloadConfig() {
    LoadRpcConfig(g_config, g_configFound);
    FillSettings();
    SetText(ID_SETTINGS_STATUS, g_configFound ? L"Configuration reloaded."
                                              : L"litedoge.conf not found. Set RPC values here.");
    RefreshAll();
}

static LRESULT CALLBACK PageProc(HWND hwnd, UINT message, WPARAM wParam, LPARAM lParam) {
    switch (message) {
        case WM_COMMAND:
            return SendMessageW(g_main, message, wParam, lParam);
        case WM_NOTIFY:
            return SendMessageW(g_main, message, wParam, lParam);
        case WM_CTLCOLORSTATIC: {
            HDC dc = reinterpret_cast<HDC>(wParam);
            SetTextColor(dc, kText);
            SetBkColor(dc, kBackground);
            return reinterpret_cast<LRESULT>(g_bgBrush);
        }
        case WM_CTLCOLOREDIT: {
            HDC dc = reinterpret_cast<HDC>(wParam);
            SetTextColor(dc, kText);
            SetBkColor(dc, RGB(255, 255, 255));
            return reinterpret_cast<LRESULT>(GetStockObject(WHITE_BRUSH));
        }
        case WM_ERASEBKGND: {
            RECT rect;
            GetClientRect(hwnd, &rect);
            FillRect(reinterpret_cast<HDC>(wParam), &rect, g_bgBrush);
            return 1;
        }
        default:
            return DefWindowProcW(hwnd, message, wParam, lParam);
    }
}

static void AddColumns(HWND list) {
    struct Column { const wchar_t* name; int width; };
    const Column columns[] = {
        { L"Time", 140 }, { L"Type", 80 }, { L"Address", 320 },
        { L"Amount", 120 }, { L"Confirmations", 100 }
    };
    for (int i = 0; i < 5; ++i) {
        LVCOLUMNW column = {};
        column.mask = LVCF_TEXT | LVCF_WIDTH | LVCF_SUBITEM;
        column.pszText = const_cast<LPWSTR>(columns[i].name);
        column.cx = columns[i].width;
        column.iSubItem = i;
        ListView_InsertColumn(list, i, &column);
    }
}

static void BuildPages() {
    const int pageX = 22;
    const int pageY = 52;
    const int pageW = 836;
    const int pageH = 408;

    for (int i = 0; i < 6; ++i) {
        HWND page = CreateWindowExW(0, L"LiteDogePage", L"",
                                    WS_CHILD | WS_CLIPCHILDREN | WS_VISIBLE,
                                    pageX, pageY, pageW, pageH, g_main, nullptr,
                                    g_instance, nullptr);
        g_pages.push_back(page);
    }

    // Overview -------------------------------------------------------------
    HWND overview = g_pages[0];
    MakeTitle(overview, L"Wallet overview", 20, 12);
    MakeLabel(overview, L"Balance", 20, 62, 130, 20, true);
    MakeLabel(overview, L"\u2014", 190, 56, 260, 30, true, ID_OV_BALANCE);
    MakeLabel(overview, L"LDOGE", 460, 62, 80, 20);
    MakeLabel(overview, L"Stake", 20, 100, 130, 20, true);
    MakeLabel(overview, L"\u2014", 190, 94, 260, 30, true, ID_OV_STAKE);
    MakeLabel(overview, L"LDOGE", 460, 100, 80, 20);
    MakeLabel(overview, L"Connections", 20, 138, 130, 20, true);
    MakeLabel(overview, L"\u2014", 190, 134, 200, 24, false, ID_OV_CONNECTIONS);
    MakeLabel(overview, L"Block height", 20, 176, 130, 20, true);
    MakeLabel(overview, L"\u2014", 190, 172, 200, 24, false, ID_OV_HEIGHT);
    MakeLabel(overview, L"Version", 20, 214, 130, 20, true);
    MakeLabel(overview, L"\u2014", 190, 210, 200, 24, false, ID_OV_VERSION);
    MakeLabel(overview, L"Node", 20, 252, 130, 20, true);
    MakeLabel(overview, L"Offline", 190, 248, 300, 24, false, ID_OV_STATUS);
    MakeButton(overview, ID_REFRESH, L"Refresh", 20, 300, 100, 30);
    MakeButton(overview, ID_START_NODE, L"Start node", 135, 300, 110, 30);
    MakeButton(overview, ID_OPEN_DATA, L"Open data folder", 260, 300, 140, 30);
    MakeLabel(overview, L"The wallet reads the node at " + g_config.url + L".",
              20, 350, 760, 40, false, ID_OV_URL);

    // Send -----------------------------------------------------------------
    HWND send = g_pages[1];
    MakeTitle(send, L"Send LDOGE", 20, 12);
    MakeLabel(send, L"Receiving address", 20, 60, 200, 20, true);
    MakeEdit(send, ID_SEND_ADDRESS, L"", 20, 82, 620, 28);
    MakeLabel(send, L"Amount (LDOGE)", 20, 124, 200, 20, true);
    MakeEdit(send, ID_SEND_AMOUNT, L"", 20, 146, 200, 28);
    MakeLabel(send, L"Wallet passphrase (only for an encrypted wallet)", 20, 188, 500, 20, true);
    MakeEdit(send, ID_SEND_PASS, L"", 20, 210, 320, 28, true);
    MakeButton(send, ID_SEND_BUTTON, L"Send", 20, 256, 120, 32);
    MakeLabel(send, L"", 20, 304, 760, 50, false, ID_SEND_STATUS);
    MakeLabel(send, L"Check the address before you send. Coins cannot be returned.",
              20, 365, 760, 20);

    // Receive --------------------------------------------------------------
    HWND receive = g_pages[2];
    MakeTitle(receive, L"Receive LDOGE", 20, 12);
    MakeButton(receive, ID_NEW_ADDRESS, L"New address", 20, 60, 140, 32);
    MakeLabel(receive, L"Your receiving address", 20, 110, 300, 20, true);
    MakeEdit(receive, ID_ADDRESS, L"", 20, 132, 620, 28, false, true);
    MakeButton(receive, ID_COPY_ADDRESS, L"Copy", 660, 132, 90, 28);
    MakeButton(receive, ID_BACKUP, L"Backup wallet", 20, 184, 150, 32);
    MakeLabel(receive, L"", 20, 232, 760, 60, false, ID_RECEIVE_STATUS);
    MakeLabel(receive, L"Back up wallet.dat before you upgrade or move the node. This wallet uses a file backup, not a seed phrase.",
              20, 320, 760, 40);

    // Transactions ---------------------------------------------------------
    HWND transactions = g_pages[3];
    MakeTitle(transactions, L"Transactions", 20, 12);
    HWND list = CreateWindowExW(WS_EX_CLIENTEDGE, WC_LISTVIEWW, L"",
                                WS_CHILD | WS_VISIBLE | LVS_REPORT | LVS_SINGLESEL | WS_TABSTOP,
                                20, 52, 780, 290, transactions,
                                reinterpret_cast<HMENU>(static_cast<INT_PTR>(ID_TX_LIST)),
                                g_instance, nullptr);
    if (list) {
        SendMessageW(list, WM_SETFONT, reinterpret_cast<WPARAM>(g_font), TRUE);
        ListView_SetExtendedListViewStyle(list, LVS_EX_FULLROWSELECT | LVS_EX_GRIDLINES);
        AddColumns(list);
    }
    RegisterControl(ID_TX_LIST, list);
    MakeButton(transactions, ID_TX_REFRESH, L"Refresh", 20, 352, 100, 30);
    MakeLabel(transactions, L"", 140, 357, 600, 20, false, ID_TX_STATUS);

    // Staking --------------------------------------------------------------
    HWND staking = g_pages[4];
    MakeTitle(staking, L"Staking", 20, 12);
    MakeLabel(staking, L"Enabled", 20, 60, 160, 20, true);
    MakeLabel(staking, L"\u2014", 220, 60, 200, 20, false, ID_STAKE_ENABLED);
    MakeLabel(staking, L"Active", 20, 96, 160, 20, true);
    MakeLabel(staking, L"\u2014", 220, 96, 200, 20, false, ID_STAKE_ACTIVE);
    MakeLabel(staking, L"Coin-day weight", 20, 132, 160, 20, true);
    MakeLabel(staking, L"\u2014", 220, 132, 200, 20, false, ID_STAKE_WEIGHT);
    MakeLabel(staking, L"Mintable amount", 20, 168, 160, 20, true);
    MakeLabel(staking, L"\u2014", 220, 168, 200, 20, false, ID_STAKE_NETWEIGHT);
    MakeLabel(staking, L"24h chance", 20, 204, 160, 20, true);
    MakeLabel(staking, L"\u2014", 220, 204, 200, 20, false, ID_STAKE_ETA);
    MakeLabel(staking, L"Wallet passphrase", 20, 248, 300, 20, true);
    MakeEdit(staking, ID_STAKE_PASS, L"", 20, 270, 320, 28, true);
    MakeButton(staking, ID_UNLOCK, L"Unlock for staking", 20, 316, 160, 32);
    MakeButton(staking, ID_LOCK, L"Lock wallet", 195, 316, 120, 32);
    MakeLabel(staking, L"", 20, 360, 760, 40, false, ID_STAKE_STATUS);

    // Settings -------------------------------------------------------------
    HWND settings = g_pages[5];
    MakeTitle(settings, L"Settings", 20, 12);
    MakeLabel(settings, L"RPC URL", 20, 50, 160, 20, true);
    MakeEdit(settings, ID_SETTINGS_URL, g_config.url, 20, 70, 520, 26);
    MakeLabel(settings, L"RPC user", 20, 105, 160, 20, true);
    MakeEdit(settings, ID_SETTINGS_USER, g_config.user, 20, 125, 260, 26);
    MakeLabel(settings, L"RPC password", 20, 160, 160, 20, true);
    MakeEdit(settings, ID_SETTINGS_PASS, g_config.password, 20, 180, 260, 26, true);
    MakeButton(settings, ID_SETTINGS_TEST, L"Test", 20, 220, 100, 30);
    MakeButton(settings, ID_SETTINGS_APPLY, L"Apply", 135, 220, 100, 30);
    MakeButton(settings, ID_SETTINGS_RELOAD, L"Reload config", 250, 220, 130, 30);
    MakeLabel(settings, L"Config file", 20, 260, 160, 20, true);
    MakeLabel(settings, L"", 20, 282, 760, 34, false, ID_SETTINGS_PATH);
    MakeLabel(settings, L"", 20, 320, 760, 40, false, ID_SETTINGS_STATUS);
    MakeLabel(settings, L"Start node and Open data folder are on the Overview page.",
              20, 365, 760, 20);
    SelectPage(0);
}

static void Layout() {
    RECT client;
    GetClientRect(g_main, &client);
    if (g_status) SendMessageW(g_status, WM_SIZE, 0, 0);

    int tabW = std::max(200, static_cast<int>(client.right) - 20);
    int tabH = std::max(200, static_cast<int>(client.bottom) - 62);
    if (g_tab) MoveWindow(g_tab, 10, 10, tabW, tabH, TRUE);

    if (g_tab) {
        RECT pageRect = { 0, 0, tabW, tabH };
        TabCtrl_AdjustRect(g_tab, FALSE, &pageRect);
        int x = 10 + pageRect.left;
        int y = 10 + pageRect.top;
        int w = pageRect.right - pageRect.left;
        int h = pageRect.bottom - pageRect.top;
        for (HWND page : g_pages) MoveWindow(page, x, y, w, h, TRUE);
    }
}

static LRESULT CALLBACK MainProc(HWND hwnd, UINT message, WPARAM wParam, LPARAM lParam) {
    switch (message) {
        case WM_CREATE: {
            g_main = hwnd;
            g_bgBrush = CreateSolidBrush(kBackground);
            g_font = CreateFontW(-12, 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE,
                                 DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                                 CLEARTYPE_QUALITY, DEFAULT_PITCH | FF_DONTCARE, L"Segoe UI");
            g_bold = CreateFontW(-12, 0, 0, 0, FW_SEMIBOLD, FALSE, FALSE, FALSE,
                                 DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                                 CLEARTYPE_QUALITY, DEFAULT_PITCH | FF_DONTCARE, L"Segoe UI");
            g_title = CreateFontW(-20, 0, 0, 0, FW_SEMIBOLD, FALSE, FALSE, FALSE,
                                  DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                                  CLEARTYPE_QUALITY, DEFAULT_PITCH | FF_DONTCARE, L"Segoe UI");

            INITCOMMONCONTROLSEX common = { sizeof(common), ICC_TAB_CLASSES | ICC_LISTVIEW_CLASSES | ICC_STANDARD_CLASSES };
            InitCommonControlsEx(&common);

            g_tab = CreateWindowExW(0, WC_TABCONTROLW, L"",
                                    WS_CHILD | WS_VISIBLE | TCS_FOCUSNEVER,
                                    10, 10, 860, 500, hwnd,
                                    reinterpret_cast<HMENU>(static_cast<INT_PTR>(ID_TAB)),
                                    g_instance, nullptr);
            SendMessageW(g_tab, WM_SETFONT, reinterpret_cast<WPARAM>(g_font), TRUE);
            const wchar_t* tabs[] = { L"Overview", L"Send", L"Receive", L"Transactions", L"Staking", L"Settings" };
            for (int i = 0; i < 6; ++i) {
                TCITEMW item = {};
                item.mask = TCIF_TEXT;
                item.pszText = const_cast<LPWSTR>(tabs[i]);
                TabCtrl_InsertItem(g_tab, i, &item);
            }

            g_status = CreateWindowExW(0, STATUSCLASSNAMEW, L"Starting...",
                                       WS_CHILD | WS_VISIBLE,
                                       0, 0, 0, 0, hwnd,
                                       reinterpret_cast<HMENU>(static_cast<INT_PTR>(999)),
                                       g_instance, nullptr);
            SendMessageW(g_status, WM_SETFONT, reinterpret_cast<WPARAM>(g_font), TRUE);

            BuildPages();
            Layout();
            SetTimer(hwnd, 1, 5000, nullptr);
            PostMessageW(hwnd, WM_APP + 1, 0, 0);
            return 0;
        }
        case WM_SIZE:
            Layout();
            return 0;
        case WM_TIMER:
            if (wParam == 1) {
                RefreshAll();
                if (g_page == 3) LoadTransactions();
                if (g_page == 4) LoadStaking();
            }
            return 0;
        case WM_APP + 1:
            RefreshAll();
            return 0;
        case WM_NOTIFY: {
            NMHDR* header = reinterpret_cast<NMHDR*>(lParam);
            if (header && header->hwndFrom == g_tab && header->code == TCN_SELCHANGE) {
                SelectPage(TabCtrl_GetCurSel(g_tab));
                if (g_page == 3) LoadTransactions();
                if (g_page == 4) LoadStaking();
            }
            return 0;
        }
        case WM_COMMAND:
            switch (LOWORD(wParam)) {
                case ID_REFRESH: RefreshAll(); break;
                case ID_START_NODE: StartNode(); break;
                case ID_OPEN_DATA: OpenDataFolder(); break;
                case ID_SEND_BUTTON: DoSend(); break;
                case ID_NEW_ADDRESS: DoNewAddress(); break;
                case ID_COPY_ADDRESS: CopyAddress(); break;
                case ID_BACKUP: DoBackup(); break;
                case ID_TX_REFRESH: LoadTransactions(); break;
                case ID_UNLOCK: DoUnlockStaking(); break;
                case ID_LOCK: DoLock(); break;
                case ID_SETTINGS_TEST: TestConnection(); break;
                case ID_SETTINGS_APPLY: ApplySettings(); break;
                case ID_SETTINGS_RELOAD: ReloadConfig(); break;
                default: break;
            }
            return 0;
        case WM_ERASEBKGND: {
            RECT rect;
            GetClientRect(hwnd, &rect);
            FillRect(reinterpret_cast<HDC>(wParam), &rect, g_bgBrush);
            return 1;
        }
        case WM_DESTROY:
            KillTimer(hwnd, 1);
            if (g_font) DeleteObject(g_font);
            if (g_bold) DeleteObject(g_bold);
            if (g_title) DeleteObject(g_title);
            if (g_bgBrush) DeleteObject(g_bgBrush);
            g_font = g_bold = g_title = nullptr;
            g_bgBrush = nullptr;
            PostQuitMessage(0);
            return 0;
        default:
            return DefWindowProcW(hwnd, message, wParam, lParam);
    }
}

static bool RegisterWindowClasses(HINSTANCE instance) {
    g_instance = instance;

    WNDCLASSEXW mainClass = {};
    mainClass.cbSize = sizeof(mainClass);
    mainClass.style = CS_HREDRAW | CS_VREDRAW;
    mainClass.lpfnWndProc = MainProc;
    mainClass.hInstance = instance;
    mainClass.hIcon = LoadIconW(instance, MAKEINTRESOURCEW(1));
    mainClass.hIconSm = LoadIconW(instance, MAKEINTRESOURCEW(1));
    mainClass.hCursor = LoadCursorW(nullptr, IDC_ARROW);
    mainClass.hbrBackground = nullptr;
    mainClass.lpszClassName = L"LiteDogeWallet";
    if (!RegisterClassExW(&mainClass)) return false;

    WNDCLASSEXW pageClass = {};
    pageClass.cbSize = sizeof(pageClass);
    pageClass.style = CS_HREDRAW | CS_VREDRAW;
    pageClass.lpfnWndProc = PageProc;
    pageClass.hInstance = instance;
    pageClass.hCursor = LoadCursorW(nullptr, IDC_ARROW);
    pageClass.hbrBackground = nullptr;
    pageClass.lpszClassName = L"LiteDogePage";
    if (!RegisterClassExW(&pageClass)) return false;
    return true;
}

// ---------------------------------------------------------------------------
// Self-tests. These do not touch the network.
// ---------------------------------------------------------------------------

static int RunSelfTest() {
    Json json;
    std::string error;
    if (!ParseJson("{\"result\":{\"balance\":1.25,\"ok\":true,\"name\":\"lite\\u00e9\"}}", json, error)) return 1;
    if (std::fabs(json.Get("result").Get("balance").AsDouble() - 1.25) > 0.0000001) return 2;
    if (!json.Get("result").Get("ok").AsBool()) return 3;
    if (json.Get("result").Get("name").AsString() != "lite\xc3\xa9") return 4;

    if (!ParseJson("[1,2,3]", json, error)) return 5;
    if (json.items.size() != 3 || json.At(2).AsDouble() != 3.0) return 6;

    if (!ParseJson("{\"error\":{\"code\":-1,\"message\":\"bad\"},\"result\":null}", json, error)) return 7;
    if (json.Get("error").Get("message").AsString() != "bad") return 8;

    RpcUrl url;
    if (!ParseRpcUrl(L"http://127.0.0.1:17015/", url)) return 9;
    if (url.host != L"127.0.0.1" || url.port != 17015 || url.path != L"/" || url.secure) return 10;
    if (!ParseRpcUrl(L"https://example.com", url)) return 11;
    if (url.host != L"example.com" || url.port != 443 || url.path != L"/" || !url.secure) return 12;
    if (FormatAmount(1.5) != L"1.50000000") return 13;
    if (FormatInt(42) != L"42") return 14;
    if (FormatInt(0) != L"0") return 15;
    if (FormatInt(-42) != L"-42") return 16;
    if (FormatInt(9007199254740993LL) != L"9007199254740993") return 17;
    if (ParseRpcUrl(L"http://127.0.0.1:0", url)) return 18;
    return 0;
}

static bool ControlsFitPages() {
    for (const auto& entry : g_controls) {
        HWND control = entry.second;
        if (!control) continue;
        HWND parent = GetParent(control);
        if (!parent) continue;
        RECT client = {};
        RECT rect = {};
        if (!GetClientRect(parent, &client) || !GetWindowRect(control, &rect)) continue;
        MapWindowPoints(HWND_DESKTOP, parent, reinterpret_cast<LPPOINT>(&rect), 2);
        if (rect.left < 0 || rect.top < 0 ||
            rect.right > client.right || rect.bottom > client.bottom) {
            return false;
        }
    }
    return true;
}

static int RunGuiSelfTest(HINSTANCE instance) {
    g_controls.clear();
    g_pages.clear();
    g_duplicateControlId = false;
    if (!RegisterWindowClasses(instance)) return 1;
    HWND window = CreateWindowExW(0, L"LiteDogeWallet", L"LiteDoge Wallet",
                                  WS_OVERLAPPEDWINDOW, CW_USEDEFAULT, CW_USEDEFAULT,
                                  900, 620, nullptr, nullptr, instance, nullptr);
    if (!window) return 2;
    bool duplicate = g_duplicateControlId;
    bool layoutBad = !ControlsFitPages();
    DestroyWindow(window);
    if (duplicate) return 3;
    if (layoutBad) return 4;
    return 0;
}

int WINAPI wWinMain(HINSTANCE instance, HINSTANCE, PWSTR, int showCommand) {
    int argc = 0;
    LPWSTR* argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    if (argv) {
        for (int i = 1; i < argc; ++i) {
            if (std::wcscmp(argv[i], L"--self-test") == 0) {
                LocalFree(argv);
                return RunSelfTest();
            }
            if (std::wcscmp(argv[i], L"--self-test-gui") == 0) {
                LocalFree(argv);
                return RunGuiSelfTest(instance);
            }
        }
        LocalFree(argv);
    }

    if (!RegisterWindowClasses(instance)) return 1;
    std::wstring configError;
    EnsureDefaultConfig(configError);
    LoadRpcConfig(g_config, g_configFound);

    HWND window = CreateWindowExW(0, L"LiteDogeWallet",
                                  L"LiteDoge Wallet \u2014 LDOGE",
                                  WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU |
                                      WS_MINIMIZEBOX | WS_CLIPCHILDREN,
                                  CW_USEDEFAULT, CW_USEDEFAULT, 900, 620,
                                  nullptr, nullptr, instance, nullptr);
    if (!window) return 1;

    FillSettings();
    if (!g_configFound) {
        SetStatus(L"litedoge.conf not found. Open Settings and enter RPC values.");
    }

    ShowWindow(window, showCommand == SW_SHOWMAXIMIZED ? SW_SHOWMAXIMIZED : SW_SHOWNORMAL);
    UpdateWindow(window);
    if (!configError.empty()) ShowError(configError);

    MSG message = {};
    while (GetMessageW(&message, nullptr, 0, 0) > 0) {
        TranslateMessage(&message);
        DispatchMessageW(&message);
    }
    return static_cast<int>(message.wParam);
}
