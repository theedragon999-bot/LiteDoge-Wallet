package info.litedoge.wallet.nativechain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Read-only indexer and broadcast clients for the native UTXO chains.
 *
 * <p>BTC uses Blockstream's Esplora (testnet/mainnet). DOGE uses SoChain for UTXOs and Tatum's
 * public Dogecoin JSON-RPC gateway for broadcast. All are public, keyless endpoints; the keys
 * never leave the phone. A provider can rate-limit or disappear, so errors are surfaced in the
 * send/receive screen instead of being hidden.
 */
public final class NativeApi {

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final String USER_AGENT = "LiteDoge-Android-Native/1.0";

    private NativeApi() {
    }

    public static List<NativeUtxo> fetchUtxos(NativeChain chain, NativeNetwork network,
                                              String address) throws IOException {
        if (chain == NativeChain.BTC) {
            return fetchBtcUtxos(network, address);
        }
        return fetchDogeUtxos(network, address);
    }

    public static String broadcast(NativeChain chain, NativeNetwork network, String rawHex)
            throws IOException {
        if (chain == NativeChain.BTC) {
            return broadcastBtc(network, rawHex);
        }
        return broadcastDoge(network, rawHex);
    }

    public static String providerLabel(NativeChain chain, NativeNetwork network) {
        if (chain == NativeChain.BTC) {
            return "Blockstream Esplora";
        }
        return "SoChain UTXO · Tatum relay";
    }

    // ------------------------------------------------------------------ BTC

    private static String btcBase(NativeNetwork network) {
        return network == NativeNetwork.MAINNET
                ? "https://blockstream.info/api"
                : "https://blockstream.info/testnet/api";
    }

    private static List<NativeUtxo> fetchBtcUtxos(NativeNetwork network, String address)
            throws IOException {
        String url = btcBase(network) + "/address/" + encode(address) + "/utxo";
        String body = get(url);
        List<NativeUtxo> out = new ArrayList<NativeUtxo>();
        try {
            JSONArray array = new JSONArray(body);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String txid = item.optString("txid", "");
                int vout = item.optInt("vout", -1);
                long value = item.optLong("value", -1L);
                if (txid.length() == 64 && vout >= 0 && value > 0) {
                    out.add(new NativeUtxo(txid, vout, value, null));
                }
            }
        } catch (JSONException e) {
            throw new IOException("The Bitcoin indexer returned an unexpected response.");
        }
        return out;
    }

    private static String broadcastBtc(NativeNetwork network, String rawHex) throws IOException {
        String body = post(btcBase(network) + "/tx", rawHex, "text/plain");
        String txid = body.trim();
        if (!isTxid(txid)) {
            throw new IOException("The Bitcoin indexer did not return a transaction id: "
                    + shorten(txid));
        }
        return txid;
    }

    // ------------------------------------------------------------------ DOGE

    private static List<NativeUtxo> fetchDogeUtxos(NativeNetwork network, String address)
            throws IOException {
        String net = network == NativeNetwork.MAINNET ? "DOGE" : "DOGETEST";
        List<NativeUtxo> out = new ArrayList<NativeUtxo>();
        Set<String> seen = new HashSet<String>();
        for (int page = 1; page <= 20; page++) {
            String url = "https://sochain.com/api/v3/unspent_outputs/" + net + "/"
                    + encode(address) + "/" + page;
            String body = get(url);
            JSONObject root;
            try {
                root = new JSONObject(body);
            } catch (JSONException e) {
                throw new IOException("The Dogecoin UTXO service returned an unexpected response.");
            }
            if (!"success".equalsIgnoreCase(root.optString("status"))) {
                throw new IOException(dogeError(root));
            }
            JSONObject data = root.optJSONObject("data");
            JSONArray outputs = data == null ? null : data.optJSONArray("outputs");
            if (outputs == null || outputs.length() == 0) {
                break;
            }
            for (int i = 0; i < outputs.length(); i++) {
                JSONObject item = outputs.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String txid = item.optString("hash", "");
                int vout = item.optInt("index", -1);
                String valueText = item.optString("value", "");
                String script = item.optString("script", "");
                long value;
                try {
                    value = NativeTx.parseAmount(valueText);
                } catch (RuntimeException e) {
                    continue;
                }
                if (txid.length() == 64 && vout >= 0 && value > 0
                        && seen.add(txid + ":" + vout)) {
                    out.add(new NativeUtxo(txid, vout, value,
                            script.length() == 0 ? null : script));
                }
            }
            // SoChain v3 returns ten outputs per page. Exactly ten means there may be more.
            if (outputs.length() < 10) {
                break;
            }
        }
        return out;
    }

    private static String broadcastDoge(NativeNetwork network, String rawHex) throws IOException {
        String host = network == NativeNetwork.MAINNET
                ? "https://dogecoin-mainnet.gateway.tatum.io"
                : "https://dogecoin-testnet.gateway.tatum.io";
        JSONObject request = new JSONObject();
        try {
            request.put("jsonrpc", "2.0");
            request.put("id", 1);
            request.put("method", "sendrawtransaction");
            request.put("params", new JSONArray().put(rawHex));
        } catch (JSONException e) {
            throw new IOException("Could not build the Dogecoin broadcast request.");
        }
        String body = post(host, request.toString(), "application/json");
        try {
            JSONObject response = new JSONObject(body);
            JSONObject error = response.optJSONObject("error");
            if (error != null) {
                throw new IOException("Dogecoin relay rejected the transaction: "
                        + shorten(error.optString("message", error.toString())));
            }
            String txid = response.optString("result", "");
            if (!isTxid(txid)) {
                throw new IOException("The Dogecoin relay did not return a transaction id: "
                        + shorten(body));
            }
            return txid;
        } catch (JSONException e) {
            throw new IOException("The Dogecoin relay returned an unexpected response: "
                    + shorten(body));
        }
    }

    private static String dogeError(JSONObject root) {
        JSONObject data = root.optJSONObject("data");
        String message = data == null ? "" : data.optString("error_message", "");
        if (message.length() == 0) {
            message = root.optString("message", "The Dogecoin UTXO service rejected the request.");
        }
        return shorten(message);
    }

    // ------------------------------------------------------------------ HTTP

    private static String get(String url) throws IOException {
        return request(url, "GET", null, null);
    }

    private static String post(String url, String body, String contentType) throws IOException {
        return request(url, "POST", body, contentType);
    }

    private static String request(String url, String method, String body, String contentType)
            throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod(method);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "application/json, text/plain");
            if (body != null) {
                connection.setDoOutput(true);
                if (contentType != null) {
                    connection.setRequestProperty("Content-Type", contentType);
                }
                byte[] bytes = body.getBytes("UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                OutputStream out = connection.getOutputStream();
                try {
                    out.write(bytes);
                } finally {
                    out.close();
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String text = read(stream);
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code + ": " + shorten(text));
            }
            return text;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line).append('\n');
        }
        reader.close();
        return sb.toString();
    }

    private static String encode(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static boolean isTxid(String value) {
        return value != null && value.matches("[0-9a-fA-F]{64}");
    }

    private static String shorten(String value) {
        if (value == null) {
            return "";
        }
        String clean = value.replace('\n', ' ').replace('\r', ' ').trim();
        return clean.length() <= 220 ? clean : clean.substring(0, 220) + "…";
    }
}
