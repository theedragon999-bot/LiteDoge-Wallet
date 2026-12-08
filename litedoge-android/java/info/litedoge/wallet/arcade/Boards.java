package info.litedoge.wallet.arcade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import info.litedoge.wallet.core.Base58;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Secp256k1;

/**
 * Community leaderboards for the Shibe arcade.
 *
 * <p>An entry is one address's best score for one game, and it carries the public key and the
 * signature that prove it: the signed message names the game, the address, the score, the detail
 * line, the player name and the time, and the address is derived from the key that made the
 * signature. Nothing here trusts a peer's word, so boards can be passed phone to phone and still
 * be checked on arrival.
 *
 * <p>This class is plain Java on purpose: the self-test signs, tampers and merges entries on a
 * desktop JVM without Android.
 */
public final class Boards {

    /** The only board that holds entries: the platformer's high scores. */
    public static final String RUN = "RUN";

    /** How many addresses one game keeps once a board is merged. */
    public static final int MAX_PER_GAME = 200;
    public static final long MAX_SCORE = 100000000L;

    private static final String DOMAIN = "LDGBOARD1";
    private static final String WIRE = "LDGB1";
    private static final int MAX_DETAIL = 28;
    private static final int MAX_NAME = 20;
    private static final int MAX_ADDRESS = 40;
    /** A DER signature is 70..72 bytes, so its hex form is 140..144 characters. */
    private static final int MAX_HEX = 200;

    private Boards() {
    }

    /** One signed result: an address's best score on one game. */
    public static final class Entry {
        public final String game;
        public final String address;
        public final String name;
        public final long score;
        public final String detail;
        public final long time;
        public final String pub;
        public final String sig;

        Entry(String game, String address, String name, long score, String detail, long time,
              String pub, String sig) {
            this.game = game;
            this.address = address;
            this.name = name;
            this.score = score;
            this.detail = detail;
            this.time = time;
            this.pub = pub;
            this.sig = sig;
        }

        public String key() {
            return game + "|" + address;
        }

        /** The one-line wire form, also used for the on-disk store. */
        public String line() {
            return WIRE + "|" + game + "|" + address + "|" + score + "|" + detail + "|" + time
                    + "|" + pub + "|" + name + "|" + sig;
        }

        @Override
        public String toString() {
            return name + " " + score + " (" + game + ")";
        }
    }

    // ------------------------------------------------------------ signing

    /** Signs this phone's best for a game. Returns null when the key cannot sign. */
    public static Entry sign(LdogeKey key, String game, String name, long score, String detail,
                             long time) {
        if (key == null || !RUN.equals(game)) {
            return null;
        }
        if (score < 0 || score > MAX_SCORE || time <= 0) {
            return null;
        }
        String cleanName = clean(name, MAX_NAME);
        String cleanDetail = clean(detail, MAX_DETAIL);
        String address = key.getAddress();
        String message = message(game, address, score, cleanDetail, cleanName, time);
        try {
            byte[] signature = Secp256k1.sign(Hashes.sha256(utf8(message)), key.getPrivateKey());
            return new Entry(game, address, cleanName, score, cleanDetail, time,
                    Hashes.hex(key.getPublicKey()), Hashes.hex(signature));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** True when the entry's own key made its signature and owns the address it claims. */
    public static boolean verify(Entry entry) {
        if (entry == null) {
            return false;
        }
        if (!RUN.equals(entry.game)) {
            return false;
        }
        if (entry.score < 0 || entry.score > MAX_SCORE || entry.time <= 0) {
            return false;
        }
        if (entry.address == null || entry.pub == null || entry.sig == null) {
            return false;
        }
        try {
            byte[] pub = Hashes.fromHex(entry.pub);
            if (pub.length != 33 && pub.length != 65) {
                return false;
            }
            if (Secp256k1.decodePoint(pub) == null) {
                return false;
            }
            String derived = Base58.encodeChecked(Base58.ADDRESS_VERSION, Hashes.hash160(pub));
            if (!derived.equals(entry.address)) {
                return false;
            }
            byte[] signature = Hashes.fromHex(entry.sig);
            byte[] hash = Hashes.sha256(utf8(message(entry.game, entry.address, entry.score,
                    entry.detail, entry.name, entry.time)));
            return Secp256k1.verify(hash, signature, pub);
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ boards

    /**
     * Unions two lists, drops entries that fail verification, and keeps one entry per address:
     * the higher score, or the fresher record when two entries tie.
     */
    public static List<Entry> merge(List<Entry> current, List<Entry> incoming) {
        Map<String, Entry> best = new HashMap<String, Entry>();
        collect(best, current);
        collect(best, incoming);
        List<Entry> all = new ArrayList<Entry>(best.values());
        return top(all, RUN, MAX_PER_GAME);
    }

    private static void collect(Map<String, Entry> best, List<Entry> entries) {
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (!verify(entry)) {
                continue;
            }
            Entry have = best.get(entry.key());
            if (have == null || better(entry, have)) {
                best.put(entry.key(), entry);
            }
        }
    }

    private static boolean better(Entry candidate, Entry current) {
        if (candidate.score != current.score) {
            return candidate.score > current.score;
        }
        return candidate.time >= current.time;
    }

    /** The ranked board for one game, best first. */
    public static List<Entry> top(List<Entry> entries, String game, int limit) {
        List<Entry> filtered = new ArrayList<Entry>();
        if (entries != null) {
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                if (entry != null && game.equals(entry.game)) {
                    filtered.add(entry);
                }
            }
        }
        Collections.sort(filtered, RANKING);
        if (limit > 0 && filtered.size() > limit) {
            return new ArrayList<Entry>(filtered.subList(0, limit));
        }
        return filtered;
    }

    public static Entry best(List<Entry> entries, String game, String address) {
        if (entries == null || address == null) {
            return null;
        }
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry != null && game.equals(entry.game) && address.equals(entry.address)) {
                return entry;
            }
        }
        return null;
    }

