package info.litedoge.wallet.arcade;

import java.security.SecureRandom;
import java.util.Locale;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;

/**
 * Worldwide matchmaking over public relays.
 *
 * <p>Both players connect out to the same MQTT broker, so no port forwarding and no fixed address
 * is needed — that is what makes this work across networks instead of only across a room. Each
 * phone posts a signed "looking for a game" advert on the game's lobby topic. Two adverts pair
 * without either side having to coordinate: the lower room code hosts and plays white, the other
 * asks to sit down, and every frame after that is signed with the wallet key over the room code.
 *
 * <p>One broker is a single point of failure, so {@link RelayLink} walks a short list of public
 * brokers until one answers and the status line names the one that did.
 *
 * <p>When the game ends both players sign the same result sentence and swap halves; a result with
 * two signatures becomes a rated game ({@link Matches}). A player who does not hold the same view
 * of the game simply never produces a record, so nothing false is rated.
 *
 * <p>The relay is untrusted. A forged advert fails its signature, a doctored move fails its
 * signature or its half-move number, and a resign or a result is signed too, because anyone on a
 * public broker can publish to any topic.
 */
public final class Matchmaker {

    public static final String GAME_CHESS = "CHESS";

    public static final int IDLE = 0;
    public static final int SEARCHING = 1;
    public static final int JOINING = 2;
    public static final int PLAYING = 3;
    public static final int DONE = 4;

    private static final String DOMAIN_AD = "LDGAD2";
    private static final String DOMAIN_JOIN = "LDGJOIN2";
    private static final String DOMAIN_MATCH = "LDGMTCH1";

    private static final long AD_EVERY_MS = 6000L;
    private static final long RETRY_MS = 3000L;
    private static final long JOIN_GIVE_UP_MS = 16000L;
    private static final long SEARCH_GIVE_UP_MS = 150000L;
    private static final long CLOCK_SKEW_S = 600L;

    /** The first ± gap a phone will accept, and how it opens up while it waits. */
    private static final int WINDOW_START = 120;
    private static final long WINDOW_STEP_MS = 15000L;
    private static final int WINDOW_STEP = 40;
    private static final int WINDOW_MAX = 500;

    public interface Listener {
        void onStatus(String text);

        /** Paired: {@code youAreWhite} tells the caller which side of the board it owns. */
        void onFound(String name, String address, boolean youAreWhite);

        void onMove(String uci, int ply);

        void onResign();

        void onLeft();

        void onError(String text);

        /** Both phones signed this game's result, so it is rated. */
        void onMatchRecord(Matches.Match match);
    }

    /** One advert seen on the lobby topic, already signature-checked. */
    public static final class Ad {
        public final String game;
        public final String room;
        public final long time;
        public final String name;
        public final String address;
        /** A matching hint, signed by its owner but never trusted as a rating. */
        public final int rating;
        /** The ± gap the advertiser will accept right now. */
        public final int window;

        Ad(String game, String room, long time, String name, String address, int rating,
           int window) {
            this.game = game;
            this.room = room;
            this.time = time;
            this.name = name;
            this.address = address;
            this.rating = rating;
            this.window = window;
        }
    }

    private final LdogeKey key;
    private final String name;
    private final String game;
    private final int rating;
    private final Listener listener;
    private final String address;
    private final String pub;
    private final SecureRandom random = new SecureRandom();
    private final Object lock = new Object();

    private volatile RelayLink relay;
    private volatile int state = IDLE;
    private volatile String room = "";
    private volatile String peerRoom;
    private volatile String peerAddress = "";
    private volatile String peerName = "?";
    private volatile byte[] peerPub;
    private volatile int expectedPly;
    private volatile boolean white = true;
    private volatile long searchStartedAt;
    private volatile long joinSentAt;
    private volatile long lastAdAt;
    private volatile Thread timer;

    private volatile boolean resultSent;
    private volatile String myResultMessage;
    private volatile String myResultSig;
    private volatile String peerResultMessage;
    private volatile String peerResultSig;
    private volatile Matches.Match tableResult;

