package info.litedoge.wallet.arcade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;

/**
 * Results both players signed, and the ratings that fall out of them.
 *
 * <p>An entry on {@link Boards} only proves that an address signed a number. A chess result is
 * different: the two players sign the <em>same</em> sentence about one game — room, white, black,
 * result, how it ended, how many half-moves — with their own keys. A record with both signatures
 * cannot be invented by one player, cannot be re-scored after the fact, and cannot be pinned on
 * somebody who did not sign it. Ratings are computed here, from those records only, in an order
 * every phone can reproduce (sorted by room code), so two phones holding the same records print
 * the same standing.
 *
 * <p>Strengths are Elo: everybody starts at 1200, K is 32 for the first ten rated games and 16
 * after that, and a draw is half a point. Nothing here needs Android.
 */
public final class Matches {

    public static final String WHITE_WIN = "1-0";
    public static final String BLACK_WIN = "0-1";
    public static final String DRAW = "1/2";

    public static final int BASE_RATING = 1200;
    public static final int MAX_PLIES = 600;
    public static final int MAX_MATCHES = 400;

    private static final String DOMAIN = "LDGRES1";
    private static final String WIRE = "LDGM1";
    private static final int MAX_ROOM = 16;
    private static final int MAX_HEX = 200;
    private static final int PROVISIONAL_GAMES = 10;
    private static final int K_PROVISIONAL = 32;
    private static final int K_RATED = 16;

    private static final String[] ENDINGS = {
            "mate", "resign", "stalemate", "fifty", "repetition", "dead", "agreed", "forfeit",
    };

    private Matches() {
    }

    /** One finished game, signed by both players. */
    public static final class Match {
        public final String room;
        public final String white;
        public final String black;
        public final String result;
        public final String ending;
        public final int plies;
        public final String whitePub;
        public final String blackPub;
        public final String whiteSig;
        public final String blackSig;

        Match(String room, String white, String black, String result, String ending, int plies,
              String whitePub, String blackPub, String whiteSig, String blackSig) {
            this.room = room;
            this.white = white;
            this.black = black;
            this.result = result;
            this.ending = ending;
            this.plies = plies;
            this.whitePub = whitePub;
            this.blackPub = blackPub;
            this.whiteSig = whiteSig;
            this.blackSig = blackSig;
        }

        /** One game in one room: the same game recorded twice collapses to one record. */
        public String key() {
            return room + "|" + white + "|" + black;
        }

        public String line() {
            return WIRE + "|" + room + "|" + white + "|" + whitePub + "|" + black + "|" + blackPub
                    + "|" + result + "|" + ending + "|" + plies + "|" + whiteSig + "|" + blackSig;
        }

        public boolean involved(String address) {
            return address != null && (address.equals(white) || address.equals(black));
        }

        /** "W", "L" or "D" from one player's side. */
        public String outcomeFor(String address) {
            if (!involved(address)) {
                return "";
            }
            if (DRAW.equals(result)) {
                return "D";
            }
            boolean whiteWon = WHITE_WIN.equals(result);
            boolean isWhite = address.equals(white);
            return whiteWon == isWhite ? "W" : "L";
        }

        @Override
        public String toString() {
            return white + " vs " + black + " " + result + " (" + ending + ")";
        }
    }

    // ------------------------------------------------------------ signing

    /** The sentence both players sign. Time is left out so the two sides can agree on it. */
    public static String message(String room, String white, String black, String result,
                                 String ending, int plies) {
        return DOMAIN + "|" + room + "|" + white + "|" + black + "|" + result + "|" + ending
                + "|" + plies;
    }

