package info.litedoge.wallet.chess;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import info.litedoge.wallet.arcade.ChessTable;
import info.litedoge.wallet.arcade.Matches;
import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;

/**
 * The LiteDoge table: a direct phone-to-phone chess link.
 *
 * <p>One player opens a table and reads out an invite (address, port and a four-character
 * table code). The other joins and the two phones trade moves as plain lines. Every move is
 * signed with the sender's LiteDoge key over the table code and the half-move number, and the
 * receiving phone checks the signature against the public key whose hash160 is the address the
 * opponent claimed, so the dog on the other side of the board is the owner of that address.
 *
 * <p>There is no server in the middle: the host phone listens, the guest connects, and the game
 * is lost if the socket drops. That is the trade for not putting a relay in the way of the
 * players' keys.
 */
public final class TableLink implements ChessTable {

    public static final int DEFAULT_PORT = 47811;
    public static final int PROTOCOL = 1;

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_LINE = 4096;

    public interface Listener extends ChessTable.Listener {
    }

    private final String tableCode;
    private final LdogeKey key;
    private final String name;
    private final String ourAddress;
    private final byte[] ourPub;
    private final ChessTable.Listener listener;

    private volatile boolean closed;
    /** Set while {@link #close()} drains the send queue, so new lines are refused but old ones flush. */
    private volatile boolean closing;
    private volatile Socket socket;
    private ServerSocket server;
    private BufferedReader in;
    private PrintWriter out;
    private final Object writeLock = new Object();
    /** Every write is queued: a socket write on Android's main thread is a hard crash. */
    private final LinkedBlockingQueue<String> outbox = new LinkedBlockingQueue<String>();

    private volatile String peerName = "?";
    private volatile String peerAddress = "";
    private volatile byte[] peerPub;
    private int expectedPly;
    private volatile boolean host;
    private volatile String myResultMessage;
    private volatile String myResultSig;
    private volatile String peerResultMessage;
    private volatile String peerResultSig;
    private volatile Matches.Match tableResult;

    public TableLink(String tableCode, LdogeKey key, String name,
                     ChessTable.Listener listener) {
        this.tableCode = sanitizeCode(tableCode);
        this.key = key;
        this.name = sanitizeName(name);
        this.ourAddress = key.getAddress();
        this.ourPub = key.getPublicKey();
        this.listener = listener;
        startWriter();
    }

    private void startWriter() {
        Thread writer = new Thread(new Runnable() {
            public void run() {
                try {
                    while (!closed) {
                        String line = outbox.poll(400, TimeUnit.MILLISECONDS);
                        if (line == null) {
                            continue;
                        }
                        synchronized (writeLock) {
                            if (out != null && !closed) {
                                out.println(line);
                                out.flush();
                            }
                        }
                    }
                } catch (InterruptedException ignored) {
                    // the table is closing
                }
            }
        }, "litedoge-table-writer");
        writer.setDaemon(true);
        writer.start();
    }

    public String tableCode() {
        return tableCode;
    }

    public String ourAddress() {
        return ourAddress;
    }

    public String opponentAddress() {
        return peerAddress;
    }

    /** Opens the listening side of a table. Returns immediately; the socket runs on a thread. */
    public void host(final int port) {
        host = true;
        Thread thread = new Thread(new Runnable() {
            public void run() {
                try {
                    server = new ServerSocket(port);
                    listener.onStatus("Table open on port " + port
                            + " — waiting for a challenger");
                    Socket accepted = server.accept();
                    closeQuietly(server);
                    server = null;
                    socket = accepted;
                    attach(accepted, 20000);
                    String hello = readLine();
                    String[] parts = split(hello);
                    if (parts == null || parts.length != 6 || !"HELLO".equals(parts[0])) {
                        reject("Unreadable table greeting");
                        return;
                    }
                    if (!String.valueOf(PROTOCOL).equals(parts[1])) {
                        reject("Other phone speaks table version " + parts[1]);
                        return;
                    }
                    if (!tableCode.equals(parts[2])) {
                        reject("Wrong table code");
                        return;
                    }
                    if (!acceptIdentity(parts[3], parts[4])) {
                        reject("Challenger's key does not match its address");
                        return;
                    }
                    peerName = sanitizeName(parts[5]);

                    send("WELCOME|" + ourAddress + "|" + Hashes.hex(ourPub) + "|" + name);
                    send("START|w");
                    expectedPly = 1;   // the host has the first move
                    listener.onStatus("Challenger connected");
                    listener.onTableReady(peerName, peerAddress, true);
                    readLoop();
                } catch (IOException e) {
                    if (!closed) {
                        listener.onError("Table failed: " + describe(e));
                    }
                }
            }
        }, "litedoge-table-host");
        thread.setDaemon(true);
        thread.start();
    }