    public Matchmaker(LdogeKey key, String playerName, String game, int rating,
                      Listener listener) {
        this.key = key;
        this.name = cleanName(playerName);
        this.game = game == null ? GAME_CHESS : game;
        this.rating = rating < 100 || rating > 9999 ? Matches.BASE_RATING : rating;
        this.listener = listener;
        this.address = key.getAddress();
        this.pub = Hashes.hex(key.getPublicKey());
    }

    public int state() {
        return state;
    }

    public String peerAddress() {
        return peerAddress;
    }

    /** The public broker carrying this game, or "" while dialling. */
    public String relayLabel() {
        RelayLink link = relay;
        return link == null ? "" : link.label();
    }

    /** Starts (or restarts) the search. Safe to call from the UI thread. */
    public void find(final String host, final int port, final boolean tls) {
        close();
        room = randomHex(8);
        state = SEARCHING;
        searchStartedAt = System.currentTimeMillis();
        lastAdAt = 0L;
        peerRoom = null;
        peerAddress = "";
        peerName = "?";
        peerPub = null;
        resultSent = false;
        myResultMessage = null;
        myResultSig = null;
        peerResultMessage = null;
        peerResultSig = null;
        tableResult = null;

        // tls is decided by the port (Hub.tls); the public brokers all use 8883.
        final RelayLink link = new RelayLink(new RelayLink.Handler() {
            public void onTrying(String label, int attempt, int total) {
                listener.onStatus(total > 1
                        ? "Reaching relay " + attempt + "/" + total + " · " + label
                        : "Reaching the relay " + label + " …");
            }

            public void onUp(RelayLink up) {
                listener.onStatus("On " + up.label() + " — advertising near " + rating
                        + " (±" + window(0L) + ")");
                advertise(up);
            }

            public void onMessage(String topic, String payload) {
                handle(topic, payload);
            }

            public void onDown(String reason) {
                if (state == SEARCHING || state == JOINING) {
                    listener.onError("Relay connection ended: " + reason);
                }
            }

            public void onExhausted(String reason) {
                if (state == SEARCHING || state == JOINING) {
                    listener.onError("No public relay answered (" + reason
                            + ") — try again in a moment");
                } else {
                    listener.onError("Relay unreachable: " + reason);
                }
            }
        }, Hub.plan(host, port));
        relay = link;
        link.subscribe(Hub.lobby(game));
        link.subscribe(Hub.pair(room));
        link.start();
        startTimer();
        listener.onStatus("Reaching the relay …");
    }

    /** Leaves the lobby. A game already in progress is closed too. */
    public void close() {
        state = IDLE;
        RelayLink link = relay;
        relay = null;
        if (link != null) {
            link.stop();
        }
    }

    public String room() {
        return room;
    }

    // ------------------------------------------------------------ outgoing

    /** Sends this side's move, signed over the room and the half-move number. */
    public void move(int ply, String uci) {
        RelayLink link = relay;
        if (link == null || state != PLAYING || peerPub == null) {
            return;
        }
        String signature = sign(DOMAIN_MATCH + "|" + tableRoom() + "|" + ply + "|" + uci);
        if (signature == null) {
            return;
        }
        link.publish(Hub.pair(tableRoom()), "MOVE|" + ply + "|" + uci + "|" + signature, false);
    }

    public void resign() {
        RelayLink link = relay;
        if (link == null || state != PLAYING) {
            return;
        }
        String signature = sign(DOMAIN_MATCH + "|resign|" + tableRoom() + "|" + address);
        if (signature == null) {
            return;
        }
        link.publish(Hub.pair(tableRoom()), "RESIGN|" + address + "|" + signature, false);
        state = DONE;
    }

    /**
     * Signs this side's view of the finished game and swaps it for the other side's half. Both
     * phones call this, so both end up holding the same dual-signed record.
     */
    public void reportResult(String result, String ending, int plies) {
        RelayLink link = relay;
        if (link == null || peerPub == null || resultSent || state != PLAYING && state != DONE) {
            return;
        }
        if (!Matches.resultOk(result) || !Matches.endingOk(ending) || plies < 0) {
            return;
        }
        String whiteAddr = white ? address : peerAddress;
        String blackAddr = white ? peerAddress : address;
        if (whiteAddr.length() == 0 || blackAddr.length() == 0) {
            return;
        }
        String sentence = Matches.message(tableRoom(), whiteAddr, blackAddr, result, ending, plies);
        String signature = sign(sentence);
        if (signature == null) {
            return;
        }
        resultSent = true;
        myResultMessage = sentence;
        myResultSig = signature;
        link.publish(Hub.pair(tableRoom()), "RESULT|" + tableRoom() + "|" + whiteAddr + "|"
                + blackAddr + "|" + result + "|" + ending + "|" + plies + "|" + address + "|"
                + signature, false);
        assemble();
    }

