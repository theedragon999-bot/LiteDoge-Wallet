package info.litedoge.pay.core;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Read-only RPC client for a LiteDoge node (litedoged), used by the merchant checkout.
 *
 * <p>This class deliberately exposes no spending calls. The merchant node wallet can stay
 * encrypted and locked: creating a receive address, reading received amounts and listing UTXOs
 * all work in that state. The app never holds a private key and never asks the node to send.
 *
 * <p>LiteDoge is a Bitcoin 0.9-era codebase. A fresh address per invoice plus
 * {@code getreceivedbyaddress} is the reliable way to match a payment; there is no invoice
 * memo on the wire.
 */
public final class NodeRpc {

    public static final int DEFAULT_PORT = 17015;

    /**
     * The complete RPC surface this app is allowed to touch. This is a second line of defence:
     * even a future edit that tries to send or export a key cannot reach the node through
     * {@link #call}. Production deployments should still put a method-allowlisting proxy in
     * front of the node, because the credentials themselves are more powerful than this class.
     */
    private static final Set<String> ALLOWED_METHODS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "getinfo",
                    "getblockcount",
                    "getstakinginfo",
                    "getnewaddress",
                    "getreceivedbyaddress",
                    "listunspent",
                    "validateaddress")));

    private final String endpoint;
    private final String authHeader;
    private final String hostName;
    private final boolean tls;
    private int nextId = 1;

    public NodeRpc(String host, int port, String user, String password) {
        String h = host == null ? "" : host.trim();
        boolean secure = h.startsWith("https://");
        if (h.startsWith("http://") || h.startsWith("https://")) {
            h = h.substring(h.indexOf("//") + 2);
        }
        while (h.endsWith("/")) {
            h = h.substring(0, h.length() - 1);
        }
        // A pasted peer list entry often carries its own :port; prefer it over the field.
        int colon = h.lastIndexOf(':');
        if (colon > 0 && h.indexOf(']', colon) < 0) {
            String tail = h.substring(colon + 1);
            if (tail.length() > 0 && tail.length() < 6 && tail.matches("[0-9]+")) {
                port = Integer.parseInt(tail);
                h = h.substring(0, colon);
            }
        }
        this.hostName = h;
        this.tls = secure;
        this.endpoint = (secure ? "https" : "http") + "://" + h + ":" + port + "/";
        String raw = (user == null ? "" : user) + ":" + (password == null ? "" : password);
        this.authHeader = "Basic " + Base64.encodeToString(
                raw.getBytes(Charset.forName("UTF-8")), Base64.NO_WRAP);
    }

    /**
     * This endpoint puts rpcuser/rpcpassword on the wire, so plain HTTP is only acceptable to a
     * node the user actually controls: loopback, a private range or a single-label/.local name.
     * Anything reachable from the internet has to present a real certificate.
     */
    private void checkTransport() throws IOException {
        if (!tls && !RpcHosts.isLocalHost(hostName)) {
            throw new RpcException(-2, "Refusing to send rpcuser/rpcpassword in clear text to "
                    + hostName + ". Use https:// for a public node, or keep the node on your own"
                    + " network.");
        }
    }

    public String getEndpoint() {
        return endpoint;
    }

    public static final class RpcException extends IOException {
        public final int code;

        public RpcException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private JSONObject call(String method, JSONArray params) throws IOException {
        return call(method, params, 30000);
    }

    private JSONObject call(String method, JSONArray params, int readTimeoutMs) throws IOException {
        if (method == null || !ALLOWED_METHODS.contains(method)) {
            throw new IOException("RPC method is not allowed by this checkout: " + method);
        }
        JSONObject request = new JSONObject();
        try {
            request.put("jsonrpc", "1.0");
            request.put("id", nextId++);
            request.put("method", method);
            request.put("params", params == null ? new JSONArray() : params);
        } catch (JSONException e) {
            throw new IOException("Could not build RPC request", e);
        }

        checkTransport();

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            // A redirect would replay our Basic credentials to whatever host it names.
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", authHeader);
            conn.setRequestProperty("Connection", "close");

            byte[] body = request.toString().getBytes(Charset.forName("UTF-8"));
            conn.setFixedLengthStreamingMode(body.length);
            String text;
            int status;
            try {
                OutputStream os = conn.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
                status = conn.getResponseCode();
                InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                text = readAll(stream);
            } catch (java.net.SocketTimeoutException e) {
                throw new RpcException(-1, "Timed out talking to " + endpoint
                        + ". Is the node reachable from this network?");
            }

            if (status >= 300 && status < 400) {
                throw new RpcException(status, "The node redirected the request (HTTP " + status
                        + "). Point the checkout at the final address instead.");
            }

            if (text == null || text.length() == 0) {
                if (status == 401 || status == 403) {
                    throw new RpcException(status, "Node rejected rpcuser/rpcpassword (HTTP " + status + ")");
                }
                throw new RpcException(status, "Empty response from node (HTTP " + status + ")");
            }

            JSONObject response;
            try {
                response = new JSONObject(text);
            } catch (JSONException e) {
                throw new RpcException(status, "Node did not return JSON. Is " + endpoint
                        + " really the RPC port?");
            }

            JSONObject error = response.optJSONObject("error");
            if (error != null) {
                int code = error.optInt("code", 0);
                String message = error.optString("message", "RPC error");
                if (code != 0 || message.length() > 0) {
                    throw new RpcException(code, friendlyError(code, message));
                }
            }
            if (status == 401 || status == 403) {
                throw new RpcException(status, "Node rejected rpcuser/rpcpassword (HTTP " + status + ")");
            }
            return response;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String friendlyError(int code, String message) {
        switch (code) {
            case -28:
                return "The node is still warming up. Wait for it to finish loading the block index.";
            case -32601:
                return "The node does not support this call. Is it LiteDoge and not Bitcoin?";
            case -5:
            case -3:
                return message;
            case 401:
            case 403:
                return "Node rejected rpcuser/rpcpassword.";
            default:
                return message;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return null;
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, Charset.forName("UTF-8")));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line);
        }
        reader.close();
        return sb.toString();
    }

    public long getBlockCount() throws IOException {
        return call("getblockcount", new JSONArray()).optLong("result", 0);
    }

    public JSONObject getInfo() throws IOException {
        JSONObject result = call("getinfo", new JSONArray()).optJSONObject("result");
        return result == null ? new JSONObject() : result;
    }

    /**
     * Staking state of the node (rpcmining.cpp getstakinginfo). Useful on the pairing screen so a
     * merchant can see whether the node is healthy; checkout does not depend on staking.
     */
    public JSONObject getStakingInfo() throws IOException {
        JSONObject result = call("getstakinginfo", new JSONArray()).optJSONObject("result");
        return result == null ? new JSONObject() : result;
    }

    /**
     * Asks the node wallet for a fresh address. Using one address per invoice is what makes
     * payment matching reliable on a node without invoice memos. This works with a locked wallet.
     */
    public String getNewAddress(String label) throws IOException {
        JSONArray params = new JSONArray();
        params.put(label == null ? "pay" : label);
        String address = call("getnewaddress", params).optString("result", "");
        if (address.length() == 0) {
            throw new IOException("Node returned no address. Is its wallet available?");
        }
        return address;
    }

    /**
     * Total amount received by an address, in satoshis. With minconf 0 this includes the
     * unconfirmed payment; with minconf 1 it is the confirmed total. Because every invoice has
     * its own address, the total is the invoice total.
     */
    public long getReceivedByAddress(String address, int minconf) throws IOException {
        JSONArray params = new JSONArray();
        params.put(address);
        params.put(minconf);
        Object raw = call("getreceivedbyaddress", params).opt("result");
        if (raw == null || raw == JSONObject.NULL) {
            return 0;
        }
        try {
            BigDecimal amount = new BigDecimal(String.valueOf(raw));
            return amount.movePointRight(8).setScale(0, RoundingMode.DOWN).longValueExact();
        } catch (RuntimeException e) {
            throw new IOException("Node returned an unreadable amount for " + address, e);
        }
    }

    /**
     * UTXOs for one address. LiteDoge 0.9 has no address filter on listunspent, so the full
     * wallet list is fetched and filtered by the address string here. Used only to show the
     * payment txid and confirmation count; the paid/not-paid decision uses getreceivedbyaddress.
     */
    public JSONArray listUnspentFor(String address) throws IOException {
        JSONArray params = new JSONArray();
        params.put(0);
        params.put(9999999);
        JSONArray all = call("listunspent", params).optJSONArray("result");
        JSONArray mine = new JSONArray();
        if (all == null) {
            return mine;
        }
        for (int i = 0; i < all.length(); i++) {
            JSONObject utxo = all.optJSONObject(i);
            if (utxo == null) {
                continue;
            }
            if (address.equals(utxo.optString("address", ""))) {
                mine.put(utxo);
            }
        }
        return mine;
    }

    public JSONObject validateAddress(String address) throws IOException {
        return call("validateaddress", new JSONArray().put(address)).optJSONObject("result");
    }
}
