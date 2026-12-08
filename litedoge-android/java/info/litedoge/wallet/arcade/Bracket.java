package info.litedoge.wallet.arcade;

import java.util.Random;

/**
 * The pure part of a tournament: how an eight-player pool bracket advances, where the player
 * finishes, and how the poker blinds climb. No Android here, so it can be checked headlessly.
 */
public final class Bracket {

    /** Relative strength of the eight pool entrants, index 0 being the player. */
    public static final float[] SKILL = {0.5f, 0.55f, 0.45f, 0.6f, 0.5f, 0.4f, 0.65f, 0.35f};

    public static final int PLACE_NONE = 0;

    /** Where the run stands after one match. */
    public static final class Step {
        public final int round;
        public final int opp;
        public final boolean thirdMatch;
        /** 1..8 when the run is over, 0 while it continues. */
        public final int place;

        Step(int round, int opp, boolean thirdMatch, int place) {
            this.round = round;
            this.opp = opp;
            this.thirdMatch = thirdMatch;
            this.place = place;
        }

        public boolean over() {
            return place > 0;
        }
    }

    public static int simulate(Random rng, int a, int b) {
        float pa = SKILL[Math.max(0, Math.min(SKILL.length - 1, a))];
        float pb = SKILL[Math.max(0, Math.min(SKILL.length - 1, b))];
        return rng.nextFloat() * (pa + pb) < pa ? a : b;
    }

    /**
     * Applies the player's result. Quarter-final loss is 5th (the four losing quarter-finalists
     * share it), semi-final loss drops to the third-place match, and the final pays 1st or 2nd.
     */
    public static Step after(int round, boolean thirdMatch, boolean won, Random rng) {
        if (round == 0) {
            if (!won) {
                return new Step(0, 0, false, 5);
            }
            return new Step(1, simulate(rng, 2, 3), false, PLACE_NONE);
        }
        if (round == 1) {
            int a = simulate(rng, 4, 5);
            int b = simulate(rng, 6, 7);
            int winner = simulate(rng, a, b);
            int loser = winner == a ? b : a;
            return won
                    ? new Step(2, winner, false, PLACE_NONE)
                    : new Step(2, loser, true, PLACE_NONE);
        }
        if (thirdMatch) {
            return new Step(3, 0, true, won ? 3 : 4);
        }
        return new Step(3, 0, false, won ? 1 : 2);
    }

    /** Poker blinds: 20/40 at level 0, then up by half each level, rounded to five. */
    public static int pokerBlind(int level) {
        int bb = (int) Math.round(20 * Math.pow(1.5, Math.max(0, level)));
        return Math.max(20, (bb / 5) * 5);
    }

    /**
     * Where a player finished a sit-and-go: last one standing is 1st, and a bust takes the place
     * of every seat still holding chips plus one.
     */
    public static int pokerPlace(boolean humanOut, int liveSeats) {
        if (!humanOut) {
            return 1;
        }
        return Math.max(2, liveSeats + 1);
    }
}
