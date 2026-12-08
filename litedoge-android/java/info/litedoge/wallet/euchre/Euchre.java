package info.litedoge.wallet.euchre;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Euchre: four seats in two partnerships, a 24-card deck, five tricks a hand. Pure Java and
 * deterministic for a seed, so a whole match can be replayed in a test.
 *
 * <p>Rules implemented: up-card order or pass, second round call of any suit but the turned one,
 * dealer picks up and discards, right and left bowers, follow suit if able, caller's team scores
 * 1 for three or four tricks, 2 for a sweep, 4 for a lone sweep, defenders get 2 on a euchre,
 * first partnership to 10 wins. A partner sits out when their side goes alone.
 */
public final class Euchre implements java.io.Serializable {

    public static final int PLAYERS = 4;
    public static final int HAND_SIZE = 5;
    public static final int BID1 = 0;
    public static final int BID2 = 1;
    public static final int DISCARD = 2;
    public static final int PLAY = 3;
    public static final int HAND_OVER = 4;
    public static final int GAME_OVER = 5;

    public static final int CLUBS = 0;
    public static final int DIAMONDS = 1;
    public static final int HEARTS = 2;
    public static final int SPADES = 3;

    public static final int[] TEAM = {0, 1, 0, 1};
    public static final String[] SUIT_NAMES = {"clubs", "diamonds", "hearts", "spades"};
    public static final String[] SUIT_GLYPHS = {"\u2663", "\u2666", "\u2665", "\u2660"};
    public static final String[] RANKS = {"9", "10", "J", "Q", "K", "A"};

    public static final class Card implements java.io.Serializable {
        public final int suit;
        public final int rank;

        public Card(int suit, int rank) {
            this.suit = suit;
            this.rank = rank;
        }

        public boolean red() {
            return suit == DIAMONDS || suit == HEARTS;
        }

        public String rankText() {
            return RANKS[rank];
        }

        public String suitGlyph() {
            return SUIT_GLYPHS[suit];
        }

        @Override
        public String toString() {
            return rankText() + suitGlyph();
        }
    }

    public final Card[][] hands = new Card[PLAYERS][HAND_SIZE + 1];
    public final int[] handCount = new int[PLAYERS];
    public final Card[] trick = new Card[PLAYERS];
    public final int[] trickSeat = new int[PLAYERS];
    public final List<Card> played = new ArrayList<Card>();
    public final List<String> log = new ArrayList<String>();

    public int dealer;
    public Card upCard;
    public int trump = -1;
    public int phase = BID1;
    public int turn;
    public int leader;
    public int caller = -1;
    public boolean alone;
    public int aloneSeat = -1;
    public int passes;
    public int trickCount;
    public int tricksPlayed;
    public final int[] tricks = new int[2];
    public final int[] score = new int[2];
    public int handNumber = 1;
    public int lastWinner = -1;
    public int lastTrickBest = -1;
    public int lastPoints;
    public int lastTeam = -1;
    public int winnerTeam = -1;
    public boolean handOver;
    public boolean gameOver;
    public String message = "";

    private final Random rng;

    public Euchre(long seed) {
        rng = new Random(seed);
        deal();
    }

    // ------------------------------------------------------------------ setup

    private void deal() {
        List<Card> deck = new ArrayList<Card>(24);
        for (int s = 0; s < 4; s++) {
            for (int r = 0; r < 6; r++) {
                deck.add(new Card(s, r));
            }
        }
        Collections.shuffle(deck, rng);
        for (int p = 0; p < PLAYERS; p++) {
            handCount[p] = HAND_SIZE;
            for (int i = 0; i < HAND_SIZE; i++) {
                hands[p][i] = deck.get(p * HAND_SIZE + i);
            }
            hands[p][HAND_SIZE] = null;
        }
        upCard = deck.get(PLAYERS * HAND_SIZE);
        trump = -1;
        caller = -1;
        alone = false;
        aloneSeat = -1;
        phase = BID1;
        passes = 0;
        turn = next(dealer);
        leader = turn;
        trickCount = 0;
        tricksPlayed = 0;
        tricks[0] = 0;
        tricks[1] = 0;
        handOver = false;
        gameOver = false;
        lastWinner = -1;
        lastTrickBest = -1;
        lastPoints = 0;
        lastTeam = -1;
        played.clear();
        for (int i = 0; i < PLAYERS; i++) {
            trick[i] = null;
            trickSeat[i] = -1;
        }
        message = name(dealer) + " deals \u00b7 " + upCard + " turned up";
        log.add(message);
    }

    public void nextHand() {
        if (gameOver) {
            return;
        }
        dealer = next(dealer);
        handNumber++;
        deal();
    }

