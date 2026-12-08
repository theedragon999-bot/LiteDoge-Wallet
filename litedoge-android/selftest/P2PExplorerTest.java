import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.ChainData;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LightChain;
import info.litedoge.wallet.core.P2P;

/** Exercises the explorer's P2P peer probe and raw block/transaction delivery. */
public final class P2PExplorerTest {

    private static final byte[] HASH160 = new byte[20];

    static {
        HASH160[0] = 0x42;
    }

    public static void main(String[] args) throws Exception {
        for (String seed : LightChain.SEEDS) {
            check(!seed.startsWith("4.1.228.165"), "explorer P2P node is not a broadcast seed");
        }

        final byte[] rawTx = rawTx();
        final byte[] rawBlock = rawBlock(rawTx);
        final String txid = Hashes.hex(Hashes.reverse(Hashes.sha256d(rawTx)));
        final String blockHash = Hashes.hex(Hashes.reverse(Hashes.sha256d(
                Arrays.copyOfRange(rawBlock, 0, 80))));

        final ServerSocket server = new ServerSocket(0, 3, InetAddress.getByName("127.0.0.1"));
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();

        Thread peer = new Thread(new Runnable() {
            public void run() {
                try {
                    for (int connection = 0; connection < 3; connection++) {
                        serve(server, connection, rawTx, rawBlock, txid, blockHash);
                    }
                } catch (Throwable t) {
                    failure.set(t);
                }
            }
        }, "mock-explorer-peer");
        peer.start();

        try {
            String seed = "127.0.0.1:" + server.getLocalPort();

            P2P.PeerInfo info = P2P.peerInfo(seed);
            check(info.protocol == P2P.PROTOCOL_VERSION, "peer protocol is reported");
            check(info.height == 5271234, "peer height is reported");
            check("/LiteDoge:test/".equals(info.userAgent), "peer user agent is reported");

            byte[] fetchedTx = P2P.fetch(seed, txid, P2P.MSG_TX);
            check(Arrays.equals(fetchedTx, rawTx), "fetched transaction bytes match");

            byte[] fetchedBlock = P2P.fetch(seed, blockHash, P2P.MSG_BLOCK);
            check(Arrays.equals(fetchedBlock, rawBlock), "fetched block bytes match");

            ChainData.Transaction tx = ChainData.parseTransaction(fetchedTx);
            check(txid.equals(tx.txid), "parsed txid matches");
            check(tx.inputs.size() == 1, "one input");
            check(tx.outputs.size() == 1, "one output");
            check(tx.outputs.get(0).value == 123456789L, "output value");
            String address = Base58.encodeChecked(Base58.ADDRESS_VERSION, HASH160);
            check(address.equals(tx.outputs.get(0).address), "P2PKH output address");

            ChainData.Block block = ChainData.parseBlock(fetchedBlock);
            check(blockHash.equals(block.hash), "parsed block hash matches");
            check(block.transactions.size() == 1, "block has one transaction");
            check(txid.equals(block.transactions.get(0).txid), "block transaction matches");
        } finally {
            server.close();
            peer.join(12000);
        }

        Throwable error = failure.get();
        if (error != null) {
            throw new AssertionError("mock peer failed: " + error, error);
        }
        System.out.println("PASS P2PExplorerTest");
    }

    private static void serve(ServerSocket server, int connection, byte[] rawTx, byte[] rawBlock,
                              String txid, String blockHash) throws IOException {
        Socket socket = server.accept();
        try {
            socket.setSoTimeout(10000);
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());

            Msg version = read(in);
            check("version".equals(version.command), "client starts with version");
            write(out, "version", versionPayload());
            write(out, "verack", new byte[0]);
            out.flush();

            if (connection == 0) {
                // The probe closes after verack; drain the client's reply without requiring it.
                socket.setSoTimeout(2000);
                try {
                    read(in);
                } catch (IOException ignored) {
                    // Normal: the peer probe hangs up here.
                }
                return;
            }

            Msg request = null;
            for (int i = 0; i < 4 && request == null; i++) {
                Msg msg = read(in);
                if ("getdata".equals(msg.command)) {
                    request = msg;
                }
            }
            check(request != null, "client requests an object");
            int type = connection == 1 ? P2P.MSG_TX : P2P.MSG_BLOCK;
            String hash = connection == 1 ? txid : blockHash;
            checkGetdata(request.payload, type, hash);

            write(out, connection == 1 ? "tx" : "block", connection == 1 ? rawTx : rawBlock);
            out.flush();
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void checkGetdata(byte[] payload, int type, String hash) {
        check(payload.length == 37, "getdata has one inventory vector");
        check((payload[0] & 0xFF) == 1, "getdata count is one");
        check(littleEndianInt(payload, 1) == type, "getdata type");
        byte[] announced = Arrays.copyOfRange(payload, 5, 37);
        check(Arrays.equals(announced, Hashes.reverse(Hashes.fromHex(hash))),
                "getdata hash is the display hash in wire order");
    }

    private static byte[] rawTx() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        writeInt32(out, 1); // version
        writeUInt32(out, 1700000000L); // nTime
        out.write(1); // one input
        byte[] previous = new byte[32];
        previous[0] = 0x11;
        out.write(previous);
        writeUInt32(out, 0); // previous output index
        out.write(0); // empty coinbase/scriptSig
        writeUInt32(out, 0xFFFFFFFFL); // sequence
        out.write(1); // one output
        writeInt64(out, 123456789L);
        byte[] script = new byte[25];
        script[0] = 0x76;
        script[1] = (byte) 0xA9;
        script[2] = 20;
        System.arraycopy(HASH160, 0, script, 3, 20);
        script[23] = (byte) 0x88;
        script[24] = (byte) 0xAC;
        out.write(25);
        out.write(script);
        writeUInt32(out, 0); // nLockTime
        out.flush();
        return buffer.toByteArray();
    }

