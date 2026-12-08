package info.litedoge.wallet.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

import info.litedoge.wallet.nativechain.NativeChain;
import info.litedoge.wallet.nativechain.NativeKey;
import info.litedoge.wallet.nativechain.NativeNetwork;

/**
 * Stores one WIF per native chain and network, sealed with the same Android Keystore AES key as
 * the LiteDoge WIF. Testnet and mainnet keys are intentionally separate.
 */
public final class NativeKeyStore {

    private static final String PREFS = "native_chain_keys_v1";

    private final SharedPreferences prefs;

    public NativeKeyStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String base(NativeChain chain, NativeNetwork network) {
        return "wif_" + chain.symbol.toLowerCase(Locale.US) + "_"
                + network.name().toLowerCase(Locale.US);
    }

    /** Returns the stored key, or null when there is no readable key yet. */
    public NativeKey load(NativeChain chain, NativeNetwork network) {
        String plainKey = base(chain, network);
        String sealedKey = plainKey + "_enc";
        String wif = KeyVault.read(prefs, plainKey, sealedKey);
        if (wif == null || wif.length() == 0) {
            return null;
        }
        try {
            return NativeKey.fromWif(wif, chain, network);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public NativeKey getOrCreate(NativeChain chain, NativeNetwork network) {
        NativeKey key = load(chain, network);
        if (key != null) {
            return key;
        }
        String plainKey = base(chain, network);
        String sealedKey = plainKey + "_enc";
        if (prefs.contains(plainKey) || prefs.contains(sealedKey)) {
            // Never silently replace a key that exists but cannot be opened: that could hide
            // spendable coins. The user can still restore it by importing the WIF.
            throw new IllegalStateException("A stored " + chain.symbol + " "
                    + network.label.toLowerCase(Locale.US) + " key could not be opened on this "
                    + "device. Import its WIF to recover it.");
        }
        key = NativeKey.generate();
        setWif(chain, network, key.getWif(chain, network));
        return key;
    }

    public void setWif(NativeChain chain, NativeNetwork network, String wif) {
        String plainKey = base(chain, network);
        String sealedKey = plainKey + "_enc";
        KeyVault.write(prefs, plainKey, sealedKey, wif);
    }

    public void clear(NativeChain chain, NativeNetwork network) {
        String plainKey = base(chain, network);
        String sealedKey = plainKey + "_enc";
        KeyVault.write(prefs, plainKey, sealedKey, null);
    }
}
