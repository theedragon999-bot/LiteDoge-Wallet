package info.litedoge.wallet.hearts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Hearts for four players, no Android in here.
 *
 * <p>Cards are ints 0..51: suit * 13 + (rank - 2), suits clubs, diamonds, spades, hearts.
 * Passing rotates left, right, across, then a hold hand. The holder of the two of clubs leads
 * the first trick; hearts cannot be led until broken and cannot be discarded on the first trick;
 * the queen of spades is 13, every heart is 1, and taking all 26 turns the moon on the others.
 * A match is four hands; the lowest total wins.
 */
public final class Hearts implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    public static final int PASS = 0;
    public static final int PLAY = 1;
    public static final int HAND_OVER = 2;
    public static final int MATCH_OVER = 3;

    public static final int CLUBS = 0;
    public static final int DIAMONDS = 1;
    public static final int SPADES = 2;
    public static final int HEARTS = 3;

    public static final int HANDS = 4;
    public static final int QUEEN_SPADES = SPADES * 13 + 10;
    public static final int TWO_CLUBS = CLUBS * 13;

    public final String[] names = {"You", "Doge", "Chonk", "Howl"};

    @SuppressWarnings("unchecked")
    public final List<Integer>[] hand = new List[4];
    public final int[] played = new int[4];
    public final int[] lastTrick = {-1, -1, -1, -1};
    public final int[] taken = new int[4];
    public final int[] score = new int[4];
    public final int[][] passing = new int[4][3];
    public final boolean[] passed = new boolean[4];

    public int phase = PASS;
    public int handNumber;
    public int trickLead = -1;
    public int trickSize;
    public int turn;
    public int cardsPlayed;
    public boolean heartsBroken;
    public int lastTrickWinner = -1;
    public int lastTrickPoints;
    public String message = "";

    private final Random rng;

    public Hearts(long seed) {
        rng = new Random(seed);
        for (int i = 0; i < 4; i++) {
            hand[i] = new ArrayList<Integer>();
            played[i] = -1;
        }
    }

    // ------------------------------------------------------------------ cards

    public static int suit(int card) {
        return card / 13;
    }

    public static int rank(int card) {
        return card % 13 + 2;
    }

    public static String rankText(int card) {
        int r = rank(card);
        if (r <= 10) {
            return String.valueOf(r);
        }
        return r == 11 ? "J" : r == 12 ? "Q" : r == 13 ? "K" : "A";
    }

    public static String suitGlyph(int card) {
        switch (suit(card)) {
            case CLUBS:
                return "♣";
            case DIAMONDS:
                return "♦";
            case SPADES:
                return "♠";
            default:
                return "♥";
        }
    }

    public static boolean red(int card) {
        int s = suit(card);
        return s == DIAMONDS || s == HEARTS;
    }

    public static String cardName(int card) {
        return rankText(card) + suitGlyph(card);
    }

    // ------------------------------------------------------------------ deal

    /** 0 left, 1 right, 2 across, 3 hold — repeating, one per hand. */
    public int passDirection() {
        return handNumber % 4;
    }

    public boolean mustPass() {
        return passDirection() != 3;
    }

    public int passTarget(int seat) {
        switch (passDirection()) {
            case 0:
                return (seat + 1) % 4;
            case 1:
                return (seat + 3) % 4;
            case 2:
                return (seat + 2) % 4;
            default:
                return seat;
        }
    }

    public String passName() {
        switch (passDirection()) {
            case 0:
                return "left";
            case 1:
                return "right";
            case 2:
                return "across";
            default:
                return "";
        }
    }

    public void newMatch() {
        handNumber = 0;
        for (int i = 0; i < 4; i++) {
            score[i] = 0;
        }
        deal();
    }

    public void deal() {
        List<Integer> deck = new ArrayList<Integer>(52);
        for (int i = 0; i < 52; i++) {
            deck.add(i);
        }
        Collections.shuffle(deck, rng);
        for (int i = 0; i < 4; i++) {
            hand[i].clear();
            played[i] = -1;
            lastTrick[i] = -1;
            taken[i] = 0;
            passed[i] = false;
            for (int k = 0; k < 3; k++) {
                passing[i][k] = -1;
            }
        }
        for (int i = 0; i < 52; i++) {
            hand[i % 4].add(deck.get(i));
        }
        for (int i = 0; i < 4; i++) {
            Collections.sort(hand[i]);
        }
        heartsBroken = false;
        trickLead = -1;
        trickSize = 0;
        cardsPlayed = 0;
        lastTrickWinner = -1;
        lastTrickPoints = 0;
        message = "";
        phase = mustPass() ? PASS : PLAY;
        if (phase == PLAY) {
            turn = holderOf(TWO_CLUBS);
        } else {
            turn = 0;
        }
    }

    public int holderOf(int card) {
        for (int i = 0; i < 4; i++) {
            if (hand[i].contains(card)) {
                return i;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------ passing

    /** Stores a player's three cards; when all four have chosen the exchange happens. */
    public boolean choosePass(int seat, int[] cards) {
        if (phase != PASS || passed[seat] || cards == null || cards.length != 3) {
            return false;
        }
        boolean[] seen = new boolean[52];
        for (int c : cards) {
            if (c < 0 || c > 51 || seen[c] || !hand[seat].contains(c)) {
                return false;
            }
            seen[c] = true;
        }
        for (int i = 0; i < 3; i++) {
            passing[seat][i] = cards[i];
        }
        passed[seat] = true;
        if (allPassed()) {
            exchange();
        }
        return true;
    }

    public boolean allPassed() {
        for (int i = 0; i < 4; i++) {
            if (!passed[i]) {
                return false;
            }
        }
        return true;
    }

    private void exchange() {
        List<List<Integer>> out = new ArrayList<List<Integer>>();
        for (int i = 0; i < 4; i++) {
            out.add(new ArrayList<Integer>());
        }
        for (int seat = 0; seat < 4; seat++) {
            int to = passTarget(seat);
            for (int k = 0; k < 3; k++) {
                int c = passing[seat][k];
                hand[seat].remove(Integer.valueOf(c));
                out.get(to).add(c);
            }
        }
        for (int i = 0; i < 4; i++) {
            hand[i].addAll(out.get(i));
            Collections.sort(hand[i]);
        }
        phase = PLAY;
        cardsPlayed = 0;
        trickLead = -1;
        trickSize = 0;
        turn = holderOf(TWO_CLUBS);
        message = "Cards passed " + passName();
    }

    // ------------------------------------------------------------------ play

    public List<Integer> legal(int seat) {
        List<Integer> out = new ArrayList<Integer>();
        if (phase != PLAY || seat < 0 || seat > 3 || turn != seat) {
            return out;
        }
        List<Integer> h = hand[seat];
        if (h.isEmpty()) {
            return out;
        }
        if (trickSize == 0) {
            if (cardsPlayed == 0 && h.contains(TWO_CLUBS)) {
                out.add(TWO_CLUBS);
                return out;
            }
            boolean hasPlain = false;
            for (int c : h) {
                if (suit(c) != HEARTS) {
                    hasPlain = true;
                    break;
                }
            }
            for (int c : h) {
                if (heartsBroken || !hasPlain || suit(c) != HEARTS) {
                    out.add(c);
                }
            }
            if (out.isEmpty()) {
                out.addAll(h);
            }
            return out;
        }

        int leadSuit = suit(played[trickLead]);
        boolean follows = false;
        for (int c : h) {
            if (suit(c) == leadSuit) {
                follows = true;
                break;
            }
        }
        if (follows) {
            for (int c : h) {
                if (suit(c) == leadSuit) {
                    out.add(c);
                }
            }
        } else {
            out.addAll(h);
        }
        if (cardsPlayed < 4) {
            List<Integer> safe = new ArrayList<Integer>();
            for (int c : out) {
                if (suit(c) != HEARTS && c != QUEEN_SPADES) {
                    safe.add(c);
                }
            }
            if (!safe.isEmpty()) {
                return safe;
            }
        }
        return out;
    }

    public boolean play(int seat, int card) {
        if (!legal(seat).contains(card)) {
            return false;
        }
        hand[seat].remove(Integer.valueOf(card));
        if (trickSize == 0) {
            trickLead = seat;
        } else if (suit(card) == HEARTS) {
            heartsBroken = true;
        }
        played[seat] = card;
        cardsPlayed++;
        trickSize++;
        message = names[seat] + " played " + cardName(card);

        if (trickSize == 4) {
            resolveTrick();
        } else {
            turn = (seat + 1) % 4;
        }
        return true;
    }

    private void resolveTrick() {
        int leadSuit = suit(played[trickLead]);
        int winner = trickLead;
        int best = -1;
        int points = 0;
        for (int i = 0; i < 4; i++) {
            int c = played[i];
            if (c < 0) {
                continue;
            }
            if (suit(c) == leadSuit && rank(c) > best) {
                best = rank(c);
                winner = i;
            }
            if (suit(c) == HEARTS) {
                points += 1;
            } else if (c == QUEEN_SPADES) {
                points += 13;
            }
        }
        for (int i = 0; i < 4; i++) {
            lastTrick[i] = played[i];
        }
        taken[winner] += points;
        lastTrickWinner = winner;
        lastTrickPoints = points;
        message = names[winner] + " takes the trick"
                + (points > 0 ? " · " + points + (points == 1 ? " point" : " points") : "");
        for (int i = 0; i < 4; i++) {
            played[i] = -1;
        }
        trickLead = -1;
        trickSize = 0;
        turn = winner;
        if (hand[0].isEmpty() && hand[1].isEmpty() && hand[2].isEmpty() && hand[3].isEmpty()) {
            finishHand();
        }
    }

    public void finishHand() {
        int moon = -1;
        for (int i = 0; i < 4; i++) {
            if (taken[i] == 26) {
                moon = i;
            }
        }
        if (moon >= 0) {
            for (int i = 0; i < 4; i++) {
                if (i != moon) {
                    taken[i] += 26;
                }
            }
            taken[moon] = 0;
            message = names[moon] + " shot the moon!";
        }
        for (int i = 0; i < 4; i++) {
            score[i] += taken[i];
        }
        handNumber++;
        phase = handNumber >= HANDS ? MATCH_OVER : HAND_OVER;
        lastTrickWinner = -1;
        lastTrickPoints = 0;
    }

    public void nextHand() {
        if (phase == HAND_OVER) {
            deal();
        }
    }

    // ------------------------------------------------------------------ results

    public int placeFor(int seat) {
        int place = 1;
        for (int i = 0; i < 4; i++) {
            if (i != seat && score[i] < score[seat]) {
                place++;
            }
        }
        return place;
    }

    public int winner() {
        int best = 0;
        for (int i = 1; i < 4; i++) {
            if (score[i] < score[best]) {
                best = i;
            }
        }
        return best;
    }

    public int handTotal() {
        int total = 0;
        for (int i = 0; i < 4; i++) {
            total += taken[i];
        }
        return total;
    }
}
