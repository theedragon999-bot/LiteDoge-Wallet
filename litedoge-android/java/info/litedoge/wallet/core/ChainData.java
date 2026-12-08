package info.litedoge.wallet.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Parses the raw LiteDoge wire format used by the explorer. LiteDoge is a Bitcoin 0.9 /
 * Peercoin descendant, so a transaction is:
 *
 * <pre>
 *   int32 version | uint32 time | vin | vout | uint32 lockTime
 * </pre>
 *
 * and a block is the 80-byte Bitcoin header followed by its transactions. There are no witness
 * or SegWit fields on this chain.
 */
public final class ChainData {

    private static final int MAX_ITEMS = 1000000;

    private ChainData() {
    }

    public static final class TxInput {
        public final String txid;
        public final long vout;
        public final boolean coinbase;

        TxInput(String txid, long vout, boolean coinbase) {
            this.txid = txid;
            this.vout = vout;
            this.coinbase = coinbase;
        }
    }

    public static final class TxOutput {
        public final long value;
        public final String address;
        public final String type;

        TxOutput(long value, String address, String type) {
            this.value = value;
            this.address = address;
            this.type = type;
        }
    }

    public static final class Transaction {
        public final String txid;
        public final int version;
        public final long time;
        public final long lockTime;
        public final int size;
        public final List<TxInput> inputs;
        public final List<TxOutput> outputs;

        Transaction(String txid, int version, long time, long lockTime, int size,
                    List<TxInput> inputs, List<TxOutput> outputs) {
            this.txid = txid;
            this.version = version;
            this.time = time;
            this.lockTime = lockTime;
            this.size = size;
            this.inputs = inputs;
            this.outputs = outputs;
        }
    }

    public static final class Block {
        public final String hash;
        public final String previous;
        public final String merkleRoot;
        public final int version;
        public final long time;
        public final long bits;
        public final long nonce;
        public final int size;
        public final List<Transaction> transactions;

        Block(String hash, String previous, String merkleRoot, int version, long time, long bits,
              long nonce, int size, List<Transaction> transactions) {
            this.hash = hash;
            this.previous = previous;
            this.merkleRoot = merkleRoot;
            this.version = version;
            this.time = time;
            this.bits = bits;
            this.nonce = nonce;
            this.size = size;
            this.transactions = transactions;
        }
    }

    public static Transaction parseTransaction(byte[] raw) {
        if (raw == null || raw.length < 10) {
            throw new IllegalArgumentException("Raw transaction is too short");
        }
        Reader reader = new Reader(raw);
        return readTransaction(reader);
    }

    public static Block parseBlock(byte[] raw) {
        if (raw == null || raw.length < 81) {
            throw new IllegalArgumentException("Raw block is too short");
        }
        Reader reader = new Reader(raw);
        int start = reader.at;
        int version = reader.readInt32();
        byte[] previous = reader.readBytes(32);
        byte[] merkle = reader.readBytes(32);
        long time = reader.readUInt32();
        long bits = reader.readUInt32();
        long nonce = reader.readUInt32();
        byte[] header = Arrays.copyOfRange(raw, start, reader.at);
        String hash = Hashes.hex(Hashes.reverse(Hashes.sha256d(header)));

        int count = readCount(reader, "transactions");
        List<Transaction> transactions = new ArrayList<Transaction>(Math.min(count, 1024));
        for (int i = 0; i < count; i++) {
            transactions.add(readTransaction(reader));
        }
        return new Block(hash, display(previous), display(merkle), version, time, bits, nonce,
                raw.length, transactions);
    }

    /**
     * Returns the Base58 address for the standard output scripts this chain uses, or a short
     * printable type for anything else.
     */
    public static String scriptAddress(byte[] script) {
        if (script == null || script.length == 0) {
            return "empty";
        }
        if (script.length == 25
                && (script[0] & 0xFF) == 0x76
                && (script[1] & 0xFF) == 0xA9
                && (script[2] & 0xFF) == 20
                && (script[23] & 0xFF) == 0x88
                && (script[24] & 0xFF) == 0xAC) {
            byte[] hash160 = Arrays.copyOfRange(script, 3, 23);
            return Base58.encodeChecked(Base58.ADDRESS_VERSION, hash160);
        }
        if (script.length == 23
                && (script[0] & 0xFF) == 0xA9
                && (script[1] & 0xFF) == 20
                && (script[22] & 0xFF) == 0x87) {
            byte[] hash160 = Arrays.copyOfRange(script, 2, 22);
            return Base58.encodeChecked(Base58.SCRIPT_VERSION, hash160);
        }
        if ((script[0] & 0xFF) == 0x6A) {
            return "OP_RETURN";
        }
        return "script";
    }

