package info.litedoge.wallet.solitaire;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Klondike solitaire: draw one from the stock, unlimited redeals, seven tableau piles, four
 * foundations. Pure Java with a seeded shuffle, so deals are reproducible and the rules,
 * scoring and undo can be tested without a device.
 *
 * <p>Cards are packed as {@code rank * 4 + suit}, rank 0 = ace and 12 = king.
 */
public final class Klondike implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final int STOCK = -1;
    public static final int WASTE = -2;
    /** Foundation pile base: {@code FOUNDATION + suit}. */
    public static final int FOUNDATION = 0;
    /** Tableau pile base: {@code TABLEAU + pile}. */
    public static final int TABLEAU = 10;

    public static final int CLUBS = 0, DIAMONDS = 1, HEARTS = 2, SPADES = 3;

    private final List<Integer> stock = new ArrayList<Integer>();
    private final List<Integer> waste = new ArrayList<Integer>();
    private final List<List<Integer>> tableau = new ArrayList<List<Integer>>();
    private final int[] faceUp = new int[7];
    private final int[] foundation = new int[4];
    private final List<Snapshot> history = new ArrayList<Snapshot>();

    private int moves;
    private int score;

    /** A fresh deal from a seeded shuffle. */
    public Klondike(long seed) {
        for (int i = 0; i < 7; i++) {
            tableau.add(new ArrayList<Integer>());
        }
        deal(shuffled(seed));
    }

    private Klondike() {
        for (int i = 0; i < 7; i++) {
            tableau.add(new ArrayList<Integer>());
        }
    }

    /**
     * Test hook: builds an exact position. Foundations are always ace-up in suit order, so only
     * their sizes are needed. {@code faceUpFrom[p]} is the first face-up index in tableau pile p.
     */
    public static Klondike position(int[][] cards, int[] faceUpFrom, int[] foundationSizes,
                                    int[] stockCards, int[] wasteCards) {
        Klondike k = new Klondike();
        for (int p = 0; p < 7; p++) {
            List<Integer> pile = k.tableau.get(p);
            int[] row = p < cards.length && cards[p] != null ? cards[p] : new int[0];
            for (int c : row) {
                pile.add(c);
            }
            k.faceUp[p] = p < faceUpFrom.length && faceUpFrom[p] >= 0
                    && faceUpFrom[p] <= row.length ? faceUpFrom[p] : 0;
        }
        for (int s = 0; s < 4; s++) {
            k.foundation[s] = s < foundationSizes.length ? foundationSizes[s] : 0;
        }
        for (int c : stockCards) {
            k.stock.add(c);
        }
        for (int c : wasteCards) {
            k.waste.add(c);
        }
        return k;
    }

    // ------------------------------------------------------------------ deal

    private static int[] shuffled(long seed) {
        int[] deck = new int[52];
        for (int i = 0; i < 52; i++) {
            deck[i] = i;
        }
        Random rng = new Random(seed);
        for (int i = 51; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        return deck;
    }

    private void deal(int[] deck) {
        stock.clear();
        waste.clear();
        history.clear();
        moves = 0;
        score = 0;
        for (int s = 0; s < 4; s++) {
            foundation[s] = 0;
        }
        int k = 0;
        for (int pile = 0; pile < 7; pile++) {
            List<Integer> t = tableau.get(pile);
            t.clear();
            for (int i = 0; i <= pile; i++) {
                t.add(deck[k++]);
            }
            faceUp[pile] = pile;
        }
        while (k < 52) {
            stock.add(deck[k++]);
        }
    }

    /** A new deal from a fresh shuffle. */
    public void newDeal() {
        deal(shuffled(System.nanoTime()));
    }

    // ------------------------------------------------------------------ cards

    public static int rank(int card) {
        return card / 4;
    }

    public static int suit(int card) {
        return card % 4;
    }

    public static boolean red(int card) {
        return suit(card) == DIAMONDS || suit(card) == HEARTS;
    }

    /** Ace, two … ten, jack, queen, king. */
    public static String rankName(int card) {
        String[] names = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};
        return names[rank(card)];
    }

    public static String suitName(int card) {
        String[] suits = {"\u2663", "\u2666", "\u2665", "\u2660"};
        return suits[suit(card)];
    }

    public int count(int pile) {
        if (pile == STOCK) {
            return stock.size();
        }
        if (pile == WASTE) {
            return waste.size();
        }
        if (pile >= FOUNDATION && pile < FOUNDATION + 4) {
            return foundation[pile - FOUNDATION];
        }
        if (pile >= TABLEAU && pile < TABLEAU + 7) {
            return tableau.get(pile - TABLEAU).size();
        }
        return 0;
    }

    public int cardAt(int pile, int index) {
        if (pile == STOCK) {
            return stock.get(index);
        }
        if (pile == WASTE) {
            return waste.get(index);
        }
        if (pile >= FOUNDATION && pile < FOUNDATION + 4) {
            return index * 4 + (pile - FOUNDATION);
        }
        return tableau.get(pile - TABLEAU).get(index);
    }

    public int top(int pile) {
        int n = count(pile);
        return n == 0 ? -1 : cardAt(pile, n - 1);
    }

    public boolean isFaceUp(int pile, int index) {
        if (pile >= TABLEAU && pile < TABLEAU + 7) {
            return index >= faceUp[pile - TABLEAU];
        }
        return true;
    }

    public int stockSize() {
        return stock.size();
    }

    public int wasteSize() {
        return waste.size();
    }

    public int foundationSize(int suit) {
        return foundation[suit];
    }

    public int score() {
        return score;
    }

    public int moves() {
        return moves;
    }

    /** Bonus added to the score when the deal is solved: quicker is better. */
    public static int timeBonus(int seconds) {
        return Math.max(0, 1200 - Math.max(0, seconds)) * 2;
    }

    public boolean won() {
        return foundation[0] == 13 && foundation[1] == 13
                && foundation[2] == 13 && foundation[3] == 13;
    }

    // ------------------------------------------------------------------ moves

    public boolean draw() {
        if (stock.isEmpty() && waste.isEmpty()) {
            return false;
        }
        push();
        if (stock.isEmpty()) {
            for (int i = waste.size() - 1; i >= 0; i--) {
                stock.add(waste.get(i));
            }
            waste.clear();
        } else {
            waste.add(stock.remove(stock.size() - 1));
        }
        moves++;
        return true;
    }

    /** True when the face-up cards from {@code index} down form a movable alternating run. */
    public boolean runValid(int pile, int index) {
        if (pile < TABLEAU || pile >= TABLEAU + 7) {
            return false;
        }
        List<Integer> t = tableau.get(pile - TABLEAU);
        if (index < faceUp[pile - TABLEAU] || index >= t.size()) {
            return false;
        }
        for (int i = index; i + 1 < t.size(); i++) {
            int a = t.get(i);
            int b = t.get(i + 1);
            if (rank(b) != rank(a) - 1 || red(a) == red(b)) {
                return false;
            }
        }
        return true;
    }

    public boolean canMove(int from, int index, int to) {
        if (from == to || from == STOCK || to == STOCK) {
            return false;
        }
        int card;
        if (from == WASTE) {
            if (index != waste.size() - 1) {
                return false;
            }
            card = waste.get(index);
        } else if (from >= FOUNDATION && from < FOUNDATION + 4) {
            int suit = from - FOUNDATION;
            if (index != foundation[suit] - 1) {
                return false;
            }
            card = index * 4 + suit;
        } else if (from >= TABLEAU && from < TABLEAU + 7) {
            if (!runValid(from, index)) {
                return false;
            }
            card = tableau.get(from - TABLEAU).get(index);
        } else {
            return false;
        }

        if (to >= FOUNDATION && to < FOUNDATION + 4) {
            if (from >= TABLEAU && index != count(from) - 1) {
                return false;   // only the top card leaves a pile for a foundation
            }
            int suit = to - FOUNDATION;
            return suit(card) == suit && rank(card) == foundation[suit];
        }
        if (to >= TABLEAU && to < TABLEAU + 7) {
            List<Integer> t = tableau.get(to - TABLEAU);
            if (t.isEmpty()) {
                return rank(card) == 12;
            }
            int dest = t.get(t.size() - 1);
            return rank(dest) == rank(card) + 1 && red(dest) != red(card);
        }
        return false;
    }

    public boolean move(int from, int index, int to) {
        if (!canMove(from, index, to)) {
            return false;
        }
        push();
        int card = cardAt(from, index);
        List<Integer> moved = new ArrayList<Integer>();
        if (from == WASTE) {
            moved.add(waste.remove(waste.size() - 1));
        } else if (from >= FOUNDATION && from < FOUNDATION + 4) {
            int suit = from - FOUNDATION;
            foundation[suit]--;
            moved.add(card);
        } else {
            int pile = from - TABLEAU;
            List<Integer> t = tableau.get(pile);
            while (t.size() > index) {
                moved.add(0, t.remove(t.size() - 1));
            }
            if (!t.isEmpty() && faceUp[pile] == t.size()) {
                faceUp[pile] = t.size() - 1;
                score += 5;
            }
        }

        if (to >= FOUNDATION && to < FOUNDATION + 4) {
            foundation[to - FOUNDATION]++;
            score += 10;
        } else {
            tableau.get(to - TABLEAU).addAll(moved);
            if (from == WASTE) {
                score += 5;
            } else if (from >= FOUNDATION && from < FOUNDATION + 4) {
                score = Math.max(0, score - 15);
            }
        }
        moves++;
        return true;
    }

    /** Double-tap helper: foundation first, then any tableau pile. */
    public boolean autoMove(int from, int index) {
        if (from == STOCK) {
            return false;
        }
        int to = FOUNDATION + suit(cardAt(from, index));
        if (canMove(from, index, to)) {
            return move(from, index, to);
        }
        for (int p = 0; p < 7; p++) {
            if (canMove(from, index, TABLEAU + p)) {
                return move(from, index, TABLEAU + p);
            }
        }
        return false;
    }

    public boolean undo() {
        if (history.isEmpty()) {
            return false;
        }
        Snapshot s = history.remove(history.size() - 1);
        restore(stock, s.stock);
        restore(waste, s.waste);
        for (int p = 0; p < 7; p++) {
            restore(tableau.get(p), s.tab[p]);
            faceUp[p] = s.faceUp[p];
        }
        System.arraycopy(s.foundation, 0, foundation, 0, 4);
        moves = s.moves;
        score = s.score;
        return true;
    }

    public int undoDepth() {
        return history.size();
    }

    // ------------------------------------------------------------------ state

    private void push() {
        Snapshot s = new Snapshot();
        s.stock = toArray(stock);
        s.waste = toArray(waste);
        s.faceUp = faceUp.clone();
        s.foundation = foundation.clone();
        s.tab = new int[7][];
        for (int p = 0; p < 7; p++) {
            s.tab[p] = toArray(tableau.get(p));
        }
        s.moves = moves;
        s.score = score;
        history.add(s);
    }

    private static int[] toArray(List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static void restore(List<Integer> list, int[] values) {
        list.clear();
        for (int v : values) {
            list.add(v);
        }
    }

    private static final class Snapshot implements Serializable {
        private static final long serialVersionUID = 1L;

        int[] stock;
        int[] waste;
        int[] faceUp;
        int[] foundation;
        int[][] tab;
        int moves;
        int score;
    }
}
