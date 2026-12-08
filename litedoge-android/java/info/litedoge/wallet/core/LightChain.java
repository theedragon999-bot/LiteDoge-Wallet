package info.litedoge.wallet.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A no-node chain client for the wallet.
 *
 * <p>LiteDoge is a Bitcoin 0.9-era chain with no bloom filters or merkleblock support, so a
 * peer-only light wallet cannot discover which coins belong to an address without downloading
 * the whole chain. This client therefore asks a LiteDoge explorer for the address history
 * (the same approach as the official LiteDoge Mobile wallet) and hands the signed transaction
 * directly to the peer network over the original P2P protocol. The key never leaves the phone
 * and the explorer never sees it.
 *
 * <p>Explorer endpoints are the Iquidus/eIquidus shape used by the official explorer:
 * <pre>
 *   GET /api/getblockcount
 *   GET /ext/getaddresstxs/&lt;address&gt;/&lt;start&gt;/&lt;count&gt;
 * </pre>
 *
 * <p>The explorer is trusted for history, not for signatures: every transaction is signed and
 * checked on the phone, and spent outputs are removed locally from the returned history.
 */
public final class LightChain implements Chain {

    /**
     * The peers used for transaction broadcast. The operator's P2P-only node at
     * {@link P2P#EXPLORER_PEER} is deliberately absent: it is reserved for the explorer.
     */
    public static final String[] SEEDS = {
            "47.215.187.26:17014",
            "183.96.98.169:17014",
            "47.215.186.179:17014",
            "174.22.198.14:17014",
            "66.129.156.184:17014",
            "46.105.78.216:17014",
            "137.184.45.155:17014",
            "95.217.77.209:17014",
            "5.180.25.86:17014"
    };

    /**
     * No public explorer is shipped as a default: the official explorer's host was unreachable
     * when this build was made, and an address index that silently points at a dead host is
     * worse than asking the operator for one. Any Iquidus-style explorer works.
     */
    public static final String DEFAULT_EXPLORER = "";

    private static final int PAGE = 100;
    private static final int MAX_PAGES = 50;

    private final String explorer;

    /** Peers that accepted the last broadcast; the UI can show it after a send. */
    public int lastPeerCount;

