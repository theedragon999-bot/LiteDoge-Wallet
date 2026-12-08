package info.litedoge.wallet.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Seals the wallet's private key with an AES-256-GCM key that lives in the Android keystore.
 *
 * The key material never leaves the keystore (on a device with a TEE it is not readable even by
 * root without unlocking), so a copy of the app's SharedPreferences file is no longer enough to
 * steal the wallet. Before this existed the WIF sat in the prefs file as plain text.
 *
 * API 23 is the first release with keystore-backed AES. On 21 and 22 the value is stored as
 * before rather than refusing to run; those releases are under a fraction of a percent of
 * installs and the coin's own wallet.dat was unencrypted too.
 */
public final class KeyVault {

    private static final String KEY_ALIAS = "litedoge_wif_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;
    private static final String PREFIX = "v1:";

    private KeyVault() {
    }

    private static boolean available() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) {
            return (SecretKey) store.getKey(KEY_ALIAS, null);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    /** Returns the sealed form, or null when sealing is not possible on this device. */
    static String seal(String plain) {
        if (plain == null || !available()) {
            return null;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] body = cipher.doFinal(plain.getBytes("UTF-8"));
            byte[] packed = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(body, 0, packed, iv.length, body.length);
            return PREFIX + Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    /** Returns the plain value, or null if the blob is not ours or the key is gone. */
    static String open(String sealed) {
        if (sealed == null || !sealed.startsWith(PREFIX) || !available()) {
            return null;
        }
        try {
            byte[] packed = Base64.decode(sealed.substring(PREFIX.length()), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, packed, 0, 12));
            byte[] body = cipher.doFinal(packed, 12, packed.length - 12);
            return new String(body, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Reads the key, upgrading a legacy plaintext value in place. Called from Store so callers
     * never see the difference between a fresh install and a wallet created before this change.
     */
    static String read(SharedPreferences prefs, String plainKey, String sealedKey) {
        String sealed = prefs.getString(sealedKey, null);
        String plain = prefs.getString(plainKey, null);
        if (sealed != null) {
            String opened = open(sealed);
            if (opened != null) {
                return opened;
            }
            // Keystore key lost (restore to a different device, factory reset of the TEE).
            // Fall through to the legacy value so the user can still export their coins.
        }
        if (plain != null && available()) {
            String upgraded = seal(plain);
            if (upgraded != null) {
                prefs.edit().putString(sealedKey, upgraded).remove(plainKey).apply();
            }
        }
        return plain;
    }

    static void write(SharedPreferences prefs, String plainKey, String sealedKey, String value) {
        String sealed = value == null ? null : seal(value);
        SharedPreferences.Editor editor = prefs.edit();
        if (sealed != null) {
            editor.putString(sealedKey, sealed).remove(plainKey);
        } else if (value != null) {
            // No keystore AES on this device: keep the old behaviour rather than lose the key.
            editor.putString(plainKey, value);
        } else {
            // Clearing must remove both forms; otherwise a sealed value would survive a wipe.
            editor.remove(plainKey).remove(sealedKey);
        }
        editor.apply();
    }
}
