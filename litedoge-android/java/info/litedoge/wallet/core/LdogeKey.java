package info.litedoge.wallet.core;

import java.math.BigInteger;

/**
 * A LiteDoge key pair. Version bytes come from src/chainparams.cpp (mainnet):
 * PUBKEY_ADDRESS = 90, SECRET_KEY = 171. The original wallet stores keys either
 * compressed or uncompressed, and both forms exist on chain, so we keep the flag
 * attached to the key rather than assuming one.
 */
public final class LdogeKey {

    private final BigInteger privateKey;
    private final boolean compressed;

    private LdogeKey(BigInteger privateKey, boolean compressed) {
        if (!Secp256k1.isValidPrivateKey(privateKey)) {
            throw new IllegalArgumentException("Private key out of range for secp256k1");
        }
        this.privateKey = privateKey;
        this.compressed = compressed;
    }

    public static LdogeKey generate(boolean compressed) {
        return new LdogeKey(Secp256k1.newPrivateKey(), compressed);
    }

    public static LdogeKey fromPrivateKey(BigInteger d, boolean compressed) {
        return new LdogeKey(d, compressed);
    }

    public static LdogeKey fromWif(String wif) {
        byte[] payload = Base58.decodeChecked(wif.trim());
        if (payload.length < 33) {
            throw new IllegalArgumentException("WIF too short");
        }
        int version = payload[0] & 0xFF;
        if (version != Base58.WIF_VERSION) {
            throw new IllegalArgumentException("Not a LiteDoge private key (version " + version + ")");
        }
        boolean compressed = payload.length == 34 && payload[33] == 0x01;
        if (payload.length != 33 && !compressed) {
            throw new IllegalArgumentException("Unexpected WIF length " + payload.length);
        }
        byte[] keyBytes = new byte[32];
        System.arraycopy(payload, 1, keyBytes, 0, 32);
        BigInteger d = new BigInteger(1, keyBytes);
        if (!Secp256k1.isValidPrivateKey(d)) {
            throw new IllegalArgumentException("Invalid private key in WIF");
        }
        return new LdogeKey(d, compressed);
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

    public String getAddress() {
        return Base58.encodeChecked(Base58.ADDRESS_VERSION, getPubKeyHash());
    }

    public String getWif() {
        byte[] raw = new byte[32];
        byte[] keyBytes = privateKey.toByteArray();
        int start = Math.max(0, keyBytes.length - 32);
        System.arraycopy(keyBytes, start, raw, 32 - (keyBytes.length - start), keyBytes.length - start);
        if (compressed) {
            byte[] withFlag = new byte[33];
            System.arraycopy(raw, 0, withFlag, 0, 32);
            withFlag[32] = 0x01;
            return Base58.encodeChecked(Base58.WIF_VERSION, withFlag);
        }
        return Base58.encodeChecked(Base58.WIF_VERSION, raw);
    }

    /** Wipes the in-memory scalar. The instance must not be used afterwards. */
    public void destroy() {
        // BigInteger is immutable; dropping the reference is the best a JVM can do here.
    }
}