    public LightChain(String explorer) {
        String url = explorer == null ? "" : explorer.trim();
        if (url.length() == 0) {
            throw new IllegalArgumentException("Enter an Iquidus explorer URL for light mode");
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        this.explorer = url;
    }

    public String getExplorer() {
        return explorer;
    }

    @Override
    public long getBlockCount() throws IOException {
        String body = get("/api/getblockcount").trim();
        try {
            return Long.parseLong(body);
        } catch (NumberFormatException ignored) {
            // Some explorer skins wrap the value in a small JSON object.
        }
        try {
            JSONObject object = new JSONObject(body);
            JSONObject result = object.optJSONObject("result");
            if (result != null) {
                return result.optLong("blocks", result.optLong("height", 0));
            }
            return object.optLong("result", object.optLong("height", object.optLong("count", 0)));
        } catch (JSONException e) {
            throw new IOException("Explorer did not return a block height", e);
        }
    }

    @Override
    public JSONObject getInfo() throws IOException {
        JSONObject info = new JSONObject();
        try {
            info.put("blocks", getBlockCount());
        } catch (JSONException e) {
            throw new IOException("Could not build chain info", e);
        }
        try {
            info.put("connections", 0);
            info.put("testnet", false);
            info.put("light", true);
        } catch (JSONException ignored) {
            // JSONObject only rejects null keys; these are fixed keys.
        }
        return info;
    }

    @Override
    public JSONObject getStakingInfo() throws IOException {
        throw new IOException("Staking needs a LiteDoge node. Light mode is read-only and "
                + "cannot coinstake.");
    }

    @Override
    public void importPrivKey(String wif, String label, boolean rescan) throws IOException {
        throw new IOException("Light mode does not import keys into a node. The key stays on "
                + "this phone; the explorer is only asked for the public address history.");
    }

    @Override
    public String sendRawTransaction(String hex) throws IOException {
        P2P.Result result = P2P.broadcast(hex, SEEDS);
        lastPeerCount = result.peers;
        return result.txid;
    }

    /**
     * Builds the unspent set from the explorer's address history. Two passes are used so a
     * spend that appears before its output in the list still removes the output.
     */
    @Override
    public JSONArray listUnspent(String address) throws IOException {
        String expectedScript = Hashes.hex(Tx.addressToScript(address));
        JSONArray history = fetchHistory(address);
        long height = 0;
        try {
            height = getBlockCount();
        } catch (IOException ignored) {
            // Confirmations can stay at zero; the outputs are still spendable.
        }

        Map<String, Utxo> unspent = new LinkedHashMap<>();

        for (int i = 0; i < history.length(); i++) {
            JSONObject tx = history.optJSONObject(i);
            if (tx == null) {
                continue;
            }
            String txid = tx.optString("txid", tx.optString("hash", ""));
            if (txid.length() == 0) {
                continue;
            }
            JSONArray outputs = tx.optJSONArray("vout");
            if (outputs == null) {
                continue;
            }
            int confirmations = confirmations(tx, height);
            for (int j = 0; j < outputs.length(); j++) {
                JSONObject out = outputs.optJSONObject(j);
                if (out == null) {
                    continue;
                }
                int n = out.optInt("n", out.optInt("vout", j));
                String script = scriptHex(out, expectedScript);
                if (!expectedScript.equalsIgnoreCase(script) && !hasAddress(out, address)) {
                    continue;
                }
                long sats = coins(out.opt("value"));
                if (sats <= 0) {
                    continue;
                }
                unspent.put(txid + ":" + n, new Utxo(txid, n, sats, expectedScript, confirmations));
            }
        }

        for (int i = 0; i < history.length(); i++) {
            JSONObject tx = history.optJSONObject(i);
            if (tx == null) {
                continue;
            }
            JSONArray inputs = tx.optJSONArray("vin");
            if (inputs == null) {
                continue;
            }
            for (int j = 0; j < inputs.length(); j++) {
                JSONObject in = inputs.optJSONObject(j);
                if (in == null) {
                    continue;
                }
                String prevTxid = in.optString("txid", "");
                int prevVout = in.optInt("vout", in.optInt("n", -1));
                if (prevTxid.length() > 0 && prevVout >= 0) {
                    unspent.remove(prevTxid + ":" + prevVout);
                }
            }
        }

        JSONArray result = new JSONArray();
        for (Utxo utxo : unspent.values()) {
            JSONObject row = new JSONObject();
            try {
                row.put("txid", utxo.txid);
                row.put("vout", utxo.vout);
                row.put("amount", Tx.formatAmount(utxo.sats));
                row.put("scriptPubKey", utxo.script);
                row.put("confirmations", utxo.confirmations);
            } catch (JSONException e) {
                throw new IOException("Could not build a spendable output", e);
            }
            result.put(row);
        }
        return result;
    }

    /** Public history for the explorer screen. Same pages used to derive the unspent set. */
    public JSONArray getAddressTransactions(String address) throws IOException {
        return fetchHistory(address);
    }

    private JSONArray fetchHistory(String address) throws IOException {
        JSONArray all = new JSONArray();
        int start = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            JSONArray batch = fetchPage(address, start);
            if (batch == null) {
                break;
            }
            for (int i = 0; i < batch.length(); i++) {
                JSONObject tx = batch.optJSONObject(i);
                if (tx != null) {
                    all.put(tx);
                }
            }
            if (batch.length() < PAGE) {
                break;
            }
            start += PAGE;
        }
        return all;
    }