    /** Joins a table from an invite. Returns immediately; the socket runs on a thread. */
    public void join(final String host, final int port) {
        this.host = false;
        Thread thread = new Thread(new Runnable() {
            public void run() {
                try {
                    Socket joined = new Socket();
                    joined.connect(new InetSocketAddress(host, port), 8000);
                    socket = joined;
                    attach(joined, 20000);
                    send("HELLO|" + PROTOCOL + "|" + tableCode + "|" + ourAddress + "|"
                            + Hashes.hex(ourPub) + "|" + name);
                    String welcome = readLine();
                    String[] parts = split(welcome);
                    if (parts != null && "BAD".equals(parts[0])) {
                        listener.onError("Table refused: "
                                + (parts.length >= 2 ? parts[1] : "no reason given"));
                        return;
                    }
                    if (parts == null || parts.length != 4 || !"WELCOME".equals(parts[0])) {
                        listener.onError("Table did not answer properly");
                        return;
                    }
                    if (!acceptIdentity(parts[1], parts[2])) {
                        listener.onError("Table's key does not match its address");
                        return;
                    }
                    peerName = sanitizeName(parts[3]);
                    String start = readLine();
                    if (start == null || !start.startsWith("START|")) {
                        listener.onError("Table did not start");
                        return;
                    }
                    expectedPly = 0;   // the guest answers the host's first move
                    socket.setSoTimeout(0);
                    listener.onStatus("Joined the table");
                    listener.onTableReady(peerName, peerAddress, false);
                    readLoop();
                } catch (IOException e) {
                    if (!closed) {
                        listener.onError("Could not join: " + describe(e));
                    }
                }
            }
        }, "litedoge-table-guest");
        thread.setDaemon(true);
        thread.start();
    }

    /** Sends this side's move, signed over the table code and the half-move number. */
    public void sendMove(int ply, String uci) {
        if (socket == null || closed || closing) {
            return;
        }
        String message = signatureMessage(tableCode, ply, uci);
        byte[] signature = Secp256k1.sign(Hashes.sha256(utf8(message)), key.getPrivateKey());
        send("MOVE|" + ply + "|" + uci + "|" + Hashes.hex(signature));
    }

    /**
     * Shares this side's half of the result. Both phones do this, so both end up holding the same
     * record, signed by the two keys that played the game.
     */
    public void reportResult(String result, String ending, int plies) {
        if (closed || closing || !Matches.resultOk(result) || !Matches.endingOk(ending)
                || plies < 0) {
            return;
        }
        byte[] peer = peerPub;
        if (peer == null || peerAddress.length() == 0) {
            return;
        }
        String whiteAddr = host ? ourAddress : peerAddress;
        String blackAddr = host ? peerAddress : ourAddress;
        String message = Matches.message(tableCode, whiteAddr, blackAddr, result, ending, plies);
        String signature = Matches.sign(key, message);
        if (signature == null) {
            return;
        }
        myResultMessage = message;
        myResultSig = signature;
        send("RESULT|" + tableCode + "|" + whiteAddr + "|" + blackAddr + "|" + result + "|"
                + ending + "|" + plies + "|" + ourAddress + "|" + signature);
        assemble();
    }

    /** How this table reaches the other phone, for the status line. */
    public String transport() {
        return "direct link · port " + DEFAULT_PORT;
    }

    public void resign() {
        if (closed || closing) {
            return;
        }
        // Queued, so this is safe to call from the UI thread; close() drains the queue before
        // it drops the socket, which is what makes the resign (or a mating move) arrive.
        send("RESIGN");
    }

