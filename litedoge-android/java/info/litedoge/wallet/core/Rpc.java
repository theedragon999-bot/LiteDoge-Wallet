package info.litedoge.wallet.core;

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
import java.nio.charset.Charset;

/**
 * Talks to a LiteDoge node (litedoged) over its original JSON-RPC interface on port 17015.
 *
 * LiteDoge is a Bitcoin 0.9 / Peercoin era codebase: its RPC has no watch-only support,
 * no address filter on listunspent and no scan of the utxo set by script. So the node only
 * knows about addresses whose keys were imported (importprivkey), and we filter the
 * utxo list down to our own address here.
 */
public final class Rpc implements Chain {

    public static final int DEFAULT_PORT = 17015;

    private final String endpoint;
    private final String authHeader;
    private final String hostName;
    private final boolean tls;
    private int nextId = 1;

    public Rpc(String host, int port, String user, String password) {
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
        this.authHeader = "Basic " + Base64.encode(raw.getBytes(Charset.forName("UTF-8")));
    }

    /**
     * This endpoint puts rpcuser/rpcpassword on the wire, so plain HTTP is only acceptable to a
     * node the user actually controls: loopback, a private range or a single-label/.local name.
     * Anything reachable from the internet has to present a real certificate.
     */
    private void checkTransport() throws IOException {
        if (!tls && !isLocalHost(hostName)) {
            throw new RpcException(-2, "Refusing to send rpcuser/rpcpassword in clear text to "
                    + hostName + ". Use https:// for a public node, or run the node on your own"
                    + " network.");
        }
    }

    static boolean isLocalHost(String host) {
        return RpcHosts.isLocalHost(host);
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
                        + "). Point this wallet at the final address instead.");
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

    /** Block hash for a height. The node returns an error for heights above the tip. */
    public String getBlockHash(long height) throws IOException {
        String hash = call("getblockhash", new JSONArray().put(height))
                .optString("result", "");
        if (hash.length() == 0) {
            throw new RpcException(-5, "No block at height " + height);
        }
        return hash;
    }

    /** Full block, including its transaction ids. */
    public JSONObject getBlock(String hash) throws IOException {
        JSONObject block = call("getblock", new JSONArray().put(hash))
                .optJSONObject("result");
        if (block == null) {
            throw new RpcException(-5, "No block with that hash");
        }
        return block;
    }

    /** Verbose transaction: vin/vout, confirmations, block hash and time. */
    public JSONObject getRawTransaction(String txid) throws IOException {
        JSONArray params = new JSONArray();
        params.put(txid);
        params.put(1);
        JSONObject tx = call("getrawtransaction", params).optJSONObject("result");
        if (tx == null) {
            throw new RpcException(-5, "No transaction with that id");
        }
        return tx;
    }

    public JSONObject getInfo() throws IOException {
        JSONObject result = call("getinfo", new JSONArray()).optJSONObject("result");
        return result == null ? new JSONObject() : result;
    }

    /**
     * Staking state of the node (rpcmining.cpp getstakinginfo). Staking itself can only
     * happen on the node: a coinstake block needs the stake modifier chain and the block
     * that holds each coin, which this wallet deliberately does not carry.
     */
    public JSONObject getStakingInfo() throws IOException {
        JSONObject result = call("getstakinginfo", new JSONArray()).optJSONObject("result");
        return result == null ? new JSONObject() : result;
    }

    /**
     * UTXOs belonging to this address. listunspent on this node version takes no address
     * filter, so everything the node wallet knows is fetched and filtered here.
     */
    public JSONArray listUnspent(String address) throws IOException {
        JSONArray params = new JSONArray();
        params.put(0);
        params.put(9999999);
        JSONArray all = call("listunspent", params).optJSONArray("result");
        JSONArray mine = new JSONArray();
        if (all == null) {
            return mine;
        }
        byte[] wanted = Tx.addressToScript(address);
        for (int i = 0; i < all.length(); i++) {
            JSONObject utxo = all.optJSONObject(i);
            if (utxo == null) {
                continue;
            }
            String utxoAddress = utxo.optString("address", "");
            if (address.equals(utxoAddress)) {
                mine.put(utxo);
                continue;
            }
            String script = utxo.optString("scriptPubKey", "");
            if (script.length() > 0 && script.equalsIgnoreCase(Hashes.hex(wanted))) {
                mine.put(utxo);
            }
        }
        return mine;
    }

    /**
     * Teaches the node wallet about this key so it can see the coins. Required on a
     * 0.9-era node, which has no watch-only addresses. Rescanning the chain can take a
     * while, so this call gets a long read timeout.
     */
    public void importPrivKey(String wif, String label, boolean rescan) throws IOException {
        JSONArray params = new JSONArray();
        params.put(wif);
        params.put(label);
        params.put(rescan);
        call("importprivkey", params, 20 * 60 * 1000);
    }

    public JSONObject validateAddress(String address) throws IOException {
        return call("validateaddress", new JSONArray().put(address)).optJSONObject("result");
    }

    public String sendRawTransaction(String hex) throws IOException {
        String txid = call("sendrawtransaction", new JSONArray().put(hex)).optString("result", null);
        if (txid == null || txid.length() == 0) {
            throw new IOException("Node returned no transaction id");
        }
        return txid;
    }
}
