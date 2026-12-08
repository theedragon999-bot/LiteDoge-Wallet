package info.litedoge.wallet.blackjack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Four-seat blackjack against a single dealer: six decks, fixed 50-chip bets, eight hands a
 * match, blackjack pays 3:2, the dealer stands on every 17. No splits and no insurance, by
 * design — the table stays one decision wide and every hand settles the same way.
 */
public final class Blackjack implements java.io.Serializable {

    public static final int SEATS = 4;
    public static final int DEALER = 4;
    public static final int HANDS = 8;
    public static final int START_CHIPS = 500;
    public static final int BET = 50;

    public static final int HIT = 0;
    public static final int STAND = 1;
    public static final int DOUBLE = 2;

    public static final class Card implements java.io.Serializable {
        public final int rank;
        public final int suit;

        public Card(int rank, int suit) {
            this.rank = rank;
            this.suit = suit;
        }

        public boolean red() {
            return suit == 1 || suit == 2;
        }

        public String rankText() {
            switch (rank) {
                case 1:
                    return "A";
                case 11:
                    return "J";
                case 12:
                    return "Q";
                case 13:
                    return "K";
                default:
                    return String.valueOf(rank);
            }
        }

        public String suitGlyph() {
            switch (suit) {
                case 0:
                    return "\u2660";
                case 1:
                    return "\u2665";
                case 2:
                    return "\u2666";
                default:
                    return "\u2663";
            }
        }
    }

    public static final class Seat implements java.io.Serializable {
        public final int index;
        public final String name;
        public int chips = START_CHIPS;
        public int bet;
        public boolean inHand;
        public boolean doubled;
        public boolean stood;
        public boolean busted;
        public boolean blackjack;
        public final List<Card> cards = new ArrayList<Card>();
        public int result;
        public String verdict = "";

        Seat(int index, String name) {
            this.index = index;
            this.name = name;
        }
    }

    public final Seat[] seats = new Seat[SEATS];
    public final List<Card> dealer = new ArrayList<Card>();
    /** 1-based; 0 before the first deal. */
    public int hand;
    /** 0-3 seat to act, DEALER when the table is done acting, -1 when the hand is settled. */
    public int turn = -1;
    public boolean holeHidden = true;
    public boolean handOver;
    public boolean matchOver;
    public String message = "";

    private final List<Card> shoe = new ArrayList<Card>();
    private final Random rng;
    private int pos;

    public Blackjack(long seed) {
        rng = new Random(seed);
        String[] names = {"You", "Doge", "Chonk", "Howl"};
        for (int i = 0; i < SEATS; i++) {
            seats[i] = new Seat(i, names[i]);
        }
        buildShoe();
    }

    private void buildShoe() {
        shoe.clear();
        for (int deck = 0; deck < 6; deck++) {
            for (int suit = 0; suit < 4; suit++) {
                for (int rank = 1; rank <= 13; rank++) {
                    shoe.add(new Card(rank, suit));
                }
            }
        }
        Collections.shuffle(shoe, rng);
        pos = 0;
    }

    public int shoeLeft() {
        return shoe.size() - pos;
    }

    public int shoeSize() {
        return shoe.size();
    }

    public void startMatch() {
        for (Seat s : seats) {
            s.chips = START_CHIPS;
            s.bet = 0;
            s.inHand = false;
            s.doubled = false;
            s.stood = false;
            s.busted = false;
            s.blackjack = false;
            s.cards.clear();
            s.result = 0;
            s.verdict = "";
        }
        dealer.clear();
        hand = 0;
        matchOver = false;
        handOver = false;
        holeHidden = true;
        turn = -1;
        message = "";
        nextHand();
    }

    /** Deals the next hand, or closes the match after the eighth. */
    public void nextHand() {
        if (matchOver) {
            return;
        }
        if (hand >= HANDS) {
            matchOver = true;
            handOver = true;
            turn = -1;
            message = "Match complete";
            return;
        }
        hand++;
        if (shoeLeft() < 60) {
            buildShoe();
        }
        dealer.clear();
        handOver = false;
        holeHidden = true;
        for (Seat s : seats) {
            s.cards.clear();
            s.result = 0;
            s.verdict = "";
            s.doubled = false;
            s.stood = false;
            s.busted = false;
            s.blackjack = false;
            int wager = Math.min(BET, s.chips);
            s.inHand = wager > 0;
            s.bet = wager;
            s.chips -= wager;
        }
        for (int i = 0; i < 2; i++) {
            for (Seat s : seats) {
                if (s.inHand) {
                    s.cards.add(draw());
                }
            }
            dealer.add(draw());
        }
        for (Seat s : seats) {
            if (s.inHand && total(s.cards) == 21) {
                s.blackjack = true;
                s.stood = true;
            }
        }
        message = "Hand " + hand + " of " + HANDS;
        turn = nextActor(0);
    }

    private Card draw() {
        if (pos >= shoe.size()) {
            buildShoe();
        }
        return shoe.get(pos++);
    }

    private int nextActor(int from) {
        for (int i = from; i < SEATS; i++) {
            Seat s = seats[i];
            if (s.inHand && !s.stood && !s.busted && !s.blackjack) {
                return i;
            }
        }
        return DEALER;
    }