    /** Says goodbye so the other side is not left staring at a board that will never move. */
    public void leave() {
        RelayLink link = relay;
        if (link != null && state == PLAYING) {
            link.publish(Hub.pair(tableRoom()), "BYE", false);
        }
        close();
    }

    // ------------------------------------------------------------ incoming

    private void handle(String topic, String payload) {
        if (payload == null) {
            return;
        }
        if (topic != null && topic.equals(Hub.lobby(game))) {
            onAd(payload);
            return;
        }
        String mine = room;
        String theirs = peerRoom;
        if (topic != null && theirs != null && topic.equals(Hub.pair(theirs))) {
            onFrame(payload, true);
            return;
        }
        if (topic != null && mine.length() > 0 && topic.equals(Hub.pair(mine))) {
            onFrame(payload, false);
        }
    }

    private void onAd(String payload) {
        Ad ad = ad(payload, game);
        if (ad == null || ad.address.equals(address)) {
            return;
        }
        if (Math.abs(System.currentTimeMillis() / 1000L - ad.time) > CLOCK_SKEW_S) {
            return;
        }
        lastAdAt = System.currentTimeMillis();
        if (state != SEARCHING) {
            return;
        }
        long waited = Math.max(0L, System.currentTimeMillis() - searchStartedAt);
        if (!nearby(rating, waited, ad.rating, ad.window)) {
            return;   // too far apart for now; both windows widen the longer we wait
        }
        if (room.compareTo(ad.room) > 0) {
            // The other room is lower, so that player hosts. Ask to sit down, and keep asking
            // until a welcome comes back: a QoS 0 relay is allowed to lose a message.
            peerRoom = ad.room;
            peerAddress = ad.address;
            peerName = ad.name;
            state = JOINING;
            joinSentAt = System.currentTimeMillis();
            RelayLink link = relay;
            if (link != null) {
                link.subscribe(Hub.pair(ad.room));
                link.publish(Hub.pair(ad.room), joinFrame(), false);
            }
            listener.onStatus("Opponent found: " + ad.name + " (" + ad.rating
                    + ") — taking a seat");
        }
        // Otherwise this phone hosts and simply waits for their JOIN on its own room topic.
    }

    private void onFrame(String payload, boolean guestSide) {
        String[] parts = payload.split("\\|", -1);
        if (parts.length == 0) {
            return;
        }
        if ("RESULT".equals(parts[0])) {
            // Results arrive after the last move, when the game is already over locally.
            onResult(parts);
        } else if ("JOIN".equals(parts[0])) {
            onJoin(parts);
        } else if ("WELCOME".equals(parts[0])) {
            onWelcome(parts, guestSide);
        } else if ("MOVE".equals(parts[0])) {
            onMove(parts);
        } else if ("RESIGN".equals(parts[0])) {
            onResign(parts);
        } else if ("BYE".equals(parts[0]) && state == PLAYING) {
            state = DONE;
            listener.onLeft();
        }
    }

