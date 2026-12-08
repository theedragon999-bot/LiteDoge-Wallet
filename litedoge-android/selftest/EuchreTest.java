import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import info.litedoge.wallet.euchre.Euchre;
import info.litedoge.wallet.euchre.EuchreAI;

/** Headless checks for the euchre engine: bidding, bowers, follow suit, scoring, a full match. */
public final class EuchreTest {

    private static int passed;
    private static int failed;

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) {
        dealIsComplete();
        biddingOrder();
        roundTwo();
        orderUpAndDiscard();
        bowers();
        followSuit();
        outOfTurnIgnored();
        aloneSitOut();
        handsAndScoring();
        fullMatch();
        newMatchResets();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void dealIsComplete() {
        Euchre g = new Euchre(7);
        Set<String> seen = new HashSet<String>();
        boolean five = true;
        for (int p = 0; p < 4; p++) {
            five &= g.handCount[p] == 5;
            for (int i = 0; i < 5; i++) {
                seen.add(g.hands[p][i].toString());
            }
        }
        seen.add(g.upCard.toString());
        check("five cards each", five);
        check("21 distinct cards dealt", seen.size() == 21);
        check("bidding starts left of the dealer", g.turn == (g.dealer + 1) % 4);
        check("no trump before a call", g.trump == -1 && g.phase == Euchre.BID1);
    }

    private static void biddingOrder() {
        Euchre g = new Euchre(11);
        int first = g.turn;
        g.passBid(first);
        check("pass moves to the next seat", g.turn == (first + 1) % 4);
        g.passBid(g.turn);
        g.passBid(g.turn);
        g.passBid(g.turn);
        check("four passes open the second round", g.phase == Euchre.BID2);
        check("second round starts left of the dealer again", g.turn == (g.dealer + 1) % 4);
        check("no trump yet", g.trump == -1);
    }

    private static void roundTwo() {
        Euchre g = new Euchre(13);
        int turned = g.upCard.suit;
        for (int i = 0; i < 4; i++) {
            g.passBid(g.turn);
        }
        g.callSuit(g.turn, turned, false);
        check("cannot call the turned-down suit", g.trump == -1 && g.phase == Euchre.BID2);
        int other = (turned + 1) % 4;
        g.callSuit(g.turn, other, false);
        check("calling a suit starts play", g.trump == other && g.phase == Euchre.PLAY);
        check("leader is left of the dealer", g.turn == (g.dealer + 1) % 4);

        Euchre h = new Euchre(17);
        int dealer = h.dealer;
        int number = h.handNumber;
        for (int i = 0; i < 4; i++) {
            h.passBid(h.turn);
        }
        for (int i = 0; i < 4; i++) {
            h.passBid(h.turn);
        }
        check("all-pass twice redeals", h.handNumber == number + 1);
        check("redeal moves the dealer", h.dealer == (dealer + 1) % 4);
        check("redeal keeps the score level", h.score[0] == 0 && h.score[1] == 0);
    }

    private static void orderUpAndDiscard() {
        Euchre g = new Euchre(23);
        int seat = g.turn;
        int dealer = g.dealer;
        int turned = g.upCard.suit;
        g.orderUp(seat, false);
        check("order up names trump", g.trump == turned && g.caller == seat);
        check("dealer picks the card up", g.handCount[dealer] == 6);
        check("dealer must discard", g.phase == Euchre.DISCARD && g.turn == dealer);
        int before = g.handCount[dealer];
        g.discard((dealer + 1) % 4, 0);
        check("only the dealer discards", g.handCount[dealer] == before);
        g.discard(dealer, 0);
        check("discard leaves five", g.handCount[dealer] == 5);
        check("play starts after the discard", g.phase == Euchre.PLAY);
        check("leader is left of the dealer", g.turn == (dealer + 1) % 4);
    }

    private static void bowers() {
        check("clubs trump: left bower is a spade", Euchre.leftBowerSuit(Euchre.CLUBS) == Euchre.SPADES);
        check("spades trump: left bower is a club", Euchre.leftBowerSuit(Euchre.SPADES) == Euchre.CLUBS);
        check("diamonds trump: left bower is a heart",
                Euchre.leftBowerSuit(Euchre.DIAMONDS) == Euchre.HEARTS);
        check("hearts trump: left bower is a diamond",
                Euchre.leftBowerSuit(Euchre.HEARTS) == Euchre.DIAMONDS);

        Euchre g = new Euchre(29);
        g.trump = Euchre.HEARTS;
        Euchre.Card right = new Euchre.Card(Euchre.HEARTS, 4);
        Euchre.Card left = new Euchre.Card(Euchre.DIAMONDS, 4);
        Euchre.Card ace = new Euchre.Card(Euchre.HEARTS, 5);
        Euchre.Card offAce = new Euchre.Card(Euchre.SPADES, 5);
        check("right bower is trump", g.isTrump(right) && g.isRightBower(right));
        check("left bower counts as trump", g.effectiveSuit(left) == Euchre.HEARTS);
        check("left bower is not right bower", g.isLeftBower(left) && !g.isRightBower(left));
        check("right bower beats left bower",
                g.strength(right, Euchre.SPADES) > g.strength(left, Euchre.SPADES));
        check("left bower beats the trump ace",
                g.strength(left, Euchre.SPADES) > g.strength(ace, Euchre.SPADES));
        check("trump ace beats an off-suit ace",
                g.strength(ace, Euchre.SPADES) > g.strength(offAce, Euchre.SPADES));
    }

    private static void followSuit() {
        Euchre g = new Euchre(31);
        g.trump = Euchre.SPADES;
        Euchre.Card led = g.hands[1][0];
        int ledSuit = g.effectiveSuit(led);
        g.trick[0] = led;
        g.trickSeat[0] = 1;
        g.trickCount = 1;
        g.turn = 0;
        g.phase = Euchre.PLAY;
        boolean hasSuit = false;
        for (int i = 0; i < g.handCount[0]; i++) {
            if (g.effectiveSuit(g.hands[0][i]) == ledSuit) {
                hasSuit = true;
                break;
            }
        }
        List<Integer> legal = g.legalMoves(0);
        boolean allFollow = true;
        for (int i : legal) {
            allFollow &= g.effectiveSuit(g.hands[0][i]) == ledSuit;
        }
        check("legal moves follow the led suit", !hasSuit || allFollow);

        if (hasSuit) {
            int off = -1;
            for (int i = 0; i < g.handCount[0]; i++) {
                if (g.effectiveSuit(g.hands[0][i]) != ledSuit) {
                    off = i;
                    break;
                }
            }
            int before = g.handCount[0];
            if (off >= 0) {
                g.play(0, off);
                check("off-suit card rejected while following", g.handCount[0] == before);
            }
        }
        int legalIndex = legal.get(0);
        int before = g.handCount[0];
        g.play(0, legalIndex);
        check("a legal card is played", g.handCount[0] == before - 1);
    }

    private static void outOfTurnIgnored() {
        Euchre g = new Euchre(37);
        g.turn = 0;
        int before = g.handCount[1];
        List<Integer> legal = g.legalMoves(1);
        check("seat 1 has no legal move out of turn", legal.isEmpty() || g.phase != Euchre.PLAY);
        g.play(1, 0);
        check("out-of-turn play is ignored", g.handCount[1] == before);
    }

    private static void aloneSitOut() {
        Euchre g = new Euchre(41);
        int caller = g.turn;
        g.orderUp(caller, true);
        check("alone sets the caller", g.alone && g.caller == caller);
        check("partner sits out", g.sitOut(g.partner(caller)));
        check("three play a lone hand", g.activePlayers() == 3);
        g.discard(g.dealer, 0);
        check("the lone partner never has to lead", !g.sitOut(g.turn));
        int guard = 0;
        while (!g.handOver && guard++ < 400) {
            step(g);
        }
        check("lone hand reaches the end", g.handOver);
        check("five tricks are played", g.tricks[0] + g.tricks[1] == 5);
        if (g.tricks[Euchre.TEAM[caller]] == 5) {
            check("a lone sweep is worth four", g.lastPoints == 4);
        } else {
            check("a lone hand still scores or is euchred", g.lastPoints >= 1);
        }
    }

    private static void handsAndScoring() {
        for (int seed = 100; seed < 112; seed++) {
            Euchre g = new Euchre(seed);
            int guard = 0;
            while (!g.handOver && guard++ < 400) {
                step(g);
            }
            check("hand " + seed + " finishes", g.handOver);
            check("hand " + seed + " has five tricks", g.tricks[0] + g.tricks[1] == 5);
            int callerTeam = Euchre.TEAM[Math.max(0, g.caller)];
            int made = g.tricks[callerTeam];
            if (made >= 3) {
                check("hand " + seed + " pays the makers", g.lastTeam == callerTeam);
                if (made == 5) {
                    check("hand " + seed + " sweep pays two or four",
                            g.lastPoints == (g.alone ? 4 : 2));
                } else {
                    check("hand " + seed + " pays one", g.lastPoints == 1);
                }
            } else {
                check("hand " + seed + " euchres for two",
                        g.lastTeam == 1 - callerTeam && g.lastPoints == 2);
            }
        }
    }

    private static void fullMatch() {
        Euchre g = new Euchre(77);
        int hands = 0;
        int guard = 0;
        while (!g.gameOver && hands < 80 && guard++ < 20000) {
            while (!g.handOver && guard++ < 20000) {
                step(g);
            }
            hands++;
            if (!g.gameOver) {
                g.nextHand();
            }
        }
        check("a match reaches ten", g.gameOver);
        check("the winner has ten or more",
                g.score[0] >= 10 || g.score[1] >= 10);
        check("winnerTeam matches the score",
                g.winnerTeam == (g.score[0] >= 10 ? 0 : 1));
    }

    private static void newMatchResets() {
        Euchre g = new Euchre(5);
        g.score[0] = 9;
        g.score[1] = 4;
        g.newMatch();
        check("new match clears the score", g.score[0] == 0 && g.score[1] == 0);
        check("new match deals", g.phase == Euchre.BID1 && g.handNumber == 1);
    }

    // ------------------------------------------------------------------ driver

    private static final EuchreAI[] AI = {
            null,
            new EuchreAI(101, 0.05),
            new EuchreAI(202, 0.08),
            new EuchreAI(303, 0.11)
    };

    private static void step(Euchre g) {
        if (g.phase == Euchre.DISCARD) {
            if (g.dealer == 0) {
                g.discard(0, 0);
            } else {
                AI[g.dealer].act(g);
            }
            return;
        }
        if (g.phase == Euchre.BID1 || g.phase == Euchre.BID2) {
            if (g.turn == 0) {
                g.passBid(0);
            } else {
                AI[g.turn].act(g);
            }
            return;
        }
        if (g.phase == Euchre.PLAY) {
            if (g.turn == 0) {
                List<Integer> legal = g.legalMoves(0);
                if (legal.isEmpty()) {
                    return;
                }
                g.play(0, legal.get(0));
            } else {
                AI[g.turn].act(g);
            }
        }
    }
}