    public boolean canHit(int seat) {
        return seat == turn && !handOver && seat >= 0 && seat < SEATS;
    }

    public boolean canStand(int seat) {
        return canHit(seat);
    }

    public boolean canDouble(int seat) {
        if (!canHit(seat)) {
            return false;
        }
        Seat s = seats[seat];
        return s.cards.size() == 2 && s.chips >= s.bet && !s.doubled;
    }

    /** Applies one action for the seat on turn. Returns false when the action is not legal. */
    public boolean act(int seat, int action) {
        if (handOver || seat != turn || seat < 0 || seat >= SEATS) {
            return false;
        }
        Seat s = seats[seat];
        if (!s.inHand || s.stood || s.busted) {
            return false;
        }
        switch (action) {
            case HIT:
                s.cards.add(draw());
                if (total(s.cards) > 21) {
                    s.busted = true;
                    s.verdict = "Bust";
                } else if (total(s.cards) == 21) {
                    s.stood = true;
                }
                break;
            case STAND:
                s.stood = true;
                break;
            case DOUBLE:
                if (!canDouble(seat)) {
                    return false;
                }
                s.chips -= s.bet;
                s.bet *= 2;
                s.doubled = true;
                s.stood = true;
                s.cards.add(draw());
                if (total(s.cards) > 21) {
                    s.busted = true;
                    s.verdict = "Bust";
                }
                break;
            default:
                return false;
        }
        message = s.name + (action == HIT ? " hits" : action == DOUBLE ? " doubles" : " stands");
        turn = nextActor(seat + 1);
        return true;
    }

    /** Reveals the hole card, draws to 17, and settles every seat. */
    public void playDealer() {
        if (handOver || turn != DEALER) {
            return;
        }
        holeHidden = false;
        while (total(dealer) < 17) {
            dealer.add(draw());
        }
        settle();
    }

    private void settle() {
        handOver = true;
        turn = -1;
        int dt = total(dealer);
        boolean dbj = isBlackjack(dealer);
        for (Seat s : seats) {
            if (!s.inHand) {
                s.result = 0;
                s.verdict = "Sits out";
                continue;
            }
            int pt = total(s.cards);
            int net = net(pt, s.busted, s.blackjack, dt, dbj, s.bet);
            s.chips += s.bet + net;
            s.result = net;
            if (s.busted) {
                s.verdict = "Bust";
            } else if (s.blackjack && dbj) {
                s.verdict = "Push";
            } else if (s.blackjack) {
                s.verdict = "Blackjack";
            } else if (dbj) {
                s.verdict = "Dealer blackjack";
            } else if (dt > 21) {
                s.verdict = "Dealer busts";
            } else if (pt > dt) {
                s.verdict = "Win";
            } else if (pt < dt) {
                s.verdict = "Lose";
            } else {
                s.verdict = "Push";
            }
        }
        message = "Dealer " + dt + (dt > 21 ? " · bust" : "");
    }

    /**
     * Net chips for a settled hand, with the stake already taken at the deal: a win returns
     * the stake plus one bet, a blackjack plus three halves, a loss loses the stake.
     */
    public static int net(int playerTotal, boolean busted, boolean playerBlackjack,
                          int dealerTotal, boolean dealerBlackjack, int bet) {
        if (busted) {
            return -bet;
        }
        if (playerBlackjack) {
            return dealerBlackjack ? 0 : bet * 3 / 2;
        }
        if (dealerBlackjack) {
            return -bet;
        }
        if (dealerTotal > 21) {
            return bet;
        }
        if (playerTotal > dealerTotal) {
            return bet;
        }
        if (playerTotal < dealerTotal) {
            return -bet;
        }
        return 0;
    }

    public static int total(List<Card> cards) {
        int sum = 0;
        int aces = 0;
        for (Card c : cards) {
            if (c.rank == 1) {
                aces++;
                sum += 11;
            } else {
                sum += Math.min(10, c.rank);
            }
        }
        while (sum > 21 && aces > 0) {
            sum -= 10;
            aces--;
        }
        return sum;
    }

    public int total(int seat) {
        return seat == DEALER ? total(dealer) : total(seats[seat].cards);
    }

    public boolean soft(int seat) {
        List<Card> cards = seat == DEALER ? dealer : seats[seat].cards;
        int aces = 0;
        for (Card c : cards) {
            if (c.rank == 1) {
                aces++;
            }
        }
        return aces > 0 && total(cards) <= 21 && total(cards) + 10 <= 21;
    }

    public static boolean isBlackjack(List<Card> cards) {
        return cards.size() == 2 && total(cards) == 21;
    }

    /** Value of the dealer's up card, ace high. */
    public int dealerUp() {
        if (dealer.isEmpty()) {
            return 10;
        }
        Card c = dealer.get(0);
        return c.rank == 1 ? 11 : Math.min(10, c.rank);
    }

    public int place(int seat) {
        int place = 1;
        for (int i = 0; i < SEATS; i++) {
            if (i == seat) {
                continue;
            }
            if (seats[i].chips > seats[seat].chips
                    || (seats[i].chips == seats[seat].chips && i < seat)) {
                place++;
            }
        }
        return place;
    }
}
