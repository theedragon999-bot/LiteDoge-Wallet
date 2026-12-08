package info.litedoge.wallet.arcade;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Store;

/**
 * Keeps the community board on the phone and signs new results with the wallet key.
 *
 * <p>The board lives in the same preference file as the arcade settings, so the games can drop a
 * score in without a service running. Formatting, merging and checking all happen in
 * {@link Boards}; this class only adds Android storage and the wallet key.
 */
public final class BoardStore {

    private static final String PREFS = "shibe_arcade";
    private static final String K_ENTRIES = "board_entries";
    private static final String K_DOG = "character";
    private static final String K_HIGH = "high";
    private static final String K_WINS = "chess_wins";
    private static final String K_DRAWS = "chess_draws";
    private static final String K_LOSSES = "chess_losses";
    private static final String K_RELAY_HOST = "relay_host";
    private static final String K_RELAY_PORT = "relay_port";
    private static final String K_MATCHES = "match_log";
    private static final String K_RATING = "chess_rating";
    private static final String K_RATING_ADDRESS = "chess_rating_address";

    public static final int WIN = 1;
    public static final int DRAW = 0;
    public static final int LOSS = -1;

    private BoardStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The board held on this phone, verified and one entry per address per game. */
    public static List<Boards.Entry> load(Context context) {
        String text = prefs(context).getString(K_ENTRIES, "");
        return Boards.merge(null, Boards.parseAll(text));
    }

    public static void save(Context context, List<Boards.Entry> entries) {
        prefs(context).edit().putString(K_ENTRIES, Boards.serialize(entries)).apply();
    }

    /** The wallet key, creating one on the same terms as the rest of the app. */
    public static LdogeKey key(Context context) {
        Store store = new Store(context);
        String wif = store.getWif();
        if (wif != null) {
            try {
                return LdogeKey.fromWif(wif);
            } catch (RuntimeException ignored) {
                // fall through to a fresh key below
            }
        }
        if (store.hasStoredKey()) {
            // The wallet key exists but cannot be opened on this install. Never overwrite it;
            // use a throwaway in-memory identity for the arcade instead.
            return LdogeKey.generate(true);
        }
        LdogeKey fresh = LdogeKey.generate(true);
        store.setWif(fresh.getWif());
        return fresh;
    }

    /** "Shibe a1b2" — the dog the arcade is set to plus the tail of the address. */
    public static String playerName(Context context, String address) {
        String dog = prefs(context).getInt(K_DOG, 0) == 0 ? "Shibe" : "Corgi";
        if (address == null || address.length() < 4) {
            return dog;
        }
        return dog + " " + address.substring(address.length() - 4);
    }

    /**
     * Signs a result and folds it into the board. A worse result never replaces a better one, so
     * this is safe to call at the end of every run and every table game.
     */
    public static boolean publish(Context context, String game, long score, String detail) {
        LdogeKey key = key(context);
        if (key == null) {
            return false;
        }
        Boards.Entry entry = Boards.sign(key, game, playerName(context, key.getAddress()), score,
                detail, System.currentTimeMillis() / 1000L);
        if (entry == null) {
            return false;
        }
        List<Boards.Entry> after = Boards.merge(load(context),
                Collections.singletonList(entry));
        save(context, after);
        return Boards.best(after, game, key.getAddress()) != null;
    }

    /** Merges entries received from another wallet. Returns how many were new to this phone. */
    public static int mergeIncoming(Context context, List<Boards.Entry> incoming) {
        List<Boards.Entry> before = load(context);
        List<Boards.Entry> after = Boards.merge(before, incoming);
        if (after.isEmpty()) {
            return 0;
        }
        save(context, after);
        return Boards.addedBy(before, after);
    }

    // ------------------------------------------------------------ dual-signed results

    /** Every rated game this phone holds, verified and one record per room. */
    public static List<Matches.Match> matches(Context context) {
        return Matches.merge(null, Matches.parseAll(prefs(context).getString(K_MATCHES, "")));
    }

    /**
     * Stores the records and caches this address's rating, so opening the lobby is a prefs read
     * instead of re-checking a few hundred signatures on the way to the table.
     */
    public static void saveMatches(Context context, List<Matches.Match> matches) {
        prefs(context).edit().putString(K_MATCHES, Matches.serialize(matches)).apply();
        LdogeKey key = key(context);
        if (key == null) {
            return;
        }
        Matches.Standing mine = Matches.standingFor(matches, key.getAddress());
        int rating = mine == null ? Matches.BASE_RATING : mine.rating;
        prefs(context).edit().putInt(K_RATING, rating)
                .putString(K_RATING_ADDRESS, key.getAddress()).apply();
    }

