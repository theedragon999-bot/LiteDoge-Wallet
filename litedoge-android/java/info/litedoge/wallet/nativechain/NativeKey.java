package info.litedoge.wallet.nativechain;

import java.math.BigInteger;
import java.util.Arrays;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.Secp256k1;

/**
 * A compressed or uncompressed secp256k1 key for a native BTC/DOGE P2PKH address.
 *
 * <p>This is deliberately separate from {@code LdogeKey}. The LiteDoge WIF is never reused for
 * another chain, and every network gets its own key. New keys are compressed; uncompressed WIFs
 * are accepted on import so older paper backups still work.
 */
public final class NativeKey {

    private final BigInteger privateKey;
    private final boolean compressed;

    private NativeKey(BigInteger privateKey, boolean compressed) {
        if (!Secp256k1.isValidPrivateKey(privateKey)) {
            throw new IllegalArgumentException("Private key out of range for secp256k1");
        }
        this.privateKey = privateKey;
        this.compressed = compressed;
    }

    public static NativeKey generate() {
        return new NativeKey(Secp256k1.newPrivateKey(), true);
    }

    public static NativeKey fromPrivateKey(BigInteger d, boolean compressed) {
        return new NativeKey(d, compressed);
    }

    public static NativeKey fromWif(String wif, NativeChain chain, NativeNetwork network) {
        byte[] body = Base58.decodeChecked(wif.trim());
        if (body.length != 33 && body.length != 34) {
            throw new IllegalArgumentException("Unexpected WIF length " + body.length);
        }
        int version = body[0] & 0xFF;
        if (version != chain.wifVersion(network)) {
            throw new IllegalArgumentException("This is not a " + chain.symbol + " "
                    + network.label.toLowerCase() + " private key.");
        }
        boolean compressed = body.length == 34 && body[33] == 0x01;
        if (body.length == 34 && !compressed) {
            throw new IllegalArgumentException("Unexpected compressed-key flag in WIF");
        }
        byte[] raw = Arrays.copyOfRange(body, 1, 33);
        BigInteger d = new BigInteger(1, raw);
        return new NativeKey(d, compressed);
    }

    public BigInteger getPrivateKey() {
        return privateKey;
    }

    public boolean isCompressed() {
        return compressed;
    }

    public byte[] getPublicKey() {
        return compressed
                ? Secp256k1.publicKeyCompressed(privateKey)
                : Secp256k1.publicKeyUncompressed(privateKey);
    }

    public byte[] getPubKeyHash() {
        return Hashes.hash160(getPublicKey());
    }

    public String getAddress(NativeChain chain, NativeNetwork network) {
        return Base58.encodeChecked(chain.addressVersion(network), getPubKeyHash());
    }

    public String getWif(NativeChain chain, NativeNetwork network) {
        byte[] raw = new byte[32];
        byte[] source = privateKey.toByteArray();
        int start = Math.max(0, source.length - 32);
        int length = source.length - start;
        System.arraycopy(source, start, raw, 32 - length, length);
        if (compressed) {
            byte[] payload = new byte[33];
            System.arraycopy(raw, 0, payload, 0, 32);
            payload[32] = 0x01;
            return Base58.encodeChecked(chain.wifVersion(network), payload);
        }
        return Base58.encodeChecked(chain.wifVersion(network), raw);
    }

    /** Returns the 25-byte P2PKH script for an address on this chain/network. */
    public static byte[] addressToScript(String address, NativeChain chain, NativeNetwork network) {
        byte[] payload = Base58.decodeChecked(address.trim());
        if (payload.length != 21) {
            throw new IllegalArgumentException("Not a P2PKH address");
        }
        int version = payload[0] & 0xFF;
        if (version != chain.addressVersion(network)) {
            throw new IllegalArgumentException("Address is for a different chain or network.");
        }
        return p2pkhScript(Arrays.copyOfRange(payload, 1, 21));
    }

    /** Returns null when valid, otherwise a short user-facing reason. */
    public static String validateAddress(String address, NativeChain chain, NativeNetwork network) {
        try {
            addressToScript(address, chain, network);
            return null;
        } catch (RuntimeException e) {
            return "That is not a valid " + chain.name + " " + network.label + " address.";
        }
    }

    public static byte[] p2pkhScript(byte[] pubKeyHash) {
        if (pubKeyHash.length != 20) {
            throw new IllegalArgumentException("hash160 must be 20 bytes");
        }
        byte[] script = new byte[25];
        script[0] = 0x76;          // OP_DUP
        script[1] = (byte) 0xA9;   // OP_HASH160
        script[2] = 20;            // push 20 bytes
        System.arraycopy(pubKeyHash, 0, script, 3, 20);
        script[23] = (byte) 0x88;  // OP_EQUALVERIFY
        script[24] = (byte) 0xAC;  // OP_CHECKSIG
        return script;
    }
}
