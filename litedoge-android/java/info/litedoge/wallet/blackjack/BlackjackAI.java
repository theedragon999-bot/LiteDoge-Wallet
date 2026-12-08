package info.litedoge.wallet.blackjack;

import java.util.Random;

/**
 * Basic strategy with a six percent leak, so a careful player can beat the table without the
 * bots embarrassing themselves. No split decisions exist at this table.
 */
public final class BlackjackAI {

    private final Random rng;

    public BlackjackAI(long seed) {
        rng = new Random(seed);
    }

    public int decide(Blackjack bj, int seat) {
        int total = bj.total(seat);
        boolean soft = bj.soft(seat);
        int up = bj.dealerUp();

        if (bj.canDouble(seat)) {
            if (total == 11) {
                return Blackjack.DOUBLE;
            }
            if (total == 10 && up <= 9) {
                return Blackjack.DOUBLE;
            }
            if (total == 9 && up >= 3 && up <= 6) {
                return Blackjack.DOUBLE;
            }
            if (soft && total >= 13 && total <= 17 && up >= 4 && up <= 6) {
                return Blackjack.DOUBLE;
            }
        }

        boolean stand;
        if (soft) {
            stand = total >= 19 || (total == 18 && up >= 2 && up <= 8);
        } else {
            stand = total >= 17
                    || (total >= 13 && up <= 6)
                    || (total == 12 && up >= 4 && up <= 6);
        }
        if (rng.nextFloat() < 0.06f) {
            stand = !stand;
        }
        return stand ? Blackjack.STAND : Blackjack.HIT;
    }
}