    private void onJoin(String[] parts) {
        if (parts.length != 7 || !"JOIN".equals(parts[0])) {
            return;
        }
        if (!room.equals(parts[1])) {
            return;
        }
        if (!identity(parts[2], parts[3])) {
            return;
        }
        String guestName = cleanName(parts[4]);
        int guestRating = number(parts[5], 0);
        if (!ratingOk(guestRating)) {
            return;
        }
        String sentence = DOMAIN_JOIN + "|" + parts[1] + "|" + parts[2] + "|" + guestName + "|"
                + guestRating;
        if (!verify(sentence, parts[6], parts[3])) {
            return;
        }
        boolean samePeer = parts[2].equals(peerAddress);
        if (state == PLAYING && !samePeer) {
            return;   // the seat is taken
        }
        // The guest checked our advertised window; this is the same test against our live one.
        long waited = Math.max(0L, System.currentTimeMillis() - searchStartedAt);
        if (!nearby(rating, waited, guestRating, WINDOW_MAX)) {
            return;
        }
        peerAddress = parts[2];
        peerName = guestName;
        peerPub = Hashes.fromHex(parts[3]);
        RelayLink link = relay;
        if (link != null) {
            String signature = sign(joinMessage(room));
            if (signature != null) {
                link.publish(Hub.pair(room), "WELCOME|" + room + "|" + address + "|" + pub
                        + "|" + name + "|" + rating + "|" + signature, false);
            }
        }
        if (state == SEARCHING) {
            white = true;
            expectedPly = 1;   // white moves first, so the reply arrives on half-move 1
            state = PLAYING;
            listener.onStatus("Seated — you play the Shibe Tribe (white) · opponent rated "
                    + guestRating);
            listener.onFound(peerName, peerAddress, true);
        }
    }

    private void onWelcome(String[] parts, boolean guestSide) {
        if (!guestSide || parts.length != 7 || state != JOINING) {
            return;
        }
        if (peerRoom == null || !peerRoom.equals(parts[1])) {
            return;
        }
        if (!identity(parts[2], parts[3])) {
            return;
        }
        String hostName = cleanName(parts[4]);
        int hostRating = number(parts[5], 0);
        if (!ratingOk(hostRating)) {
            return;
        }
        String sentence = DOMAIN_JOIN + "|" + parts[1] + "|" + parts[2] + "|" + hostName + "|"
                + hostRating;
        if (!verify(sentence, parts[6], parts[3])) {
            return;
        }
        peerAddress = parts[2];
        peerName = hostName;
        peerPub = Hashes.fromHex(parts[3]);
        white = false;
        expectedPly = 0;   // white's first move has not been made yet
        state = PLAYING;
        listener.onStatus("Seated — you play the Grump Tribe (black) · opponent rated "
                + hostRating);
        listener.onFound(peerName, peerAddress, false);
    }

    private void onMove(String[] parts) {
        if (state != PLAYING || parts.length != 4) {
            return;
        }
        int ply;
        try {
            ply = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return;
        }
        // Duplicates arrive when a move is repeated on a lossy relay; anything else is suspect.
        if (ply != expectedPly) {
            return;
        }
        byte[] keyBytes = peerPub;
        if (keyBytes == null) {
            return;
        }
        if (!verify(DOMAIN_MATCH + "|" + tableRoom() + "|" + ply + "|" + parts[2], parts[3],
                Hashes.hex(keyBytes))) {
            listener.onError("A move arrived that was not signed by the address at the table");
            return;
        }
        expectedPly += 2;
        listener.onMove(parts[2], ply);
    }

    private void onResign(String[] parts) {
        if (state != PLAYING || parts.length != 3 || peerPub == null) {
            return;
        }
        if (!parts[1].equals(peerAddress)) {
            return;
        }
        if (!verify(DOMAIN_MATCH + "|resign|" + tableRoom() + "|" + parts[1], parts[2],
                Hashes.hex(peerPub))) {
            return;
        }
        state = DONE;
        listener.onResign();
    }

