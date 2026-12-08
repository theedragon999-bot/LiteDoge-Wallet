import info.litedoge.wallet.spades.Spades;
import info.litedoge.wallet.spades.SpadesAI;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Headless checks for the spades engine. Run with no arguments. */
public final class SpadesTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        dealGivesThirteenEach();
        dealerRotates();
        biddingOrderAndPlayStart();
        invalidBidsRejected();
        spadesCannotBeLedBeforeBroken();
        allSpadesMayLead();
        mustFollowSuit();
        voidMayPlayAnything();
        highestOfLedSuitWins();
        trumpWinsTheTrick();
        spadeLeadWinsWithAce();
        spadesBreakOnOffSuitPlay();
        winnerLeadsNext();
        contractMade();
        overtricksAreBags();
        failedContract();
        bagPenalty();
        nilMade();
        nilFailed();
        placeByTeamThenTricks();
        fullMatchWithBots();
        legalMovesAlwaysAvailable();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static int card(int suit, int rank) {
        return suit * 13 + rank - 2;
    }

    private static Spades table() {
        Spades g = new Spades(7);
        g.startHand();
        return g;
    }

    private static void hand(Spades g, int seat, int... cards) {
        g.hand[seat].clear();
        for (int c : cards) {
            g.hand[seat].add(c);
        }
    }

    private static void trick(Spades g) {
        g.phase = Spades.PLAY;
        g.trickLead = -1;
        g.trickSize = 0;
        g.cardsPlayed = 0;
        g.turn = 0;
        for (int i = 0; i < 4; i++) {
            g.played[i] = -1;
            g.tricks[i] = 0;
        }
        g.teamTricks[0] = 0;
        g.teamTricks[1] = 0;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    // ------------------------------------------------------------------ checks

    private static void dealGivesThirteenEach() {
        Spades g = table();
        Set<Integer> seen = new HashSet<Integer>();
        int total = 0;
        for (int s = 0; s < 4; s++) {
            total += g.hand[s].size();
            seen.addAll(g.hand[s]);
        }
        check("52 cards dealt", total == 52 && seen.size() == 52);
        check("13 each", g.hand[0].size() == 13 && g.hand[3].size() == 13);
        check("bids empty", g.bid[0] == 0 && g.bidsPlaced == 0);
    }

    private static void dealerRotates() {
        Spades g = table();
        int first = g.dealer;
        g.startHand();
        check("dealer rotates", g.dealer == (first + 1) % 4);
        check("hands counted", g.handsPlayed == 2);
    }

    private static void biddingOrderAndPlayStart() {
        Spades g = table();
        check("bidding starts left of dealer", g.turn == (g.dealer + 1) % 4);
        for (int i = 0; i < 4; i++) {
            check("bid accepted " + i, g.bid(g.turn, 3));
        }
        check("play phase", g.phase == Spades.PLAY);
        check("leader left of dealer", g.turn == (g.dealer + 1) % 4);
        check("all bids stored", g.bid[0] == 3 && g.bid[1] == 3 && g.bid[2] == 3 && g.bid[3] == 3);
    }

    private static void invalidBidsRejected() {
        Spades g = table();
        int seat = g.turn;
        check("negative bid rejected", !g.bid(seat, -1));
        check("fourteen rejected", !g.bid(seat, 14));
        check("wrong seat rejected", !g.bid((seat + 1) % 4, 2));
    }

    private static void spadesCannotBeLedBeforeBroken() {
        Spades g = table();
        trick(g);
        hand(g, 0, card(Spades.SPADES, 14), card(Spades.CLUBS, 2));
        List<Integer> legal = g.legalMoves(0);
        check("spade lead blocked", !legal.contains(card(Spades.SPADES, 14)));
        check("club lead allowed", legal.contains(card(Spades.CLUBS, 2)));
    }

    private static void allSpadesMayLead() {
        Spades g = table();
        trick(g);
        hand(g, 0, card(Spades.SPADES, 14), card(Spades.SPADES, 2));
        check("spade lead with only spades", g.legalMoves(0).size() == 2);
    }

    private static void mustFollowSuit() {
        Spades g = table();
        trick(g);
        g.trickLead = 0;
        g.trickSize = 1;
        g.played[0] = card(Spades.CLUBS, 10);
        g.turn = 1;
        hand(g, 1, card(Spades.CLUBS, 2), card(Spades.HEARTS, 5));
        List<Integer> legal = g.legalMoves(1);
        check("follows clubs", legal.size() == 1 && legal.contains(card(Spades.CLUBS, 2)));
    }

    private static void voidMayPlayAnything() {
        Spades g = table();
        trick(g);
        g.trickLead = 0;
        g.trickSize = 1;
        g.played[0] = card(Spades.CLUBS, 10);
        g.turn = 1;
        hand(g, 1, card(Spades.HEARTS, 5), card(Spades.DIAMONDS, 3));
        check("void plays anything", g.legalMoves(1).size() == 2);
    }

    private static void highestOfLedSuitWins() {
        Spades g = table();
        trick(g);
        hand(g, 0, card(Spades.CLUBS, 10), card(Spades.CLUBS, 3));
        hand(g, 1, card(Spades.CLUBS, 13), card(Spades.CLUBS, 4));
        hand(g, 2, card(Spades.CLUBS, 2), card(Spades.CLUBS, 5));
        hand(g, 3, card(Spades.HEARTS, 14), card(Spades.HEARTS, 2));
        g.play(0, card(Spades.CLUBS, 10));
        g.play(1, card(Spades.CLUBS, 13));
        g.play(2, card(Spades.CLUBS, 2));
        g.play(3, card(Spades.HEARTS, 14));
        check("king takes it", g.lastTrickWinner == 1 && g.tricks[1] == 1);
        check("team trick counted", g.teamTricks[1] == 1);
    }

    private static void trumpWinsTheTrick() {
        Spades g = table();
        trick(g);
        hand(g, 0, card(Spades.CLUBS, 10), card(Spades.CLUBS, 3));
        hand(g, 1, card(Spades.CLUBS, 13), card(Spades.CLUBS, 4));
        hand(g, 2, card(Spades.CLUBS, 2), card(Spades.CLUBS, 5));
        hand(g, 3, card(Spades.SPADES, 2), card(Spades.HEARTS, 2));
        g.play(0, card(Spades.CLUBS, 10));
        g.play(1, card(Spades.CLUBS, 13));
        g.play(2, card(Spades.CLUBS, 2));
        g.play(3, card(Spades.SPADES, 2));
        check("trump takes it", g.lastTrickWinner == 3);
    }

    private static void spadeLeadWinsWithAce() {
        Spades g = table();
        trick(g);
        g.spadesBroken = true;
        hand(g, 0, card(Spades.SPADES, 14));
        hand(g, 1, card(Spades.SPADES, 2));
        hand(g, 2, card(Spades.SPADES, 13));
        hand(g, 3, card(Spades.SPADES, 12));
        g.play(0, card(Spades.SPADES, 14));
        g.play(1, card(Spades.SPADES, 2));
        g.play(2, card(Spades.SPADES, 13));
        g.play(3, card(Spades.SPADES, 12));
        check("ace of spades holds", g.lastTrickWinner == 0 && g.tricks[0] == 1);
    }

    private static void spadesBreakOnOffSuitPlay() {
        Spades g = table();
        trick(g);
        check("starts unbroken", !g.spadesBroken);
        hand(g, 0, card(Spades.CLUBS, 10));
        hand(g, 1, card(Spades.CLUBS, 4));
        hand(g, 2, card(Spades.CLUBS, 5));
        hand(g, 3, card(Spades.SPADES, 2));
        hand(g, 0, card(Spades.CLUBS, 10), card(Spades.CLUBS, 3));
        g.play(0, card(Spades.CLUBS, 10));
        g.play(1, card(Spades.CLUBS, 4));
        g.play(2, card(Spades.CLUBS, 5));
        g.play(3, card(Spades.SPADES, 2));
        check("off-suit spade breaks", g.spadesBroken);
    }

    private static void winnerLeadsNext() {
        Spades g = table();
        trick(g);
        hand(g, 0, card(Spades.DIAMONDS, 9), card(Spades.DIAMONDS, 3));
        hand(g, 1, card(Spades.DIAMONDS, 11), card(Spades.DIAMONDS, 4));
        hand(g, 2, card(Spades.DIAMONDS, 2), card(Spades.DIAMONDS, 5));
        hand(g, 3, card(Spades.DIAMONDS, 6), card(Spades.DIAMONDS, 7));
        g.play(0, card(Spades.DIAMONDS, 9));
        g.play(1, card(Spades.DIAMONDS, 11));
        g.play(2, card(Spades.DIAMONDS, 2));
        g.play(3, card(Spades.DIAMONDS, 6));
        check("winner leads", g.turn == 1 && g.lastTrickWinner == 1);
    }

    private static Spades scoring() {
        Spades g = new Spades(1);
        g.hand[0].clear();
        return g;
    }

    private static void contractMade() {
        Spades g = scoring();
        g.bid[0] = 5;
        g.bid[2] = 3;
        g.bid[1] = 3;
        g.bid[3] = 4;
        g.teamTricks[0] = 8;
        g.teamTricks[1] = 4;
        g.scoreHand();
        check("contract made", g.score[0] == 80);
        check("other team set", g.score[1] == -70);
        check("no bags", g.bags[0] == 0);
    }

    private static void overtricksAreBags() {
        Spades g = scoring();
        g.bid[0] = 4;
        g.bid[2] = 3;
        g.teamTricks[0] = 9;
        g.scoreHand();
        check("overtricks score", g.score[0] == 72);
        check("bags counted", g.bags[0] == 2);
    }

    private static void failedContract() {
        Spades g = scoring();
        g.bid[0] = 6;
        g.bid[2] = 2;
        g.teamTricks[0] = 5;
        g.scoreHand();
        check("failed contract", g.score[0] == -80);
        check("no bags on failure", g.bags[0] == 0);
    }

    private static void bagPenalty() {
        Spades g = scoring();
        g.bags[0] = 9;
        g.bid[0] = 5;
        g.teamTricks[0] = 6;
        g.scoreHand();
        check("bag penalty applied", g.score[0] == 51 - 100);
        check("bags reset", g.bags[0] == 0);
    }

    private static void nilMade() {
        Spades g = scoring();
        g.bid[0] = 0;
        g.nil[0] = true;
        g.bid[2] = 4;
        g.teamTricks[0] = 4;
        g.tricks[0] = 0;
        g.scoreHand();
        check("nil made", g.score[0] == 140);
    }

    private static void nilFailed() {
        Spades g = scoring();
        g.bid[0] = 0;
        g.nil[0] = true;
        g.bid[2] = 4;
        g.teamTricks[0] = 4;
        g.tricks[0] = 1;
        g.scoreHand();
        check("nil failed", g.score[0] == -60);
    }

    private static void placeByTeamThenTricks() {
        Spades g = new Spades(2);
        g.score[0] = 300;
        g.score[1] = 200;
        g.matchTricks[0] = 5;
        g.matchTricks[1] = 2;
        g.matchTricks[2] = 3;
        g.matchTricks[3] = 1;
        check("winner first", g.placeFor(0) == 1);
        check("partner second", g.placeFor(2) == 2);
        check("opponent third", g.placeFor(1) == 3);
        check("opponent fourth", g.placeFor(3) == 4);
        check("team winner", g.winner() == 0);
    }

    private static void fullMatchWithBots() {
        Spades g = new Spades(3);
        SpadesAI[] bots = {new SpadesAI(11), new SpadesAI(12), new SpadesAI(13), new SpadesAI(14)};
        g.startHand();
        int guard = 0;
        int tricksPlayed = 0;
        while (g.phase != Spades.MATCH_OVER && guard++ < 2000) {
            if (g.phase == Spades.BID) {
                g.bid(g.turn, bots[g.turn].bid(g, g.turn));
            } else if (g.phase == Spades.PLAY) {
                int c = bots[g.turn].play(g, g.turn);
                if (!g.play(g.turn, c)) {
                    check("legal bot card", false);
                    return;
                }
                tricksPlayed++;
            } else if (g.phase == Spades.HAND_OVER) {
                boolean zero = true;
                for (int s = 0; s < 4; s++) {
                    zero &= g.hand[s].isEmpty();
                }
                check("hands empty at hand over", zero);
                g.startHand();
            }
        }
        check("match completes", g.phase == Spades.MATCH_OVER);
        check("four hands", g.handsPlayed == 4);
        check("all tricks played", tricksPlayed == 52 * 4);
        check("scores finite", Math.abs(g.score[0]) < 2000 && Math.abs(g.score[1]) < 2000);
    }

    private static void legalMovesAlwaysAvailable() {
        Spades g = new Spades(5);
        g.startHand();
        SpadesAI bot = new SpadesAI(6);
        for (int i = 0; i < 4; i++) {
            g.bid(g.turn, bot.bid(g, g.turn));
        }
        int guard = 0;
        while (g.phase == Spades.PLAY && guard++ < 60) {
            check("legal move exists", !g.legalMoves(g.turn).isEmpty());
            g.play(g.turn, bot.play(g, g.turn));
        }
        check("hand finished", !g.hand[0].isEmpty() || g.phase != Spades.PLAY);
    }
}
