package info.litedoge.pay.core;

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
 * Seals the merchant node RPC password with an AES-256-GCM key that lives in the Android keystore.
 *
 * The key material never leaves the keystore (on a device with a TEE it is not readable even by
 * root without unlocking), so a copy of the app's SharedPreferences file is no longer enough to
 * read the node password. LiteDoge Pay never stores a private key.
 *
 * LiteDoge Pay requires API 23, the first release with keystore-backed AES. The password is
 * never written in plain text: if sealing fails, the caller is told and the value is not saved.
 */
public final class KeyVault {

    private static final String KEY_ALIAS = "litedoge_pay_rpc_v1";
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
     * Reads the value, upgrading a legacy plaintext value in place. Called from NodeStore so
     * callers never see the difference between a fresh install and a saved node before this
     * change.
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
            // Fall through to a legacy value so the merchant can re-pair without losing the UI.
        }
        if (plain != null && available()) {
            String upgraded = seal(plain);
            if (upgraded != null) {
                prefs.edit().putString(sealedKey, upgraded).remove(plainKey).apply();
            }
        }
        return plain;
    }

    /**
     * Saves the sealed value and returns false if it could not be sealed. It never falls back to
     * plain text: a failed keystore operation must not turn into a plaintext RPC password.
     */
    static boolean write(SharedPreferences prefs, String plainKey, String sealedKey, String value) {
        SharedPreferences.Editor editor = prefs.edit();
        if (value == null) {
            // Clearing must remove both forms; otherwise a sealed value would survive a wipe.
            editor.remove(plainKey).remove(sealedKey).apply();
            return true;
        }
        String sealed = seal(value);
        if (sealed == null) {
            // A failed seal must never leave an older plaintext secret behind.
            editor.remove(plainKey).apply();
            return false;
        }
        editor.putString(sealedKey, sealed).remove(plainKey).apply();
        return true;
    }
}