    /** The other half of a result: checked against the opponent's key, then paired with ours. */
    private void onResult(String[] parts) {
        if (parts.length != 9) {
            return;
        }
        byte[] peer = peerPub;
        if (peer == null || peerAddress.length() == 0) {
            return;
        }
        String theirRoom = parts[1];
        if (theirRoom.length() == 0 || !theirRoom.equals(tableRoom())) {
            return;
        }
        String whiteAddr = parts[2];
        String blackAddr = parts[3];
        if (!whiteAddr.equals(address) && !whiteAddr.equals(peerAddress)) {
            return;
        }
        if (!blackAddr.equals(address) && !blackAddr.equals(peerAddress)) {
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
        if (plies < 0 || plies > Matches.MAX_PLIES) {
            return;
        }
        if (!peerAddress.equals(parts[7])) {
            return;
        }
        String sentence = Matches.message(theirRoom, whiteAddr, blackAddr, result, ending, plies);
        if (!verify(sentence, parts[8], Hashes.hex(peer))) {
            listener.onError("A result arrived that was not signed by the address at the table");
            return;
        }
        peerResultMessage = sentence;
        peerResultSig = parts[8];
        assemble();
    }

    /** Both halves are in and say the same thing: keep the record and tell the board. */
    private void assemble() {
        String mine = myResultMessage;
        String theirs = peerResultMessage;
        byte[] peer = peerPub;
        if (mine == null || theirs == null || !mine.equals(theirs) || tableResult != null
                || peer == null || peerAddress.length() == 0) {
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
        String whitePub = white ? pub : peerPubHex;
        String blackPub = white ? peerPubHex : pub;
        String whiteSig = white ? myResultSig : peerResultSig;
        String blackSig = white ? peerResultSig : myResultSig;
        Matches.Match match = Matches.build(bits[1], bits[2], whitePub, bits[3], blackPub,
                bits[4], bits[5], plies, whiteSig, blackSig);
        if (match == null) {
            listener.onError("The two result halves did not add up — the game was not rated");
            return;
        }
        tableResult = match;
        RelayLink link = relay;
        if (link != null) {
            // Retained, so a board that syncs later still sees this game.
            link.publish(Hub.match(bits[1]), match.line(), true);
        }
        listener.onMatchRecord(match);
    }

    // ------------------------------------------------------------ timers

    private void startTimer() {
        Thread thread = new Thread(new Runnable() {
            public void run() {
                while (state == SEARCHING || state == JOINING) {
                    try {
                        Thread.sleep(1000L);
                    } catch (InterruptedException ignored) {
                        return;
                    }
                    long now = System.currentTimeMillis();
                    RelayLink link = relay;
                    if (link == null) {
                        return;
                    }
                    if (state == SEARCHING) {
                        if (now - searchStartedAt > SEARCH_GIVE_UP_MS) {
                            listener.onError("Nobody answered on the relay — try again in a moment");
                            close();
                            return;
                        }
                        if (now - lastAdAt > AD_EVERY_MS) {
                            advertise(link);
                        }
                    } else if (state == JOINING) {
                        if (now - joinSentAt > JOIN_GIVE_UP_MS) {
                            listener.onStatus("That seat went quiet — still looking");
                            state = SEARCHING;
                            peerRoom = null;
                            searchStartedAt = now;
                        } else if (now - joinSentAt > RETRY_MS) {
                            joinSentAt = now;
                            String theirs = peerRoom;
                            if (theirs != null) {
                                link.publish(Hub.pair(theirs), joinFrame(), false);
                            }
                        }
                    }
                }
            }
        }, "litedoge-match-timer");
        thread.setDaemon(true);
        timer = thread;
        thread.start();
    }

    private void advertise(RelayLink link) {
        long now = System.currentTimeMillis();
        lastAdAt = now;
        String line = adFrame(key, name, game, room, now / 1000L, rating,
                window(now - searchStartedAt));
        if (line != null) {
            link.publish(Hub.lobby(game), line, false);
        }
    }

    private String joinFrame() {
        String theirs = peerRoom;
        if (theirs == null) {
            return "";
        }
        String signature = sign(joinMessage(theirs));
        if (signature == null) {
            return "";
        }
        return "JOIN|" + theirs + "|" + address + "|" + pub + "|" + name + "|" + rating + "|"
                + signature;
    }

    /** The sentence either side signs when sitting down, so both know the other's rating hint. */
    private String joinMessage(String roomCode) {
        return DOMAIN_JOIN + "|" + roomCode + "|" + address + "|" + name + "|" + rating;
    }

    private String tableRoom() {
        String theirs = peerRoom;
        return theirs == null ? room : theirs;
    }

    // ------------------------------------------------------------ frames (also used by the test)

    public static String adFrame(LdogeKey key, String name, String game, String room, long time,
                                 int rating, int window) {
        if (key == null || game == null || room == null || time <= 0 || !ratingOk(rating)) {
            return null;
        }
        String clean = cleanName(name);
        int width = clampWindow(window);
        String message = DOMAIN_AD + "|" + game + "|" + room + "|" + time + "|" + clean + "|"
                + rating + "|" + width + "|" + key.getAddress();
        try {
            byte[] signature = Secp256k1.sign(Hashes.sha256(utf8(message)), key.getPrivateKey());
            return "AD2|" + game + "|" + room + "|" + time + "|" + clean + "|" + rating + "|"
                    + width + "|" + key.getAddress() + "|" + Hashes.hex(key.getPublicKey()) + "|"
                    + Hashes.hex(signature);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static Ad ad(String payload, String game) {
        if (payload == null) {
            return null;
        }
        String[] parts = payload.split("\\|", -1);
        if (parts.length != 10 || !"AD2".equals(parts[0])) {
            return null;
        }
        if (game != null && !game.equals(parts[1])) {
            return null;
        }
        String room = parts[2];
        if (!isRoom(room)) {
            return null;
        }
        long time;
        try {
            time = Long.parseLong(parts[3].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (time <= 0) {
            return null;
        }
        String name = cleanName(parts[4]);
        int rating = number(parts[5], 0);
        if (!ratingOk(rating)) {
            return null;
        }
        int window = clampWindow(number(parts[6], 0));
        String address = parts[7];
        String pubHex = parts[8];
        if (!identity(address, pubHex)) {
            return null;
        }
        String message = DOMAIN_AD + "|" + parts[1] + "|" + room + "|" + time + "|" + name + "|"
                + rating + "|" + window + "|" + address;
        if (!verify(message, parts[9], pubHex)) {
            return null;
        }
        return new Ad(parts[1], room, time, name, address, rating, window);
    }

    // ------------------------------------------------------------ strength matching

    /**
     * The ± rating gap this phone accepts after waiting this long. It starts narrow so a good
     * match is likely, and opens up so a quiet lobby still finds a game.
     */
    public static int window(long waitedMs) {
        long steps = waitedMs <= 0L ? 0L : waitedMs / WINDOW_STEP_MS;
        long width = WINDOW_START + steps * WINDOW_STEP;
        return (int) Math.min(width, WINDOW_MAX);
    }

    /**
     * True when both players are close enough right now: the smaller of the two windows wins, so
     * neither side is dragged into a game it did not ask for. The advertised window is capped, so
     * a phone cannot claim a huge one to grab anybody.
     */
    public static boolean nearby(int mine, long waitedMs, int theirs, int theirWindow) {
        int allowed = Math.min(window(waitedMs), clampWindow(theirWindow));
        return Math.abs(mine - theirs) <= allowed;
    }

    private static int clampWindow(int width) {
        if (width < 1) {
            return 1;
        }
        return Math.min(width, WINDOW_MAX);
    }

    private static boolean ratingOk(int rating) {
        return rating >= 100 && rating <= 9999;
    }

    private static int number(String text, int fallback) {
        if (text == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------ crypto helpers

    private String sign(String message) {
        try {
            byte[] signature = Secp256k1.sign(Hashes.sha256(utf8(message)), key.getPrivateKey());
            return Hashes.hex(signature);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean verify(String message, String signatureHex, String pubHex) {
        try {
            byte[] signature = Hashes.fromHex(signatureHex);
            byte[] pub = Hashes.fromHex(pubHex);
            return Secp256k1.verify(Hashes.sha256(utf8(message)), signature, pub);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean identity(String address, String pubHex) {
        try {
            byte[] pub = Hashes.fromHex(pubHex);
            if (pub.length != 33 && pub.length != 65) {
                return false;
            }
            if (Secp256k1.decodePoint(pub) == null) {
                return false;
            }
            String derived = Base58.encodeChecked(Base58.ADDRESS_VERSION, Hashes.hash160(pub));
            return derived.equals(address);
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ misc

    private String randomHex(int digits) {
        StringBuilder sb = new StringBuilder(digits);
        for (int i = 0; i < digits; i++) {
            sb.append(String.format(Locale.US, "%x", random.nextInt(16)));
        }
        return sb.toString();
    }

    private static boolean isRoom(String room) {
        if (room == null || room.length() != 8) {
            return false;
        }
        for (int i = 0; i < room.length(); i++) {
            char c = room.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static String cleanName(String text) {
        String cleaned = Boards.clean(text, 20);
        return cleaned.length() == 0 ? "?" : cleaned;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
    }
}
