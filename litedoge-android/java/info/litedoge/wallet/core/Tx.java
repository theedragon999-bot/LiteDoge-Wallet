package info.litedoge.wallet.core;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * LiteDoge transaction serialisation and P2PKH signing.
 *
 * LiteDoge descends from Peercoin/Bitcoin 0.9, so CTransaction is:
 *   int32 nVersion | uint32 nTime | vin | vout | uint32 nLockTime
 * The nTime field between version and inputs is what makes this coin different from
 * today's Bitcoin, and it is covered by the signature hash.
 */
public final class Tx {

    public static final long COIN = 100000000L;
    /** 10,000,000 satoshi = 0.1 LDOGE, the MIN_TX_FEEv2 relay fee after block 594999. */
    public static final long DEFAULT_FEE = 10000000L;
    public static final long SIGHASH_ALL = 1;

    public int version = 1;
    public long time;
    public long lockTime = 0;
    public final List<Input> inputs = new ArrayList<Input>();
    public final List<Output> outputs = new ArrayList<Output>();

    public static final class Input {
        public final byte[] prevHash;   // big-endian display order, as returned by RPC
        public final long prevIndex;
        public byte[] script;
        public long sequence = 0xFFFFFFFFL;

        public Input(byte[] prevHash, long prevIndex) {
            this.prevHash = prevHash;
            this.prevIndex = prevIndex;
            this.script = new byte[0];
        }
    }

    public static final class Output {
        public final long value;
        public final byte[] script;

        public Output(long value, byte[] script) {
            this.value = value;
            this.script = script;
        }
    }

    public static byte[] p2pkhScript(byte[] pubKeyHash) {
        if (pubKeyHash.length != 20) {
            throw new IllegalArgumentException("hash160 must be 20 bytes");
        }
        byte[] script = new byte[25];
        script[0] = 0x76; // OP_DUP
        script[1] = (byte) 0xA9; // OP_HASH160
        script[2] = 20; // push 20 bytes
        System.arraycopy(pubKeyHash, 0, script, 3, 20);
        script[23] = (byte) 0x88; // OP_EQUALVERIFY
        script[24] = (byte) 0xAC; // OP_CHECKSIG
        return script;
    }

    public static byte[] pushData(byte[] data) {
        if (data.length < 0x4c) {
            byte[] out = new byte[data.length + 1];
            out[0] = (byte) data.length;
            System.arraycopy(data, 0, out, 1, data.length);
            return out;
        }
        if (data.length <= 0xFF) {
            byte[] out = new byte[data.length + 2];
            out[0] = 0x4c; // OP_PUSHDATA1
            out[1] = (byte) data.length;
            System.arraycopy(data, 0, out, 2, data.length);
            return out;
        }
        throw new IllegalArgumentException("script push too large");
    }

    public byte[] serialize() {
        return serializeInternal(-1, null);
    }

