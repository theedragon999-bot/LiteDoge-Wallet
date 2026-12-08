package info.litedoge.wallet.solitaire;

/** Headless checks for the Klondike engine. Run with java -cp <out> ...SolitaireTest. */
public final class SolitaireTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        dealIsComplete();
        onlyTopCardsFaceUp();
        drawAndRecycle();
        redOntoBlack();
        redOntoRedRejected();
        kingToEmpty();
        queenToEmptyRejected();
        aceToFoundation();
        twoNeedsAce();
        wrongSuitFoundation();
        foundationBackCosts();
        wasteScores();
        flipAfterMoving();
        undoRestores();
        runMovesAsOne();
        brokenRunRejected();
        autoMoveToFoundation();
        winNeedsAllFour();
        bonusFallsWithTime();
        undoWhenEmpty();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static int c(int rank, int suit) {
        return rank * 4 + suit;
    }

    private static int[][] rows() {
        int[][] a = new int[7][];
        for (int i = 0; i < 7; i++) {
            a[i] = new int[0];
        }
        return a;
    }

    private static Klondike empty() {
        return Klondike.position(rows(), new int[7], new int[4], new int[0], new int[0]);
    }

    private static void dealIsComplete() {
        Klondike k = new Klondike(7L);
        boolean sizes = true;
        for (int p = 0; p < 7; p++) {
            if (k.count(Klondike.TABLEAU + p) != p + 1) {
                sizes = false;
            }
        }
        check("deal has 1..7 tableau piles", sizes);
        check("deal leaves 24 in the stock", k.stockSize() == 24);
        boolean[] seen = new boolean[52];
        boolean unique = true;
        for (int p = 0; p < 7; p++) {
            for (int i = 0; i < k.count(Klondike.TABLEAU + p); i++) {
                int card = k.cardAt(Klondike.TABLEAU + p, i);
                if (card < 0 || card > 51 || seen[card]) {
                    unique = false;
                }
                seen[card] = true;
            }
        }
        for (int i = 0; i < k.stockSize(); i++) {
            int card = k.cardAt(Klondike.STOCK, i);
            if (card < 0 || card > 51 || seen[card]) {
                unique = false;
            }
            seen[card] = true;
        }
        check("all 52 cards appear once", unique);
    }

    private static void onlyTopCardsFaceUp() {
        Klondike k = new Klondike(11L);
        boolean ok = true;
        for (int p = 0; p < 7; p++) {
            if (!k.isFaceUp(Klondike.TABLEAU + p, p)) {
                ok = false;
            }
            if (p > 0 && k.isFaceUp(Klondike.TABLEAU + p, p - 1)) {
                ok = false;
            }
        }
        check("only the last card of each pile starts face up", ok);
    }

    private static void drawAndRecycle() {
        Klondike k = new Klondike(3L);
        k.draw();
        check("draw moves one card to the waste", k.stockSize() == 23 && k.wasteSize() == 1);
        for (int i = 0; i < 23; i++) {
            k.draw();
        }
        check("drawing the stock empties it", k.stockSize() == 0 && k.wasteSize() == 24);
        k.draw();
        check("an empty stock recycles the waste", k.stockSize() == 24 && k.wasteSize() == 0);
    }

    private static void redOntoBlack() {
        Klondike k = Klondike.position(
                new int[][]{{c(6, Klondike.SPADES)}, {c(5, Klondike.DIAMONDS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("red six may cover a black seven",
                k.canMove(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU));
        check("the move lands on the pile", k.move(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU)
                && k.count(Klondike.TABLEAU) == 2 && k.count(Klondike.TABLEAU + 1) == 0);
    }

    private static void redOntoRedRejected() {
        Klondike k = Klondike.position(
                new int[][]{{c(6, Klondike.HEARTS)}, {c(5, Klondike.DIAMONDS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("red six may not cover a red seven",
                !k.canMove(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU));
    }

    private static void kingToEmpty() {
        Klondike k = Klondike.position(
                new int[][]{{}, {c(12, Klondike.CLUBS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("a king may fill an empty pile",
                k.canMove(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU + 3));
    }

    private static void queenToEmptyRejected() {
        Klondike k = Klondike.position(
                new int[][]{{}, {c(11, Klondike.CLUBS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("a queen may not fill an empty pile",
                !k.canMove(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU + 3));
    }

    private static void aceToFoundation() {
        Klondike k = Klondike.position(rows(), new int[7], new int[4], new int[0],
                new int[]{c(0, Klondike.HEARTS)});
        check("an ace goes to its foundation",
                k.canMove(Klondike.WASTE, 0, Klondike.FOUNDATION + Klondike.HEARTS));
        k.move(Klondike.WASTE, 0, Klondike.FOUNDATION + Klondike.HEARTS);
        check("the foundation grows", k.foundationSize(Klondike.HEARTS) == 1);
        check("the ace scores ten", k.score() == 10);
    }

    private static void twoNeedsAce() {
        Klondike k = Klondike.position(rows(), new int[7], new int[4], new int[0],
                new int[]{c(1, Klondike.HEARTS)});
        check("a two may not lead a foundation",
                !k.canMove(Klondike.WASTE, 0, Klondike.FOUNDATION + Klondike.HEARTS));
    }

    private static void wrongSuitFoundation() {
        Klondike k = Klondike.position(rows(), new int[7], new int[4], new int[0],
                new int[]{c(0, Klondike.HEARTS)});
        check("an ace may not go to another suit",
                !k.canMove(Klondike.WASTE, 0, Klondike.FOUNDATION + Klondike.CLUBS));
    }

    private static void foundationBackCosts() {
        Klondike k = Klondike.position(
                new int[][]{{c(1, Klondike.DIAMONDS)}, {}, {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[]{1, 0, 0, 0},
                new int[0], new int[0]);
        check("an ace may come back onto a red two",
                k.canMove(Klondike.FOUNDATION + Klondike.CLUBS, 0, Klondike.TABLEAU));
        k.move(Klondike.FOUNDATION + Klondike.CLUBS, 0, Klondike.TABLEAU);
        check("coming back leaves the foundation", k.foundationSize(Klondike.CLUBS) == 0);
        check("coming back costs fifteen, floored at zero", k.score() == 0);
    }

    private static void wasteScores() {
        Klondike k = Klondike.position(
                new int[][]{{}, {c(4, Klondike.SPADES)}, {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0],
                new int[]{c(3, Klondike.HEARTS)});
        k.move(Klondike.WASTE, 0, Klondike.TABLEAU + 1);
        check("waste to tableau scores five", k.score() == 5);
    }

    private static void flipAfterMoving() {
        Klondike k = Klondike.position(
                new int[][]{{c(6, Klondike.SPADES), c(5, Klondike.DIAMONDS)},
                        {c(6, Klondike.CLUBS)}, {}, {}, {}, {}},
                new int[]{1, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        k.move(Klondike.TABLEAU, 1, Klondike.TABLEAU + 1);
        check("the exposed card turns over",
                k.count(Klondike.TABLEAU) == 1
                        && k.isFaceUp(Klondike.TABLEAU, 0));
        check("turning a card scores five", k.score() == 5);
    }

    private static void undoRestores() {
        Klondike k = Klondike.position(
                new int[][]{{c(6, Klondike.SPADES), c(5, Klondike.DIAMONDS)},
                        {c(6, Klondike.CLUBS)}, {}, {}, {}, {}},
                new int[]{1, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        int before = k.count(Klondike.TABLEAU);
        k.move(Klondike.TABLEAU, 1, Klondike.TABLEAU + 1);
        k.undo();
        check("undo puts the run back", k.count(Klondike.TABLEAU) == before
                && k.count(Klondike.TABLEAU + 1) == 1);
        check("undo restores the hidden card", !k.isFaceUp(Klondike.TABLEAU, 0));
        check("undo restores the score and moves", k.score() == 0 && k.moves() == 0);
    }

    private static void runMovesAsOne() {
        Klondike k = Klondike.position(
                new int[][]{{c(10, Klondike.DIAMONDS)},
                        {c(9, Klondike.SPADES), c(8, Klondike.HEARTS), c(7, Klondike.CLUBS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("an alternating run is movable", k.runValid(Klondike.TABLEAU + 1, 0));
        check("the whole run moves", k.move(Klondike.TABLEAU + 1, 0, Klondike.TABLEAU)
                && k.count(Klondike.TABLEAU) == 4);
    }

    private static void brokenRunRejected() {
        Klondike k = Klondike.position(
                new int[][]{{}, {c(9, Klondike.SPADES), c(8, Klondike.CLUBS)},
                        {}, {}, {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[4], new int[0], new int[0]);
        check("a same-colour run is not movable", !k.runValid(Klondike.TABLEAU + 1, 0));
    }

    private static void autoMoveToFoundation() {
        Klondike k = Klondike.position(rows(), new int[7], new int[4], new int[0],
                new int[]{c(0, Klondike.SPADES)});
        check("double-tap sends an ace home", k.autoMove(Klondike.WASTE, 0));
        check("auto move lands on the foundation", k.foundationSize(Klondike.SPADES) == 1);
    }

    private static void winNeedsAllFour() {
        Klondike k = Klondike.position(
                new int[][]{{c(12, Klondike.CLUBS)}, {c(12, Klondike.DIAMONDS)},
                        {c(12, Klondike.HEARTS)}, {c(12, Klondike.SPADES)},
                        {}, {}, {}},
                new int[]{0, 0, 0, 0, 0, 0, 0}, new int[]{12, 12, 12, 12},
                new int[0], new int[0]);
        check("three suits home is not a win", !k.won());
        k.move(Klondike.TABLEAU, 0, Klondike.FOUNDATION + Klondike.CLUBS);
        k.move(Klondike.TABLEAU + 1, 0, Klondike.FOUNDATION + Klondike.DIAMONDS);
        k.move(Klondike.TABLEAU + 2, 0, Klondike.FOUNDATION + Klondike.HEARTS);
        check("three suits home is still not a win", !k.won());
        k.move(Klondike.TABLEAU + 3, 0, Klondike.FOUNDATION + Klondike.SPADES);
        check("all four suits home wins", k.won());
    }

    private static void bonusFallsWithTime() {
        check("a quick win pays more", Klondike.timeBonus(60) > Klondike.timeBonus(600));
        check("a slow win pays nothing", Klondike.timeBonus(1500) == 0);
    }

    private static void undoWhenEmpty() {
        check("undo on a fresh deal does nothing", !empty().undo());
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }
}
