import info.litedoge.wallet.hearts.Hearts;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Headless checks for the hearts engine. Run with: java HeartsTest */
public final class HeartsTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        deal();
        passing();
        leadAndFollow();
        tricks();
        scoring();
        matchFlow();
        report();
    }

    private static int card(int suit, int rank) {
        return suit * 13 + rank - 2;
    }

    private static void deal() {
        Hearts h = new Hearts(7);
        h.newMatch();
        check("deal phase is passing", h.phase == Hearts.PASS);
        check("pass left on hand one", h.passTarget(0) == 1);
        int total = 0;
        Set<Integer> seen = new HashSet<Integer>();
        for (int i = 0; i < 4; i++) {
            total += h.hand[i].size();
            seen.addAll(h.hand[i]);
        }
        check("thirteen cards each", total == 52);
        check("no duplicate cards", seen.size() == 52);
        check("sorted hands", h.hand[0].get(0) <= h.hand[0].get(12));
        check("four hands per match", Hearts.HANDS == 4);
    }

    private static void passing() {
        Hearts h = new Hearts(11);
        h.newMatch();
        h.handNumber = 1;
        check("hand two passes right", h.passTarget(0) == 3);
        h.handNumber = 2;
        check("hand three passes across", h.passTarget(0) == 2);
        h.handNumber = 3;
        check("hand four holds", !h.mustPass());

        h = new Hearts(13);
        h.newMatch();
        int c1 = h.hand[1].get(0);
        check("duplicates rejected", !h.choosePass(1, new int[]{c1, c1, c1}));
        check("foreign card rejected", !h.choosePass(1, new int[]{
                h.hand[0].get(0), h.hand[1].get(1), h.hand[1].get(2)}));
        check("three cards accepted", h.choosePass(0, new int[]{
                h.hand[0].get(0), h.hand[0].get(1), h.hand[0].get(2)}));
        for (int s = 1; s < 4; s++) {
            h.choosePass(s, new int[]{h.hand[s].get(0), h.hand[s].get(1), h.hand[s].get(2)});
        }
        check("exchange starts play", h.phase == Hearts.PLAY);
        check("thirteen after exchange", h.hand[0].size() == 13 && h.hand[1].size() == 13);
        check("two of clubs leads", h.hand[h.turn].contains(Hearts.TWO_CLUBS));
        check("first lead is forced", h.legal(h.turn).size() == 1
                && h.legal(h.turn).get(0) == Hearts.TWO_CLUBS);
    }

    private static void leadAndFollow() {
        Hearts h = new Hearts(17);
        h.newMatch();

        setup(h, new int[][]{
                {card(Hearts.CLUBS, 2), card(Hearts.CLUBS, 6), card(Hearts.HEARTS, 7)},
                {card(Hearts.CLUBS, 8), card(Hearts.HEARTS, 5)},
                {card(Hearts.CLUBS, 3), card(Hearts.DIAMONDS, 3)},
                {card(Hearts.CLUBS, 4), card(Hearts.SPADES, 3)}
        }, 0);
        h.cardsPlayed = 8;
        h.heartsBroken = false;
        List<Integer> legal = h.legal(0);
        check("hearts are not led before broken", !hasSuit(legal, Hearts.HEARTS));
        check("legal lead comes from the hand", legal.size() == 2);

        h.played[0] = card(Hearts.CLUBS, 2);
        h.trickLead = 0;
        h.trickSize = 1;
        h.cardsPlayed = 9;
        h.turn = 1;
        legal = h.legal(1);
        check("follow suit is compulsory", legal.size() == 1
                && legal.get(0) == card(Hearts.CLUBS, 8));

        // First trick: queen of spades cannot be thrown off-suit.
        setup(h, new int[][]{
                {card(Hearts.CLUBS, 2)},
                {Hearts.QUEEN_SPADES, card(Hearts.DIAMONDS, 5)},
                {card(Hearts.HEARTS, 3), card(Hearts.DIAMONDS, 4)},
                {card(Hearts.CLUBS, 6)}
        }, 0);
        h.played[0] = card(Hearts.CLUBS, 2);
        h.trickLead = 0;
        h.trickSize = 1;
        h.cardsPlayed = 1;
        h.turn = 1;
        legal = h.legal(1);
        check("queen of spades stays home on trick one", !legal.contains(Hearts.QUEEN_SPADES));
        h.turn = 2;
        legal = h.legal(2);
        check("hearts stay home on trick one", !hasSuit(legal, Hearts.HEARTS));

        // Forced when it is all they hold.
        h.hand[1].clear();
        h.hand[1].add(Hearts.QUEEN_SPADES);
        h.turn = 1;
        legal = h.legal(1);
        check("forced queen is legal", legal.size() == 1
                && legal.get(0) == Hearts.QUEEN_SPADES);
    }

    private static void tricks() {
        Hearts h = new Hearts(23);

        setup(h, new int[][]{
                {card(Hearts.CLUBS, 2), card(Hearts.DIAMONDS, 11)},
                {card(Hearts.CLUBS, 9), card(Hearts.SPADES, 11)},
                {card(Hearts.DIAMONDS, 2), card(Hearts.HEARTS, 11)},
                {card(Hearts.CLUBS, 3), card(Hearts.SPADES, 12)}
        }, 0);
        h.cardsPlayed = 8;
        h.heartsBroken = true;
        h.play(0, card(Hearts.CLUBS, 2));
        h.play(1, card(Hearts.CLUBS, 9));
        h.play(2, card(Hearts.DIAMONDS, 2));
        h.play(3, card(Hearts.CLUBS, 3));
        check("highest of the led suit wins", h.lastTrickWinner == 1);
        check("a plain trick scores nothing", h.lastTrickPoints == 0 && h.taken[1] == 0);
        check("the winner leads next", h.turn == 1);

        setup(h, new int[][]{
                {card(Hearts.SPADES, 3), card(Hearts.DIAMONDS, 12)},
                {Hearts.QUEEN_SPADES, card(Hearts.HEARTS, 12)},
                {card(Hearts.SPADES, 4), card(Hearts.CLUBS, 10)},
                {card(Hearts.SPADES, 5), card(Hearts.DIAMONDS, 13)}
        }, 0);
        h.cardsPlayed = 8;
        h.heartsBroken = true;
        h.play(0, card(Hearts.SPADES, 3));
        h.play(1, Hearts.QUEEN_SPADES);
        h.play(2, card(Hearts.SPADES, 4));
        h.play(3, card(Hearts.SPADES, 5));
        check("queen of spades is 13", h.lastTrickPoints == 13 && h.taken[1] == 13);
        check("queen wins by rank", h.lastTrickWinner == 1);

        setup(h, new int[][]{
                {card(Hearts.HEARTS, 2), card(Hearts.CLUBS, 7)},
                {card(Hearts.HEARTS, 6), card(Hearts.CLUBS, 8)},
                {card(Hearts.HEARTS, 10), card(Hearts.CLUBS, 9)},
                {card(Hearts.HEARTS, 3), card(Hearts.CLUBS, 11)}
        }, 0);
        h.cardsPlayed = 8;
        h.heartsBroken = true;
        h.play(0, card(Hearts.HEARTS, 2));
        h.play(1, card(Hearts.HEARTS, 6));
        h.play(2, card(Hearts.HEARTS, 10));
        h.play(3, card(Hearts.HEARTS, 3));
        check("each heart is a point", h.lastTrickPoints == 4 && h.taken[2] == 4);

        setup(h, new int[][]{
                {card(Hearts.CLUBS, 2)},
                {card(Hearts.HEARTS, 7)},
                {card(Hearts.DIAMONDS, 4)},
                {card(Hearts.CLUBS, 5)}
        }, 0);
        h.cardsPlayed = 8;
        h.heartsBroken = false;
        h.play(0, card(Hearts.CLUBS, 2));
        h.play(1, card(Hearts.HEARTS, 7));
        check("a discarded heart breaks hearts", h.heartsBroken);
    }

    private static void scoring() {
        Hearts h = new Hearts(29);
        h.newMatch();
        h.taken[0] = 26;
        h.finishHand();
        check("shooting the moon pays the others", h.score[1] == 26 && h.score[2] == 26
                && h.score[3] == 26);
        check("the shooter scores nothing", h.score[0] == 0);
        check("moon moves to the next hand", h.handNumber == 1 && h.phase == Hearts.HAND_OVER);

        Hearts g = new Hearts(31);
        g.newMatch();
        g.taken[0] = 4;
        g.taken[1] = 9;
        g.taken[2] = 0;
        g.taken[3] = 13;
        check("a normal hand totals 26", g.handTotal() == 26);
        g.finishHand();
        check("hand points join the match score", g.score[3] == 13 && g.score[0] == 4);

        g.score[0] = 10;
        g.score[1] = 5;
        g.score[2] = 20;
        g.score[3] = 30;
        check("lowest total wins", g.winner() == 1);
        check("place counts lower scores", g.placeFor(0) == 2 && g.placeFor(1) == 1
                && g.placeFor(3) == 4);
    }

    private static void matchFlow() {
        Hearts h = new Hearts(37);
        h.newMatch();
        for (int i = 0; i < 4; i++) {
            h.finishHand();
        }
        check("four hands finish the match", h.phase == Hearts.MATCH_OVER);
        check("scores stay at zero", h.score[0] + h.score[1] + h.score[2] + h.score[3] == 0);
        h.nextHand();
        check("no deal after the match", h.phase == Hearts.MATCH_OVER);
    }

    // ------------------------------------------------------------------ helpers

    private static void setup(Hearts h, int[][] cards, int lead) {
        h.phase = Hearts.PLAY;
        h.cardsPlayed = 4;
        h.trickSize = 0;
        h.trickLead = -1;
        h.turn = lead;
        h.heartsBroken = false;
        for (int i = 0; i < 4; i++) {
            h.hand[i].clear();
            for (int c : cards[i]) {
                h.hand[i].add(c);
            }
            h.played[i] = -1;
            h.taken[i] = 0;
            h.lastTrick[i] = -1;
        }
    }

    private static boolean hasSuit(List<Integer> cards, int suit) {
        for (int c : cards) {
            if (Hearts.suit(c) == suit) {
                return true;
            }
        }
        return false;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static void report() {
        System.out.println(passed + " passed, " + failed + " failed");
    }
}