    private byte[] serializeInternal(int scriptIndex, byte[] scriptCode) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(256);
        writeInt32(out, version);
        writeUInt32(out, time);
        writeVarInt(out, inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            Input in = inputs.get(i);
            out.write(Hashes.reverse(in.prevHash), 0, 32);
            writeUInt32(out, in.prevIndex);
            byte[] script = (i == scriptIndex) ? scriptCode : in.script;
            if (script == null) {
                script = new byte[0];
            }
            writeVarInt(out, script.length);
            out.write(script, 0, script.length);
            writeUInt32(out, in.sequence);
        }
        writeVarInt(out, outputs.size());
        for (Output o : outputs) {
            writeInt64(out, o.value);
            writeVarInt(out, o.script.length);
            out.write(o.script, 0, o.script.length);
        }
        writeUInt32(out, lockTime);
        return out.toByteArray();
    }

    /**
     * Legacy (pre-SegWit) signature hash: blank every scriptSig except the one being
     * signed, which carries the spent scriptPubKey; no ANYONECANPAY support, since
     * LiteDoge has no SegWit and this wallet only produces SIGHASH_ALL.
     */
    public byte[] signatureHash(int index, byte[] scriptCode) {
        byte[] serialized = serializeInternal(index, scriptCode);
        byte[] withType = Hashes.concat(serialized, new byte[]{0x01, 0x00, 0x00, 0x00});
        return Hashes.sha256d(withType);
    }

    public void signInput(int index, LdogeKey key, byte[] scriptPubKey) {
        byte[] hash = signatureHash(index, scriptPubKey);
        byte[] der = Secp256k1.sign(hash, key.getPrivateKey());
        byte[] signature = Hashes.concat(der, new byte[]{(byte) SIGHASH_ALL});
        inputs.get(index).script = Hashes.concat(pushData(signature), pushData(key.getPublicKey()));
    }

    public String getTxId() {
        return Hashes.hex(Hashes.reverse(Hashes.sha256d(serialize())));
    }

    public long totalOut() {
        long sum = 0;
        for (Output o : outputs) {
            sum += o.value;
        }
        return sum;
    }

    private static void writeInt32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
    }

    private static void writeUInt32(ByteArrayOutputStream out, long v) {
        out.write((int) (v & 0xFF));
        out.write((int) ((v >>> 8) & 0xFF));
        out.write((int) ((v >>> 16) & 0xFF));
        out.write((int) ((v >>> 24) & 0xFF));
    }

    private static void writeInt64(ByteArrayOutputStream out, long v) {
        for (int i = 0; i < 8; i++) {
            out.write((int) ((v >>> (8 * i)) & 0xFF));
        }
    }

    private static void writeVarInt(ByteArrayOutputStream out, long v) {
        if (v < 0xFD) {
            out.write((int) v);
        } else if (v <= 0xFFFF) {
            out.write(0xFD);
            out.write((int) (v & 0xFF));
            out.write((int) ((v >>> 8) & 0xFF));
        } else if (v <= 0xFFFFFFFFL) {
            out.write(0xFE);
            writeUInt32(out, v);
        } else {
            out.write(0xFF);
            writeInt64(out, v);
        }
    }

    public static byte[] addressToScript(String address) {
        byte[] payload = Base58.decodeChecked(address.trim());
        if (payload.length != 21) {
            throw new IllegalArgumentException("Not a LiteDoge address");
        }
        int version = payload[0] & 0xFF;
        if (version != Base58.ADDRESS_VERSION) {
            if (version == Base58.SCRIPT_VERSION) {
                throw new IllegalArgumentException("P2SH addresses are not supported");
            }
            throw new IllegalArgumentException("Address is for another chain (version " + version + ")");
        }
        return p2pkhScript(Arrays.copyOfRange(payload, 1, 21));
    }

    public static boolean isValidAddress(String address) {
        try {
            addressToScript(address);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static String formatAmount(long satoshi) {
        boolean negative = satoshi < 0;
        long abs = Math.abs(satoshi);
        long whole = abs / COIN;
        long frac = abs % COIN;
        String s = whole + "." + pad(frac, 8);
        return negative ? "-" + s : s;
    }

    /** Parses "12.5" into satoshis without floating point rounding. */
    public static long parseAmount(String text) {
        String s = text == null ? "" : text.trim();
        if (s.length() == 0) {
            throw new NumberFormatException("empty amount");
        }
        if (s.startsWith("+")) {
            s = s.substring(1);
        }
        boolean negative = s.startsWith("-");
        if (negative) {
            s = s.substring(1);
        }
        int dot = s.indexOf('.');
        String wholePart = dot < 0 ? s : s.substring(0, dot);
        String fracPart = dot < 0 ? "" : s.substring(dot + 1);
        if (fracPart.length() > 8) {
            // Rounding down silently would send less than the user typed; reject it instead.
            throw new NumberFormatException("at most 8 decimal places");
        }
        while (fracPart.length() < 8) {
            fracPart = fracPart + "0";
        }
        if (wholePart.length() == 0) {
            wholePart = "0";
        }
        if (!wholePart.matches("[0-9]+") || !fracPart.matches("[0-9]+")) {
            throw new NumberFormatException("not a number");
        }
        BigInteger value = new BigInteger(wholePart + fracPart);
        if (value.bitLength() > 63) {
            // longValue() would wrap to a plausible-looking number and bypass the > 0 checks.
            throw new NumberFormatException("amount out of range");
        }
        long result = value.longValue();
        return negative ? -result : result;
    }

    private static String pad(long value, int digits) {
        String s = Long.toString(value);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < digits; i++) {
            sb.append('0');
        }
        sb.append(s);
        return sb.toString();
    }
}
