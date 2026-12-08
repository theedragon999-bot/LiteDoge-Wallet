package info.litedoge.wallet.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.Charset;
import java.security.SecureRandom;

/**
 * The small slice of the LiteDoge peer protocol used by the wallet: version/verack, inv/getdata
 * and raw transaction or block delivery. This is not a block downloader. LiteDoge is a Bitcoin
 * 0.9 / Peercoin-era chain without bloom filters, so finding an address's coins over P2P would
 * mean downloading and scanning the whole chain; the explorer does that job.
 *
 * <p>{@link #EXPLORER_PEER} is a P2P-only operator node. It is reserved for the chain explorer's
 * hash lookups and is deliberately not one of the wallet's broadcast seeds.
 */
public final class P2P {

    /** LiteDoge mainnet protocol version. */
    public static final int PROTOCOL_VERSION = 60068;
    public static final int DEFAULT_PORT = 17014;

    /** Inventory types used by getdata/inv. */
    public static final int MSG_TX = 1;
    public static final int MSG_BLOCK = 2;

    /**
     * The operator's P2P-only node, used by the explorer to read a block or transaction by hash.
     * It has no address index and no RPC, and the wallet does not broadcast through it.
     */
    public static final String EXPLORER_PEER = "4.1.228.165:17014";

    private static final byte[] MAGIC = {(byte) 0x65, (byte) 0x44, (byte) 0x15, (byte) 0x06};
    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_PAYLOAD = 4 * 1024 * 1024;

    private P2P() {
    }

    /** A peer plus the transaction id we announced, for the UI. */
    public static final class Result {
        public final String txid;
        public final int peers;

        Result(String txid, int peers) {
            this.txid = txid;
            this.peers = peers;
        }
    }

    /** What a peer reports in its version message. */
    public static final class PeerInfo {
        public final String peer;
        public final int protocol;
        public final long services;
        public final int height;
        public final long time;
        public final String userAgent;

        PeerInfo(String peer, int protocol, long services, String userAgent, int height, long time) {
            this.peer = peer;
            this.protocol = protocol;
            this.services = services;
            this.userAgent = userAgent;
            this.height = height;
            this.time = time;
        }

        public boolean hasVersion() {
            return protocol > 0;
        }
    }

    /**
     * Sends one raw transaction to the first seed that completes a handshake. Returns the txid
     * the caller should show. Throws when no peer could be reached.
     */
    public static Result broadcast(String rawHex, String[] seeds) throws IOException {
        byte[] raw = Hashes.fromHex(rawHex);
        String txid = Hashes.hex(Hashes.reverse(Hashes.sha256d(raw)));
        IOException last = null;
        for (String seed : seeds) {
            if (seed == null || seed.trim().length() == 0) {
                continue;
            }
            Session session = null;
            try {
                session = open(seed.trim());
                send(session, raw);
                return new Result(txid, 1);
            } catch (IOException e) {
                last = e;
            } finally {
                if (session != null) {
                    session.close();
                }
            }
        }
        throw new IOException("No LiteDoge peer accepted the transaction."
                + (last == null || last.getMessage() == null ? "" : " Last error: " + last.getMessage()));
    }

    /**
     * Reads the version message of one peer. Uses a normal handshake and then closes the socket,
     * so it is safe to call against a full node.
     */
    public static PeerInfo peerInfo(String seed) throws IOException {
        Session session = open(seed);
        try {
            if (session.info == null || !session.info.hasVersion()) {
                throw new IOException("Peer " + seed + " completed the handshake without a version message.");
            }
            return session.info;
        } finally {
            session.close();
        }
    }

    /**
     * Fetches one transaction ({@link #MSG_TX}) or block ({@link #MSG_BLOCK}) by its display
     * hash. The returned bytes are the raw wire object: a serialized transaction or block.
     */
    public static byte[] fetch(String seed, String hash, int type) throws IOException {
        if (type != MSG_TX && type != MSG_BLOCK) {
            throw new IOException("Unsupported inventory type " + type);
        }
        byte[] display = Hashes.fromHex(hash);
        if (display.length != 32) {
            throw new IOException("A block or transaction hash must be 64 hex characters.");
        }
        String label = type == MSG_BLOCK ? "block" : "transaction";
        Session session = open(seed);
        try {
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            request.write(0x01); // one inventory vector
            writeIntLE(request, type);
            request.write(Hashes.reverse(display));
            writeMessage(session.out, "getdata", request.toByteArray());
            session.out.flush();

            session.socket.setSoTimeout(30000);
            String expected = type == MSG_BLOCK ? "block" : "tx";
            for (int i = 0; i < 12; i++) {
                Msg msg = readMessage(session.in);
                if (expected.equals(msg.command)) {
                    return msg.payload;
                }
                if ("notfound".equals(msg.command)) {
                    throw new IOException("The P2P node does not have that " + label + ".");
                }
                if ("reject".equals(msg.command)) {
                    throw new IOException("Peer rejected the request: " + rejectText(msg.payload));
                }
                if ("ping".equals(msg.command)) {
                    writeMessage(session.out, "pong", msg.payload);
                    session.out.flush();
                }
            }
            throw new IOException("The P2P node did not return the " + label + ".");
        } finally {
            session.close();
        }
    }