    public void newMatch() {
        dealer = 0;
        score[0] = 0;
        score[1] = 0;
        handNumber = 1;
        winnerTeam = -1;
        log.clear();
        deal();
    }

    // ------------------------------------------------------------------ bidding

    public boolean canBid(int seat) {
        return (phase == BID1 || phase == BID2) && turn == seat;
    }

    public void orderUp(int seat, boolean goAlone) {
        if (phase != BID1 || seat != turn || upCard == null) {
            return;
        }
        trump = upCard.suit;
        caller = seat;
        alone = goAlone;
        aloneSeat = goAlone ? partner(seat) : -1;
        hands[dealer][handCount[dealer]++] = upCard;
        phase = DISCARD;
        turn = dealer;
        passes = 0;
        sortHuman();
        message = name(seat) + (goAlone ? " orders up alone \u00b7 " : " orders up ")
                + SUIT_NAMES[trump];
        log.add(message);
    }

    public void callSuit(int seat, int suit, boolean goAlone) {
        if (phase != BID2 || seat != turn || upCard == null || suit == upCard.suit) {
            return;
        }
        trump = suit;
        caller = seat;
        alone = goAlone;
        aloneSeat = goAlone ? partner(seat) : -1;
        phase = PLAY;
        startPlay();
        message = name(seat) + " calls " + SUIT_NAMES[suit] + (goAlone ? " alone" : "");
        log.add(message);
    }

    public void passBid(int seat) {
        if ((phase != BID1 && phase != BID2) || seat != turn) {
            return;
        }
        passes++;
        if (phase == BID1) {
            if (passes >= PLAYERS) {
                phase = BID2;
                passes = 0;
                turn = next(dealer);
                message = "Everyone passed \u00b7 pick a suit";
                log.add(message);
            } else {
                turn = next(seat);
            }
            return;
        }
        if (passes >= PLAYERS) {
            message = "Everyone passed again \u00b7 redeal";
            log.add(message);
            dealer = next(dealer);
            handNumber++;
            deal();
        } else {
            turn = next(seat);
        }
    }

    public void discard(int seat, int index) {
        if (phase != DISCARD || seat != dealer || index < 0 || index >= handCount[seat]) {
            return;
        }
        Card gone = hands[seat][index];
        for (int i = index; i < handCount[seat] - 1; i++) {
            hands[seat][i] = hands[seat][i + 1];
        }
        hands[seat][--handCount[seat]] = null;
        played.add(gone);
        phase = PLAY;
        startPlay();
        message = name(seat) + " discards";
        log.add(message);
    }

    public boolean awaitingDiscard() {
        return phase == DISCARD;
    }

    private void startPlay() {
        trickCount = 0;
        tricksPlayed = 0;
        tricks[0] = 0;
        tricks[1] = 0;
        leader = next(dealer);
        while (sitOut(leader)) {
            leader = next(leader);
        }
        turn = leader;
        phase = PLAY;
        sortHuman();
        message = "Trump " + SUIT_NAMES[trump] + " \u00b7 " + name(leader) + " leads";
    }

    /** Trump first, then suit, high cards first, so the hand reads like a real one. */
    private void sortHuman() {
        if (trump < 0 || handCount[0] <= 1) {
            return;
        }
        for (int i = 1; i < handCount[0]; i++) {
            Card c = hands[0][i];
            int j = i - 1;
            while (j >= 0 && before(c, hands[0][j])) {
                hands[0][j + 1] = hands[0][j];
                j--;
            }
            hands[0][j + 1] = c;
        }
    }

    private boolean before(Card a, Card b) {
        int sa = effectiveSuit(a) == trump ? 0 : 1;
        int sb = effectiveSuit(b) == trump ? 0 : 1;
        if (sa != sb) {
            return sa < sb;
        }
        if (a.suit != b.suit) {
            return a.suit < b.suit;
        }
        return a.rank > b.rank;
    }

    // ------------------------------------------------------------------ play

    public boolean sitOut(int seat) {
        return alone && seat == aloneSeat;
    }

    public int activePlayers() {
        return alone ? 3 : 4;
    }

    /** Indices into the hand the seat may legally play. */
    public List<Integer> legalMoves(int seat) {
        List<Integer> out = new ArrayList<Integer>();
        if (phase != PLAY || turn != seat || sitOut(seat)) {
            return out;
        }
        int led = trickCount == 0 ? -1 : effectiveSuit(trick[0]);
        boolean mustFollow = false;
        if (led >= 0) {
            for (int i = 0; i < handCount[seat]; i++) {
                if (effectiveSuit(hands[seat][i]) == led) {
                    mustFollow = true;
                    break;
                }
            }
        }
        for (int i = 0; i < handCount[seat]; i++) {
            if (!mustFollow || effectiveSuit(hands[seat][i]) == led) {
                out.add(i);
            }
        }
        return out;
    }

