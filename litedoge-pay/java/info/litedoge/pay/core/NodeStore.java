package info.litedoge.pay.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Stores the merchant node endpoint. The RPC password is sealed with a keystore-backed AES key
 * (see {@link KeyVault}); host, port and user are ordinary preferences because they are not
 * secrets on their own. LiteDoge Pay never stores a private key.
 */
public final class NodeStore {

    private static final String PREFS = "litedoge_pay";
    private static final String K_HOST = "node_host";
    private static final String K_PORT = "node_port";
    private static final String K_USER = "node_user";
    private static final String K_PASS = "node_pass";
    private static final String K_PASS_ENC = "node_pass_enc";

    private final SharedPreferences prefs;

    public NodeStore(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getHost() {
        return prefs.getString(K_HOST, "");
    }

    public int getPort() {
        return prefs.getInt(K_PORT, NodeRpc.DEFAULT_PORT);
    }

    public String getUser() {
        return prefs.getString(K_USER, "");
    }

    public String getPassword() {
        return KeyVault.read(prefs, K_PASS, K_PASS_ENC);
    }

    /**
     * Saves the endpoint. Returns false when the password could not be sealed. In that case no
     * part of the endpoint is changed: a mismatched host/user with an old password is worse than
     * leaving the last working configuration intact.
     */
    public boolean setNode(String host, int port, String user, String password) {
        if (!KeyVault.write(prefs, K_PASS, K_PASS_ENC, password)) {
            return false;
        }
        prefs.edit()
                .putString(K_HOST, host)
                .putInt(K_PORT, port)
                .putString(K_USER, user)
                .apply();
        return true;
    }

    public boolean hasNode() {
        String host = getHost();
        return host != null && host.length() > 0;
    }
}
