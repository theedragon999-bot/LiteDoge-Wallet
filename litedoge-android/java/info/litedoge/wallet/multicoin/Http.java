package info.litedoge.wallet.multicoin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * Minimal HTTPS client for the public read-only APIs used by the multicoin section. No keys,
 * cookies or account credentials are sent, so these requests are deliberately independent of
 * the node RPC client.
 */
public final class Http {

    private static final int CONNECT_TIMEOUT = 12000;
    private static final int READ_TIMEOUT = 25000;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final String AGENT = "LiteDogeWallet/3.9 (Android; watch-only portfolio)";

    private Http() {
    }

    public static String get(String url) throws IOException {
        return request("GET", url, null);
    }

    public static String post(String url, String body) throws IOException {
        return request("POST", url, body);
    }

    private static String request(String method, String url, String body) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT);
            connection.setReadTimeout(READ_TIMEOUT);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", AGENT);
            connection.setRequestProperty("Connection", "close");
            if (body != null) {
                byte[] bytes = body.getBytes(Charset.forName("UTF-8"));
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                OutputStream out = connection.getOutputStream();
                out.write(bytes);
                out.flush();
                out.close();
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = readAll(stream);
            if (status < 200 || status >= 300) {
                throw new HttpException(status, text);
            }
            if (text == null || text.length() == 0) {
                throw new IOException("The data service returned an empty response.");
            }
            return text;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return null;
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, Charset.forName("UTF-8")));
        StringBuilder sb = new StringBuilder();
        char[] buffer = new char[4096];
        int total = 0;
        int read;
        while ((read = reader.read(buffer)) != -1) {
            total += read;
            if (total > MAX_BYTES) {
                throw new IOException("The data service returned more than 4 MB.");
            }
            sb.append(buffer, 0, read);
        }
        reader.close();
        return sb.toString();
    }

    public static final class HttpException extends IOException {
        public final int status;

        public HttpException(int status, String body) {
            super("HTTP " + status + (body == null || body.length() == 0 ? "" : ": " + trim(body, 180)));
            this.status = status;
        }

        private static String trim(String text, int max) {
            String one = text.replace('\n', ' ').replace('\r', ' ').trim();
            return one.length() <= max ? one : one.substring(0, max) + "…";
        }
    }
}