    /** This key's half of a result, or null when it cannot sign. */
    public static String sign(LdogeKey key, String message) {
        if (key == null || message == null) {
            return null;
        }
        try {
            byte[] signature = Secp256k1.sign(Hashes.sha256(utf8(message)), key.getPrivateKey());
            return Hashes.hex(signature);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Builds a record and keeps it only if both signatures are real. */
    public static Match build(String room, String white, String whitePub, String black,
                              String blackPub, String result, String ending, int plies,
                              String whiteSig, String blackSig) {
        Match match = new Match(room, white, black, result, ending, plies, whitePub, blackPub,
                whiteSig, blackSig);
        return verify(match) ? match : null;
    }

    /** True when both keys own the addresses they claim and both signed the same sentence. */
    public static boolean verify(Match match) {
        if (match == null) {
            return false;
        }
        if (!roomOk(match.room) || match.white == null || match.black == null) {
            return false;
        }
        if (match.white.equals(match.black)) {
            return false;
        }
        if (!resultOk(match.result) || !endingOk(match.ending)) {
            return false;
        }
        if (match.plies < 0 || match.plies > MAX_PLIES) {
            return false;
        }
        if (!owns(match.white, match.whitePub) || !owns(match.black, match.blackPub)) {
            return false;
        }
        String sentence = message(match.room, match.white, match.black, match.result,
                match.ending, match.plies);
        return signatureOk(sentence, match.whiteSig, match.whitePub)
                && signatureOk(sentence, match.blackSig, match.blackPub);
    }

    public static boolean resultOk(String result) {
        return WHITE_WIN.equals(result) || BLACK_WIN.equals(result) || DRAW.equals(result);
    }

    public static boolean endingOk(String ending) {
        if (ending == null) {
            return false;
        }
        for (int i = 0; i < ENDINGS.length; i++) {
            if (ENDINGS[i].equals(ending)) {
                return true;
            }
        }
        return false;
    }

    private static boolean roomOk(String room) {
        if (room == null || room.length() == 0 || room.length() > MAX_ROOM) {
            return false;
        }
        for (int i = 0; i < room.length(); i++) {
            char c = room.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F') || (c >= 'A' && c <= 'Z') || c == '-' || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean owns(String address, String pubHex) {
        if (address == null || pubHex == null) {
            return false;
        }
        try {
            byte[] pub = Hashes.fromHex(pubHex);
            if (pub.length != 33 && pub.length != 65) {
                return false;
            }
            if (Secp256k1.decodePoint(pub) == null) {
                return false;
            }
            return Base58.encodeChecked(Base58.ADDRESS_VERSION, Hashes.hash160(pub))
                    .equals(address);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean signatureOk(String sentence, String signatureHex, String pubHex) {
        if (signatureHex == null || signatureHex.length() == 0
                || signatureHex.length() > MAX_HEX) {
            return false;
        }
        try {
            return Secp256k1.verify(Hashes.sha256(utf8(sentence)), Hashes.fromHex(signatureHex),
                    Hashes.fromHex(pubHex));
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ wire + disk

    public static String serialize(List<Match> matches) {
        StringBuilder sb = new StringBuilder();
        if (matches == null) {
            return "";
        }
        for (int i = 0; i < matches.size(); i++) {
            Match match = matches.get(i);
            if (match == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(match.line());
        }
        return sb.toString();
    }

    public static List<Match> parseAll(String text) {
        List<Match> matches = new ArrayList<Match>();
        if (text == null || text.length() == 0) {
            return matches;
        }
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            Match match = parse(lines[i]);
            if (match != null) {
                matches.add(match);
            }
        }
        return matches;
    }

    /** Reads one wire line. Signatures are checked in {@link #merge}. */
    public static Match parse(String line) {
        if (line == null) {
            return null;
        }
        String[] parts = line.trim().split("\\|", -1);
        if (parts.length != 11 || !WIRE.equals(parts[0])) {
            return null;
        }
        String room = parts[1].trim();
        String white = parts[2].trim();
        String whitePub = parts[3].trim();
        String black = parts[4].trim();
        String blackPub = parts[5].trim();
        String result = parts[6].trim();
        String ending = parts[7].trim();
        String whiteSig = parts[9].trim();
        String blackSig = parts[10].trim();
        if (!roomOk(room) || !resultOk(result) || !endingOk(ending)) {
            return null;
        }
        if (white.length() == 0 || black.length() == 0 || white.equals(black)) {
            return null;
        }
        if (whitePub.length() == 0 || whitePub.length() > MAX_HEX
                || blackPub.length() == 0 || blackPub.length() > MAX_HEX) {
            return null;
        }
        if (whiteSig.length() == 0 || whiteSig.length() > MAX_HEX
                || blackSig.length() == 0 || blackSig.length() > MAX_HEX) {
            return null;
        }
        int plies;
        try {
            plies = Integer.parseInt(parts[8].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return new Match(room, white, black, result, ending, plies, whitePub, blackPub, whiteSig,
                blackSig);
    }

    // ------------------------------------------------------------ merging

    /**
     * Unions two record lists, drops anything that fails verification, keeps one record per room,
     * and orders the result the same way on every phone.
     */
    public static List<Match> merge(List<Match> current, List<Match> incoming) {
        Map<String, Match> best = new LinkedHashMap<String, Match>();
        collect(best, current);
        collect(best, incoming);
        List<Match> all = new ArrayList<Match>(best.values());
        Collections.sort(all, BY_KEY);
        if (all.size() > MAX_MATCHES) {
            return new ArrayList<Match>(all.subList(0, MAX_MATCHES));
        }
        return all;
    }

    private static void collect(Map<String, Match> best, List<Match> matches) {
        if (matches == null) {
            return;
        }
        for (int i = 0; i < matches.size(); i++) {
            Match match = matches.get(i);
            if (!verify(match)) {
                continue;
            }
            if (!best.containsKey(match.key())) {
                best.put(match.key(), match);
            }
        }
    }

    private static final Comparator<Match> BY_KEY = new Comparator<Match>() {
        public int compare(Match a, Match b) {
            return a.key().compareTo(b.key());
        }
    };

    /** Records that are in {@code after} but not {@code before}, for sync reports. */
    public static int addedBy(List<Match> before, List<Match> after) {
        Map<String, Boolean> known = new LinkedHashMap<String, Boolean>();
        if (before != null) {
            for (int i = 0; i < before.size(); i++) {
                known.put(before.get(i).key(), Boolean.TRUE);
            }
        }
        int added = 0;
        if (after != null) {
            for (int i = 0; i < after.size(); i++) {
                if (!known.containsKey(after.get(i).key())) {
                    added++;
                }
            }
        }
        return added;
    }

    // ------------------------------------------------------------ ratings

    /** One address's standing, computed from the dual-signed records. */
    public static final class Standing {
        public final String address;
        public final int rating;
        public final int games;
        public final int wins;
        public final int draws;
        public final int losses;

        Standing(String address, int rating, int games, int wins, int draws, int losses) {
            this.address = address;
            this.rating = rating;
            this.games = games;
            this.wins = wins;
            this.draws = draws;
            this.losses = losses;
        }

        public String record() {
            return wins + "W " + draws + "D " + losses + "L";
        }
    }

    /**
     * Elo for everyone who appears in a verified record, best first. Games are applied in record
     * order, so the same records always give the same numbers on every phone.
     */
    public static List<Standing> standings(List<Match> matches) {
        List<Match> ordered = merge(null, matches);
        Map<String, int[]> table = new LinkedHashMap<String, int[]>();
        for (int i = 0; i < ordered.size(); i++) {
            Match match = ordered.get(i);
            int[] white = row(table, match.white);
            int[] black = row(table, match.black);
            double expected = 1.0 / (1.0 + Math.pow(10.0, (black[0] - white[0]) / 400.0));
            double score = WHITE_WIN.equals(match.result) ? 1.0
                    : BLACK_WIN.equals(match.result) ? 0.0 : 0.5;
            int kWhite = white[1] < PROVISIONAL_GAMES ? K_PROVISIONAL : K_RATED;
            int kBlack = black[1] < PROVISIONAL_GAMES ? K_PROVISIONAL : K_RATED;
            white[0] += (int) Math.round(kWhite * (score - expected));
            black[0] += (int) Math.round(kBlack * (expected - score));
            white[1]++;
            black[1]++;
            if (score == 1.0) {
                white[2]++;
                black[4]++;
            } else if (score == 0.0) {
                white[4]++;
                black[2]++;
            } else {
                white[3]++;
                black[3]++;
            }
        }
        List<Standing> out = new ArrayList<Standing>(table.size());
        for (Map.Entry<String, int[]> entry : table.entrySet()) {
            int[] row = entry.getValue();
            out.add(new Standing(entry.getKey(), row[0], row[1], row[2], row[3], row[4]));
        }
        Collections.sort(out, RANKING);
        return out;
    }

    private static int[] row(Map<String, int[]> table, String address) {
        int[] row = table.get(address);
        if (row == null) {
            row = new int[]{BASE_RATING, 0, 0, 0, 0};
            table.put(address, row);
        }
        return row;
    }

    /** One address's standing, or null when it has no rated game. */
    public static Standing standingFor(List<Match> matches, String address) {
        if (address == null) {
            return null;
        }
        List<Standing> all = standings(matches);
        for (int i = 0; i < all.size(); i++) {
            if (address.equals(all.get(i).address)) {
                return all.get(i);
            }
        }
        return null;
    }

    private static final Comparator<Standing> RANKING = new Comparator<Standing>() {
        public int compare(Standing a, Standing b) {
            if (a.rating != b.rating) {
                return a.rating > b.rating ? -1 : 1;
            }
            if (a.games != b.games) {
                return a.games > b.games ? -1 : 1;
            }
            return a.address.compareTo(b.address);
        }
    };

    private static byte[] utf8(String text) {
        return text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
    }
}
