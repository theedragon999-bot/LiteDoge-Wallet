package info.litedoge.wallet.nativechain;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.Secp256k1;

/**
 * Legacy P2PKH transaction serialization and signing for Bitcoin and Dogecoin.
 *
 * <p>Both chains use: version | vin | vout | lockTime. There is no transaction nTime field and no
 * witness data in this path. Dogecoin has never activated SegWit; Bitcoin is kept on legacy P2PKH
 * in this phase so the same audited serializer can be used for both.
 */
public final class NativeTx {

    public static final long COIN = 100000000L;
    public static final long SIGHASH_ALL = 1;
    /** 10 bytes of version/counts/locktime plus 148 per P2PKH input and 34 per output. */
    static final int OVERHEAD = 10;
    static final int INPUT_SIZE = 148;
    static final int OUTPUT_SIZE = 34;

    public int version = 1;
    public long lockTime = 0;
    public final List<Input> inputs = new ArrayList<Input>();
    public final List<Output> outputs = new ArrayList<Output>();

    public static final class Input {
        /** Big-endian display order, as returned by the indexer. */
        public final byte[] prevHash;
        public final long prevIndex;
        public byte[] script = new byte[0];
        public long sequence = 0xFFFFFFFFL;

        public Input(byte[] prevHash, long prevIndex) {
            this.prevHash = prevHash;
            this.prevIndex = prevIndex;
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

    public byte[] serialize() {
        return serializeInternal(-1, null);
    }

    private byte[] serializeInternal(int scriptIndex, byte[] scriptCode) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(256);
        writeInt32(out, version);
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

    /** Legacy SIGHASH_ALL. All inputs are signed with the same P2PKH script. */
    public byte[] signatureHash(int index, byte[] scriptPubKey) {
        byte[] serialized = serializeInternal(index, scriptPubKey);
        byte[] withType = Arrays.copyOf(serialized, serialized.length + 4);
        withType[serialized.length] = 1;
        withType[serialized.length + 1] = 0;
        withType[serialized.length + 2] = 0;
        withType[serialized.length + 3] = 0;
        return Hashes.sha256d(withType);
    }

    public void signInput(int index, NativeKey key, byte[] scriptPubKey) {
        byte[] hash = signatureHash(index, scriptPubKey);
        byte[] der = Secp256k1.sign(hash, key.getPrivateKey());
        byte[] signature = Hashes.concat(der, new byte[]{(byte) SIGHASH_ALL});
        inputs.get(index).script = Hashes.concat(pushData(signature),
                pushData(key.getPublicKey()));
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

    public int estimateSize() {
        return OVERHEAD + INPUT_SIZE * inputs.size() + OUTPUT_SIZE * outputs.size();
    }

    public static byte[] pushData(byte[] data) {
        if (data.length < 0x4C) {
            byte[] out = new byte[data.length + 1];
            out[0] = (byte) data.length;
            System.arraycopy(data, 0, out, 1, data.length);
            return out;
        }
        if (data.length <= 0xFF) {
            byte[] out = new byte[data.length + 2];
            out[0] = 0x4C;
            out[1] = (byte) data.length;
            System.arraycopy(data, 0, out, 2, data.length);
            return out;
        }
        throw new IllegalArgumentException("script push too large");
    }

    public static String formatAmount(long satoshi) {
        boolean negative = satoshi < 0;
        long abs = Math.abs(satoshi);
        long whole = abs / COIN;
        long frac = abs % COIN;
        StringBuilder sb = new StringBuilder();
        if (negative) {
            sb.append('-');
        }
        sb.append(whole).append('.');
        String f = Long.toString(frac);
        for (int i = f.length(); i < 8; i++) {
            sb.append('0');
        }
        sb.append(f);
        return sb.toString();
    }

    /** Parses a decimal coin amount into the smallest unit without floating point. */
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
}