    private JSONArray fetchPage(String address, int start) throws IOException {
        String path = "/ext/getaddresstxs/" + address + "/" + start + "/" + PAGE;
        try {
            return parseArray(get(path));
        } catch (IOException e) {
            // Older Iquidus skins only publish the ajax form. Try it before giving up.
            String fallback = "/ext/getaddresstxsajax/" + address + "?start=" + start
                    + "&length=" + PAGE;
            try {
                return parseArray(get(fallback));
            } catch (IOException ignored) {
                throw e;
            }
        }
    }

    private JSONArray parseArray(String body) throws IOException {
        String text = body == null ? "" : body.trim();
        if (text.length() == 0) {
            throw new IOException("Explorer returned an empty transaction list");
        }
        try {
            if (text.charAt(0) == '[') {
                return new JSONArray(text);
            }
            JSONObject object = new JSONObject(text);
            String error = object.optString("error", "");
            if (error.length() > 0) {
                throw new IOException("Explorer error: " + error);
            }
            JSONArray data = object.optJSONArray("data");
            if (data == null) {
                data = object.optJSONArray("txs");
            }
            if (data == null) {
                data = object.optJSONArray("transactions");
            }
            if (data == null) {
                throw new IOException("Explorer returned no transaction array");
            }
            return data;
        } catch (JSONException e) {
            throw new IOException("Explorer returned unreadable JSON", e);
        }
    }

    private String get(String path) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(explorer + path).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "LiteDogeWallet/3.14");
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String body = readAll(stream);
            if (status >= 400) {
                throw new IOException("Explorer HTTP " + status
                        + (body == null || body.trim().length() == 0 ? "" : ": " + trim(body)));
            }
            return body == null ? "" : body;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String trim(String body) {
        String text = body.trim();
        return text.length() > 160 ? text.substring(0, 160) + "…" : text;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, Charset.forName("UTF-8")));
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            builder.append(line);
        }
        reader.close();
        return builder.toString();
    }

    private static int confirmations(JSONObject tx, long height) {
        int confirmations = tx.optInt("confirmations", -1);
        if (confirmations >= 0) {
            return confirmations;
        }
        long blockIndex = tx.optLong("blockindex", -1);
        if (blockIndex >= 0 && height > 0) {
            return (int) Math.max(0, height - blockIndex);
        }
        return 0;
    }

    private static String scriptHex(JSONObject output, String fallback) {
        Object script = output.opt("scriptPubKey");
        if (script instanceof String) {
            String text = ((String) script).trim();
            if (text.length() > 0) {
                return text;
            }
        } else if (script instanceof JSONObject) {
            String text = ((JSONObject) script).optString("hex", "").trim();
            if (text.length() > 0) {
                return text;
            }
        }
        return fallback;
    }

    private static boolean hasAddress(JSONObject output, String address) {
        JSONArray addresses = output.optJSONArray("addresses");
        if (addresses == null) {
            JSONObject script = output.optJSONObject("scriptPubKey");
            if (script != null) {
                addresses = script.optJSONArray("addresses");
            }
        }
        if (addresses == null) {
            return false;
        }
        for (int i = 0; i < addresses.length(); i++) {
            if (address.equals(addresses.optString(i, ""))) {
                return true;
            }
        }
        return false;
    }

    private static long coins(Object value) {
        if (value == null) {
            return 0;
        }
        String text = String.valueOf(value).trim();
        if (text.length() == 0 || "null".equals(text)) {
            return 0;
        }
        try {
            BigDecimal amount = new BigDecimal(text);
            if (amount.signum() <= 0) {
                return 0;
            }
            return amount.movePointRight(8).setScale(0, RoundingMode.DOWN).longValue();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static final class Utxo {
        final String txid;
        final int vout;
        final long sats;
        final String script;
        final int confirmations;

        Utxo(String txid, int vout, long sats, String script, int confirmations) {
            this.txid = txid;
            this.vout = vout;
            this.sats = sats;
            this.script = script;
            this.confirmations = confirmations;
        }
    }
}
