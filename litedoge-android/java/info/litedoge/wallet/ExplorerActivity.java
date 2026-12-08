package info.litedoge.wallet;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.wallet.core.ChainData;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.LightChain;
import info.litedoge.wallet.core.P2P;
import info.litedoge.wallet.core.Rpc;
import info.litedoge.wallet.core.Store;
import info.litedoge.wallet.core.Tx;

/**
 * Read-only chain explorer for the connected LiteDoge node, with an optional address index from
 * the same Iquidus-style explorer used by light mode.
 *
 * <p>Block and transaction lookups use the operator's P2P-only node
 * ({@link P2P#EXPLORER_PEER}), which returns raw blocks and transactions by hash, or the
 * configured node's RPC. Block heights still need RPC. The 0.9 node has no chain-wide address
 * index, so an address in node mode only shows the outputs the node wallet knows about; the
 * explorer path shows public history.
 */
public class ExplorerActivity extends Activity {

    private Store store;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Handler ui;

    private EditText etQuery;
    private TextView tvStatus;
    private TextView tvResult;
    private Button btnSearch;
    private Button btnLatest;
    private Button btnMine;

    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_explorer);
        store = new Store(this);
        ui = new Handler(Looper.getMainLooper());

        etQuery = (EditText) findViewById(R.id.etExplorerQuery);
        tvStatus = (TextView) findViewById(R.id.tvExplorerStatus);
        tvResult = (TextView) findViewById(R.id.tvExplorerResult);
        btnSearch = (Button) findViewById(R.id.btnExplorerSearch);
        btnLatest = (Button) findViewById(R.id.btnExplorerLatest);
        btnMine = (Button) findViewById(R.id.btnExplorerMine);

        findViewById(R.id.btnExplorerBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        btnSearch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                search();
            }
        });
        btnLatest.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                loadLatest();
            }
        });
        btnMine.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                loadMyAddress();
            }
        });
        etQuery.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    search();
                    return true;
                }
                return false;
            }
        });

        refresh();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void refresh() {
        if (store.isLight()) {
            loadLightStatus();
            return;
        }
        if (!store.hasNode()) {
            setStatus("No node configured. Add one in the Node section, or use Light mode for "
                    + "the explorer address index.", true);
            return;
        }
        loadLatest();
    }

    private void loadLightStatus() {
        final String url = explorer();
        run("Reading P2P node " + P2P.EXPLORER_PEER + "…", new Task() {
            public ViewData run() throws Exception {
                String peerError;
                try {
                    P2P.PeerInfo info = P2P.peerInfo(P2P.EXPLORER_PEER);
                    return new ViewData("P2P node · height " + info.height, formatPeer(info));
                } catch (IOException e) {
                    peerError = message(e);
                }
                if (url.length() > 0) {
                    try {
                        LightChain chain = new LightChain(url);
                        long height = chain.getBlockCount();
                        return new ViewData("Explorer · height " + height,
                                "P2P node " + P2P.EXPLORER_PEER + ": " + peerError + "\n\n"
                                        + "Address history comes from " + chain.getExplorer() + ".\n"
                                        + "Block and transaction hashes are read over P2P from the node above.");
                    } catch (IOException e) {
                        peerError = peerError + " Explorer: " + message(e);
                    }
                }
                throw new IOException(peerError);
            }
        });
    }

    private void loadLatest() {
        if (store.isLight()) {
            loadLightStatus();
            return;
        }
        run("Reading latest block…", new Task() {
            public ViewData run() throws Exception {
                Rpc rpc = requireRpc();
                long height = rpc.getBlockCount();
                String hash = rpc.getBlockHash(height);
                return new ViewData("Latest block · node height " + height,
                        formatBlock(rpc.getBlock(hash)));
            }
        });
    }

    private void loadMyAddress() {
        String wif = store.getWif();
        if (wif == null || wif.length() == 0) {
            setStatus("No wallet key is available.", true);
            return;
        }
        try {
            String address = LdogeKey.fromWif(wif).getAddress();
            etQuery.setText(address);
            lookupAddress(address);
        } catch (RuntimeException e) {
            setStatus("Could not read the wallet address: " + message(e), true);
        }
    }

    private void search() {
        if (busy) {
            return;
        }
        String query = etQuery.getText().toString().trim();
        if (query.length() == 0) {
            setStatus("Enter a block height, block hash, transaction id or address.", true);
            return;
        }
        if (query.matches("[0-9]+")) {
            lookupHeight(query);
        } else if (query.matches("[0-9a-fA-F]{64}")) {
            lookupHash(query.toLowerCase(Locale.US));
        } else if (Tx.isValidAddress(query)) {
            lookupAddress(query);
        } else {
            setStatus("That is not a block height, 64-character hash, transaction id or "
                    + "LiteDoge address.", true);
        }
    }

    private void lookupHeight(String text) {
        final long height;
        try {
            height = Long.parseLong(text);
        } catch (NumberFormatException e) {
            setStatus("Enter a whole block height.", true);
            return;
        }
        if (store.isLight()) {
            setStatus("Block-by-height needs a node. The P2P node can read a block hash or a "
                    + "transaction id.", true);
            return;
        }
        run("Reading block " + height + "…", new Task() {
            public ViewData run() throws Exception {
                Rpc rpc = requireRpc();
                String hash = rpc.getBlockHash(height);
                return new ViewData("Block " + height + " · " + shortHash(hash),
                        formatBlock(rpc.getBlock(hash)));
            }
        });
    }

    private void lookupHash(final String hash) {
        final boolean rpcFirst = !store.isLight() && store.hasNode();
        run("Reading " + shortHash(hash) + "…", new Task() {
            public ViewData run() throws Exception {
                IOException rpcError = null;
                if (rpcFirst) {
                    try {
                        return rpcLookup(hash);
                    } catch (IOException e) {
                        rpcError = e;
                    }
                }
                try {
                    return p2pLookup(hash);
                } catch (IOException p2pError) {
                    if (rpcError != null) {
                        throw new IOException(message(rpcError) + " P2P node: " + message(p2pError));
                    }
                    throw p2pError;
                }
            }
        });
    }

    private ViewData rpcLookup(String hash) throws Exception {
        Rpc rpc = requireRpc();
        try {
            return new ViewData("Transaction " + shortHash(hash),
                    formatTransaction(rpc.getRawTransaction(hash)));
        } catch (IOException txError) {
            try {
                return new ViewData("Block " + shortHash(hash),
                        formatBlock(rpc.getBlock(hash)));
            } catch (IOException blockError) {
                throw new IOException("No transaction or block with that hash. "
                        + message(txError));
            }
        }
    }

    private ViewData p2pLookup(String hash) throws IOException {
        IOException txError;
        try {
            byte[] raw = P2P.fetch(P2P.EXPLORER_PEER, hash, P2P.MSG_TX);
            return new ViewData("Transaction " + shortHash(hash) + " · P2P",
                    formatP2PTransaction(ChainData.parseTransaction(raw)));
        } catch (IOException e) {
            txError = e;
        } catch (RuntimeException e) {
            throw new IOException("The P2P node returned an unreadable transaction: "
                    + message(e), e);
        }
        try {
            byte[] raw = P2P.fetch(P2P.EXPLORER_PEER, hash, P2P.MSG_BLOCK);
            return new ViewData("Block " + shortHash(hash) + " · P2P",
                    formatP2PBlock(ChainData.parseBlock(raw)));
        } catch (IOException e) {
            throw new IOException("No transaction or block with that hash. " + message(txError)
                    + " Block: " + message(e));
        } catch (RuntimeException e) {
            throw new IOException("The P2P node returned an unreadable block: " + message(e), e);
        }
    }

    private void lookupAddress(final String address) {
        if (store.isLight()) {
            if (explorer().length() == 0) {
                setStatus("Address history needs an explorer URL in the Node section. A P2P "
                        + "node has no address index.", true);
                return;
            }
            run("Reading address history…", new Task() {
                public ViewData run() throws Exception {
                    LightChain chain = new LightChain(explorer());
                    long height = 0;
                    try {
                        height = chain.getBlockCount();
                    } catch (IOException ignored) {
                        // The transaction list and unspent outputs are still useful.
                    }
                    JSONArray utxos = chain.listUnspent(address);
                    JSONArray txs = chain.getAddressTransactions(address);
                    return new ViewData("Address " + shortHash(address),
                            formatExplorerAddress(chain.getExplorer(), height, address, utxos, txs));
                }
            });
            return;
        }
        if (!store.hasNode()) {
            setStatus("Address lookup needs an explorer or a node.", true);
            return;
        }
        run("Reading address from node…", new Task() {
            public ViewData run() throws Exception {
                Rpc rpc = requireRpc();
                JSONObject validation = rpc.validateAddress(address);
                if (validation == null) {
                    validation = new JSONObject();
                }
                JSONArray utxos = rpc.listUnspent(address);
                return new ViewData("Address " + shortHash(address),
                        formatNodeAddress(address, validation, utxos));
            }
        });
    }

    private String explorer() {
        String value = store.getExplorer();
        return value == null ? "" : value.trim();
    }

    private Rpc requireRpc() throws IOException {
        if (store.isLight()) {
            throw new IOException("Block and transaction lookup needs a node. Switch off light "
                    + "mode and configure your litedoged RPC.");
        }
        if (!store.hasNode()) {
            throw new IOException("No node configured. Add one in the Node section first.");
        }
        return new Rpc(store.getHost(), store.getPort(), store.getUser(), store.getPassword());
    }

    private void run(final String working, final Task task) {
        if (busy) {
            return;
        }
        setBusy(true);
        setStatus(working, false);
        tvResult.setText("");
        io.execute(new Runnable() {
            public void run() {
                try {
                    final ViewData data = task.run();
                    post(new Runnable() {
                        public void run() {
                            setBusy(false);
                            setStatus(data.status, false);
                            tvResult.setText(data.body);
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            setBusy(false);
                            setStatus(message(e), true);
                        }
                    });
                }
            }
        });
    }

    private void post(Runnable runnable) {
        ui.post(runnable);
    }

    private void setBusy(boolean value) {
        busy = value;
        btnSearch.setEnabled(!value);
        btnLatest.setEnabled(!value);
        btnMine.setEnabled(!value);
    }

    private void setStatus(String text, boolean error) {
        tvStatus.setText(text);
        tvStatus.setTextColor(getResources().getColor(error ? R.color.danger : R.color.muted));
    }

    private static String message(Throwable error) {
        String text = error.getMessage();
        return text == null || text.length() == 0 ? error.getClass().getSimpleName() : text;
    }

    private static String shortHash(String hash) {
        if (hash == null) {
            return "";
        }
        return hash.length() > 16 ? hash.substring(0, 16) + "…" : hash;
    }

    private static String time(long seconds) {
        if (seconds <= 0) {
            return "";
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(seconds * 1000L));
    }

    private static void line(StringBuilder builder, String label, String value) {
        if (value == null || value.length() == 0) {
            return;
        }
        builder.append(label).append(": ").append(value).append('\n');
    }

    private static String formatBlock(JSONObject block) {
        JSONArray txs = block.optJSONArray("tx");
        if (txs == null) {
            txs = new JSONArray();
        }
        StringBuilder out = new StringBuilder();
        long height = block.optLong("height", -1);
        out.append(height >= 0 ? "Block " + height : "Block").append("\n\n");
        line(out, "Hash", block.optString("hash", ""));
        line(out, "Time", time(block.optLong("time", 0)));
        if (block.has("confirmations")) {
            line(out, "Confirmations", String.valueOf(block.optLong("confirmations", 0)));
        }
        line(out, "Transactions", String.valueOf(txs.length()));
        if (block.has("size")) {
            line(out, "Size", block.optLong("size", 0) + " bytes");
        }
        line(out, "Difficulty", difficulty(block.opt("difficulty")));
        line(out, "Merkle root", block.optString("merkleroot", ""));
        line(out, "Previous", block.optString("previousblockhash", ""));
        line(out, "Next", block.optString("nextblockhash", ""));

        out.append("\nTransactions\n");
        int shown = Math.min(txs.length(), 25);
        for (int i = 0; i < shown; i++) {
            String txid = txs.optString(i, "");
            if (txid.length() > 0) {
                out.append("  ").append(txid).append('\n');
            }
        }
        if (txs.length() > shown) {
            out.append("  … ").append(txs.length() - shown).append(" more\n");
        }
        return out.toString();
    }

    private static String formatTransaction(JSONObject tx) {
        JSONArray outputs = tx.optJSONArray("vout");
        if (outputs == null) {
            outputs = new JSONArray();
        }
        JSONArray inputs = tx.optJSONArray("vin");
        if (inputs == null) {
            inputs = new JSONArray();
        }

        StringBuilder out = new StringBuilder();
        out.append("Transaction\n").append(tx.optString("txid", "")).append("\n\n");
        line(out, "Confirmations", String.valueOf(tx.optLong("confirmations", 0)));
        line(out, "Block", tx.optString("blockhash", ""));
        line(out, "Time", time(tx.optLong("time", tx.optLong("blocktime", 0))));
        line(out, "Version", String.valueOf(tx.optLong("version", 0)));
        line(out, "Lock time", String.valueOf(tx.optLong("locktime", 0)));

        long total = 0;
        for (int i = 0; i < outputs.length(); i++) {
            JSONObject output = outputs.optJSONObject(i);
            if (output != null) {
                total += coins(output.opt("value"));
            }
        }
        out.append("\nOutputs (").append(outputs.length()).append(")\n");
        int shown = Math.min(outputs.length(), 30);
        for (int i = 0; i < shown; i++) {
            JSONObject output = outputs.optJSONObject(i);
            if (output == null) {
                continue;
            }
            long sats = coins(output.opt("value"));
            out.append("  ").append(Tx.formatAmount(sats));
            String address = outputAddress(output);
            if (address.length() > 0) {
                out.append("  ").append(address);
            }
            out.append('\n');
        }
        if (outputs.length() > shown) {
            out.append("  … ").append(outputs.length() - shown).append(" more\n");
        }
        line(out, "Total output", Tx.formatAmount(total) + " LDOGE");

        out.append("\nInputs (").append(inputs.length()).append(")\n");
        shown = Math.min(inputs.length(), 20);
        for (int i = 0; i < shown; i++) {
            JSONObject input = inputs.optJSONObject(i);
            if (input == null) {
                continue;
            }
            if (input.has("coinbase")) {
                out.append("  coinbase\n");
                continue;
            }
            out.append("  ").append(input.optString("txid", ""))
                    .append(':').append(input.optInt("vout", -1)).append('\n');
        }
        if (inputs.length() > shown) {
            out.append("  … ").append(inputs.length() - shown).append(" more\n");
        }
        return out.toString();
    }

    private static String formatNodeAddress(String address, JSONObject validation, JSONArray utxos) {
        long total = 0;
        for (int i = 0; i < utxos.length(); i++) {
            JSONObject utxo = utxos.optJSONObject(i);
            if (utxo != null) {
                total += coins(utxo.opt("amount"));
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("Address\n").append(address).append("\n\n");
        line(out, "Node says valid", validation.optBoolean("isvalid", false) ? "yes" : "no");
        line(out, "Key in node wallet", validation.optBoolean("ismine", false) ? "yes" : "no");
        line(out, "Balance visible to node", Tx.formatAmount(total) + " LDOGE");
        line(out, "Unspent outputs", String.valueOf(utxos.length()));
        out.append("\nThe node has no chain-wide address index. It only reports coins for keys "
                + "inside its own wallet; import the key or use an explorer for full history.");
        return out.toString();
    }

    private static String formatExplorerAddress(String explorer, long height, String address,
                                                JSONArray utxos, JSONArray txs) {
        long total = 0;
        for (int i = 0; i < utxos.length(); i++) {
            JSONObject utxo = utxos.optJSONObject(i);
            if (utxo != null) {
                total += coins(utxo.opt("amount"));
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("Address\n").append(address).append("\n\n");
        line(out, "Explorer", explorer);
        if (height > 0) {
            line(out, "Explorer height", String.valueOf(height));
        }
        line(out, "Balance", Tx.formatAmount(total) + " LDOGE");
        line(out, "Unspent outputs", String.valueOf(utxos.length()));

        out.append("\nRecent transactions (").append(txs.length()).append(")\n");
        int shown = Math.min(txs.length(), 20);
        for (int i = 0; i < shown; i++) {
            JSONObject tx = txs.optJSONObject(i);
            if (tx == null) {
                continue;
            }
            String txid = tx.optString("txid", tx.optString("hash", ""));
            if (txid.length() == 0) {
                continue;
            }
            out.append("  ").append(txid);
            int confirmations = tx.optInt("confirmations", -1);
            if (confirmations >= 0) {
                out.append("  · ").append(confirmations).append(" conf");
            }
            out.append('\n');
        }
        if (txs.length() > shown) {
            out.append("  … ").append(txs.length() - shown).append(" more\n");
        }
        out.append("\nThe explorer is trusted for this index; it never sees a private key.");
        return out.toString();
    }

    private static String formatPeer(P2P.PeerInfo info) {
        StringBuilder out = new StringBuilder();
        out.append("P2P node\n").append(info.peer).append("\n\n");
        if (!info.hasVersion()) {
            out.append("The peer completed the handshake but did not report a version.\n");
            return out.toString();
        }
        line(out, "Protocol", String.valueOf(info.protocol));
        line(out, "Height", String.valueOf(info.height));
        line(out, "Services", info.services == 0 ? "none"
                : info.services + ((info.services & 1L) != 0 ? " (NODE_NETWORK)" : ""));
        line(out, "User agent", info.userAgent);
        line(out, "Peer time", time(info.time));
        out.append("\nThis node is read for block and transaction hashes. It has no address "
                + "index, and the wallet does not broadcast through it.");
        return out.toString();
    }

    private static String formatP2PTransaction(ChainData.Transaction tx) {
        StringBuilder out = new StringBuilder();
        out.append("Transaction\n").append(tx.txid).append("\n\n");
        line(out, "Source", "P2P node " + P2P.EXPLORER_PEER);
        line(out, "Size", tx.size + " bytes");
        line(out, "Version", String.valueOf(tx.version));
        line(out, "Time", time(tx.time));
        line(out, "Lock time", String.valueOf(tx.lockTime));

        long total = 0;
        for (ChainData.TxOutput output : tx.outputs) {
            total += output.value;
        }
        out.append("\nOutputs (").append(tx.outputs.size()).append(")\n");
        int shown = Math.min(tx.outputs.size(), 30);
        for (int i = 0; i < shown; i++) {
            ChainData.TxOutput output = tx.outputs.get(i);
            out.append("  ").append(Tx.formatAmount(output.value));
            if (output.address.length() > 0) {
                out.append("  ").append(output.address);
            }
            out.append('\n');
        }
        if (tx.outputs.size() > shown) {
            out.append("  … ").append(tx.outputs.size() - shown).append(" more\n");
        }
        line(out, "Total output", Tx.formatAmount(total) + " LDOGE");

        out.append("\nInputs (").append(tx.inputs.size()).append(")\n");
        shown = Math.min(tx.inputs.size(), 20);
        for (int i = 0; i < shown; i++) {
            ChainData.TxInput input = tx.inputs.get(i);
            if (input.coinbase) {
                out.append("  coinbase\n");
                continue;
            }
            out.append("  ").append(input.txid).append(':').append(input.vout).append('\n');
        }
        if (tx.inputs.size() > shown) {
            out.append("  … ").append(tx.inputs.size() - shown).append(" more\n");
        }
        return out.toString();
    }

    private static String formatP2PBlock(ChainData.Block block) {
        StringBuilder out = new StringBuilder();
        out.append("Block\n\n");
        line(out, "Hash", block.hash);
        line(out, "Source", "P2P node " + P2P.EXPLORER_PEER);
        line(out, "Time", time(block.time));
        line(out, "Transactions", String.valueOf(block.transactions.size()));
        line(out, "Size", block.size + " bytes");
        line(out, "Version", String.valueOf(block.version));
        line(out, "Bits", String.format(Locale.US, "%08x", block.bits));
        line(out, "Nonce", String.valueOf(block.nonce));
        line(out, "Merkle root", block.merkleRoot);
        line(out, "Previous", block.previous);

        out.append("\nTransactions\n");
        int shown = Math.min(block.transactions.size(), 25);
        for (int i = 0; i < shown; i++) {
            out.append("  ").append(block.transactions.get(i).txid).append('\n');
        }
        if (block.transactions.size() > shown) {
            out.append("  … ").append(block.transactions.size() - shown).append(" more\n");
        }
        return out.toString();
    }

    private static String outputAddress(JSONObject output) {
        JSONObject script = output.optJSONObject("scriptPubKey");
        if (script == null) {
            return "";
        }
        JSONArray addresses = script.optJSONArray("addresses");
        if (addresses != null && addresses.length() > 0) {
            return addresses.optString(0, "");
        }
        return script.optString("type", "");
    }

    private static long coins(Object value) {
        if (value == null) {
            return 0;
        }
        try {
            BigDecimal amount = new BigDecimal(String.valueOf(value).trim());
            if (amount.signum() <= 0) {
                return 0;
            }
            return amount.movePointRight(8).setScale(0, RoundingMode.DOWN).longValue();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String difficulty(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            if (object.has("proof-of-work")) {
                return String.valueOf(object.optDouble("proof-of-work", 0));
            }
            if (object.has("proof-of-stake")) {
                return String.valueOf(object.optDouble("proof-of-stake", 0));
            }
        }
        return String.valueOf(value);
    }

    private interface Task {
        ViewData run() throws Exception;
    }

    private static final class ViewData {
        final String status;
        final String body;

        ViewData(String status, String body) {
            this.status = status;
            this.body = body;
        }
    }
}
