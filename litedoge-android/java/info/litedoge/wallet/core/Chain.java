package info.litedoge.wallet.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;

/**
 * The chain operations the wallet needs. Two implementations exist:
 *
 * <ul>
 *   <li>{@link Rpc} talks to a <code>litedoged</code> node on the merchant's or user's machine.</li>
 *   <li>{@link LightChain} reads address history from a LiteDoge explorer and broadcasts signed
 *       transactions to the peer network, so the wallet can run without a local node.
 *       LiteDoge 0.9 has no bloom-filter/merkleblock support, so a peer-only wallet cannot find
 *       its own coins; the explorer supplies that index.</li>
 * </ul>
 */
public interface Chain {

    long getBlockCount() throws IOException;

    JSONObject getInfo() throws IOException;

    JSONObject getStakingInfo() throws IOException;

    /**
     * Spendable outputs for an address. Each entry has txid, vout, amount (LDOGE decimal),
     * scriptPubKey (hex) and confirmations, matching what the node's listunspent returns.
     */
    JSONArray listUnspent(String address) throws IOException;

    void importPrivKey(String wif, String label, boolean rescan) throws IOException;

    String sendRawTransaction(String hex) throws IOException;
}
