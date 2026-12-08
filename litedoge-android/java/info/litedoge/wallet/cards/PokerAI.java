package info.litedoge.wallet.cards;

import java.util.Random;

/**
 * A shibe with a card sense. Strength is a cheap but honest estimate: preflop it is built from
 * the two hole cards, after the flop from the best five-card hand. It folds when the price is
 * worse than the hand, raises when it is clearly ahead, and bluffs just often enough to be
 * unpleasant.
 */
public final class PokerAI {

    private final Random rng;
    private final float aggression;

    public PokerAI(long seed, float aggression) {
        this.rng = new Random(seed);
        this.aggression = Math.max(0f, Math.min(1f, aggression));
    }

    /** {kind, raiseTo} for the seat whose turn it is. */
    public int[] decide(Holdem h) {
        int seat = h.actor;
        if (seat < 0) {
            return new int[]{Holdem.CHECK, 0};
        }
        float strength = strength(h, seat);
        int call = h.toCall();
        float odds = call <= 0 ? 0f : call / (float) Math.max(1, h.potTotal() + call);
        float r = rng.nextFloat();

        if (call > 0 && strength < odds * 0.95f + 0.03f && r < 0.88f) {
            return new int[]{Holdem.FOLD, 0};
        }
        boolean valueRaise = strength > 0.66f - aggression * 0.08f;
        boolean bluff = strength < 0.3f && r < 0.05f + aggression * 0.06f;
        if (h.canRaise() && (valueRaise || bluff) && r < 0.35f + aggression * 0.45f) {
            float sizing = 0.45f + rng.nextFloat() * 0.45f;
            int to = h.currentBet + Math.max(h.minRaise, (int) (h.potTotal() * sizing));
            to = Math.min(to, h.maxRaiseTo());
            if (to > h.currentBet) {
                return new int[]{Holdem.RAISE, to};
            }
        }
        return new int[]{call > 0 ? Holdem.CALL : Holdem.CHECK, 0};
    }

    public float strength(Holdem h, int seat) {
        Card[] hole = h.seats[seat].hole;
        if (hole[0] == null) {
            return 0f;
        }
        float s;
        if (h.boardCount < 3) {
            int hi = Math.max(hole[0].rank, hole[1].rank);
            int lo = Math.min(hole[0].rank, hole[1].rank);
            s = (hi + lo) / 28f * 0.55f;
            if (hi == lo) {
                s += 0.34f;
            }
            if (hole[0].suit == hole[1].suit) {
                s += 0.07f;
            }
            if (hi - lo <= 2 && hi < 14) {
                s += 0.05f;
            }
            // More players see the flop, so the same hand is worth less.
            int live = 0;
            for (Holdem.Seat other : h.seats) {
                if (other.inHand()) {
                    live++;
                }
            }
            s *= 0.82f + 0.18f / Math.max(1, live);
        } else {
            int score = Hand.best(h.cardsFor(seat));
            switch (Hand.category(score)) {
                case Hand.STRAIGHT_FLUSH:
                    return 0.99f;
                case Hand.QUADS:
                    return 0.97f;
                case Hand.FULL_HOUSE:
                    return 0.92f;
                case Hand.FLUSH:
                    return 0.85f;
                case Hand.STRAIGHT:
                    return 0.78f;
                case Hand.TRIPS:
                    return 0.7f;
                case Hand.TWO_PAIR:
                    return 0.55f;
                case Hand.PAIR:
                    return 0.36f;
                default:
                    return 0.16f;
            }
        }
        return Math.max(0.02f, Math.min(0.98f, s));
    }
}
