package info.litedoge.wallet.arcade;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;

/**
 * A board swap between two phones.
 *
 * <p>There is no leaderboard server: one phone opens its board on a port, the other joins, both
 * sides hand over every entry they hold, and each side merges what it receives. Because every
 * entry carries its own signature and address, a board can keep passing phone to phone and still
 * be checked on arrival — that is what makes it a community board without a relay in the middle.
 *
 * <p>Both phones first trade a hello with their address and public key, so the board that arrives
 * is known to belong to the wallet that answered.
 */
public final class BoardLink {

    public static final int DEFAULT_PORT = 47812;
    public static final int PROTOCOL = 1;

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_LINE = 4096;
    private static final int SEND_LIMIT = Boards.MAX_PER_GAME * 2;

    public interface Listener {
        void onStatus(String text);

        /** Host only: the port the board is actually listening on. */
        void onListening(int port);

        void onPeer(String name, String address);

        void onEntries(List<Boards.Entry> entries);

        void onDone(int received);

        void onError(String text);
    }

    private final LdogeKey key;
    private final String name;
    private final String ourAddress;
    private final String ourPub;
    private final List<Boards.Entry> ours;
    private final Listener listener;

    private volatile boolean closed;
    private volatile Socket socket;
    private ServerSocket server;
    private BufferedReader in;
    private PrintWriter out;
    private final Object writeLock = new Object();

    private volatile String peerName = "?";
    private volatile String peerAddress = "";

    public BoardLink(LdogeKey key, String name, List<Boards.Entry> ours, Listener listener) {
        this.key = key;
        this.name = cleanName(name);
        this.ourAddress = key.getAddress();
        this.ourPub = Hashes.hex(key.getPublicKey());
        this.ours = ours == null ? new ArrayList<Boards.Entry>() : ours;
        this.listener = listener;
    }

    /** Opens a board and waits for one other wallet to join it. */
    public void host(final int port) {
        Thread thread = new Thread(new Runnable() {
            public void run() {
                try {
                    server = new ServerSocket(port);
                    listener.onListening(server.getLocalPort());
                    listener.onStatus("Board open — waiting for another wallet");
                    server.setSoTimeout(180000);
                    Socket joined = server.accept();
                    closeQuietly(server);
                    server = null;
                    socket = joined;
                    attach(joined);
                    listener.onStatus("Wallet connected · swapping entries");
                    swing();
                    exchange();
                } catch (IOException e) {
                    if (!closed) {
                        listener.onError("Board failed: " + describe(e));
                    }
                } finally {
                    close();
                }
            }
        }, "litedoge-board-host");
        thread.setDaemon(true);
        thread.start();
    }

    /** Joins a board another wallet opened. */
    public void join(final String host, final int port) {
        Thread thread = new Thread(new Runnable() {
            public void run() {
                try {
                    Socket joined = new Socket();
                    joined.connect(new InetSocketAddress(host, port), 8000);
                    socket = joined;
                    attach(joined);
                    listener.onStatus("Connected · swapping entries");
                    swing();
                    exchange();
                } catch (IOException e) {
                    if (!closed) {
                        listener.onError("Could not join: " + describe(e));
                    }
                } finally {
                    close();
                }
            }
        }, "litedoge-board-guest");
        thread.setDaemon(true);
        thread.start();
    }

    public void close() {
        closed = true;
        closeQuietly(server);
        server = null;
        closeQuietly(socket);
        socket = null;
    }

    // ------------------------------------------------------------ protocol

    /** Trades hellos. Both sides already run on their own thread. */
    private void swing() throws IOException {
        sendNow("HELLO|" + PROTOCOL + "|" + ourAddress + "|" + ourPub + "|" + name);
        String hello = readLine();
        String[] parts = hello == null ? null : hello.split("\\|", -1);
        if (parts == null || parts.length != 5 || !"HELLO".equals(parts[0])) {
            throw new IOException("The other wallet did not answer with a board greeting");
        }
        if (!String.valueOf(PROTOCOL).equals(parts[1])) {
            throw new IOException("Other wallet speaks board version " + parts[1]);
        }
        if (!acceptIdentity(parts[2], parts[3])) {
            throw new IOException("Other wallet's key does not match its address");
        }
        peerName = cleanName(parts[4]);
        listener.onPeer(peerName, peerAddress);
    }

