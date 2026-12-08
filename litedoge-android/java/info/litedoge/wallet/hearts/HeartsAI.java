package info.litedoge.wallet.hearts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * The table's other three players. They pass danger first, keep out of tricks that carry points,
 * dump the queen of spades the moment they are void, and lead low. A seeded slip keeps them
 * human rather than perfect.
 */
public final class HeartsAI {

    private final Random rng;
    private final float slip;

    public HeartsAI(long seed, float slip) {
        this.rng = new Random(seed);
        this.slip = slip;
    }

    /** Three cards to pass: the queen, high spades, high hearts, then the top of a long suit. */
    public int[] pass(Hearts h, int seat) {
        final List<Integer> cards = new ArrayList<Integer>(h.hand[seat]);
        Collections.sort(cards, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return danger(b) - danger(a);
            }
        });
        int[] out = new int[3];
        int n = 0;
        for (int c : cards) {
            if (c == Hearts.TWO_CLUBS) {
                continue;
            }
            out[n++] = c;
            if (n == 3) {
                break;
            }
        }
        if (n < 3) {
            for (int c : cards) {
                if (!contains(out, n, c)) {
                    out[n++] = c;
                }
                if (n == 3) {
                    break;
                }
            }
        }
        return out;
    }

    private static boolean contains(int[] a, int n, int c) {
        for (int i = 0; i < n; i++) {
            if (a[i] == c) {
                return true;
            }
        }
        return false;
    }

    private static int danger(int c) {
        int s = Hearts.suit(c);
        int r = Hearts.rank(c);
        if (c == Hearts.QUEEN_SPADES) {
            return 120;
        }
        if (s == Hearts.SPADES) {
            return 40 + r;
        }
        if (s == Hearts.HEARTS) {
            return 30 + r;
        }
        return r;
    }

    public int play(Hearts h, int seat) {
        List<Integer> legal = h.legal(seat);
        if (legal.isEmpty()) {
            return -1;
        }
        if (rng.nextFloat() < slip) {
            return legal.get(rng.nextInt(legal.size()));
        }
        if (h.trickSize == 0) {
            return lead(h, seat, legal);
        }
        return follow(h, seat, legal);
    }

    private int lead(Hearts h, int seat, List<Integer> legal) {
        boolean holdingQueen = h.hand[seat].contains(Hearts.QUEEN_SPADES);
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int c : legal) {
            int s = Hearts.suit(c);
            int r = Hearts.rank(c);
            if (s == Hearts.HEARTS && h.heartsBroken) {
                return c;      // shed the point card while it is cheap
            }
            int score = r;
            if (s == Hearts.SPADES && holdingQueen) {
                score += 60;   // do not lead into the queen
            }
            if (s == Hearts.HEARTS) {
                score += 200;  // never lead a heart before it is broken
            }
            if (score < bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best >= 0 ? best : legal.get(0);
    }

    private int follow(Hearts h, int seat, List<Integer> legal) {
        int leadSuit = Hearts.suit(h.played[h.trickLead]);
        int trickRank = 0;
        int points = 0;
        boolean queenOut = false;
        for (int i = 0; i < 4; i++) {
            int c = h.played[i];
            if (c < 0) {
                continue;
            }
            if (c == Hearts.QUEEN_SPADES) {
                queenOut = true;
            }
            if (Hearts.suit(c) == Hearts.HEARTS) {
                points += 1;
            }
            if (Hearts.suit(c) == leadSuit) {
                trickRank = Math.max(trickRank, Hearts.rank(c));
            }
        }
        boolean last = h.trickSize == 3;
        List<Integer> sorted = new ArrayList<Integer>(legal);
        Collections.sort(sorted);

        boolean following = Hearts.suit(sorted.get(0)) == leadSuit;
        if (!following) {
            // Void: shed the queen, then the highest heart, then the highest card.
            if (sorted.contains(Hearts.QUEEN_SPADES)) {
                return Hearts.QUEEN_SPADES;
            }
            int heart = -1;
            int high = -1;
            for (int c : sorted) {
                if (Hearts.suit(c) == Hearts.HEARTS && (heart < 0
                        || Hearts.rank(c) > Hearts.rank(heart))) {
                    heart = c;
                }
                if (high < 0 || Hearts.rank(c) > Hearts.rank(high)) {
                    high = c;
                }
            }
            if (heart >= 0) {
                return heart;
            }
            return high >= 0 ? high : sorted.get(0);
        }

        // Following suit: play under the current best if possible, to stay out of the trick.
        int under = -1;
        for (int c : sorted) {
            if (Hearts.rank(c) < trickRank) {
                under = c;
                break;
            }
        }
        if (!last) {
            if (under >= 0) {
                return under;
            }
            return sorted.get(0);
        }
        // Last to play: duck a trick that carries points whenever a lower card exists.
        if (points == 0 && !queenOut) {
            return sorted.get(0);
        }
        if (under >= 0) {
            return under;
        }
        return sorted.get(0);
    }
}