    private static byte[] rawBlock(byte[] rawTx) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        writeInt32(out, 1); // version
        out.write(new byte[32]); // previous block
        out.write(new byte[32]); // merkle root
        writeUInt32(out, 1700000000L);
        writeUInt32(out, 0x1d00ffffL);
        writeUInt32(out, 0);
        out.write(1); // one transaction
        out.write(rawTx);
        out.flush();
        return buffer.toByteArray();
    }

    private static byte[] versionPayload() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        writeInt32(out, P2P.PROTOCOL_VERSION);
        writeInt64(out, 1L); // services
        writeInt64(out, 1700000000L); // time
        out.write(new byte[26]); // addr_recv
        out.write(new byte[26]); // addr_from
        writeInt64(out, 0x1122334455667788L); // nonce
        byte[] agent = "/LiteDoge:test/".getBytes("US-ASCII");
        out.write(agent.length);
        out.write(agent);
        writeInt32(out, 5271234); // starting height
        out.flush();
        return buffer.toByteArray();
    }

    private static final class Msg {
        final String command;
        final byte[] payload;

        Msg(String command, byte[] payload) {
            this.command = command;
            this.payload = payload;
        }
    }

    private static Msg read(DataInputStream in) throws IOException {
        byte[] magic = new byte[4];
        in.readFully(magic);
        check(Arrays.equals(magic, new byte[]{(byte) 0x65, (byte) 0x44, (byte) 0x15, (byte) 0x06}),
                "message magic");
        byte[] name = new byte[12];
        in.readFully(name);
        int end = 0;
        while (end < name.length && name[end] != 0) {
            end++;
        }
        String command = new String(name, 0, end, "US-ASCII");
        int length = readIntLE(in);
        byte[] checksum = new byte[4];
        in.readFully(checksum);
        byte[] payload = new byte[length];
        in.readFully(payload);
        byte[] expected = Hashes.sha256d(payload);
        check(Arrays.equals(checksum, Arrays.copyOf(expected, 4)), "message checksum");
        return new Msg(command, payload);
    }

    private static void write(DataOutputStream out, String command, byte[] payload) throws IOException {
        out.write(new byte[]{(byte) 0x65, (byte) 0x44, (byte) 0x15, (byte) 0x06});
        byte[] name = new byte[12];
        byte[] text = command.getBytes("US-ASCII");
        System.arraycopy(text, 0, name, 0, Math.min(text.length, 12));
        out.write(name);
        writeInt32(out, payload.length);
        out.write(Hashes.sha256d(payload), 0, 4);
        out.write(payload);
    }

    private static int readIntLE(DataInputStream in) throws IOException {
        int a = in.read();
        int b = in.read();
        int c = in.read();
        int d = in.read();
        if ((a | b | c | d) < 0) {
            throw new EOFException();
        }
        return a | (b << 8) | (c << 16) | (d << 24);
    }

    private static int littleEndianInt(byte[] data, int at) {
        return (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8)
                | ((data[at + 2] & 0xFF) << 16) | ((data[at + 3] & 0xFF) << 24);
    }

    private static void writeInt32(DataOutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 24) & 0xFF);
    }

    private static void writeUInt32(DataOutputStream out, long value) throws IOException {
        writeInt32(out, (int) value);
    }

    private static void writeInt64(DataOutputStream out, long value) throws IOException {
        for (int i = 0; i < 8; i++) {
            out.write((int) ((value >>> (8 * i)) & 0xFF));
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAIL " + message);
        }
    }
}