    public void play(int seat, int index) {
        if (phase != PLAY || turn != seat || sitOut(seat)) {
            return;
        }
        if (index < 0 || index >= handCount[seat]) {
            return;
        }
        if (!legalMoves(seat).contains(index)) {
            return;
        }
        Card card = hands[seat][index];
        for (int i = index; i < handCount[seat] - 1; i++) {
            hands[seat][i] = hands[seat][i + 1];
        }
        hands[seat][--handCount[seat]] = null;
        trick[trickCount] = card;
        trickSeat[trickCount] = seat;
        trickCount++;
        played.add(card);
        log.add(name(seat) + " plays " + card);
        if (trickCount >= activePlayers()) {
            resolveTrick();
        } else {
            turn = nextSeat(seat);
        }
    }

    public int effectiveSuit(Card c) {
        if (trump >= 0 && c.rank == 4 && c.suit == leftBowerSuit(trump)) {
            return trump;
        }
        return c.suit;
    }

    public boolean isTrump(Card c) {
        return trump >= 0 && effectiveSuit(c) == trump;
    }

    public boolean isRightBower(Card c) {
        return trump >= 0 && c.rank == 4 && c.suit == trump;
    }

    public boolean isLeftBower(Card c) {
        return trump >= 0 && c.rank == 4 && c.suit == leftBowerSuit(trump);
    }

    public static int leftBowerSuit(int trump) {
        if (trump == CLUBS) {
            return SPADES;
        }
        if (trump == SPADES) {
            return CLUBS;
        }
        if (trump == DIAMONDS) {
            return HEARTS;
        }
        return DIAMONDS;
    }

    /** Strength of a card inside a trick; the led suit is only needed for off-trump cards. */
    public int strength(Card c, int led) {
        if (isRightBower(c)) {
            return 100;
        }
        if (isLeftBower(c)) {
            return 99;
        }
        if (isTrump(c)) {
            return 60 + c.rank;
        }
        if (c.suit == led) {
            return c.rank;
        }
        return 0;
    }

    private void resolveTrick() {
        int led = effectiveSuit(trick[0]);
        int best = 0;
        for (int i = 1; i < trickCount; i++) {
            if (strength(trick[i], led) > strength(trick[best], led)) {
                best = i;
            }
        }
        lastTrickBest = trickSeat[best];
        int winner = trickSeat[best];
        lastWinner = winner;
        tricks[TEAM[winner]]++;
        tricksPlayed++;
        log.add(name(winner) + " takes the trick with " + trick[best]);
        for (int i = 0; i < PLAYERS; i++) {
            trick[i] = null;
            trickSeat[i] = -1;
        }
        trickCount = 0;
        leader = winner;
        turn = winner;
        if (tricksPlayed >= HAND_SIZE) {
            endHand();
        } else {
            message = name(winner) + " takes it \u00b7 " + tricks[0] + "\u2013" + tricks[1];
        }
    }

    private void endHand() {
        if (caller < 0) {
            return;
        }
        int callerTeam = TEAM[caller];
        int made = tricks[callerTeam];
        handOver = true;
        if (made >= 3) {
            lastPoints = made == 5 ? (alone ? 4 : 2) : 1;
            lastTeam = callerTeam;
            score[callerTeam] += lastPoints;
            message = name(caller) + "'s side " + (made == 5 ? "sweeps" : "makes it")
                    + " \u00b7 +" + lastPoints;
        } else {
            lastPoints = 2;
            lastTeam = 1 - callerTeam;
            score[lastTeam] += 2;
            message = name(caller) + "'s side is euchred \u00b7 opponents +2";
        }
        log.add(message);
        if (score[0] >= 10 || score[1] >= 10) {
            gameOver = true;
            winnerTeam = score[0] >= 10 ? 0 : 1;
            phase = GAME_OVER;
        } else {
            phase = HAND_OVER;
        }
    }

    // ------------------------------------------------------------------ helpers

    public int next(int seat) {
        return (seat + 1) % PLAYERS;
    }

    public int nextSeat(int seat) {
        int s = (seat + 1) % PLAYERS;
        while (sitOut(s)) {
            s = (s + 1) % PLAYERS;
        }
        return s;
    }

    public int partner(int seat) {
        return (seat + 2) % PLAYERS;
    }

    public String name(int seat) {
        switch (seat) {
            case 0:
                return "You";
            case 1:
                return "Doge";
            case 2:
                return "Chonk";
            default:
                return "Howl";
        }
    }

    @Override
    public String toString() {
        return "hand " + handNumber + " score " + score[0] + "-" + score[1]
                + " phase " + phase + " trump " + trump;
    }
}