    /**
     * The rating this phone advertises in the lobby. It is only a matching hint: the rating that
     * counts is recomputed from the dual-signed records whenever they change.
     */
    public static int myRating(Context context) {
        LdogeKey key = key(context);
        if (key == null) {
            return Matches.BASE_RATING;
        }
        SharedPreferences p = prefs(context);
        if (!key.getAddress().equals(p.getString(K_RATING_ADDRESS, ""))) {
            return Matches.BASE_RATING;   // a different key has no cached rating
        }
        int rating = p.getInt(K_RATING, Matches.BASE_RATING);
        return rating < 1 || rating > 100000 ? Matches.BASE_RATING : rating;
    }

    /** Merges records from the relay or a finished game; returns how many were new here. */
    public static int mergeMatches(Context context, List<Matches.Match> incoming) {
        List<Matches.Match> before = matches(context);
        List<Matches.Match> after = Matches.merge(before, incoming);
        if (after.isEmpty()) {
            return 0;
        }
        saveMatches(context, after);
        return Matches.addedBy(before, after);
    }

    /** This address's rating, or null until it has finished a dual-signed game. */
    public static Matches.Standing myStanding(Context context) {
        LdogeKey key = key(context);
        return key == null ? null : Matches.standingFor(matches(context), key.getAddress());
    }

    /** This address's entry on a game's board, or null. */
    public static Boards.Entry mine(Context context, String game) {
        LdogeKey key = key(context);
        if (key == null) {
            return null;
        }
        return Boards.best(load(context), game, key.getAddress());
    }

    // ------------------------------------------------------------ chess record

    public static int[] chessRecord(Context context) {
        SharedPreferences p = prefs(context);
        return new int[]{p.getInt(K_WINS, 0), p.getInt(K_DRAWS, 0), p.getInt(K_LOSSES, 0)};
    }

    /**
     * Counts one finished table game in the local W/D/L record. Nothing is signed here: a chess
     * result only reaches the board as a record both players signed, and the old self-signed
     * points entry was a claim no screen displays.
     */
    public static void recordChess(Context context, int outcome) {
        SharedPreferences p = prefs(context);
        int wins = p.getInt(K_WINS, 0);
        int draws = p.getInt(K_DRAWS, 0);
        int losses = p.getInt(K_LOSSES, 0);
        if (outcome == WIN) {
            wins++;
        } else if (outcome == LOSS) {
            losses++;
        } else {
            draws++;
        }
        p.edit().putInt(K_WINS, wins).putInt(K_DRAWS, draws).putInt(K_LOSSES, losses).apply();
    }

    /** The platformer's saved best, kept by GameView under "high". */
    public static int runHigh(Context context) {
        return prefs(context).getInt(K_HIGH, 0);
    }

    public static boolean publishRun(Context context, int score, String detail) {
        if (score <= 0) {
            return false;
        }
        return publish(context, Boards.RUN, score, detail);
    }

    /** Every entry held on this phone, for sending to another wallet. */
    public static List<Boards.Entry> all(Context context) {
        return new ArrayList<Boards.Entry>(load(context));
    }

    // ------------------------------------------------------------ relay

    /** The public relay the arcade meets on, unless the owner pointed it somewhere else. */
    public static String relayHost(Context context) {
        String host = prefs(context).getString(K_RELAY_HOST, Hub.DEFAULT_HOST);
        if (host == null) {
            return Hub.DEFAULT_HOST;
        }
        String trimmed = host.trim();
        return trimmed.length() == 0 ? Hub.DEFAULT_HOST : trimmed;
    }

    public static int relayPort(Context context) {
        int port = prefs(context).getInt(K_RELAY_PORT, Hub.DEFAULT_PORT);
        return port < 1 || port > 65535 ? Hub.DEFAULT_PORT : port;
    }

    public static void setRelay(Context context, String host, int port) {
        String clean = host == null ? "" : host.trim();
        prefs(context).edit()
                .putString(K_RELAY_HOST, clean.length() == 0 ? Hub.DEFAULT_HOST : clean)
                .putInt(K_RELAY_PORT, port)
                .apply();
    }

    /** "broker.hivemq.com:8883" for the screens that show where the arcade is meeting. */
    public static String relayLabel(Context context) {
        return relayHost(context) + ":" + relayPort(context);
    }
}
