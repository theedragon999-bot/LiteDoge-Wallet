package info.litedoge.wallet.spades;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Spades for four players, no Android in here.
 *
 * <p>Cards are ints 0..51: suit * 13 + (rank - 2), suits clubs, diamonds, spades, hearts.
 * Seats 0 and 2 are partners, 1 and 3 are partners. Each hand is thirteen tricks: every player
 * bids once (zero is a nil bid), spades are trump, and spades may not be led until one has been
 * played off-suit. A team that makes its contract scores ten per bid trick plus one per overtrick
 * (a bag); ten bags cost a hundred. A failed contract costs ten per bid trick, and a nil bid is
 * plus or minus a hundred. A match is four hands.
 */
public final class Spades implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    public static final int BID = 0;
    public static final int PLAY = 1;
    public static final int HAND_OVER = 2;
    public static final int MATCH_OVER = 3;

    public static final int CLUBS = 0;
    public static final int DIAMONDS = 1;
    public static final int SPADES = 2;
    public static final int HEARTS = 3;

    public static final int HANDS = 4;
    public static final int NIL_BONUS = 100;
    public static final int BAG_LIMIT = 10;
    public static final int BAG_PENALTY = 100;

    public final String[] names = {"You", "Doge", "Chonk", "Howl"};

    @SuppressWarnings("unchecked")
    public final List<Integer>[] hand = new List[4];
    /** The bid each seat made this hand; zero means nil. */
    public final int[] bid = new int[4];
    public final boolean[] nil = new boolean[4];
    public final boolean[] hasBid = new boolean[4];
    /** Tricks won this hand, per seat. */
    public final int[] tricks = new int[4];
    /** Tricks won in the match, per seat, used only to order partners. */
    public final int[] matchTricks = new int[4];
    public final int[] played = new int[4];
    public final int[] lastTrick = {-1, -1, -1, -1};
    public final int[] teamTricks = new int[2];
    public final int[] score = new int[2];
    public final int[] bags = new int[2];
    public final int[] lastHand = new int[2];

    public int phase = BID;
    public int handsPlayed;
    public int dealer = -1;
    public int turn;
    public int trickLead = -1;
    public int trickSize;
    public int cardsPlayed;
    public int bidsPlaced;
    public boolean spadesBroken;
    public int lastTrickWinner = -1;
    public String message = "";

    private final Random rng;

    public Spades(long seed) {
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

    public static int teamOf(int seat) {
        return seat % 2;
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

    public static boolean isRed(int card) {
        return suit(card) == DIAMONDS || suit(card) == HEARTS;
    }

    public int teamTricks(int team) {
        return teamTricks[team];
    }

    /** The tricks this team must take, excluding nil bids. */
    public int contract(int team) {
        int sum = 0;
        for (int s = 0; s < 4; s++) {
            if (teamOf(s) == team && !nil[s]) {
                sum += bid[s];
            }
        }
        return sum;
    }

    public int teamScore(int team) {
        return score[team];
    }

    /** Seat holding the highest card of the trick so far. */
    public int trickWinnerSoFar() {
        if (trickLead < 0 || trickSize == 0) {
            return -1;
        }
        int led = suit(played[trickLead]);
        int best = -1;
        int winner = -1;
        for (int i = 0; i < 4; i++) {
            int seat = (trickLead + i) % 4;
            int card = played[seat];
            if (card < 0) {
                continue;
            }
            int s = suit(card);
            int power = s == SPADES ? 100 + rank(card) : s == led ? rank(card) : 0;
            if (power > best) {
                best = power;
                winner = seat;
            }
        }
        return winner;
    }

    public boolean partnerIsNil(int seat) {
        return nil[(seat + 2) % 4];
    }

    // ------------------------------------------------------------------ deal

    public void startHand() {
        dealer = (dealer + 1) % 4;
        handsPlayed++;
        List<Integer> deck = new ArrayList<Integer>(52);
        for (int i = 0; i < 52; i++) {
            deck.add(i);
        }
        Collections.shuffle(deck, rng);
        for (int s = 0; s < 4; s++) {
            hand[s].clear();
            for (int i = 0; i < 13; i++) {
                hand[s].add(deck.remove(deck.size() - 1));
            }
            sort(hand[s]);
            bid[s] = 0;
            nil[s] = false;
            hasBid[s] = false;
            tricks[s] = 0;
            played[s] = -1;
            lastTrick[s] = -1;
        }
        teamTricks[0] = 0;
        teamTricks[1] = 0;
        lastHand[0] = 0;
        lastHand[1] = 0;
        spadesBroken = false;
        trickLead = -1;
        trickSize = 0;
        cardsPlayed = 0;
        bidsPlaced = 0;
        lastTrickWinner = -1;
        phase = BID;
        turn = (dealer + 1) % 4;
        message = names[turn] + " bids first";
    }

    public void restart() {
        score[0] = 0;
        score[1] = 0;
        bags[0] = 0;
        bags[1] = 0;
        for (int i = 0; i < 4; i++) {
            matchTricks[i] = 0;
        }
        handsPlayed = 0;
        dealer = -1;
        startHand();
    }

    private static void sort(List<Integer> cards) {
        Collections.sort(cards, new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                int sa = suit(a), sb = suit(b);
                if (sa != sb) {
                    return sa - sb;
                }
                return rank(a) - rank(b);
            }
        });
    }

    // ------------------------------------------------------------------ bidding

    public boolean bid(int seat, int n) {
        if (phase != BID || seat != turn || n < 0 || n > 13) {
            return false;
        }
        bid[seat] = n;
        nil[seat] = n == 0;
        hasBid[seat] = true;
        bidsPlaced++;
        turn = (turn + 1) % 4;
        if (bidsPlaced == 4) {
            phase = PLAY;
            turn = (dealer + 1) % 4;
            message = "";
        } else {
            message = names[turn] + " to bid";
        }
        return true;
    }

    // ------------------------------------------------------------------ play

    public List<Integer> legalMoves(int seat) {
        List<Integer> out = new ArrayList<Integer>();
        if (phase != PLAY || seat != turn) {
            return out;
        }
        if (trickSize == 0) {
            boolean hasOther = false;
            for (int c : hand[seat]) {
                if (suit(c) != SPADES) {
                    hasOther = true;
                    break;
                }
            }
            for (int c : hand[seat]) {
                if (suit(c) == SPADES && !spadesBroken && hasOther) {
                    continue;
                }
                out.add(c);
            }
        } else {
            int led = suit(played[trickLead]);
            boolean follow = false;
            for (int c : hand[seat]) {
                if (suit(c) == led) {
                    follow = true;
                    break;
                }
            }
            for (int c : hand[seat]) {
                if (!follow || suit(c) == led) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    public boolean play(int seat, int card) {
        if (phase != PLAY || seat != turn) {
            return false;
        }
        if (!legalMoves(seat).contains(card)) {
            message = "Follow suit";
            return false;
        }
        hand[seat].remove(Integer.valueOf(card));
        if (trickSize == 0) {
            // Clear the last trick only when the new one starts, so the table shows the result.
            for (int i = 0; i < 4; i++) {
                played[i] = -1;
            }
            trickLead = seat;
        }
        played[seat] = card;
        trickSize++;
        cardsPlayed++;
        if (suit(card) == SPADES) {
            spadesBroken = true;
        }
        if (trickSize == 4) {
            finishTrick();
        } else {
            turn = (turn + 1) % 4;
        }
        return true;
    }

    private void finishTrick() {
        int winner = trickWinnerSoFar();
        for (int i = 0; i < 4; i++) {
            lastTrick[i] = played[i];
        }
        tricks[winner]++;
        matchTricks[winner]++;
        teamTricks[teamOf(winner)]++;
        lastTrickWinner = winner;
        trickSize = 0;
        trickLead = -1;
        turn = winner;
        message = names[winner] + " takes the trick";
        if (hand[0].isEmpty()) {
            scoreHand();
            phase = handsPlayed >= HANDS ? MATCH_OVER : HAND_OVER;
        }
    }

    // ------------------------------------------------------------------ scoring

    /** Scores the hand just played. Public so it can be checked directly. */
    public void scoreHand() {
        for (int t = 0; t < 2; t++) {
            int contract = contract(t);
            int made = teamTricks[t];
            int delta;
            if (made >= contract) {
                int overtricks = made - contract;
                delta = contract * 10 + overtricks;
                bags[t] += overtricks;
            } else {
                delta = -contract * 10;
            }
            for (int s = 0; s < 4; s++) {
                if (teamOf(s) == t && nil[s]) {
                    delta += tricks[s] == 0 ? NIL_BONUS : -NIL_BONUS;
                }
            }
            if (bags[t] >= BAG_LIMIT) {
                delta -= BAG_PENALTY;
                bags[t] -= BAG_LIMIT;
            }
            score[t] += delta;
            lastHand[t] = delta;
        }
        message = "Hand " + handsPlayed + " scored";
    }

    /** Places for the seats: the better team takes first and second. */
    public int placeFor(int seat) {
        int team = teamOf(seat);
        int other = 1 - team;
        boolean won;
        if (score[team] != score[other]) {
            won = score[team] > score[other];
        } else {
            int mine = matchTricks[seat] + matchTricks[(seat + 2) % 4];
            int theirs = matchTricks[other] + matchTricks[(other + 2) % 4];
            won = mine != theirs ? mine > theirs : team == 0;
        }
        int start = won ? 1 : 3;
        int partner = (seat + 2) % 4;
        if (matchTricks[seat] > matchTricks[partner]) {
            return start;
        }
        if (matchTricks[seat] < matchTricks[partner]) {
            return start + 1;
        }
        return seat < partner ? start : start + 1;
    }

    public int winner() {
        if (score[0] == score[1]) {
            return -1;
        }
        return score[0] > score[1] ? 0 : 1;
    }
}
