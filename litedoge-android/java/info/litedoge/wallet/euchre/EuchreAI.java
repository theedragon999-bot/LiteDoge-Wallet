package info.litedoge.wallet.euchre;

import java.util.List;
import java.util.Random;

/**
 * The shibe at the other seats. It values bowers and trump length when bidding, leads its best
 * trump and off-suit aces, and when following tries to win as cheaply as it can without beating
 * its own partner. A small seeded error keeps it beatable.
 */
public final class EuchreAI {

    private final Random rng;
    private final double error;

    public EuchreAI(long seed, double error) {
        this.rng = new Random(seed);
        this.error = Math.max(0, Math.min(0.5, error));
    }

    /** Takes the action for the seat the engine is waiting on. */
    public void act(Euchre g) {
        if (g.phase == Euchre.DISCARD) {
            if (g.dealer != 0) {
                g.discard(g.dealer, worstCard(g, g.dealer));
            }
            return;
        }
        if (g.phase == Euchre.BID1 || g.phase == Euchre.BID2) {
            bid(g);
            return;
        }
        if (g.phase == Euchre.PLAY && g.turn != 0) {
            play(g);
        }
    }

    // ------------------------------------------------------------------ bidding

    private void bid(Euchre g) {
        int seat = g.turn;
        if (g.phase == Euchre.BID1) {
            double s = strength(g, g.upCard.suit, seat);
            if (s >= 1.9 && rng.nextDouble() > error) {
                g.orderUp(seat, s >= 4.2);
            } else {
                g.passBid(seat);
            }
            return;
        }
        int best = -1;
        double bestScore = 2.1;
        for (int s = 0; s < 4; s++) {
            if (s == g.upCard.suit) {
                continue;
            }
            double v = strength(g, s, seat);
            if (v > bestScore) {
                bestScore = v;
                best = s;
            }
        }
        if (best >= 0 && rng.nextDouble() > error) {
            g.callSuit(seat, best, bestScore >= 4.4);
        } else {
            g.passBid(seat);
        }
    }

    /** Rough worth of a hand if the given suit were trump. */
    public double strength(Euchre g, int trump, int seat) {
        double v = 0;
        for (int i = 0; i < g.handCount[seat]; i++) {
            Euchre.Card c = g.hands[seat][i];
            if (c.rank == 4 && c.suit == trump) {
                v += 1.30;                       // right bower
            } else if (c.rank == 4 && c.suit == Euchre.leftBowerSuit(trump)) {
                v += 1.10;                       // left bower
            } else if (c.suit == trump) {
                v += 0.25 + 0.14 * c.rank;       // A .95, K .81, Q .67, 10 .39, 9 .25
            } else if (c.rank == 5) {
                v += 0.55;                       // off-suit ace
            } else if (c.rank == 4) {
                v += 0.15;                       // off-suit king
            }
        }
        if (g.phase == Euchre.BID1 && g.upCard != null && g.upCard.suit == trump) {
            v += 0.55;                           // the turned card joins the dealer
        }
        return v;
    }

    private int worstCard(Euchre g, int seat) {
        int worst = 0;
        double low = Double.MAX_VALUE;
        for (int i = 0; i < g.handCount[seat]; i++) {
            Euchre.Card c = g.hands[seat][i];
            double v = g.isTrump(c) ? 2 + c.rank * 0.1 : c.rank;
            if (v < low) {
                low = v;
                worst = i;
            }
        }
        return worst;
    }

    // ------------------------------------------------------------------ play

    private void play(Euchre g) {
        int seat = g.turn;
        List<Integer> legal = g.legalMoves(seat);
        if (legal.isEmpty()) {
            return;
        }
        if (rng.nextDouble() < error) {
            g.play(seat, legal.get(rng.nextInt(legal.size())));
            return;
        }
        g.play(seat, choose(g, seat, legal));
    }

    private int choose(Euchre g, int seat, List<Integer> legal) {
        if (g.trickCount == 0) {
            return lead(g, seat, legal);
        }
        int led = g.effectiveSuit(g.trick[0]);
        int bestSoFar = -1;
        int bestSeat = -1;
        for (int i = 0; i < g.trickCount; i++) {
            int s = g.strength(g.trick[i], led);
            if (s > bestSoFar) {
                bestSoFar = s;
                bestSeat = g.trickSeat[i];
            }
        }
        boolean partnerWinning = Euchre.TEAM[bestSeat] == Euchre.TEAM[seat];
        int cheapestWin = -1;
        int cheapestWinScore = Integer.MAX_VALUE;
        int lowest = -1;
        int lowestScore = Integer.MAX_VALUE;
        for (int i : legal) {
            Euchre.Card c = g.hands[seat][i];
            int s = g.strength(c, led);
            int cost = g.isTrump(c) ? 20 + c.rank : c.rank;
            if (s > bestSoFar && cost < cheapestWinScore) {
                cheapestWinScore = cost;
                cheapestWin = i;
            }
            if (cost < lowestScore) {
                lowestScore = cost;
                lowest = i;
            }
        }
        boolean lastToPlay = g.trickCount == g.activePlayers() - 1;
        if (cheapestWin >= 0 && (!partnerWinning || lastToPlay || bestSoFar < 60)) {
            return cheapestWin;
        }
        if (partnerWinning) {
            return lowest;
        }
        // Can't win: throw the least valuable card, but if void and holding trump, ruff a
        // trump card only when the trick is worth it.
        return lowest;
    }

    private int lead(Euchre g, int seat, List<Integer> legal) {
        boolean myTeamCalled = g.caller >= 0 && Euchre.TEAM[g.caller] == Euchre.TEAM[seat];
        int highestTrump = -1;
        int highestTrumpScore = -1;
        int offAce = -1;
        int lowest = legal.get(0);
        int lowestCost = Integer.MAX_VALUE;
        for (int i : legal) {
            Euchre.Card c = g.hands[seat][i];
            if (g.isTrump(c)) {
                int s = g.strength(c, -1);
                if (!g.played.contains(c) && s > highestTrumpScore) {
                    highestTrumpScore = s;
                    highestTrump = i;
                }
            } else if (c.rank == 5 && offAce < 0) {
                offAce = i;
            }
            int cost = g.isTrump(c) ? 20 + c.rank : c.rank;
            if (cost < lowestCost) {
                lowestCost = cost;
                lowest = i;
            }
        }
        if (highestTrump >= 0 && (myTeamCalled || g.strength(g.hands[seat][highestTrump], -1) >= 60)) {
            return highestTrump;
        }
        if (offAce >= 0) {
            return offAce;
        }
        return lowest;
    }
}