    private static Transaction readTransaction(Reader reader) {
        int start = reader.at;
        int version = reader.readInt32();
        long time = reader.readUInt32();

        int inputCount = readCount(reader, "inputs");
        List<TxInput> inputs = new ArrayList<TxInput>(Math.min(inputCount, 1024));
        for (int i = 0; i < inputCount; i++) {
            byte[] previous = reader.readBytes(32);
            long index = reader.readUInt32();
            long scriptLength = reader.readVarInt();
            reader.skip(scriptLength);
            reader.readUInt32(); // sequence
            boolean coinbase = index == 0xFFFFFFFFL && allZero(previous);
            inputs.add(new TxInput(display(previous), index, coinbase));
        }

        int outputCount = readCount(reader, "outputs");
        List<TxOutput> outputs = new ArrayList<TxOutput>(Math.min(outputCount, 1024));
        for (int i = 0; i < outputCount; i++) {
            long value = reader.readInt64();
            long scriptLength = reader.readVarInt();
            byte[] script = reader.readBytes(scriptLength);
            outputs.add(new TxOutput(value, scriptAddress(script), scriptType(script)));
        }
        long lockTime = reader.readUInt32();

        byte[] raw = Arrays.copyOfRange(reader.data, start, reader.at);
        String txid = Hashes.hex(Hashes.reverse(Hashes.sha256d(raw)));
        return new Transaction(txid, version, time, lockTime, raw.length, inputs, outputs);
    }

    private static String scriptType(byte[] script) {
        String address = scriptAddress(script);
        return address.equals("script") || address.equals("empty") || address.equals("OP_RETURN")
                ? address : "pubkeyhash";
    }

    private static String display(byte[] hash) {
        return Hashes.hex(Hashes.reverse(hash));
    }

    private static boolean allZero(byte[] data) {
        for (byte b : data) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static int readCount(Reader reader, String label) {
        long count = reader.readVarInt();
        if (count < 0 || count > MAX_ITEMS) {
            throw new IllegalArgumentException("Unreasonable " + label + " count: " + count);
        }
        return (int) count;
    }

    private static final class Reader {
        final byte[] data;
        int at;

        Reader(byte[] data) {
            this.data = data;
        }

        void require(int length) {
            if (length < 0 || at + length > data.length) {
                throw new IllegalArgumentException("Raw object ended early");
            }
        }

        int readByte() {
            require(1);
            return data[at++] & 0xFF;
        }

        int readInt32() {
            require(4);
            int value = (data[at] & 0xFF)
                    | ((data[at + 1] & 0xFF) << 8)
                    | ((data[at + 2] & 0xFF) << 16)
                    | ((data[at + 3] & 0xFF) << 24);
            at += 4;
            return value;
        }

        long readUInt32() {
            return readInt32() & 0xFFFFFFFFL;
        }

        long readInt64() {
            require(8);
            long value = 0;
            for (int i = 7; i >= 0; i--) {
                value = (value << 8) | (data[at + i] & 0xFFL);
            }
            at += 8;
            return value;
        }

        long readVarInt() {
            int first = readByte();
            if (first < 0xFD) {
                return first;
            }
            if (first == 0xFD) {
                int a = readByte();
                int b = readByte();
                return a | (b << 8);
            }
            if (first == 0xFE) {
                long value = 0;
                for (int i = 0; i < 4; i++) {
                    value |= ((long) readByte()) << (8 * i);
                }
                return value;
            }
            long value = 0;
            for (int i = 0; i < 8; i++) {
                value |= ((long) readByte()) << (8 * i);
            }
            if (value < 0) {
                throw new IllegalArgumentException("Varint too large");
            }
            return value;
        }

        void skip(long length) {
            if (length < 0 || length > data.length - at) {
                throw new IllegalArgumentException("Raw object ended early");
            }
            at += (int) length;
        }

        byte[] readBytes(long length) {
            if (length < 0 || length > data.length - at) {
                throw new IllegalArgumentException("Raw object ended early");
            }
            byte[] out = Arrays.copyOfRange(data, at, at + (int) length);
            at += (int) length;
            return out;
        }
    }
}
