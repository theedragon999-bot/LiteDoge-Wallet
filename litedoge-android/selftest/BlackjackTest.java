import info.litedoge.wallet.blackjack.Blackjack;
import info.litedoge.wallet.blackjack.BlackjackAI;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Headless checks for the blackjack engine. Run: java -cp out BlackjackTest */
public final class BlackjackTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        Blackjack.Card a = new Blackjack.Card(1, 0);
        Blackjack.Card k = new Blackjack.Card(13, 1);
        Blackjack.Card ten = new Blackjack.Card(10, 2);
        Blackjack.Card nine = new Blackjack.Card(9, 3);
        Blackjack.Card eight = new Blackjack.Card(8, 0);
        Blackjack.Card seven = new Blackjack.Card(7, 1);
        Blackjack.Card six = new Blackjack.Card(6, 2);
        Blackjack.Card five = new Blackjack.Card(5, 3);

        check("A+K is 21", Blackjack.total(list(a, k)) == 21);
        check("A+9 is soft 20", Blackjack.total(list(a, nine)) == 20);
        check("A+9+8 is hard 18", Blackjack.total(list(a, nine, eight)) == 18);
        check("A+A+9 is 21", Blackjack.total(list(a, a, nine)) == 21);
        check("faces count ten", Blackjack.total(list(k, ten)) == 20);
        check("blackjack only on two cards",
                Blackjack.isBlackjack(list(a, k)) && !Blackjack.isBlackjack(list(a, five, five)));

        check("blackjack pays 3:2", Blackjack.net(21, false, true, 20, false, 50) == 75);
        check("both blackjack push", Blackjack.net(21, false, true, 21, true, 50) == 0);
        check("dealer blackjack beats 20", Blackjack.net(20, false, false, 21, true, 50) == -50);
        check("bust loses", Blackjack.net(22, true, false, 18, false, 50) == -50);
        check("dealer bust wins", Blackjack.net(19, false, false, 22, false, 50) == 50);
        check("higher total wins", Blackjack.net(20, false, false, 18, false, 50) == 50);
        check("lower total loses", Blackjack.net(17, false, false, 18, false, 50) == -50);
        check("equal totals push", Blackjack.net(18, false, false, 18, false, 50) == 0);

        Blackjack bj = new Blackjack(20261206L);
        check("six-deck shoe", bj.shoeSize() == 312);
        check("shoe starts full", bj.shoeLeft() == 312);
        bj.startMatch();
        check("first hand dealt", bj.hand == 1);
        check("ten cards off the shoe", bj.shoeLeft() <= 302);
        check("four seats in the hand", bj.seats[0].inHand && bj.seats[3].inHand);
        check("player is seat zero to act", bj.turn == 0 || bj.seats[0].blackjack
                || bj.turn == Blackjack.DEALER);

        BlackjackAI ai = new BlackjackAI(7L);
        int[] before = new int[Blackjack.SEATS];
        for (int i = 0; i < Blackjack.SEATS; i++) {
            before[i] = bj.seats[i].chips + bj.seats[i].bet;   // chips before the stake came out
        }
        boolean doubleSeen = false;
        int hands = 0;
        int guard = 0;
        while (!bj.matchOver && guard++ < 5000) {
            if (bj.handOver) {
                for (int i = 0; i < Blackjack.SEATS; i++) {
                    checkOnce("seat " + i + " chip delta equals result",
                            bj.seats[i].chips == before[i] + bj.seats[i].result);
                }
                hands++;
                if (bj.hand >= Blackjack.HANDS) {
                    bj.nextHand();
                } else {
                    snapshot(bj, before);   // pre-deal chips for the next hand
                    bj.nextHand();
                }
                continue;
            }
            if (bj.turn == Blackjack.DEALER) {
                bj.playDealer();
                continue;
            }
            int seat = bj.turn;
            if (seat == 0 && bj.canDouble(0) && !doubleSeen && bj.hand == 1) {
                int chips = bj.seats[0].chips;
                int bet = bj.seats[0].bet;
                boolean ok = bj.act(0, Blackjack.DOUBLE);
                check("double accepted", ok && bj.seats[0].bet == bet * 2
                        && bj.seats[0].chips == chips - bet);
                doubleSeen = true;
                continue;
            }
            boolean legal = bj.act(seat, ai.decide(bj, seat));
            checkOnce("legal action accepted for seat " + seat, legal);
            for (int i = 0; i < Blackjack.SEATS; i++) {
                checkOnce("chips never negative", bj.seats[i].chips >= 0);
            }
            if (bj.turn == Blackjack.DEALER) {
                bj.playDealer();
            }
        }
        check("match closes after eight hands", bj.matchOver);
        check("eight hands played", bj.hand == Blackjack.HANDS);
        boolean[] used = new boolean[Blackjack.SEATS + 1];
        boolean placesOk = true;
        for (int i = 0; i < Blackjack.SEATS; i++) {
            int p = bj.place(i);
            if (p < 1 || p > Blackjack.SEATS || used[p]) {
                placesOk = false;
            }
            used[p] = true;
        }
        check("places are a permutation of 1..4", placesOk);
        check("double happened in the run", doubleSeen);

        Blackjack fresh = new Blackjack(99L);
        fresh.startMatch();
        check("illegal seat is rejected", !fresh.act(2, Blackjack.HIT));
        check("busted total above 21", Blackjack.total(list(k, k, five)) == 25);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void snapshot(Blackjack bj, int[] out) {
        for (int i = 0; i < Blackjack.SEATS; i++) {
            out[i] = bj.seats[i].chips;
        }
    }

    private static void checkOnce(String name, boolean ok) {
        if (!ok) {
            check(name, false);
        }
    }

    private static List<Blackjack.Card> list(Blackjack.Card... cards) {
        return new ArrayList<Blackjack.Card>(Arrays.asList(cards));
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
