package info.litedoge.wallet.arcade;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Tournaments: two events per game, one with a chip buy-in and one freeroll. Entry fees and
 * prizes are paid from the arcade purse in bones — play chips, never LDOGE. The poker event is a
 * four-seat sit-and-go with rising blinds; the pool event is an eight-player single-elimination
 * bracket against the corgis, with a third-place match because third place is paid.
 */
public final class Tournaments {

    public static final int POKER = 0;
    public static final int POOL = 1;
    public static final int BLACKJACK = 2;
    public static final int EUCHRE = 3;
    public static final int HEARTS = 4;
    public static final int SPADES = 5;
    public static final int SOLITAIRE = 6;

    /** Solitaire is a one-seat event: solved or not, no table. */
    public static boolean solo(int game) {
        return game == SOLITAIRE;
    }

    public static final class Event {
        public final int game;
        public final String id;
        public final String name;
        public final String sub;
        public final int fee;
        public final int first;
        public final int second;
        public final int third;
        public final int seats;

        Event(int game, String id, String name, String sub, int fee,
              int first, int second, int third, int seats) {
            this.game = game;
            this.id = id;
            this.name = name;
            this.sub = sub;
            this.fee = fee;
            this.first = first;
            this.second = second;
            this.third = third;
            this.seats = seats;
        }

        public boolean freeroll() {
            return fee == 0;
        }

        public int pool() {
            return first + second + third;
        }
    }

    public static final Event[] EVENTS = {
            new Event(POKER, "poker-buyin", "Shibe hold'em · buy-in",
                    "4 seats · you and three shibes · rising blinds",
                    250, 600, 300, 100, 4),
            new Event(POKER, "poker-freeroll", "Shibe hold'em · freeroll",
                    "4 seats · no entry fee · smaller prizes",
                    0, 150, 75, 25, 4),
            new Event(POOL, "pool-buyin", "Corgi 8-ball · buy-in",
                    "8 players · single elimination · third place paid",
                    150, 720, 360, 120, 8),
            new Event(POOL, "pool-freeroll", "Corgi 8-ball · freeroll",
                    "8 players · no entry fee · smaller prizes",
                    0, 180, 90, 30, 8),
            new Event(BLACKJACK, "blackjack-buyin", "Shibe blackjack · buy-in",
                    "4 seats · 8 hands · 50 a hand · dealer stands on 17",
                    250, 600, 300, 100, 4),
            new Event(BLACKJACK, "blackjack-freeroll", "Shibe blackjack · freeroll",
                    "4 seats · no entry fee · smaller prizes",
                    0, 150, 75, 25, 4),
            new Event(EUCHRE, "euchre-buyin", "Shibe euchre · buy-in",
                    "4 players · partners · bowers · first to 10",
                    250, 600, 300, 100, 4),
            new Event(EUCHRE, "euchre-freeroll", "Shibe euchre · freeroll",
                    "4 players · no entry fee · smaller prizes",
                    0, 150, 75, 25, 4),
            new Event(HEARTS, "hearts-buyin", "Shibe hearts · buy-in",
                    "4 players · pass three · shoot the moon · 4 hands",
                    250, 600, 300, 100, 4),
            new Event(HEARTS, "hearts-freeroll", "Shibe hearts · freeroll",
                    "4 players · no entry fee · smaller prizes",
                    0, 150, 75, 25, 4),
            new Event(SPADES, "spades-buyin", "Shibe spades · buy-in",
                    "4 players · partners · bids, bags and nil · 4 hands",
                    250, 600, 300, 100, 4),
            new Event(SPADES, "spades-freeroll", "Shibe spades · freeroll",
                    "4 players · no entry fee · smaller prizes",
                    0, 150, 75, 25, 4),
            new Event(SOLITAIRE, "solitaire-buyin", "Klondike · buy-in",
                    "One deal · solve it and the prize is yours",
                    100, 250, 0, 0, 1),
            new Event(SOLITAIRE, "solitaire-freeroll", "Klondike · freeroll",
                    "One deal · solve it for 40 bones",
                    0, 40, 0, 0, 1),
    };

    /** index 0 is the player; the rest are the table. */
    public static final String[] POOL_FIELD = {
            "You", "Corgi", "Howl", "Chonk", "Zoom", "Barker", "Grumper", "Hex"
    };