    /** Severs the table once anything already queued has gone out. Safe to call more than once. */
    public void close() {
        if (closing || closed) {
            return;
        }
        closing = true;
        final Socket toClose = socket;
        final ServerSocket serverToClose = server;
        Thread closer = new Thread(new Runnable() {
            public void run() {
                long deadline = System.currentTimeMillis() + 600L;
                while (!outbox.isEmpty() && System.currentTimeMillis() < deadline
                        && toClose != null) {
                    try {
                        Thread.sleep(20L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
                closed = true;
                outbox.clear();
                closeQuietly(serverToClose);
                closeQuietly(toClose);
                server = null;
                socket = null;
            }
        }, "litedoge-table-closer");
        closer.setDaemon(true);
        closer.start();
    }

    // ------------------------------------------------------------ reading

    private void readLoop() {
        try {
            socket.setSoTimeout(0);
            while (!closed) {
                String line = readLine();
                if (line == null) {
                    break;
                }
                if (line.length() == 0) {
                    continue;
                }
                String[] parts = split(line);
                if (parts == null) {
                    continue;
                }
                if ("MOVE".equals(parts[0]) && parts.length == 4) {
                    acceptMove(parts[1], parts[2], parts[3]);
                } else if ("RESULT".equals(parts[0])) {
                    acceptResult(parts);
                } else if ("RESIGN".equals(parts[0])) {
                    listener.onRemoteResign();
                } else if ("BYE".equals(parts[0])) {
                    break;
                }
            }
        } catch (IOException e) {
            if (!closed) {
                listener.onError("Table disconnected: " + describe(e));
            }
        } finally {
            if (!closed) {
                listener.onRemoteLeft();
            }
            close();
        }
    }

    private void acceptMove(String plyText, String uci, String signatureHex) {
        int ply;
        try {
            ply = Integer.parseInt(plyText.trim());
        } catch (NumberFormatException e) {
            listener.onError("Opponent sent a move without a number");
            return;
        }
        if (ply != expectedPly) {
            listener.onError("Opponent's move arrived out of turn (expected " + expectedPly
                    + ", got " + ply + ")");
            return;
        }
        if (Chess.parseUci(uci) < 0) {
            listener.onError("Opponent sent a move the board cannot read");
            return;
        }
        if (peerPub == null || !verify(ply, uci, signatureHex)) {
            listener.onError("Opponent's move is not signed by the address at the table");
            return;
        }
        expectedPly += 2;
        listener.onRemoteMove(uci, ply);
    }

    /** The opponent's half of the result: checked against the key at the table, then paired. */
    private void acceptResult(String[] parts) {
        if (parts.length != 9 || peerPub == null) {
            return;
        }
        String room = parts[1];
        if (!tableCode.equals(room)) {
            return;
        }
        String whiteAddr = parts[2];
        String blackAddr = parts[3];
        if (!whiteAddr.equals(ourAddress) && !whiteAddr.equals(peerAddress)) {
            return;
        }
        if (!blackAddr.equals(ourAddress) && !blackAddr.equals(peerAddress)) {
            return;
        }
        if (whiteAddr.equals(blackAddr)) {
            return;
        }
        String result = parts[4];
        String ending = parts[5];
        if (!Matches.resultOk(result) || !Matches.endingOk(ending)) {
            return;
        }
        int plies;
        try {
            plies = Integer.parseInt(parts[6].trim());
        } catch (NumberFormatException e) {
            return;
        }
        if (plies < 0 || plies > Matches.MAX_PLIES || !peerAddress.equals(parts[7])) {
            return;
        }
        String message = Matches.message(room, whiteAddr, blackAddr, result, ending, plies);
        try {
            byte[] signature = Hashes.fromHex(parts[8]);
            if (!Secp256k1.verify(Hashes.sha256(utf8(message)), signature, peerPub)) {
                listener.onError("A result arrived that was not signed by the address at the table");
                return;
            }
        } catch (RuntimeException e) {
            return;
        }
        peerResultMessage = message;
        peerResultSig = parts[8];
        assemble();
    }

    /** Both halves agree, so this game is rated. */
    private void assemble() {
        String mine = myResultMessage;
        String theirs = peerResultMessage;
        byte[] peer = peerPub;
        if (mine == null || theirs == null || !mine.equals(theirs) || tableResult != null
                || peer == null) {
            return;
        }
        String[] bits = mine.split("\\|", -1);
        if (bits.length != 7) {
            return;
        }
        int plies;
        try {
            plies = Integer.parseInt(bits[6]);
        } catch (NumberFormatException e) {
            return;
        }
        String peerPubHex = Hashes.hex(peer);
        String whitePub = host ? Hashes.hex(ourPub) : peerPubHex;
        String blackPub = host ? peerPubHex : Hashes.hex(ourPub);
        String whiteSig = host ? myResultSig : peerResultSig;
        String blackSig = host ? peerResultSig : myResultSig;
        Matches.Match match = Matches.build(bits[1], bits[2], whitePub, bits[3], blackPub,
                bits[4], bits[5], plies, whiteSig, blackSig);
        if (match == null) {
            listener.onError("The two result halves did not add up — the game was not rated");
            return;
        }
        tableResult = match;
        listener.onMatchRecord(match);
    }

    private boolean verify(int ply, String uci, String signatureHex) {
        try {
            byte[] signature = Hashes.fromHex(signatureHex);
            byte[] hash = Hashes.sha256(utf8(signatureMessage(tableCode, ply, uci)));
            return Secp256k1.verify(hash, signature, peerPub);
        } catch (RuntimeException e) {
            return false;
        }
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
            peerPub = pub;
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void reject(String reason) {
        // Called on the host thread during the handshake, so write straight through: the queued
        // writer may not get a turn before the socket closes.
        sendNow("BAD|" + reason);
        if (!closed) {
            listener.onError(reason);
        }
        close();
    }

    // ------------------------------------------------------------ plumbing

    private void attach(Socket s, int timeoutMillis) throws IOException {
        s.setSoTimeout(timeoutMillis);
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

    /** Direct write, for handshake code that already runs on a background thread. */
    private void sendNow(String line) {
        synchronized (writeLock) {
            if (out != null && !closed) {
                out.println(line);
                out.flush();
            }
        }
    }

    /** Queues a line for the writer thread; never touches the socket on the caller's thread. */
    private void send(String line) {
        if (closed || closing) {
            return;
        }
        outbox.offer(line);
    }

    private static String[] split(String line) {
        if (line == null) {
            return null;
        }
        return line.split("\\|", -1);
    }

    private static String signatureMessage(String code, int ply, String uci) {
        return "LDGCHESS" + PROTOCOL + "|" + code + "|" + ply + "|" + uci;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(UTF8);
    }

    public static String sanitizeName(String text) {
        if (text == null) {
            return "?";
        }
        String cleaned = text.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        if (cleaned.length() == 0) {
            return "?";
        }
        return cleaned.length() > 24 ? cleaned.substring(0, 24) : cleaned;
    }

    public static String sanitizeCode(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String upper = text.trim().toUpperCase(java.util.Locale.US);
        for (int i = 0; i < upper.length() && sb.length() < 8; i++) {
            char c = upper.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** The invite a host shares: address:port:code. */
    public static String invite(String host, int port, String code) {
        return host + ":" + port + ":" + code;
    }

    /** Reads back an invite pasted from a chat. Returns {host, port, code} or null. */
    public static String[] parseInvite(String text) {
        if (text == null) {
            return null;
        }
        String cleaned = text.trim();
        int space = cleaned.indexOf(' ');
        if (space > 0 && cleaned.substring(0, space).indexOf(':') < 0) {
            cleaned = cleaned.substring(space + 1).trim();
        }
        String[] parts = cleaned.split(":");
        if (parts.length < 3) {
            return null;
        }
        String code = sanitizeCode(parts[parts.length - 1]);
        String portText = parts[parts.length - 2].trim();
        StringBuilder hostPart = new StringBuilder(parts[0].trim());
        for (int i = 1; i < parts.length - 2; i++) {
            hostPart.append(':').append(parts[i].trim());
        }
        if (code.length() < 4 || hostPart.length() == 0) {
            return null;
        }
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            return null;
        }
        if (port < 1024 || port > 65535) {
            return null;
        }
        return new String[]{hostPart.toString(), String.valueOf(port), code};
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
            // nothing useful to do while tearing a table down
        }
    }
}