    /** How many addresses appear on a game's board. */
    public static int players(List<Entry> entries, String game) {
        return top(entries, game, 0).size();
    }

    /** Entries in {@code after} that were not in {@code before}, for sync reports. */
    public static int addedBy(List<Entry> before, List<Entry> after) {
        Map<String, Entry> known = new HashMap<String, Entry>();
        if (before != null) {
            for (int i = 0; i < before.size(); i++) {
                Entry entry = before.get(i);
                if (entry != null) {
                    known.put(entry.key() + "|" + entry.score + "|" + entry.time, entry);
                }
            }
        }
        int added = 0;
        if (after != null) {
            for (int i = 0; i < after.size(); i++) {
                Entry entry = after.get(i);
                if (entry != null && !known.containsKey(entry.key() + "|" + entry.score + "|"
                        + entry.time)) {
                    added++;
                }
            }
        }
        return added;
    }

    private static final Comparator<Entry> RANKING = new Comparator<Entry>() {
        public int compare(Entry a, Entry b) {
            if (a.score != b.score) {
                return a.score > b.score ? -1 : 1;
            }
            if (a.time != b.time) {
                return a.time > b.time ? -1 : 1;
            }
            return a.address.compareTo(b.address);
        }
    };

    // ------------------------------------------------------------ wire + disk

    public static String serialize(List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        if (entries == null) {
            return "";
        }
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(entry.line());
        }
        return sb.toString();
    }

    public static List<Entry> parseAll(String text) {
        List<Entry> entries = new ArrayList<Entry>();
        if (text == null || text.length() == 0) {
            return entries;
        }
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            Entry entry = parse(lines[i]);
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }

    /** Reads one wire line. Signature checks happen in {@link #merge}. */
    public static Entry parse(String line) {
        if (line == null) {
            return null;
        }
        String[] parts = line.trim().split("\\|", -1);
        if (parts.length != 9 || !WIRE.equals(parts[0])) {
            return null;
        }
        String game = parts[1].trim().toUpperCase(Locale.US);
        if (!RUN.equals(game)) {
            return null;
        }
        String address = parts[2].trim();
        String detail = parts[4].trim();
        String pub = parts[6].trim();
        String name = parts[7].trim();
        String sig = parts[8].trim();
        if (address.length() == 0 || address.length() > MAX_ADDRESS
                || detail.length() > MAX_DETAIL || name.length() > MAX_NAME
                || pub.length() == 0 || pub.length() > MAX_HEX
                || sig.length() == 0 || sig.length() > MAX_HEX) {
            return null;
        }
        long score;
        long time;
        try {
            score = Long.parseLong(parts[3].trim());
            time = Long.parseLong(parts[5].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return new Entry(game, address, name.length() == 0 ? "?" : name, score,
                detail, time, pub, sig);
    }

    // ------------------------------------------------------------ text

    /** Makes a free-text field safe for the one-line wire form. */
    public static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim();
        if (cleaned.length() > max) {
            cleaned = cleaned.substring(0, max);
        }
        return cleaned;
    }

    private static String message(String game, String address, long score, String detail,
                                  String name, long time) {
        return DOMAIN + "|" + game + "|" + address + "|" + score + "|" + detail + "|" + name
                + "|" + time;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
    }
}