    public static final String[] POKER_FIELD = {"You", "Doge", "Chonk", "Howl"};

    public static final class Run {
        public Event event;
        /** Pool: 0 quarter-final, 1 semi-final, 2 final or third-place match. */
        public int round;
        /** Pool: index into POOL_FIELD of the next opponent. */
        public int opp = 1;
        /** Pool: true when the next match is the third-place match. */
        public boolean thirdMatch;
        public int hands;
        public int level;
        public int[] stacks = new int[0];
        public int place;
        public int won;
        public boolean done;
    }

    private static final String KEY = "tournament_run";
    private static final String HISTORY = "tournament_history";
    private static final Random RNG = new Random();

    private Tournaments() {
    }

    // ------------------------------------------------------------------ events

    public static Event event(String id) {
        for (Event e : EVENTS) {
            if (e.id.equals(id)) {
                return e;
            }
        }
        return null;
    }

    public static int prize(Event e, int place) {
        if (place == 1) {
            return e.first;
        }
        if (place == 2) {
            return e.second;
        }
        if (place == 3) {
            return e.third;
        }
        return 0;
    }

    public static String gameName(int game) {
        switch (game) {
            case POKER:
                return "Shibe hold'em";
            case POOL:
                return "Corgi 8-ball";
            case BLACKJACK:
                return "Shibe blackjack";
            case EUCHRE:
                return "Shibe euchre";
            case HEARTS:
                return "Shibe hearts";
            case SPADES:
                return "Shibe spades";
            case SOLITAIRE:
                return "Klondike";
            default:
                return "Card table";
        }
    }

    public static String placeName(int place) {
        switch (place) {
            case 1:
                return "1st";
            case 2:
                return "2nd";
            case 3:
                return "3rd";
            default:
                return place + "th";
        }
    }

    // ------------------------------------------------------------------ runs

    /** Spends the entry fee and creates the run. Returns null when the purse is short. */
    public static Run start(Context c, Event e) {
        Run existing = current(c);
        if (existing != null && !existing.done) {
            return null;    // one live tournament at a time
        }
        if (!Purse.spend(c, e.fee)) {
            return null;
        }
        Run r = new Run();
        r.event = e;
        if (e.game == POKER) {
            r.stacks = new int[e.seats];
            for (int i = 0; i < r.stacks.length; i++) {
                r.stacks[i] = 1000;
            }
        } else {
            r.round = 0;
            r.opp = 1;
        }
        save(c, r);
        return r;
    }

    public static Run current(Context c) {
        String raw = prefs(c).getString(KEY, "");
        if (raw == null || raw.length() == 0) {
            return null;
        }
        try {
            String[] f = raw.split("\\|", -1);
            Event e = event(f[0]);
            if (e == null) {
                return null;
            }
            Run r = new Run();
            r.event = e;
            r.round = Integer.parseInt(f[1]);
            r.opp = Integer.parseInt(f[2]);
            r.thirdMatch = "1".equals(f[3]);
            r.hands = Integer.parseInt(f[4]);
            r.level = Integer.parseInt(f[5]);
            r.place = Integer.parseInt(f[6]);
            r.won = Integer.parseInt(f[7]);
            r.done = "1".equals(f[8]);
            if (f.length > 9 && f[9].length() > 0) {
                String[] parts = f[9].split(",");
                r.stacks = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    r.stacks[i] = Integer.parseInt(parts[i]);
                }
            }
            return r;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static void save(Context c, Run r) {
        prefs(c).edit().putString(KEY, encode(r)).apply();
    }

    private static String encode(Run r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.event.id).append('|')
                .append(r.round).append('|')
                .append(r.opp).append('|')
                .append(r.thirdMatch ? '1' : '0').append('|')
                .append(r.hands).append('|')
                .append(r.level).append('|')
                .append(r.place).append('|')
                .append(r.won).append('|')
                .append(r.done ? '1' : '0').append('|');
        for (int i = 0; i < r.stacks.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(r.stacks[i]);
        }
        return sb.toString();
    }

    public static void clear(Context c) {
        prefs(c).edit().remove(KEY).apply();
    }

