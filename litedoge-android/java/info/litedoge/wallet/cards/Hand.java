package info.litedoge.wallet.cards;

/**
 * Poker hand ranking. A five-card hand is packed into one int: category in the top nibble and
 * up to five rank tiebreakers below it, so comparing two scores is comparing two hands.
 */
public final class Hand {

    public static final int HIGH = 0;
    public static final int PAIR = 1;
    public static final int TWO_PAIR = 2;
    public static final int TRIPS = 3;
    public static final int STRAIGHT = 4;
    public static final int FLUSH = 5;
    public static final int FULL_HOUSE = 6;
    public static final int QUADS = 7;
    public static final int STRAIGHT_FLUSH = 8;

    private Hand() {
    }

    /** Best five-card score out of five, six or seven cards. */
    public static int best(Card[] cards) {
        return best(cards, null);
    }

    /**
     * Best score, and the indices of the five cards that make it when {@code out} is at least
     * five long, so the table can highlight the winning hand.
     */
    public static int best(Card[] cards, int[] out) {
        int n = cards == null ? 0 : cards.length;
        if (n < 5) {
            return -1;
        }
        int best = -1;
        int bi = 0, bj = 1, bk = 2, bl = 3, bm = 4;
        for (int i = 0; i < n - 4; i++) {
            for (int j = i + 1; j < n - 3; j++) {
                for (int k = j + 1; k < n - 2; k++) {
                    for (int l = k + 1; l < n - 1; l++) {
                        for (int m = l + 1; m < n; m++) {
                            int s = evaluate(cards[i], cards[j], cards[k], cards[l], cards[m]);
                            if (s > best) {
                                best = s;
                                bi = i;
                                bj = j;
                                bk = k;
                                bl = l;
                                bm = m;
                            }
                        }
                    }
                }
            }
        }
        if (out != null && out.length >= 5) {
            out[0] = bi;
            out[1] = bj;
            out[2] = bk;
            out[3] = bl;
            out[4] = bm;
        }
        return best;
    }

    public static String name(int score) {
        if (score < 0) {
            return "";
        }
        switch (score >>> 20) {
            case STRAIGHT_FLUSH:
                return "Straight flush";
            case QUADS:
                return "Four of a kind";
            case FULL_HOUSE:
                return "Full house";
            case FLUSH:
                return "Flush";
            case STRAIGHT:
                return "Straight";
            case TRIPS:
                return "Three of a kind";
            case TWO_PAIR:
                return "Two pair";
            case PAIR:
                return "Pair";
            default:
                return "High card";
        }
    }

    /** The five-card category, for strength heuristics. */
    public static int category(int score) {
        return score < 0 ? -1 : score >>> 20;
    }

    private static int evaluate(Card a, Card b, Card c, Card d, Card e) {
        int[] ranks = {a.rank, b.rank, c.rank, d.rank, e.rank};
        int[] cnt = new int[15];
        for (int r : ranks) {
            cnt[r]++;
        }
        boolean flush = a.suit == b.suit && b.suit == c.suit && c.suit == d.suit && d.suit == e.suit;

        int four = 0;
        int trips1 = 0;
        int trips2 = 0;
        int hiPair = 0;
        int loPair = 0;
        for (int v = 14; v >= 2; v--) {
            if (cnt[v] == 4) {
                four = v;
            } else if (cnt[v] == 3) {
                if (trips1 == 0) {
                    trips1 = v;
                } else {
                    trips2 = v;
                }
            } else if (cnt[v] == 2) {
                if (hiPair == 0) {
                    hiPair = v;
                } else {
                    loPair = v;
                }
            }
        }
        // Two trips in one five-card hand is a full house: the higher trips, the lower pair.
        int pair = hiPair > 0 ? hiPair : trips2;

        // Straight: five different ranks in a row, with the ace playing low around the wheel.
        int high = 0;
        boolean distinct = true;
        int[] sorted = ranks.clone();
        for (int i = 1; i < sorted.length; i++) {
            for (int j = i; j > 0 && sorted[j] > sorted[j - 1]; j--) {
                int t = sorted[j];
                sorted[j] = sorted[j - 1];
                sorted[j - 1] = t;
            }
        }
        for (int i = 1; i < sorted.length; i++) {
            if (sorted[i] == sorted[i - 1]) {
                distinct = false;
            }
        }
        if (distinct) {
            if (sorted[0] - sorted[4] == 4) {
                high = sorted[0];
            } else if (sorted[0] == 14 && sorted[1] == 5 && sorted[2] == 4
                    && sorted[3] == 3 && sorted[4] == 2) {
                high = 5;
            }
        }

        if (flush && high > 0) {
            return pack(STRAIGHT_FLUSH, high, 0, 0, 0, 0);
        }
        if (four > 0) {
            return pack(QUADS, four, kicker(cnt, four, 0, 0, 0), 0, 0, 0);
        }
        if (trips1 > 0 && pair > 0) {
            return pack(FULL_HOUSE, trips1, pair, 0, 0, 0);
        }
        if (flush) {
            return pack(FLUSH, sorted[0], sorted[1], sorted[2], sorted[3], sorted[4]);
        }
        if (high > 0) {
            return pack(STRAIGHT, high, 0, 0, 0, 0);
        }
        if (trips1 > 0) {
            int k1 = kicker(cnt, trips1, 0, 0, 0);
            int k2 = kicker(cnt, trips1, k1, 0, 0);
            return pack(TRIPS, trips1, k1, k2, 0, 0);
        }
        if (hiPair > 0 && loPair > 0) {
            return pack(TWO_PAIR, hiPair, loPair, kicker(cnt, hiPair, loPair, 0, 0), 0, 0);
        }
        if (hiPair > 0) {
            int k1 = kicker(cnt, hiPair, 0, 0, 0);
            int k2 = kicker(cnt, hiPair, k1, 0, 0);
            int k3 = kicker(cnt, hiPair, k1, k2, 0);
            return pack(PAIR, hiPair, k1, k2, k3, 0);
        }
        return pack(HIGH, sorted[0], sorted[1], sorted[2], sorted[3], sorted[4]);
    }

    /** Highest rank not used by the made hand(s), skipping up to three already-taken ranks. */
    private static int kicker(int[] cnt, int skip1, int skip2, int skip3, int skip4) {
        for (int v = 14; v >= 2; v--) {
            if (v == skip1 || v == skip2 || v == skip3 || v == skip4) {
                continue;
            }
            if (cnt[v] > 0) {
                return v;
            }
        }
        return 0;
    }

    private static int pack(int category, int a, int b, int c, int d, int e) {
        return (category << 20) | (a << 16) | (b << 12) | (c << 8) | (d << 4) | e;
    }
}
