import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.P2P;

/** Exercises the version/verack + inv/getdata/tx exchange against a loopback peer. */
public final class P2PTest {

    public static void main(String[] args) throws Exception {
        final byte[] raw = Hashes.fromHex("0102030405");
        final String rawHex = "0102030405";
        final ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final AtomicReference<byte[]> received = new AtomicReference<byte[]>();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();

        Thread peer = new Thread(new Runnable() {
            public void run() {
                Socket socket = null;
                try {
                    socket = server.accept();
                    socket.setSoTimeout(10000);
                    DataInputStream in = new DataInputStream(socket.getInputStream());
                    DataOutputStream out = new DataOutputStream(socket.getOutputStream());

                    check("version".equals(read(in, "peer").command), "first message is version");
                    write(out, "verack", new byte[0]);
                    out.flush();

                    Msg inv = read(in, "peer");
                    check("inv".equals(inv.command), "client announces the tx with inv");
                    check(inv.payload.length >= 37, "inv has one inventory vector");
                    check(inv.payload[0] == 1, "inv count is one");
                    check(littleEndianInt(inv.payload, 1) == 1, "inv type is MSG_TX");
                    byte[] announced = Arrays.copyOfRange(inv.payload, 5, 37);
                    check(Arrays.equals(announced, Hashes.sha256d(raw)), "inv hash is the tx hash");

                    write(out, "getdata", new byte[]{1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                            0, 0, 0});
                    out.flush();

                    Msg tx = read(in, "peer");
                    check("tx".equals(tx.command), "client sends the raw tx after getdata");
                    check(Arrays.equals(raw, tx.payload), "tx payload is unchanged");
                    received.set(tx.payload);
                } catch (Throwable t) {
                    failure.set(t);
                } finally {
                    if (socket != null) {
                        try {
                            socket.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
            }
        }, "mock-peer");
        peer.start();

        try {
            P2P.Result result = P2P.broadcast(rawHex,
                    new String[]{"127.0.0.1:" + server.getLocalPort()});
            check(result.peers == 1, "broadcast used one peer");
            String expected = Hashes.hex(Hashes.reverse(Hashes.sha256d(raw)));
            check(expected.equals(result.txid), "returns the display txid");
        } finally {
            server.close();
            peer.join(12000);
        }

        Throwable error = failure.get();
        if (error != null) {
            throw new AssertionError("mock peer failed: " + error, error);
        }
        check(received.get() != null, "mock peer received the tx");
        System.out.println("PASS P2PTest");
    }

    private static final class Msg {
        final String command;
        final byte[] payload;

        Msg(String command, byte[] payload) {
            this.command = command;
            this.payload = payload;
        }
    }

    private static Msg read(DataInputStream in, String label) throws IOException {
        byte[] magic = new byte[4];
        in.readFully(magic);
        check(Arrays.equals(magic, new byte[]{(byte) 0x65, 0x44, 0x15, 0x06}),
                label + " magic");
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
        check(Arrays.equals(checksum, Arrays.copyOf(expected, 4)), label + " checksum");
        return new Msg(command, payload);
    }

    private static void write(DataOutputStream out, String command, byte[] payload) throws IOException {
        out.write(new byte[]{(byte) 0x65, 0x44, 0x15, 0x06});
        byte[] name = new byte[12];
        byte[] text = command.getBytes("US-ASCII");
        System.arraycopy(text, 0, name, 0, Math.min(text.length, 12));
        out.write(name);
        writeIntLE(out, payload.length);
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

    private static void writeIntLE(DataOutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 24) & 0xFF);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAIL " + message);
        }
    }
}
