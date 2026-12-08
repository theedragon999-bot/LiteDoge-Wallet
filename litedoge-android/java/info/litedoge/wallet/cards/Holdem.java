package info.litedoge.wallet.cards;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * No-limit Texas hold'em for a small table (two to six seats), with proper side pots so an
 * all-in for less than the bet can never win chips it did not cover. The engine is synchronous:
 * the screen asks who is to act, applies one action, and asks again, which makes bot turns and
 * animations easy to drive and the whole thing testable without Android.
 */
public final class Holdem implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final int PREFLOP = 0;
    public static final int FLOP = 1;
    public static final int TURN = 2;
    public static final int RIVER = 3;
    public static final int SHOWDOWN = 4;

    public static final int FOLD = 0;
    public static final int CHECK = 1;
    public static final int CALL = 2;
    public static final int RAISE = 3;

    public static final class Seat implements Serializable {
        private static final long serialVersionUID = 1L;

        public final String name;
        public int stack;
        public int bet;
        public int total;
        public int won;
        public boolean folded;
        public boolean allIn;
        public boolean out;
        public boolean acted;
        public transient Card[] hole = new Card[2];
        public String lastAction = "";

        Seat(String name, int stack) {
            this.name = name;
            this.stack = stack;
        }

        public boolean inHand() {
            return !out && !folded;
        }
    }

    public final Seat[] seats;
    public transient Card[] board = new Card[5];
    public int boardCount;
    public int street = PREFLOP;
    public int dealer = -1;
    public int actor = -1;
    public int currentBet;
    public int minRaise;
    public int pot;
    public int handNo;
    public int bigBlind;
    public boolean handOver = true;
    public boolean showdown;
    public boolean gameOver;
    public int lastWinner = -1;
    public int lastPot;

    public final List<String> log = new ArrayList<String>();
    /** Names of players who ran out of chips, first out first. */
    public final List<String> finishOrder = new ArrayList<String>();

    private final Random rng;
    private final int[] deck = new int[52];
    private int deckAt;

    public Holdem(String[] names, int[] stacks, int bigBlind, long seed) {
        if (names.length != stacks.length) {
            throw new IllegalArgumentException("names and stacks differ");
        }
        this.bigBlind = Math.max(2, bigBlind);
        this.minRaise = this.bigBlind;
        seats = new Seat[names.length];
        for (int i = 0; i < names.length; i++) {
            seats[i] = new Seat(names[i], Math.max(0, stacks[i]));
        }
        rng = new Random(seed);
        updateGameOver();
    }

    // ------------------------------------------------------------------ hands

    /** Rotates the button, posts blinds, deals two cards each and sets the first actor. */
    public void startHand() {
        if (gameOver) {
            handOver = true;
            return;
        }
        handOver = false;
        showdown = false;
        boardCount = 0;
        street = PREFLOP;
        pot = 0;
        lastPot = 0;
        lastWinner = -1;
        for (Seat s : seats) {
            s.bet = 0;
            s.total = 0;
            s.won = 0;
            s.folded = s.out;
            s.allIn = false;
            s.acted = false;
            s.hole = new Card[2];
            s.lastAction = "";
        }
        dealer = nextLive(dealer);
        shuffle();
        for (int round = 0; round < 2; round++) {
            for (int i = 1; i <= seats.length; i++) {
                int si = (dealer + i) % seats.length;
                if (!seats[si].out) {
                    seats[si].hole[round] = draw();
                }
            }
        }
        int sb;
        int bb;
        if (liveCount() == 2) {
            sb = dealer;
            bb = nextLive(dealer);
        } else {
            sb = nextLive(dealer);
            bb = nextLive(sb);
        }
        post(sb, bigBlind / 2);
        post(bb, bigBlind);
        currentBet = bigBlind;
        minRaise = bigBlind;
        handNo++;
        log("Hand " + handNo + " · blinds " + (bigBlind / 2) + "/" + bigBlind);
        if (bettingDone() || canActCount() <= 1) {
            finishAllIn();
            return;
        }
        actor = nextToAct(bb);
        if (actor < 0) {
            finishAllIn();
        }
    }

    private void shuffle() {
        for (int i = 0; i < deck.length; i++) {
            deck[i] = i;
        }
        for (int i = deck.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        deckAt = 0;
    }

    private Card draw() {
        int v = deck[deckAt++ % 52];
        return new Card(v / 4 + 2, v % 4);
    }

    private void post(int seat, int amount) {
        Seat s = seats[seat];
        int pay = Math.min(amount, s.stack);
        s.stack -= pay;
        s.bet += pay;
        if (s.stack == 0) {
            s.allIn = true;
        }
    }

    // ------------------------------------------------------------------ actions

    public int toCall() {
        return actor < 0 ? 0 : Math.max(0, currentBet - seats[actor].bet);
    }

    public boolean canRaise() {
        return actor >= 0 && seats[actor].stack > toCall();
    }

    public int maxRaiseTo() {
        return actor < 0 ? 0 : seats[actor].bet + seats[actor].stack;
    }

    public int minRaiseTo() {
        if (actor < 0) {
            return 0;
        }
        return Math.min(currentBet + minRaise, maxRaiseTo());
    }

    public int potTotal() {
        int total = pot;
        for (Seat s : seats) {
            total += s.bet;
        }
        return total;
    }

    /** Applies the acting seat's action. {@code raiseTo} is the total bet for the street. */
    public void act(int kind, int raiseTo) {
        if (handOver || actor < 0) {
            return;
        }
        Seat s = seats[actor];
        int call = toCall();
        if (kind == FOLD) {
            s.folded = true;
            s.lastAction = "fold";
        } else if (kind == CHECK) {
            if (call > 0) {
                kind = CALL;
            } else {
                s.lastAction = "check";
            }
        }
        if (kind == CALL) {
            int pay = Math.min(call, s.stack);
            s.stack -= pay;
            s.bet += pay;
            if (s.stack == 0) {
                s.allIn = true;
            }
            s.lastAction = pay == 0 ? "check" : (s.allIn ? "all-in " + s.bet : "call " + s.bet);
        } else if (kind == RAISE) {
            int want = Math.max(raiseTo, minRaiseTo());
            want = Math.min(want, maxRaiseTo());
            if (want <= currentBet) {
                int pay = Math.min(call, s.stack);
                s.stack -= pay;
                s.bet += pay;
                if (s.stack == 0) {
                    s.allIn = true;
                }
                s.lastAction = pay == 0 ? "check" : (s.allIn ? "all-in " + s.bet : "call " + s.bet);
            } else {
                int pay = want - s.bet;
                s.stack -= pay;
                s.bet = want;
                if (s.stack == 0) {
                    s.allIn = true;
                }
                int inc = want - currentBet;
                if (inc >= minRaise) {
                    minRaise = inc;
                }
                currentBet = want;
                for (Seat other : seats) {
                    if (other != s && other.inHand()) {
                        other.acted = false;
                    }
                }
                s.lastAction = (s.allIn ? "all-in " : "raise ") + want;
            }
        }
        s.acted = true;
        log(s.name + " " + s.lastAction);

        if (liveInHand() <= 1) {
            awardUncontested();
            return;
        }
        if (bettingDone()) {
            endStreet();
            return;
        }
        actor = nextToAct(actor);
        if (actor < 0) {
            endStreet();
        }
    }

    private boolean bettingDone() {
        for (Seat s : seats) {
            if (s.inHand() && !s.allIn) {
                if (!s.acted || s.bet < currentBet) {
                    return false;
                }
            }
        }
        return true;
    }

    private int nextToAct(int from) {
        for (int i = 1; i <= seats.length; i++) {
            int si = ((from + i) % seats.length + seats.length) % seats.length;
            Seat s = seats[si];
            if (s.inHand() && !s.allIn) {
                return si;
            }
        }
        return -1;
    }

    private int canActCount() {
        int n = 0;
        for (Seat s : seats) {
            if (s.inHand() && !s.allIn) {
                n++;
            }
        }
        return n;
    }

    private int liveInHand() {
        int n = 0;
        for (Seat s : seats) {
            if (s.inHand()) {
                n++;
            }
        }
        return n;
    }

    public int liveCount() {
        int n = 0;
        for (Seat s : seats) {
            if (!s.out) {
                n++;
            }
        }
        return n;
    }

    public int nextLive(int from) {
        for (int i = 1; i <= seats.length; i++) {
            int si = ((from + i) % seats.length + seats.length) % seats.length;
            if (!seats[si].out) {
                return si;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ streets

    private void endStreet() {
        for (Seat s : seats) {
            pot += s.bet;
            s.total += s.bet;
            s.bet = 0;
        }
        street++;
        if (street >= SHOWDOWN) {
            showdown();
            return;
        }
        if (street == FLOP) {
            board[0] = draw();
            board[1] = draw();
            board[2] = draw();
            boardCount = 3;
        } else {
            board[boardCount++] = draw();
        }
        currentBet = 0;
        minRaise = bigBlind;
        for (Seat s : seats) {
            s.acted = false;
        }
        if (canActCount() <= 1) {
            finishAllIn();
            return;
        }
        actor = nextToAct(dealer);
        if (actor < 0) {
            finishAllIn();
        }
    }

    /** Everyone still in is all-in (or only one can act): run the rest of the board and pay. */
    private void finishAllIn() {
        for (Seat s : seats) {
            pot += s.bet;
            s.total += s.bet;
            s.bet = 0;
        }
        while (boardCount < 5) {
            board[boardCount++] = draw();
        }
        showdown();
    }

    private void showdown() {
        street = SHOWDOWN;
        while (boardCount < 5) {
            board[boardCount++] = draw();
        }
        int[] scores = new int[seats.length];
        for (int i = 0; i < seats.length; i++) {
            if (seats[i].inHand()) {
                scores[i] = Hand.best(cardsFor(i));
            }
        }
        List<Integer> levels = new ArrayList<Integer>();
        for (Seat s : seats) {
            if (s.total > 0 && !levels.contains(s.total)) {
                levels.add(s.total);
            }
        }
        Collections.sort(levels);
        int[] awards = new int[seats.length];
        lastPot = pot;
        int prev = 0;
        for (int li = 0; li < levels.size(); li++) {
            int level = levels.get(li);
            int size = 0;
            for (Seat s : seats) {
                size += Math.min(s.total, level) - Math.min(s.total, prev);
            }
            prev = level;
            if (size <= 0) {
                continue;
            }
            int best = -1;
            for (int i = 0; i < seats.length; i++) {
                if (seats[i].inHand() && seats[i].total >= level
                        && (best < 0 || scores[i] > scores[best])) {
                    best = i;
                }
            }
            if (best < 0) {
                continue;
            }
            int winners = 0;
            for (int i = 0; i < seats.length; i++) {
                if (seats[i].inHand() && seats[i].total >= level && scores[i] == scores[best]) {
                    winners++;
                }
            }
            int share = size / winners;
            int odd = size - share * winners;
            for (int i = 0; i < seats.length; i++) {
                if (seats[i].inHand() && seats[i].total >= level && scores[i] == scores[best]) {
                    awards[i] += share + (odd > 0 ? 1 : 0);
                    if (odd > 0) {
                        odd--;
                    }
                }
            }
        }
        for (int i = 0; i < seats.length; i++) {
            if (awards[i] > 0) {
                seats[i].stack += awards[i];
                seats[i].won += awards[i];
            }
            seats[i].bet = 0;
        }
        pot = 0;
        handOver = true;
        showdown = true;
        actor = -1;
        lastWinner = -1;
        for (int i = 0; i < seats.length; i++) {
            if (seats[i].won > 0 && (lastWinner < 0 || seats[i].won > seats[lastWinner].won)) {
                lastWinner = i;
            }
        }
        if (lastWinner >= 0) {
            log(seats[lastWinner].name + " wins " + (lastPot) + " with " + handName(lastWinner));
        }
        bustOut();
    }

    private void awardUncontested() {
        int winner = -1;
        for (int i = 0; i < seats.length; i++) {
            if (seats[i].inHand()) {
                winner = i;
            }
        }
        lastPot = pot;
        for (Seat s : seats) {
            lastPot += s.bet;
            s.bet = 0;
        }
        pot = 0;
        if (winner >= 0) {
            seats[winner].stack += lastPot;
            seats[winner].won += lastPot;
            lastWinner = winner;
            log(seats[winner].name + " wins " + lastPot + " — everyone else folded");
        }
        handOver = true;
        showdown = false;
        actor = -1;
        bustOut();
    }

    private void bustOut() {
        for (Seat s : seats) {
            if (!s.out && s.stack <= 0) {
                s.out = true;
                s.folded = true;
                finishOrder.add(s.name);
                log(s.name + " is out");
            }
        }
        updateGameOver();
    }

    private void updateGameOver() {
        if (liveCount() <= 1) {
            gameOver = true;
        }
    }

    // ------------------------------------------------------------------ helpers

    public Card[] cardsFor(int seat) {
        Card[] hole = seats[seat].hole;
        Card[] all = new Card[2 + boardCount];
        all[0] = hole[0];
        all[1] = hole[1];
        System.arraycopy(board, 0, all, 2, boardCount);
        return all;
    }

    public String handName(int seat) {
        if (seat < 0 || seat >= seats.length || seats[seat].hole[0] == null || boardCount < 3) {
            return "";
        }
        return Hand.name(Hand.best(cardsFor(seat)));
    }

    public int scoreFor(int seat) {
        if (seat < 0 || seat >= seats.length || seats[seat].hole[0] == null || boardCount < 3) {
            return -1;
        }
        return Hand.best(cardsFor(seat));
    }

    /** Winning five-card indices for a seat at showdown, or null before the board is complete. */
    public int[] bestFive(int seat) {
        if (boardCount < 5 || seats[seat].hole[0] == null) {
            return null;
        }
        int[] out = new int[5];
        Hand.best(cardsFor(seat), out);
        return out;
    }

    private void log(String line) {
        log.add(line);
        while (log.size() > 60) {
            log.remove(0);
        }
    }

    /** Sets the blinds for the next hand (tournament levels). */
    public void setBigBlind(int bb) {
        bigBlind = Math.max(2, bb);
    }

    // Card is a separate class outside this file and is not serializable, so cards travel in the
    // stream as their rank/suit codes while every other field uses default serialization.
    private void writeObject(ObjectOutputStream out) throws IOException {
        out.defaultWriteObject();
        for (Seat s : seats) {
            for (int i = 0; i < 2; i++) {
                writeCard(out, s.hole[i]);
            }
        }
        for (int i = 0; i < 5; i++) {
            writeCard(out, board[i]);
        }
    }

    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        for (Seat s : seats) {
            s.hole = new Card[2];
            for (int i = 0; i < 2; i++) {
                s.hole[i] = readCard(in);
            }
        }
        board = new Card[5];
        for (int i = 0; i < 5; i++) {
            board[i] = readCard(in);
        }
    }

    private static void writeCard(ObjectOutputStream out, Card card) throws IOException {
        out.writeBoolean(card != null);
        if (card != null) {
            out.writeInt(card.rank);
            out.writeInt(card.suit);
        }
    }

    private static Card readCard(ObjectInputStream in) throws IOException {
        return in.readBoolean() ? new Card(in.readInt(), in.readInt()) : null;
    }
}
