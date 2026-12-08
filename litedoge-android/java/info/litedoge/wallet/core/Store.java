package info.litedoge.wallet.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Wallet + node settings storage. The private key is sealed with a keystore-backed AES key (see
 * {@link KeyVault}); older installs that still hold a plaintext WIF are upgraded on first read.
 */
public final class Store {

    private static final String PREFS = "litedoge_wallet";
    private static final String K_WIF = "wif";
    private static final String K_WIF_ENC = "wif_enc";
    private static final String K_HOST = "node_host";
    private static final String K_PORT = "node_port";
    private static final String K_USER = "node_user";
    private static final String K_PASS = "node_pass";
    private static final String K_FEE = "fee";
    private static final String K_LIGHT = "light_mode";
    private static final String K_EXPLORER = "explorer_url";

    private final SharedPreferences prefs;

    public Store(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getWif() {
        return KeyVault.read(prefs, K_WIF, K_WIF_ENC);
    }

    public void setWif(String wif) {
        KeyVault.write(prefs, K_WIF, K_WIF_ENC, wif);
    }

    /**
     * True when a key is stored, whether or not it can be opened right now. Used to tell
     * "fresh install" apart from "the key is there but the keystore cannot decrypt it":
     * replacing the second case would permanently destroy the user's coins.
     */
    public boolean hasStoredKey() {
        return prefs.contains(K_WIF) || prefs.contains(K_WIF_ENC);
    }

    public String getHost() {
        return prefs.getString(K_HOST, "");
    }

    public int getPort() {
        return prefs.getInt(K_PORT, Rpc.DEFAULT_PORT);
    }

    public String getUser() {
        return prefs.getString(K_USER, "");
    }

    public String getPassword() {
        return prefs.getString(K_PASS, "");
    }

    public long getFee() {
        return prefs.getLong(K_FEE, Tx.DEFAULT_FEE);
    }

    public void setNode(String host, int port, String user, String password) {
        prefs.edit()
                .putString(K_HOST, host)
                .putInt(K_PORT, port)
                .putString(K_USER, user)
                .putString(K_PASS, password)
                .apply();
    }

    public void setFee(long fee) {
        prefs.edit().putLong(K_FEE, fee).apply();
    }

    public boolean hasNode() {
        return getHost() != null && getHost().length() > 0;
    }

    /**
     * Light mode needs no node: address history comes from an explorer and the signed
     * transaction is handed to the peer network. It is read-only for staking and cannot
     * import keys into a node.
     */
    public boolean isLight() {
        return prefs.getBoolean(K_LIGHT, false);
    }

    public void setLight(boolean light) {
        prefs.edit().putBoolean(K_LIGHT, light).apply();
    }

    public String getExplorer() {
        return prefs.getString(K_EXPLORER, LightChain.DEFAULT_EXPLORER);
    }

    public void setExplorer(String url) {
        prefs.edit().putString(K_EXPLORER, url).apply();
    }
}