    private static void send(Session session, byte[] raw) throws IOException {
        // Announce, then send. Some peers answer inv with getdata; a node that does not is
        // still sent the tx directly, which is valid on this protocol version.
        ByteArrayOutputStream inv = new ByteArrayOutputStream();
        inv.write(0x01); // one inventory item
        writeIntLE(inv, MSG_TX);
        inv.write(Hashes.sha256d(raw));
        writeMessage(session.out, "inv", inv.toByteArray());
        session.out.flush();

        session.socket.setSoTimeout(4000);
        try {
            for (int i = 0; i < 4; i++) {
                Msg msg = readMessage(session.in);
                if ("getdata".equals(msg.command)) {
                    break;
                }
                if ("ping".equals(msg.command)) {
                    writeMessage(session.out, "pong", msg.payload);
                    session.out.flush();
                }
                if ("reject".equals(msg.command)) {
                    throw new IOException("Peer rejected the transaction: " + rejectText(msg.payload));
                }
            }
        } catch (SocketTimeoutException ignored) {
            // No getdata; send the tx anyway below.
        } catch (EOFException ignored) {
            // Some peers close after inv; send nothing more.
        }

        writeMessage(session.out, "tx", raw);
        session.out.flush();

        // Give the peer a moment to validate. A reject is real feedback; a timeout is normal.
        session.socket.setSoTimeout(2000);
        try {
            Msg msg = readMessage(session.in);
            if ("reject".equals(msg.command)) {
                throw new IOException("Peer rejected the transaction: " + rejectText(msg.payload));
            }
        } catch (SocketTimeoutException ignored) {
            // Accepted silently (or still processing) — normal for this protocol version.
        } catch (EOFException ignored) {
            // Peer closed after receiving the tx.
        }
    }