    /**
     * Pays the prize into the purse and records the result. Guarded on the saved run being
     * unfinished, and written in a single commit so a resume can never pay the same prize twice.
     */
    public static void finish(Context c, Run r, int place) {
        if (r.done) {
            return;
        }
        r.place = place;
        r.won = prize(r.event, place);
        r.done = true;
        SharedPreferences.Editor e = prefs(c).edit();
        e.putString(KEY, encode(r));
        if (r.won > 0) {
            e.putInt(Purse.KEY, Math.max(0, Purse.balance(c) + r.won));
        }
        e.apply();
        addHistory(c, r);
    }

    /** Settles the live run with a finished table result. Returns the settled run, or null. */
    public static Run settle(Context c, int place) {
        Run r = current(c);
        if (r == null || r.done) {
            return null;
        }
        finish(c, r, Math.max(1, Math.min(4, place)));
        return r;
    }

    // ------------------------------------------------------------------ poker

    public static int blindFor(int level) {
        return Bracket.pokerBlind(level);
    }

    /** Called after every tournament hand: stores the stacks and reports a finish. */
    public static void pokerHand(Context c, Run r, int[] stacks, boolean humanOut, int liveSeats,
                                 boolean humanWon) {
        r.stacks = stacks.clone();
        r.hands++;
        r.level = r.hands / 8;
        if (humanWon) {
            finish(c, r, 1);
        } else if (humanOut) {
            finish(c, r, Bracket.pokerPlace(true, liveSeats));
        } else {
            save(c, r);
        }
    }

    // ------------------------------------------------------------------ pool

    /**
     * Advances the bracket after a match. Returns true when the run is over. The bottom half of
     * the draw is simulated on demand; the player's own matches are the ones actually played.
     */
    public static boolean poolResult(Context c, Run r, boolean won) {
        Bracket.Step step = Bracket.after(r.round, r.thirdMatch, won, RNG);
        r.round = step.round;
        r.opp = step.opp;
        r.thirdMatch = step.thirdMatch;
        if (step.over()) {
            finish(c, r, step.place);
            return true;
        }
        save(c, r);
        return false;
    }

    public static String opponentName(Run r) {
        if (r.event.game == POKER) {
            return "the shibes";
        }
        int i = Math.max(0, Math.min(POOL_FIELD.length - 1, r.opp));
        return POOL_FIELD[i];
    }

    public static String roundName(Run r) {
        if (r.event.game == POKER) {
            return "Level " + (r.level + 1) + " · blinds " + (blindFor(r.level) / 2)
                    + "/" + blindFor(r.level);
        }
        if (r.round == 0) {
            return "Quarter-final";
        }
        if (r.round == 1) {
            return "Semi-final";
        }
        return r.thirdMatch ? "Third-place match" : "Final";
    }

    // ------------------------------------------------------------------ history

    private static void addHistory(Context c, Run r) {
        String line = r.event.id + ";" + r.place + ";" + r.won;
        List<String> lines = new ArrayList<String>();
        lines.add(line);
        String old = prefs(c).getString(HISTORY, "");
        if (old != null && old.length() > 0) {
            for (String s : old.split("\n")) {
                if (s.length() > 0 && lines.size() < 6) {
                    lines.add(s);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String s : lines) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s);
        }
        prefs(c).edit().putString(HISTORY, sb.toString()).apply();
    }

    /** Recent results, newest first, as "event name · place · +N". */
    public static List<String> history(Context c) {
        List<String> out = new ArrayList<String>();
        String raw = prefs(c).getString(HISTORY, "");
        if (raw == null || raw.length() == 0) {
            return out;
        }
        for (String line : raw.split("\n")) {
            String[] p = line.split(";");
            if (p.length != 3) {
                continue;
            }
            Event e = event(p[0]);
            if (e == null) {
                continue;
            }
            try {
                int place = Integer.parseInt(p[1]);
                int won = Integer.parseInt(p[2]);
                out.add(e.name + " · " + placeName(place)
                        + (won > 0 ? " · +" + won : ""));
            } catch (NumberFormatException ignored) {
                // skip a damaged line
            }
        }
        return out;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shibe_arcade", Context.MODE_PRIVATE);
    }
}
