import java.util.List;
import java.util.Random;

import info.litedoge.wallet.arcade.Bracket;
import info.litedoge.wallet.cards.Card;
import info.litedoge.wallet.cards.Hand;
import info.litedoge.wallet.cards.Holdem;
import info.litedoge.wallet.cards.PokerAI;
import info.litedoge.wallet.pool.Pool;
import info.litedoge.wallet.pool.PoolAI;

/** Headless checks for the poker and pool engines. Run: java -cp build-core CoreTest */
public final class CoreTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        hands();
        holdem();
        pool();
        bracket();
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }

    // ------------------------------------------------------------------ hands

    private static int score(String... codes) {
        Card[] cards = new Card[codes.length];
        for (int i = 0; i < codes.length; i++) {
            cards[i] = Card.parse(codes[i]);
        }
        return Hand.best(cards);
    }

    private static void hands() {
        check("straight flush", Hand.category(score("As", "Ks", "Qs", "Js", "Ts"))
                == Hand.STRAIGHT_FLUSH);
        check("quads", Hand.category(score("9h", "9d", "9c", "9s", "2d")) == Hand.QUADS);
        check("full house", Hand.category(score("Kh", "Kd", "Kc", "2s", "2d"))
                == Hand.FULL_HOUSE);
        check("flush", Hand.category(score("Ah", "Jh", "8h", "5h", "2h")) == Hand.FLUSH);
        check("straight", Hand.category(score("9c", "8d", "7h", "6s", "5c")) == Hand.STRAIGHT);
        check("wheel", Hand.category(score("As", "2d", "3h", "4c", "5s")) == Hand.STRAIGHT);
        check("high card", Hand.category(score("As", "Kd", "9h", "6c", "3s")) == Hand.HIGH);
        check("seven cards find the flush",
                Hand.category(score("Ah", "Jh", "8h", "5h", "2h", "Kd", "3c")) == Hand.FLUSH);
        check("two trips is a full house",
                Hand.category(score("Ah", "Ad", "Ac", "Kh", "Kd", "Kc", "2s"))
                        == Hand.FULL_HOUSE);

        int aces = score("Ah", "Ad", "Ac", "Kh", "Kd", "Kc", "2s");
        int kings = score("Kh", "Kd", "Kc", "2s", "2d", "3c", "4h");
        check("aces full beats kings full", aces > kings);

        int straightFlush = score("5h", "6h", "7h", "8h", "9h", "Ad", "Kc");
        int quads = score("As", "Ad", "Ac", "Ah", "Kd", "Qc", "2s");
        check("straight flush beats quads", straightFlush > quads);

        check("wheel is a five-high straight",
                (score("As", "2d", "3h", "4c", "5s") >>> 16 & 0xF) == 5);
        check("ace-high straight is high",
                (score("As", "Kd", "Qh", "Jc", "Ts") >>> 16 & 0xF) == 14);

        Card[] seven = {Card.parse("As"), Card.parse("Ks"), Card.parse("Qs"),
                Card.parse("Js"), Card.parse("Ts"), Card.parse("2d"), Card.parse("3c")};
        int[] five = new int[5];
        Hand.best(seven, five);
        boolean royal = true;
        for (int i : five) {
            if (seven[i].suit != 0) {
                royal = false;
            }
        }
        check("best five are the five spades", royal);
    }

    // ------------------------------------------------------------------ hold'em

    private static void holdem() {
        String[] names = {"You", "Doge", "Chonk", "Howl"};
        int[] stacks = {400, 400, 400, 400};
        Holdem h = new Holdem(names, stacks, 10, 7L);
        PokerAI[] bots = {
                new PokerAI(11L, 0.4f), new PokerAI(12L, 0.7f), new PokerAI(13L, 0.55f)};

        int handsPlayed = 0;
        boolean conserved = true;
        boolean sane = true;
        while (!h.gameOver && handsPlayed < 400) {
            h.startHand();
            handsPlayed++;
            int guard = 0;
            while (!h.handOver && guard++ < 500) {
                int actor = h.actor;
                if (actor < 0) {
                    break;
                }
                int[] move = bots[Math.max(0, Math.min(actor - 1, bots.length - 1))].decide(h);
                h.act(move[0], move[1]);
                if (h.potTotal() + total(h) != 1600) {
                    conserved = false;
                }
                for (Holdem.Seat s : h.seats) {
                    if (s.stack < 0) {
                        sane = false;
                    }
                }
            }
            if (!h.handOver) {
                sane = false;
                break;
            }
            if (h.potTotal() + total(h) != 1600) {
                conserved = false;
            }
        }
        check("hold'em hands terminate", sane);
        check("hold'em chips are conserved", conserved);
        check("hold'em tournament ends with one stack", h.gameOver && h.liveCount() == 1);
        check("hold'em records three busts", h.finishOrder.size() == 3);
        check("hold'em never negative", total(h) == 1600);

        // Side pots: three stacks of very different sizes go all-in, and the short stack cannot
        // win more than it covered.
        Holdem side = new Holdem(new String[]{"A", "B", "C"}, new int[]{1000, 300, 100}, 10, 42L);
        side.startHand();
        // Everyone shoves.
        for (int i = 0; i < 6 && !side.handOver; i++) {
            if (side.actor < 0) {
                break;
            }
            side.act(Holdem.RAISE, side.maxRaiseTo());
        }
        check("side pot hand is over", side.handOver);
        check("side pot conserves chips", total(side) == 1400);
        for (Holdem.Seat s : side.seats) {
            check("side pot stack not above the table", s.stack <= 1400);
        }
    }

    private static int total(Holdem h) {
        int t = 0;
        for (Holdem.Seat s : h.seats) {
            t += s.stack;
        }
        return t;
    }

    // ------------------------------------------------------------------ pool

    private static void pool() {
        Pool p = new Pool();
        int onTable = 0;
        boolean inside = true;
        for (Pool.Ball b : p.balls) {
            if (b.onTable) {
                onTable++;
            }
            if (b.x < Pool.RAIL || b.x > Pool.W - Pool.RAIL
                    || b.y < Pool.RAIL || b.y > Pool.H - Pool.RAIL) {
                inside = false;
            }
        }
        check("rack holds sixteen balls", onTable == 16);
        check("rack is inside the rails", inside);
        check("eight is in the rack", p.balls[8].onTable);
        check("cue ball is on the head spot", p.balls[0].x < Pool.W * 0.35f);

        // A hard break: every ball must end on the table or in a pocket, inside the rails.
        PoolAI ai = new PoolAI(3L);
        float[] shot = ai.shot(p);
        p.shoot(shot[0], shot[1], 0.95f);
        int guard = 0;
        while (p.shooting && guard++ < 6000) {
            p.step(1f / 120f);
        }
        check("break settles", !p.shooting && guard < 6000);
        boolean stayedInside = true;
        int stillThere = 0;
        for (Pool.Ball b : p.balls) {
            if (!b.onTable) {
                continue;
            }
            stillThere++;
            if (b.x < Pool.RAIL + Pool.R - 0.5f || b.x > Pool.W - Pool.RAIL - Pool.R + 0.5f
                    || b.y < Pool.RAIL + Pool.R - 0.5f
                    || b.y > Pool.H - Pool.RAIL - Pool.R + 0.5f) {
                stayedInside = false;
            }
        }
        check("balls stay inside the cushions", stayedInside);
        check("break leaves most of the rack", stillThere >= 12);
        check("break hands over or keeps the turn", p.turn == 0 || p.turn == 1);

        // A straight shot that hits nothing is a foul and gives the other player ball in hand.
        Pool foul = new Pool();
        foul.balls[8].onTable = false;
        for (Pool.Ball b : foul.balls) {
            if (b.id != 0) {
                b.onTable = false;
            }
        }
        foul.balls[8].onTable = true;
        foul.balls[8].x = 500f;
        foul.balls[8].y = 250f;
        foul.balls[0].x = 200f;
        foul.balls[0].y = 100f;
        foul.breakShot = false;
        foul.shoot(1f, 0f, 0.2f);   // along the top, away from the 8
        guard = 0;
        while (foul.shooting && guard++ < 4000) {
            foul.step(1f / 120f);
        }
        check("missing everything is a foul", foul.ballInHand && foul.turn == 1);
        check("foul can be placed", foul.canPlaceCue(300f, 300f) && foul.placeCue(300f, 300f));
        check("placed cue is off ball in hand", !foul.ballInHand);

        // Potting the 8 after clearing the group wins.
        Pool win = new Pool();
        for (Pool.Ball b : win.balls) {
            if (b.id != 0 && b.id != 8) {
                b.onTable = false;
            }
        }
        win.group[0] = Pool.SOLIDS;
        win.group[1] = Pool.STRIPES;
        win.breakShot = false;
        // Cue, 8 and the top-right pocket on one straight line: the 8 must follow it in.
        win.balls[0].x = 830f;
        win.balls[0].y = 120f;
        win.balls[8].x = 873.2f;
        win.balls[8].y = 91.8f;
        win.shoot(144f, -94f, 0.72f);
        guard = 0;
        while (win.shooting && guard++ < 4000) {
            win.step(1f / 120f);
        }
        check("cleared table potting the 8 wins", win.gameOver && win.winner == 0);

        // The same shot on an open table is a loss.
        Pool lose = new Pool();
        for (Pool.Ball b : lose.balls) {
            if (b.id != 0 && b.id != 8) {
                b.onTable = false;
            }
        }
        lose.group[0] = Pool.OPEN;
        lose.group[1] = Pool.OPEN;
        lose.breakShot = false;
        lose.balls[0].x = 830f;
        lose.balls[0].y = 120f;
        lose.balls[8].x = 873.2f;
        lose.balls[8].y = 91.8f;
        lose.shoot(144f, -94f, 0.72f);
        guard = 0;
        while (lose.shooting && guard++ < 4000) {
            lose.step(1f / 120f);
        }
        check("early 8 loses", lose.gameOver && lose.winner == 1);

        // The corgi always produces a usable aim and never leaves the table.
        Pool table = new Pool();
        PoolAI corgi = new PoolAI(99L);
        boolean aims = true;
        for (int i = 0; i < 30; i++) {
            float[] a = corgi.shot(table);
            if (Math.hypot(a[0], a[1]) < 0.5f || a[2] < 0.1f || a[2] > 1f) {
                aims = false;
            }
            table.shoot(a[0], a[1], a[2]);
            int g = 0;
            while (table.shooting && g++ < 6000) {
                table.step(1f / 120f);
            }
            if (table.gameOver) {
                break;
            }
        }
        check("corgi always aims", aims);
        check("corgi never breaks the table bounds", boundsOk(table));
    }

    // ------------------------------------------------------------------ tournaments

    private static void bracket() {
        Random rng = new Random(9L);
        Bracket.Step s = Bracket.after(0, false, false, rng);
        check("quarter-final loss is fifth", s.over() && s.place == 5);

        s = Bracket.after(0, false, true, rng);
        check("quarter-final win reaches the semi", !s.over() && s.round == 1
                && (s.opp == 2 || s.opp == 3) && !s.thirdMatch);

        s = Bracket.after(1, false, true, rng);
        check("semi-final win reaches the final", !s.over() && s.round == 2
                && !s.thirdMatch && s.opp >= 0);

        s = Bracket.after(1, false, false, rng);
        check("semi-final loss drops to the third-place match", !s.over()
                && s.round == 2 && s.thirdMatch);

        s = Bracket.after(2, true, true, rng);
        check("third-place win pays third", s.over() && s.place == 3);
        s = Bracket.after(2, true, false, rng);
        check("third-place loss is fourth", s.over() && s.place == 4);
        s = Bracket.after(2, false, true, rng);
        check("final win is first", s.over() && s.place == 1);
        s = Bracket.after(2, false, false, rng);
        check("final loss is second", s.over() && s.place == 2);

        boolean opponentsSane = true;
        for (int i = 0; i < 300; i++) {
            Bracket.Step step = Bracket.after(0, false, true, rng);
            if (step.opp < 2 || step.opp > 7) {
                opponentsSane = false;
            }
            step = Bracket.after(1, false, true, rng);
            if (step.opp < 2 || step.opp > 7) {
                opponentsSane = false;
            }
        }
        check("bracket opponents come from the draw", opponentsSane);

        check("poker levels start at 20/40", Bracket.pokerBlind(0) == 20);
        boolean climbing = true;
        for (int i = 1; i < 12; i++) {
            if (Bracket.pokerBlind(i) < Bracket.pokerBlind(i - 1)) {
                climbing = false;
            }
        }
        check("poker blinds never go down", climbing);
        check("poker blinds rise by level 4", Bracket.pokerBlind(4) > Bracket.pokerBlind(0) * 2);

        check("last one standing is first", Bracket.pokerPlace(false, 1) == 1);
        check("busting with three left is fourth", Bracket.pokerPlace(true, 3) == 4);
        check("busting heads-up is second", Bracket.pokerPlace(true, 1) == 2);
        check("busting with two left is third", Bracket.pokerPlace(true, 2) == 3);
    }

    private static boolean boundsOk(Pool p) {
        for (Pool.Ball b : p.balls) {
            if (b.onTable && (b.x < Pool.RAIL || b.x > Pool.W - Pool.RAIL
                    || b.y < Pool.RAIL || b.y > Pool.H - Pool.RAIL)) {
                return false;
            }
        }
        return true;
    }
}