    private static Session open(String seed) throws IOException {
        String host;
        int port;
        int colon = seed.lastIndexOf(':');
        if (colon > 0 && seed.indexOf(']', colon) < 0) {
            host = seed.substring(0, colon);
            try {
                port = Integer.parseInt(seed.substring(colon + 1));
            } catch (NumberFormatException e) {
                throw new IOException("Bad peer address " + seed);
            }
        } else {
            host = seed;
            port = DEFAULT_PORT;
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }

        InetAddress address = InetAddress.getByName(host);
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(address, port), 8000);
            socket.setSoTimeout(15000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            writeMessage(out, "version", versionPayload(address, port));
            out.flush();

            PeerInfo info = null;
            boolean verack = false;
            for (int i = 0; i < 12 && !verack; i++) {
                Msg msg = readMessage(in);
                if ("version".equals(msg.command)) {
                    if (info == null) {
                        info = parseVersion(seed, msg.payload);
                    }
                    writeMessage(out, "verack", new byte[0]);
                    out.flush();
                } else if ("verack".equals(msg.command)) {
                    verack = true;
                } else if ("ping".equals(msg.command)) {
                    writeMessage(out, "pong", msg.payload);
                    out.flush();
                } else if ("reject".equals(msg.command)) {
                    throw new IOException("Peer rejected the handshake: " + rejectText(msg.payload));
                }
            }
            if (!verack) {
                throw new IOException("Peer " + seed + " did not complete the handshake");
            }
            return new Session(socket, in, out, info);
        } catch (IOException e) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    private static PeerInfo parseVersion(String seed, byte[] payload) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
            int protocol = readIntLE(in);
            long services = readLongLE(in);
            long time = readLongLE(in);
            skipFully(in, 26 + 26 + 8); // addr_recv, addr_from, nonce
            long agentLength = readVarInt(in);
            if (agentLength < 0 || agentLength > 256) {
                throw new IOException("Bad user agent length");
            }
            byte[] agent = new byte[(int) agentLength];
            in.readFully(agent);
            int height = readIntLE(in);
            return new PeerInfo(seed, protocol, services, readable(agent), height, time);
        } catch (IOException e) {
            return new PeerInfo(seed, 0, 0, "", 0, 0);
        }
    }

    private static String rejectText(byte[] payload) {
        if (payload == null || payload.length == 0) {
            return "no reason given";
        }
        String text = new String(payload, UTF8);
        StringBuilder readable = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            readable.append(c >= 32 && c < 127 ? c : ' ');
        }
        return readable.toString().trim();
    }

    private static String readable(byte[] text) {
        StringBuilder out = new StringBuilder();
        for (byte b : text) {
            int c = b & 0xFF;
            out.append(c >= 32 && c < 127 ? (char) c : ' ');
        }
        return out.toString().trim();
    }

    private static byte[] versionPayload(InetAddress peer, int port) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        writeIntLE(out, PROTOCOL_VERSION);
        writeLongLE(out, 1L); // NODE_NETWORK
        writeLongLE(out, System.currentTimeMillis() / 1000L);

        // addr_recv: services, 16-byte address, big-endian port.
        writeLongLE(out, 1L);
        out.write(ipv6(peer));
        out.writeShort(port);

        // addr_from: we do not listen for inbound connections.
        writeLongLE(out, 0L);
        out.write(new byte[16]);
        out.writeShort(0);

        writeLongLE(out, new SecureRandom().nextLong());
        byte[] agent = "/LiteDogeWallet:3.14.0/".getBytes(ASCII);
        out.write(agent.length);
        out.write(agent);
        writeIntLE(out, 0); // our height is unknown in light mode
        out.flush();
        return buffer.toByteArray();
    }

    private static byte[] ipv6(InetAddress address) throws IOException {
        byte[] raw = address.getAddress();
        byte[] out = new byte[16];
        if (raw.length == 4) {
            out[10] = (byte) 0xFF;
            out[11] = (byte) 0xFF;
            System.arraycopy(raw, 0, out, 12, 4);
        } else if (raw.length == 16) {
            System.arraycopy(raw, 0, out, 0, 16);
        } else {
            throw new IOException("Unsupported peer address family");
        }
        return out;
    }

    private static void skipFully(InputStream in, int length) throws IOException {
        int left = length;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                throw new EOFException();
            }
            left -= (int) skipped;
        }
    }

    private static final class Session {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final PeerInfo info;

        Session(Socket socket, DataInputStream in, DataOutputStream out, PeerInfo info) {
            this.socket = socket;
            this.in = in;
            this.out = out;
            this.info = info;
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class Msg {
        final String command;
        final byte[] payload;

        Msg(String command, byte[] payload) {
            this.command = command;
            this.payload = payload;
        }
    }

    private static Msg readMessage(DataInputStream in) throws IOException {
        byte[] magic = new byte[4];
        in.readFully(magic);
        for (int i = 0; i < MAGIC.length; i++) {
            if (magic[i] != MAGIC[i]) {
                throw new IOException("Peer sent the wrong network magic");
            }
        }
        byte[] command = new byte[12];
        in.readFully(command);
        int end = 0;
        while (end < command.length && command[end] != 0) {
            end++;
        }
        String name = new String(command, 0, end, ASCII);
        long length = readIntLE(in) & 0xFFFFFFFFL;
        if (length > MAX_PAYLOAD) {
            throw new IOException("Peer message too large: " + length);
        }
        byte[] checksum = new byte[4];
        in.readFully(checksum);
        byte[] payload = new byte[(int) length];
        in.readFully(payload);
        byte[] expected = Hashes.sha256d(payload);
        for (int i = 0; i < 4; i++) {
            if (checksum[i] != expected[i]) {
                throw new IOException("Bad checksum on peer message " + name);
            }
        }
        return new Msg(name, payload);
    }

    private static void writeMessage(OutputStream out, String command, byte[] payload) throws IOException {
        byte[] name = new byte[12];
        byte[] text = command.getBytes(ASCII);
        System.arraycopy(text, 0, name, 0, Math.min(text.length, name.length));
        byte[] checksum = Hashes.sha256d(payload);
        out.write(MAGIC);
        out.write(name);
        writeIntLE(out, payload.length);
        out.write(checksum, 0, 4);
        out.write(payload);
    }

    private static void writeIntLE(OutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 24) & 0xFF);
    }

    private static void writeLongLE(OutputStream out, long value) throws IOException {
        for (int i = 0; i < 8; i++) {
            out.write((int) ((value >>> (8 * i)) & 0xFF));
        }
    }

    private static int readIntLE(InputStream in) throws IOException {
        int a = in.read();
        int b = in.read();
        int c = in.read();
        int d = in.read();
        if ((a | b | c | d) < 0) {
            throw new EOFException();
        }
        return a | (b << 8) | (c << 16) | (d << 24);
    }

    private static long readLongLE(InputStream in) throws IOException {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            int b = in.read();
            if (b < 0) {
                throw new EOFException();
            }
            value |= ((long) b) << (8 * i);
        }
        return value;
    }

    private static long readVarInt(InputStream in) throws IOException {
        int first = in.read();
        if (first < 0) {
            throw new EOFException();
        }
        if (first < 0xfd) {
            return first;
        }
        if (first == 0xfd) {
            int a = in.read();
            int b = in.read();
            if ((a | b) < 0) {
                throw new EOFException();
            }
            return a | (b << 8);
        }
        if (first == 0xfe) {
            return readIntLE(in) & 0xFFFFFFFFL;
        }
        long value = readLongLE(in);
        if (value < 0) {
            throw new IOException("Varint too large");
        }
        return value;
    }
}