    /** Sends our entries while a reader thread collects theirs, so neither side can block. */
    private void exchange() throws IOException {
        socket.setSoTimeout(25000);
        final List<Boards.Entry> received =
                Collections.synchronizedList(new ArrayList<Boards.Entry>());
        final CountDownLatch finished = new CountDownLatch(1);
        Thread reader = new Thread(new Runnable() {
            public void run() {
                try {
                    while (true) {
                        String line = readLine();
                        if (line == null || "END".equals(line.trim())) {
                            break;
                        }
                        if (!line.startsWith("E|")) {
                            continue;
                        }
                        Boards.Entry entry = Boards.parse(line.substring(2));
                        if (entry != null && received.size() < SEND_LIMIT) {
                            received.add(entry);
                        }
                    }
                } catch (IOException ignored) {
                    // a half-swapped board still keeps the entries that did arrive
                } finally {
                    finished.countDown();
                }
            }
        }, "litedoge-board-reader");
        reader.setDaemon(true);
        reader.start();

        int sent = 0;
        for (int i = 0; i < ours.size() && sent < SEND_LIMIT; i++) {
            Boards.Entry entry = ours.get(i);
            if (entry == null) {
                continue;
            }
            sendNow("E|" + entry.line());
            sent++;
        }
        sendNow("END");

        try {
            finished.await(25, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            // closing early is handled by the caller
        }
        List<Boards.Entry> snapshot = new ArrayList<Boards.Entry>(received);
        listener.onEntries(snapshot);
        listener.onDone(snapshot.size());
    }

    private boolean acceptIdentity(String address, String pubHex) {
        try {
            byte[] pub = Hashes.fromHex(pubHex);
            if (pub.length != 33 && pub.length != 65) {
                return false;
            }
            if (Secp256k1.decodePoint(pub) == null) {
                return false;
            }
            String derived = Base58.encodeChecked(Base58.ADDRESS_VERSION, Hashes.hash160(pub));
            if (!derived.equals(address)) {
                return false;
            }
            peerAddress = derived;
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ plumbing

    private void attach(Socket s) throws IOException {
        s.setSoTimeout(20000);
        s.setTcpNoDelay(true);
        in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8), MAX_LINE);
        out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), UTF8), true);
    }

    private String readLine() throws IOException {
        if (in == null) {
            return null;
        }
        String line = in.readLine();
        if (line != null && line.length() > MAX_LINE) {
            throw new IOException("line too long");
        }
        return line;
    }

    private void sendNow(String line) {
        synchronized (writeLock) {
            if (out != null && !closed) {
                out.println(line);
                out.flush();
            }
        }
    }

    private static String cleanName(String text) {
        return Boards.clean(text, 24);
    }

    private static String describe(IOException e) {
        String message = e.getMessage();
        return message == null || message.length() == 0
                ? e.getClass().getSimpleName() : message;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
            // nothing useful to do while tearing a board down
        }
    }

    // ------------------------------------------------------------ invites

    /** The invite a host shares: address:port. */
    public static String invite(String host, int port) {
        return host + ":" + port;
    }

    /** Reads back an invite pasted from a chat. Returns {host, port} or null. */
    public static String[] parseInvite(String text) {
        if (text == null) {
            return null;
        }
        String cleaned = text.trim();
        int space = cleaned.indexOf(' ');
        if (space > 0 && cleaned.substring(0, space).indexOf(':') < 0) {
            cleaned = cleaned.substring(space + 1).trim();
        }
        int colon = cleaned.lastIndexOf(':');
        if (colon <= 0 || colon == cleaned.length() - 1) {
            return null;
        }
        String host = cleaned.substring(0, colon).trim();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        String portText = cleaned.substring(colon + 1).trim();
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            return null;
        }
        if (host.length() == 0 || port < 1024 || port > 65535) {
            return null;
        }
        return new String[]{host, String.valueOf(port)};
    }

    /** First site-local IPv4 address, so the invite names something the other phone can dial. */
    public static String localIpv4() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (network.isLoopback() || !network.isUp()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            // no network: the invite falls back to a placeholder and the host can read the
            // address from the phone's Wi-Fi settings
        }
        return null;
    }
}
