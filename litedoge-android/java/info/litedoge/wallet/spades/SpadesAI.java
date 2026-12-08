package info.litedoge.wallet.spades;

import java.util.List;
import java.util.Random;

/**
 * The bots at the spades table. They count winners to bid, try to win tricks with the cheapest
 * card that beats the table, keep their partner's trick when the partner is not on nil, and take
 * a trick away from a partner who is on nil. A little randomness keeps them from being a drill.
 */
public final class SpadesAI {

    private final Random rng;

    public SpadesAI(long seed) {
        rng = new Random(seed);
    }

    // ------------------------------------------------------------------ bidding

    /** A bid from 1 to 7. Bots never bid nil, which keeps the table honest. */
    public int bid(Spades g, int seat) {
        List<Integer> h = g.hand[seat];
        int[] len = new int[4];
        double winners = 0;
        for (int c : h) {
            len[Spades.suit(c)]++;
        }
        for (int c : h) {
            int s = Spades.suit(c);
            int r = Spades.rank(c);
            if (s == Spades.SPADES) {
                if (r >= 13) {
                    winners += 1.0;
                } else if (r >= 11) {
                    winners += 0.6;
                } else if (r >= 9) {
                    winners += 0.25;
                }
            } else if (r == 14) {
                winners += 1.0;
            } else if (r == 13 && len[s] <= 3) {
                winners += 0.65;
            } else if (r == 12 && len[s] <= 2) {
                winners += 0.4;
            } else if (r == 13) {
                winners += 0.3;
            }
        }
        for (int s = 0; s < 4; s++) {
            if (s != Spades.SPADES && len[s] == 0) {
                winners += 0.4;
            }
        }
        int bid = (int) Math.round(winners + rng.nextDouble() * 0.35);
        return Math.max(1, Math.min(7, bid));
    }

    // ------------------------------------------------------------------ play

    public int play(Spades g, int seat) {
        List<Integer> legal = g.legalMoves(seat);
        if (legal.isEmpty()) {
            return -1;
        }
        if (rng.nextFloat() < 0.05f) {
            return legal.get(rng.nextInt(legal.size()));
        }
        if (g.trickSize == 0) {
            return lead(g, seat, legal);
        }
        int winner = g.trickWinnerSoFar();
        int partner = (seat + 2) % 4;
        int led = Spades.suit(g.played[g.trickLead]);
        if (winner == partner && !g.nil[partner]) {
            // The partner has the trick; do not overtake it.
            return lowest(legal);
        }
        int bestPower = winner < 0 ? -1 : cardPower(g.played[winner], led);
        int cheapestWin = -1;
        for (int c : legal) {
            int p = cardPower(c, led);
            if (p > bestPower && (cheapestWin < 0 || p < cardPower(cheapestWin, led))) {
                cheapestWin = c;
            }
        }
        if (cheapestWin >= 0) {
            return cheapestWin;
        }
        return discard(g, seat, legal);
    }

    private int lead(Spades g, int seat, List<Integer> legal) {
        for (int c : legal) {
            if (Spades.suit(c) != Spades.SPADES && Spades.rank(c) == 14) {
                return c;
            }
        }
        if (g.spadesBroken) {
            for (int c : legal) {
                if (Spades.suit(c) == Spades.SPADES && Spades.rank(c) == 14) {
                    return c;
                }
            }
        }
        if (g.nil[(seat + 2) % 4]) {
            return lowest(legal);
        }
        int[] len = new int[4];
        for (int c : g.hand[seat]) {
            len[Spades.suit(c)]++;
        }
        int suit = -1;
        int longest = -1;
        for (int s = 0; s < 4; s++) {
            if (s != Spades.SPADES && len[s] > longest) {
                longest = len[s];
                suit = s;
            }
        }
        int low = -1;
        for (int c : legal) {
            if (suit >= 0 && Spades.suit(c) == suit) {
                if (low < 0 || Spades.rank(c) < Spades.rank(low)) {
                    low = c;
                }
            }
        }
        return low >= 0 ? low : lowest(legal);
    }

    private int discard(Spades g, int seat, List<Integer> legal) {
        int nonSpade = -1;
        for (int c : legal) {
            if (Spades.suit(c) != Spades.SPADES) {
                if (nonSpade < 0 || Spades.rank(c) < Spades.rank(nonSpade)) {
                    nonSpade = c;
                }
            }
        }
        return nonSpade >= 0 ? nonSpade : lowest(legal);
    }

    private static int lowest(List<Integer> cards) {
        int low = cards.get(0);
        for (int c : cards) {
            if (Spades.rank(c) < Spades.rank(low)) {
                low = c;
            }
        }
        return low;
    }

    private static int cardPower(int card, int led) {
        if (Spades.suit(card) == Spades.SPADES) {
            return 100 + Spades.rank(card);
        }
        return Spades.suit(card) == led ? Spades.rank(card) : 0;
    }
}
