import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import info.litedoge.wallet.arcade.BoardRelay;
import info.litedoge.wallet.arcade.Boards;
import info.litedoge.wallet.arcade.Hub;
import info.litedoge.wallet.arcade.Matches;
import info.litedoge.wallet.arcade.Matchmaker;
import info.litedoge.wallet.arcade.RelayLink;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;
import info.litedoge.wallet.net.Mqtt;

/**
 * Exercises the worldwide path on a desktop JVM.
 *
 * <p>A loopback MQTT broker stands in for the public relay: it speaks real MQTT 3.1.1, keeps
 * retained messages and forwards wildcard subscriptions, so the client, the topic layout, the
 * pairing rule and the board snapshots are all tested for real. What this cannot show is how a
 * particular public broker behaves — that needs a phone on the internet.
 */
public final class RelayTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        FakeBroker broker = new FakeBroker();
        broker.start();
        int port = broker.port();
        String host = "127.0.0.1";
        System.out.println("loopback broker on " + host + ":" + port);

        // ---------------------------------------------------------------- pairing
        LdogeKey k1 = LdogeKey.generate(true);
        LdogeKey k2 = LdogeKey.generate(true);
        Recorder r1 = new Recorder();
        Recorder r2 = new Recorder();
        Matchmaker m1 = new Matchmaker(k1, "Shibe 1111", Matchmaker.GAME_CHESS, 1200, r1);
        Matchmaker m2 = new Matchmaker(k2, "Corgi 2222", Matchmaker.GAME_CHESS, 1200, r2);
        m1.find(host, port, false);
        m2.find(host, port, false);

        check("both phones pair up", r1.latch.await(25, TimeUnit.SECONDS)
                && r2.latch.await(25, TimeUnit.SECONDS));
        check("the two sides take opposite colours", r1.white != r2.white);
        Recorder white = r1.white ? r1 : r2;
        Recorder black = r1.white ? r2 : r1;
        LdogeKey whiteKey = r1.white ? k1 : k2;
        LdogeKey blackKey = r1.white ? k2 : k1;
        Matchmaker whiteMatch = r1.white ? m1 : m2;
        Matchmaker blackMatch = r1.white ? m2 : m1;

        check("the host sits on the lower room code",
                whiteMatch.room().compareTo(blackMatch.room()) < 0);
        check("each side learned the other's address",
                white.peerAddress.equals(blackKey.getAddress())
                        && black.peerAddress.equals(whiteKey.getAddress()));

        // ---------------------------------------------------------------- a move each way
        whiteMatch.move(0, "e2e4");
        check("white's move reaches black", black.awaitMove("e2e4", 0, 10000));
        blackMatch.move(1, "e7e5");
        check("black's move reaches white", white.awaitMove("e7e5", 1, 10000));

        // ---------------------------------------------------------------- forged move
        Publisher forge = new Publisher(host, port);
        forge.awaitUp(8000);
        String pairTopic = Hub.pair(whiteMatch.room());
        LdogeKey intruder = LdogeKey.generate(true);
        String forgedSignature = sign(intruder, "LDGMTCH1|" + whiteMatch.room() + "|2|g1f3");
        forge.publish(pairTopic, "MOVE|2|g1f3|" + forgedSignature);
        Thread.sleep(1200L);
        check("a move signed by a stranger is refused", !black.sawMove("g1f3"));
        check("the refusal is reported", black.sawError());

        whiteMatch.move(2, "g1f3");
        check("a properly signed move still lands after a forgery", black.awaitMove("g1f3", 2, 8000));

        // ---------------------------------------------------------------- dual-signed result
        whiteMatch.reportResult(Matches.WHITE_WIN, "resign", 3);
        blackMatch.reportResult(Matches.WHITE_WIN, "resign", 3);
        check("both phones end up holding the result",
                white.rated.await(12, TimeUnit.SECONDS)
                        && black.rated.await(12, TimeUnit.SECONDS));
        check("the two halves agree on every field",
                white.record != null && black.record != null
                        && white.record.whiteSig.equals(black.record.whiteSig)
                        && white.record.blackSig.equals(black.record.blackSig));
        check("the assembled record verifies on both phones",
                Matches.verify(white.record) && Matches.verify(black.record));
        check("the record names both addresses",
                white.record.white.equals(whiteKey.getAddress())
                        && white.record.black.equals(blackKey.getAddress()));

        // ---------------------------------------------------------------- resign
        blackMatch.resign();
        check("a signed resign arrives", white.awaitResign(8000));
        check("white did not see the resign as a lost connection",
                !white.sawErrorOtherThanRelay());

        // ---------------------------------------------------------------- adverts and strength
        String ad = Matchmaker.adFrame(k1, "Shibe 1111", Matchmaker.GAME_CHESS, "0a0b0c0d",
                System.currentTimeMillis() / 1000L, 1240, 120);
        Matchmaker.Ad seen = Matchmaker.ad(ad, Matchmaker.GAME_CHESS);
        check("an advert round-trips", seen != null, true);
        check("the advert carries a rating", seen.rating, 1240);
        check("the advert carries its window", seen.window, 120);
        // AD2|game|room|time|name|rating|window|address|pub|sig
        String[] parts = ad.split("\\|", -1);
        String forgedAd = "AD2|CHESS|0a0b0c0d|" + parts[3] + "|Mallory|" + parts[5] + "|"
                + parts[6] + "|" + k1.getAddress() + "|" + parts[8] + "|" + parts[9];
        check("a renamed advert is refused", Matchmaker.ad(forgedAd, Matchmaker.GAME_CHESS), null);
        String reRated = "AD2|CHESS|0a0b0c0d|" + parts[3] + "|" + parts[4] + "|1900|"
                + parts[6] + "|" + parts[7] + "|" + parts[8] + "|" + parts[9];
        check("a re-rated advert is refused", Matchmaker.ad(reRated, Matchmaker.GAME_CHESS), null);
        check("an advert for another game is ignored", Matchmaker.ad(ad, "RUN"), null);

        check("the window starts narrow", Matchmaker.window(0L), 120);
        check("the window widens while waiting", Matchmaker.window(60000L), 280);
        check("the window has a ceiling", Matchmaker.window(600000L), 500);
        check("equal players pair at once", Matchmaker.nearby(1200, 0L, 1200, 120), true);
        check("a 200-point gap is too wide at first",
                Matchmaker.nearby(1200, 0L, 1400, 400), false);
        check("the same gap pairs after a wait",
                Matchmaker.nearby(1200, 60000L, 1400, 400), true);
        check("an absurd advertised window is not trusted",
                Matchmaker.nearby(1200, 0L, 3000, 9999), false);

        m1.close();
        m2.close();
        forge.close();

        // A 2000-rated phone and a 1200-rated one must not sit down while both windows are narrow.
        LdogeKey strongKey = LdogeKey.generate(true);
        LdogeKey weakKey = LdogeKey.generate(true);
        Recorder strongRec = new Recorder();
        Recorder weakRec = new Recorder();
        Matchmaker strong = new Matchmaker(strongKey, "Shibe 9999", Matchmaker.GAME_CHESS, 2000,
                strongRec);
        Matchmaker weak = new Matchmaker(weakKey, "Corgi 0000", Matchmaker.GAME_CHESS, 1200,
                weakRec);
        strong.find(host, port, false);
        weak.find(host, port, false);
        Thread.sleep(12000L);
        check("a wide rating gap is not paired at once",
                strongRec.latch.getCount() == 1 && weakRec.latch.getCount() == 1, true);
        strong.close();
        weak.close();

        // ---------------------------------------------------------------- board relay
        RecorderBoard b1 = new RecorderBoard();
        RecorderBoard b2 = new RecorderBoard();
        long now = System.currentTimeMillis() / 1000L;
        LdogeKey k3 = LdogeKey.generate(true);
        List<Boards.Entry> mine = new ArrayList<Boards.Entry>();
        mine.add(Boards.sign(k1, Boards.RUN, "Shibe 1111", 4200, "MEADOW 3-2", now));
        mine.add(Boards.sign(k3, Boards.RUN, "Corgi 3333", 8800, "LEVEL SKY", now));
        BoardRelay relay1 = new BoardRelay(k1, b1);
        relay1.open(host, port, false, mine, new ArrayList<Matches.Match>());
        Thread.sleep(1200L);
        BoardRelay relay2 = new BoardRelay(k2, b2);
        relay2.open(host, port, false, new ArrayList<Boards.Entry>(),
                new ArrayList<Matches.Match>());

        List<Boards.Entry> received = b2.awaitEntries(12000);
        check("a board snapshot crosses the relay", received != null && received.size() == 2);
        check("every replayed entry still verifies", allVerify(received));
        check("the snapshot kept both players", received != null && received.size() == 2, true);

        BoardRelay b1Relay = relay1;
        List<Boards.Entry> after = b2.awaitEntries(4000);
        check("a snapshot is delivered once per subscribe", after == null || after.size() == 0);
        b1Relay.close();
        relay2.close();

        // ---------------------------------------------------------------- broker fallback
        section("broker fallback");
        check("the default host gets the whole public list",
                Hub.plan(Hub.DEFAULT_HOST, Hub.DEFAULT_PORT).length, Hub.PUBLIC_RELAYS.length);
        check("the requested broker is tried first",
                Hub.plan(Hub.DEFAULT_HOST, Hub.DEFAULT_PORT)[0].host, Hub.DEFAULT_HOST);
        check("a private broker is used alone", Hub.plan("broker.example.net", 1883).length, 1);
        check("a private broker keeps its own port",
                Hub.plan("broker.example.net", 1883)[0].port, 1883);

        int deadPort = closedPort();
        RelayProbe probe = new RelayProbe();
        RelayLink fallback = new RelayLink(probe, new Hub.Broker[]{
                new Hub.Broker("127.0.0.1", deadPort), new Hub.Broker(host, port)});
        fallback.start();
        check("a dead broker does not stop the session",
                probe.up.await(25, TimeUnit.SECONDS), true);
        check("the session lands on the next broker", probe.label, host + ":" + port);
        check("both brokers were tried", probe.tried.size(), 2);
        check("the dead one is named in the status", probe.tried.get(0).startsWith("127.0.0.1:"),
                true);
        fallback.stop();

        // ---------------------------------------------------------------- results and ratings
        section("dual-signed results");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey corgi = LdogeKey.generate(true);
        String shibePub = Hashes.hex(shibe.getPublicKey());
        String corgiPub = Hashes.hex(corgi.getPublicKey());
        String sentence = Matches.message("a1b2c3d4", shibe.getAddress(), corgi.getAddress(),
                Matches.WHITE_WIN, "mate", 41);
        String shibeSig = Matches.sign(shibe, sentence);
        String corgiSig = Matches.sign(corgi, sentence);
        Matches.Match game = Matches.build("a1b2c3d4", shibe.getAddress(), shibePub,
                corgi.getAddress(), corgiPub, Matches.WHITE_WIN, "mate", 41, shibeSig, corgiSig);
        check("two signatures make a record", game != null, true);
        check("the record verifies", Matches.verify(game), true);
        check("one signature alone is not a record", Matches.build("a1b2c3d4", shibe.getAddress(),
                shibePub, corgi.getAddress(), corgiPub, Matches.WHITE_WIN, "mate", 41,
                shibeSig, shibeSig), null);
        check("a re-scored record is refused", Matches.build("a1b2c3d4", shibe.getAddress(),
                shibePub, corgi.getAddress(), corgiPub, Matches.BLACK_WIN, "mate", 41,
                shibeSig, corgiSig), null);
        check("a re-attributed record is refused", Matches.build("a1b2c3d4", corgi.getAddress(),
                corgiPub, shibe.getAddress(), shibePub, Matches.WHITE_WIN, "mate", 41,
                shibeSig, corgiSig), null);

        Matches.Match read = Matches.parse(game.line());
        check("a record round-trips over the wire", read != null && read.whiteSig.equals(shibeSig)
                && read.blackSig.equals(corgiSig) && read.plies == 41);
        check("the same record merges to one",
                Matches.merge(Collections.singletonList(game),
                        Collections.singletonList(read)).size(), 1);
        Matches.Match tampered = Matches.parse(game.line().replace("|1-0|", "|0-1|"));
        check("a tampered line still parses", tampered != null, true);
        check("a tampered line is dropped by the merge",
                Matches.merge(null, Collections.singletonList(tampered)).size(), 0);

        List<Matches.Standing> table = Matches.standings(Collections.singletonList(game));
        check("both players are rated", table.size(), 2);
        check("the winner gains", table.get(0).rating, 1216);
        check("the winner is on top", table.get(0).address, shibe.getAddress());
        check("the loser drops", table.get(1).rating, 1184);
        check("the record is counted", table.get(0).games, 1);
        check("the record reads W0 D0 L1 for the loser", table.get(1).wins
                + table.get(1).draws + table.get(1).losses, 1);
        check("the loser lost it", table.get(1).losses, 1);
        check("an outsider has no rating",
                Matches.standingFor(Collections.singletonList(game),
                        LdogeKey.generate(true).getAddress()), null);

        LdogeKey doge = LdogeKey.generate(true);
        LdogeKey grump = LdogeKey.generate(true);
        String drawSentence = Matches.message("beef0001", doge.getAddress(), grump.getAddress(),
                Matches.DRAW, "stalemate", 60);
        Matches.Match draw = Matches.build("beef0001", doge.getAddress(),
                Hashes.hex(doge.getPublicKey()), grump.getAddress(),
                Hashes.hex(grump.getPublicKey()), Matches.DRAW, "stalemate", 60,
                Matches.sign(doge, drawSentence), Matches.sign(grump, drawSentence));
        List<Matches.Standing> drawn = Matches.standings(Collections.singletonList(draw));
        check("a draw leaves both at the base rating",
                drawn.get(0).rating == 1200 && drawn.get(1).rating == 1200, true);
        check("a draw counts for both", drawn.get(0).draws == 1 && drawn.get(1).draws == 1, true);

        System.out.println();
        System.out.println(passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) {
            System.out.println("FAILED " + failed);
            System.exit(1);
        }
        broker.stop();
        System.exit(0);
    }

    // ---------------------------------------------------------------- helpers

    private static boolean allVerify(List<Boards.Entry> entries) {
        if (entries == null) {
            return false;
        }
        for (int i = 0; i < entries.size(); i++) {
            if (!Boards.verify(entries.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static String sign(LdogeKey key, String message) {
        byte[] signature = Secp256k1.sign(
                Hashes.sha256(message.getBytes(Charset.forName("UTF-8"))), key.getPrivateKey());
        return Hashes.hex(signature);
    }

    private static void section(String name) {
        System.out.println();
        System.out.println("== " + name);
    }

    private static void check(String name, Object actual, Object expected) {
        boolean ok;
        if (actual instanceof Number && expected instanceof Number) {
            ok = ((Number) actual).longValue() == ((Number) expected).longValue();
        } else {
            ok = expected == null ? actual == null : expected.equals(actual);
        }
        check(name, ok);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  ok   " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name);
        }
    }

    // ---------------------------------------------------------------- recorders

    static final class Recorder implements Matchmaker.Listener {
        final CountDownLatch latch = new CountDownLatch(1);
        final List<String> moves = Collections.synchronizedList(new ArrayList<String>());
        final List<String> errors = Collections.synchronizedList(new ArrayList<String>());
        final CountDownLatch resign = new CountDownLatch(1);
        volatile boolean white;
        volatile String peerAddress = "";
        volatile String peerName = "";

        public void onStatus(String text) {
        }

        public void onFound(String name, String address, boolean youAreWhite) {
            white = youAreWhite;
            peerName = name;
            peerAddress = address;
            latch.countDown();
        }

        public void onMove(String uci, int ply) {
            moves.add(ply + ":" + uci);
        }

        public void onResign() {
            resign.countDown();
        }

        public void onLeft() {
        }

        public void onError(String text) {
            errors.add(text);
        }

        final CountDownLatch rated = new CountDownLatch(1);
        volatile Matches.Match record;

        public void onMatchRecord(Matches.Match match) {
            record = match;
            rated.countDown();
        }

        boolean awaitMove(String uci, int ply, long millis) throws InterruptedException {
            long deadline = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < deadline) {
                if (sawMove(uci, ply)) {
                    return true;
                }
                Thread.sleep(50L);
            }
            return false;
        }

        boolean sawMove(String uci) {
            return sawMove(uci, -1);
        }

        boolean sawMove(String uci, int ply) {
            synchronized (moves) {
                for (int i = 0; i < moves.size(); i++) {
                    String entry = moves.get(i);
                    String wanted = ply < 0 ? ":" + uci : ply + ":" + uci;
                    if (entry.endsWith(wanted)) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean sawError() {
            return errors.size() > 0;
        }

        boolean sawErrorOtherThanRelay() {
            synchronized (errors) {
                for (int i = 0; i < errors.size(); i++) {
                    if (!errors.get(i).toLowerCase().contains("signed")) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean awaitResign(long millis) throws InterruptedException {
            return resign.await(millis, TimeUnit.MILLISECONDS);
        }
    }

    static final class RecorderBoard implements BoardRelay.Listener {
        final List<List<Boards.Entry>> rounds =
                Collections.synchronizedList(new ArrayList<List<Boards.Entry>>());

        public void onStatus(String text) {
        }

        public void onEntries(List<Boards.Entry> entries) {
            rounds.add(new ArrayList<Boards.Entry>(entries));
        }

        public void onMatches(List<Matches.Match> matches) {
        }

        public void onError(String text) {
        }

        List<Boards.Entry> awaitEntries(long millis) throws InterruptedException {
            long deadline = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < deadline) {
                synchronized (rounds) {
                    if (!rounds.isEmpty()) {
                        return rounds.remove(0);
                    }
                }
                Thread.sleep(50L);
            }
            return null;
        }
    }

    /** Records the fallback walk: which brokers were tried, and which one carried the session. */
    static final class RelayProbe implements RelayLink.Handler {
        final List<String> tried = Collections.synchronizedList(new ArrayList<String>());
        final CountDownLatch up = new CountDownLatch(1);
        volatile String label = "";

        public void onTrying(String label, int attempt, int total) {
            tried.add(label);
        }

        public void onUp(RelayLink link) {
            label = link.label();
            up.countDown();
        }

        public void onMessage(String topic, String payload) {
        }

        public void onDown(String reason) {
        }

        public void onExhausted(String reason) {
        }
    }

    /** A port nothing is listening on, for the dead-broker half of the fallback test. */
    private static int closedPort() throws IOException {
        ServerSocket probe = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        int port = probe.getLocalPort();
        probe.close();
        return port;
    }

    /** A tiny publisher, used to inject frames the way a hostile relay user would. */
    static final class Publisher {
        private final CountDownLatch up = new CountDownLatch(1);
        private final Mqtt mqtt;
        private volatile boolean settled;

        Publisher(String host, int port) {
            mqtt = new Mqtt("test-forge", new Mqtt.Listener() {
                public void onConnected() {
                    up.countDown();
                }

                public void onMessage(String topic, String payload) {
                }

                public void onStopped(String reason) {
                    settled = true;
                }
            });
            mqtt.start(host, port, false);
        }

        void awaitUp(long millis) throws InterruptedException {
            up.await(millis, TimeUnit.MILLISECONDS);
        }

        void publish(String topic, String payload) {
            mqtt.publish(topic, payload, false);
        }

        void close() {
            mqtt.stop();
        }
    }

    // ---------------------------------------------------------------- loopback broker

    /**
     * The smallest broker that behaves like the real thing for this test: it answers CONNECT and
     * SUBSCRIBE, forwards PUBLISH to matching filters, honours the single-level wildcard and keeps
     * retained messages. It is a test double, not part of the app.
     */
    static final class FakeBroker {
        private static final Charset UTF8 = Charset.forName("UTF-8");
        private final ServerSocket server;
        private final List<Client> clients =
                Collections.synchronizedList(new ArrayList<Client>());
        private final Map<String, String> retained = new ConcurrentHashMap<String, String>();
        private final AtomicInteger ids = new AtomicInteger();

        FakeBroker() throws IOException {
            server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        }

        int port() {
            return server.getLocalPort();
        }

        void start() {
            Thread thread = new Thread(new Runnable() {
                public void run() {
                    while (!server.isClosed()) {
                        try {
                            Socket socket = server.accept();
                            Client client = new Client(socket);
                            clients.add(client);
                            client.start();
                        } catch (IOException e) {
                            return;
                        }
                    }
                }
            }, "fake-broker-accept");
            thread.setDaemon(true);
            thread.start();
        }

        void stop() {
            try {
                server.close();
            } catch (IOException ignored) {
                // shutting down
            }
            synchronized (clients) {
                for (int i = 0; i < clients.size(); i++) {
                    clients.get(i).close();
                }
            }
        }

        void broadcast(String topic, String payload) {
            synchronized (clients) {
                for (int i = 0; i < clients.size(); i++) {
                    clients.get(i).offer(topic, payload);
                }
            }
        }

        final class Client {
            private final Socket socket;
            private final List<String> filters = new ArrayList<String>();
            private OutputStream out;

            Client(Socket socket) {
                this.socket = socket;
            }

            void start() {
                Thread thread = new Thread(new Runnable() {
                    public void run() {
                        serve();
                    }
                }, "fake-broker-client-" + ids.incrementAndGet());
                thread.setDaemon(true);
                thread.start();
            }

            void close() {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // shutting down
                }
            }

            private void serve() {
                try {
                    InputStream in = new BufferedInputStream(socket.getInputStream());
                    out = socket.getOutputStream();
                    while (true) {
                        int header = in.read();
                        if (header < 0) {
                            break;
                        }
                        int length = readLength(in);
                        byte[] body = readBody(in, length);
                        int type = (header >> 4) & 0x0F;
                        if (type == 1) {
                            write(new byte[]{0x20, 0x02, 0x00, 0x00});
                        } else if (type == 8) {
                            subscribe(body);
                        } else if (type == 3) {
                            publish(header, body);
                        } else if (type == 12) {
                            write(new byte[]{(byte) 0xD0, 0x00});
                        } else if (type == 14) {
                            break;
                        }
                    }
                } catch (IOException ignored) {
                    // the client went away
                } finally {
                    close();
                }
            }

            private void subscribe(byte[] body) throws IOException {
                if (body.length < 2) {
                    return;
                }
                int pos = 2;
                List<String> added = new ArrayList<String>();
                while (pos + 2 <= body.length) {
                    int topicLength = ((body[pos] & 0xFF) << 8) | (body[pos + 1] & 0xFF);
                    pos += 2;
                    if (pos + topicLength + 1 > body.length) {
                        break;
                    }
                    String filter = new String(body, pos, topicLength, UTF8);
                    pos += topicLength + 1;   // the requested QoS byte
                    added.add(filter);
                }
                synchronized (filters) {
                    filters.addAll(added);
                }
                write(new byte[]{(byte) 0x90, 0x03, body[0], body[1], 0x00});
                // A retained message is what makes a late joiner see boards published earlier.
                for (Map.Entry<String, String> entry : retained.entrySet()) {
                    for (int i = 0; i < added.size(); i++) {
                        if (matches(added.get(i), entry.getKey())) {
                            send(entry.getKey(), entry.getValue());
                        }
                    }
                }
            }

            private void publish(int header, byte[] body) throws IOException {
                if (body.length < 2) {
                    return;
                }
                int topicLength = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
                if (topicLength + 2 > body.length) {
                    return;
                }
                String topic = new String(body, 2, topicLength, UTF8);
                int pos = 2 + topicLength;
                int qos = (header >> 1) & 0x03;
                if (qos > 0) {
                    pos += 2;
                }
                if (pos > body.length) {
                    return;
                }
                String payload = new String(body, pos, body.length - pos, UTF8);
                if ((header & 0x01) != 0) {
                    retained.put(topic, payload);
                }
                broadcast(topic, payload);
            }

            void offer(String topic, String payload) {
                boolean wanted;
                synchronized (filters) {
                    wanted = false;
                    for (int i = 0; i < filters.size(); i++) {
                        if (matches(filters.get(i), topic)) {
                            wanted = true;
                            break;
                        }
                    }
                }
                if (wanted) {
                    try {
                        send(topic, payload);
                    } catch (IOException ignored) {
                        close();
                    }
                }
            }

            private void send(String topic, String payload) throws IOException {
                byte[] topicBytes = topic.getBytes(UTF8);
                byte[] payloadBytes = payload.getBytes(UTF8);
                int remaining = 2 + topicBytes.length + payloadBytes.length;
                byte[] frame = new byte[1 + 4 + remaining];
                int at = 0;
                frame[at++] = 0x30;
                int value = remaining;
                do {
                    int digit = value % 128;
                    value = value / 128;
                    if (value > 0) {
                        digit |= 0x80;
                    }
                    frame[at++] = (byte) digit;
                } while (value > 0);
                frame[at++] = (byte) ((topicBytes.length >> 8) & 0xFF);
                frame[at++] = (byte) (topicBytes.length & 0xFF);
                System.arraycopy(topicBytes, 0, frame, at, topicBytes.length);
                at += topicBytes.length;
                System.arraycopy(payloadBytes, 0, frame, at, payloadBytes.length);
                at += payloadBytes.length;
                byte[] exact = new byte[at];
                System.arraycopy(frame, 0, exact, 0, at);
                write(exact);
            }

            private void write(byte[] bytes) throws IOException {
                synchronized (this) {
                    out.write(bytes);
                    out.flush();
                }
            }
        }

        static boolean matches(String filter, String topic) {
            String[] f = filter.split("/", -1);
            String[] t = topic.split("/", -1);
            for (int i = 0; i < f.length; i++) {
                if ("#".equals(f[i])) {
                    return true;
                }
                if (i >= t.length) {
                    return false;
                }
                if (!"+".equals(f[i]) && !f[i].equals(t[i])) {
                    return false;
                }
            }
            return f.length == t.length;
        }

        private static int readLength(InputStream in) throws IOException {
            int value = 0;
            int multiplier = 1;
            for (int i = 0; i < 4; i++) {
                int digit = in.read();
                if (digit < 0) {
                    throw new IOException("closed");
                }
                value += (digit & 0x7F) * multiplier;
                if ((digit & 0x80) == 0) {
                    return value;
                }
                multiplier *= 128;
            }
            throw new IOException("bad length");
        }

        private static byte[] readBody(InputStream in, int length) throws IOException {
            byte[] body = new byte[length];
            int read = 0;
            while (read < length) {
                int n = in.read(body, read, length - read);
                if (n < 0) {
                    throw new IOException("closed");
                }
                read += n;
            }
            return body;
        }
    }
}
