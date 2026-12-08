package info.litedoge.wallet.chess;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import info.litedoge.wallet.core.LdogeKey;

/**
 * Self-test for the 64-bit chess core and the signed table link. Runs on a plain JVM:
 *
 * <pre>
 * javac --release 8 -d build-chess selftest/ChessTest.java \
 *   java/info/litedoge/wallet/chess/*.java \
 *   java/info/litedoge/wallet/core/{LdogeKey,Secp256k1,Hashes,Ripemd160,Base58}.java
 * java -cp build-chess info.litedoge.wallet.chess.ChessTest
 * </pre>
 *
 * The Perft counts are the published node counts for each position, so a wrong move generator,
 * a broken castle or a missing en passant capture shows up here rather than on a phone.
 */
public final class ChessTest {

    private static int failures;

    public static void main(String[] args) throws Exception {
        perft("start", Chess.START_FEN, new int[]{1, 2, 3, 4}, new long[]{20, 400, 8902, 197281});
        perft("kiwipete", "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                new int[]{1, 2, 3}, new long[]{48, 2039, 97862});
        perft("ep and pins", "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                new int[]{1, 2, 3, 4}, new long[]{14, 191, 2812, 43238});
        perft("promotions", "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                new int[]{1, 2, 3}, new long[]{6, 264, 9467});
        perft("position 5", "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
                new int[]{1, 2, 3}, new long[]{44, 1486, 62379});

        moveCoding();
        rules();
        aiPlaysLegalChess();
        tableLink();

        System.out.println();
        if (failures == 0) {
            System.out.println("ALL CHESS TESTS PASSED");
        } else {
            System.out.println(failures + " CHESS TEST(S) FAILED");
            System.exit(1);
        }
    }

    private static void perft(String name, String fen, int[] depths, long[] expected) {
        Chess chess = new Chess();
        chess.setFen(fen);
        for (int i = 0; i < depths.length; i++) {
            long start = System.currentTimeMillis();
            long nodes = chess.perft(depths[i]);
            long elapsed = System.currentTimeMillis() - start;
            check(name + " perft(" + depths[i] + ")", nodes, expected[i], elapsed + " ms");
        }
        check(name + " undo restores position", chess.ply(), 0, "");
    }

    private static void moveCoding() {
        int move = Chess.parseUci("e2e4");
        check("parse e2e4", move, Chess.move(12, 28), "");
        check("uci round trip", Chess.uci(move), "e2e4", "");
        check("promotion round trip", Chess.uci(Chess.parseUci("a7a8q")), "a7a8q", "");
        check("bad uci rejected", Chess.parseUci("e2e9"), -1, "");
    }

    private static void rules() {
        Chess chess = new Chess();
        // Fool's mate: the engine has to see checkmate and name the winner.
        String[] fool = {"f2f3", "e7e5", "g2g4", "d8h4"};
        for (String uci : fool) {
            int move = Chess.parseUci(uci);
            check("plays " + uci, chess.make(move), true, "");
        }
        check("fool's mate result", chess.result(), Chess.BLACK_WIN, "");
        check("fool's mate text", chess.resultText(), "Checkmate — Grump Tribe wins", "");

        // Castling: white king e1-g1 should put a rook on f1 and clear h1.
        Chess castle = new Chess();
        castle.setFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        check("castle allowed", castle.make(Chess.parseUci("e1g1")), true, "");
        check("rook landed on f1", castle.pieceAt(5), Chess.code(Chess.WHITE, Chess.ROOK), "");
        check("h1 empty", castle.pieceAt(7), 0, "");
        castle.unmake();
        check("castle undone", castle.pieceAt(4), Chess.code(Chess.WHITE, Chess.KING), "");

        // En passant: white pawn takes the black pawn that just ran past.
        Chess ep = new Chess();
        ep.setFen("8/8/8/3pP3/8/8/8/K6k w - d6 0 1");
        check("ep capture", ep.make(Chess.parseUci("e5d6")), true, "");
        check("ep removed pawn", ep.pieceAt(square("d5")), 0, "");

        // Promotion by move.
        Chess promotion = new Chess();
        promotion.setFen("8/4P3/8/8/8/8/8/K6k w - - 0 1");
        check("promotion", promotion.make(Chess.parseUci("e7e8q")), true, "");
        check("promoted queen", promotion.pieceAt(square("e8")),
                Chess.code(Chess.WHITE, Chess.QUEEN), "");

        // A pinned piece may not move away from its king.
        Chess pin = new Chess();
        pin.setFen("4r1k1/8/8/8/8/8/4R3/4K3 w - - 0 1");
        List<Integer> rookMoves = pin.legalFrom(square("e2"));
        boolean leftFile = false;
        for (int m : rookMoves) {
            if ((Chess.moveTo(m) & 7) != 4) {
                leftFile = true;
            }
        }
        check("pinned rook stays on the e-file", leftFile, false, "");
        check("pinned rook can still take the pinner",
                rookMoves.contains(Chess.move(square("e2"), square("e8"))), true, "");
    }

    private static void aiPlaysLegalChess() {
        Chess chess = new Chess();
        for (int i = 0; i < 12; i++) {
            List<Integer> legal = chess.legalMoves();
            if (legal.isEmpty()) {
                break;
            }
            int move = CorgiAI.chooseMove(chess, 2);
            check("AI move " + i + " is legal", legal.contains(move), true, "");
            if (!chess.make(move)) {
                failures++;
                System.out.println("  FAIL AI move " + i + " upset the board");
                return;
            }
        }
        check("AI kept the board consistent", chess.ply(), 12, "");

        Chess tactic = new Chess();
        tactic.setFen("k7/8/8/3q4/8/8/3R4/K7 w - - 0 1");
        int best = CorgiAI.chooseMove(tactic, 2);
        check("AI takes the hanging queen", Chess.moveTo(best), square("d5"), "");
    }

    private static int square(String name) {
        return (name.charAt(0) - 'a') + (name.charAt(1) - '1') * 8;
    }

    // ------------------------------------------------------------ signed table

    private static void tableLink() throws Exception {
        final LdogeKey hostKey = LdogeKey.generate(true);
        final LdogeKey guestKey = LdogeKey.generate(true);
        final String code = "AB12";
        final int port = TableLink.DEFAULT_PORT + 77;

        final CountDownLatch hostReady = new CountDownLatch(1);
        final CountDownLatch guestReady = new CountDownLatch(1);
        final CountDownLatch moveArrived = new CountDownLatch(1);
        final CountDownLatch resignArrived = new CountDownLatch(1);
        final CountDownLatch hostMatch = new CountDownLatch(1);
        final CountDownLatch guestMatch = new CountDownLatch(1);
        final String[] hostSawMove = new String[1];
        final String[] guestSawMove = new String[1];
        final int[] guestMovePly = {-1};
        final info.litedoge.wallet.arcade.Matches.Match[] hostRecord =
                new info.litedoge.wallet.arcade.Matches.Match[1];
        final info.litedoge.wallet.arcade.Matches.Match[] guestRecord =
                new info.litedoge.wallet.arcade.Matches.Match[1];

        TableLink host = new TableLink(code, hostKey, "Shibe", new TableLink.Listener() {
            public void onStatus(String text) {
            }

            public void onTableReady(String opponentName, String opponentAddress, boolean white) {
                check("host sees guest address", opponentAddress, guestKey.getAddress(), "");
                check("host is white", white, true, "");
                hostReady.countDown();
            }

            public void onRemoteMove(String uci, int ply) {
                hostSawMove[0] = uci;
                moveArrived.countDown();
            }

            public void onRemoteResign() {
            }

            public void onRemoteLeft() {
            }

            public void onError(String text) {
                System.out.println("  host error: " + text);
            }

            public void onMatchRecord(info.litedoge.wallet.arcade.Matches.Match match) {
                hostRecord[0] = match;
                hostMatch.countDown();
            }
        });
        TableLink guest = new TableLink(code, guestKey, "Corgi", new TableLink.Listener() {
            public void onStatus(String text) {
            }

            public void onTableReady(String opponentName, String opponentAddress, boolean white) {
                check("guest sees host address", opponentAddress, hostKey.getAddress(), "");
                check("guest is black", white, false, "");
                guestReady.countDown();
            }

            public void onRemoteMove(String uci, int ply) {
                guestSawMove[0] = uci;
                guestMovePly[0] = ply;
                moveArrived.countDown();
            }

            public void onRemoteResign() {
                resignArrived.countDown();
            }

            public void onRemoteLeft() {
            }

            public void onError(String text) {
                System.out.println("  guest error: " + text);
            }

            public void onMatchRecord(info.litedoge.wallet.arcade.Matches.Match match) {
                guestRecord[0] = match;
                guestMatch.countDown();
            }
        });

        host.host(port);
        Thread.sleep(250);
        guest.join("127.0.0.1", port);
        check("both sides shook hands", hostReady.await(5, TimeUnit.SECONDS)
                && guestReady.await(5, TimeUnit.SECONDS), true, "");

        host.sendMove(0, "e2e4");
        check("guest accepted the signed move", moveArrived.await(5, TimeUnit.SECONDS), true, "");
        check("guest saw e2e4 at ply 0", guestSawMove[0], "e2e4", "");
        check("guest saw the right ply", guestMovePly[0], 0, "");

        guest.sendMove(1, "e7e5");
        Thread.sleep(400);
        check("host accepted the answering move", "e7e5".equals(hostSawMove[0]), true, "");

        // Both sides sign the same result, so a direct table produces a rated game too.
        host.reportResult(info.litedoge.wallet.arcade.Matches.WHITE_WIN, "resign", 2);
        guest.reportResult(info.litedoge.wallet.arcade.Matches.WHITE_WIN, "resign", 2);
        check("both phones assembled the direct result",
                hostMatch.await(5, TimeUnit.SECONDS) && guestMatch.await(5, TimeUnit.SECONDS),
                true, "");
        check("the direct-table record verifies",
                info.litedoge.wallet.arcade.Matches.verify(hostRecord[0])
                        && info.litedoge.wallet.arcade.Matches.verify(guestRecord[0]), true, "");
        check("both phones hold the same two signatures",
                hostRecord[0].whiteSig.equals(guestRecord[0].whiteSig)
                        && hostRecord[0].blackSig.equals(guestRecord[0].blackSig), true, "");
        check("the record names both table addresses",
                hostRecord[0].white.equals(hostKey.getAddress())
                        && hostRecord[0].black.equals(guestKey.getAddress()), true, "");

        host.resign();
        check("resign travelled", resignArrived.await(5, TimeUnit.SECONDS), true, "");

        // A forged move must never reach the board: a third party knows the code but not a key
        // that hashes to the guest's address.
        final LdogeKey forger = LdogeKey.generate(true);
        final int secondPort = TableLink.DEFAULT_PORT + 78;
        final CountDownLatch rejected = new CountDownLatch(1);
        final String[] error = new String[1];
        TableLink host2 = new TableLink(code, hostKey, "Shibe", new TableLink.Listener() {
            public void onStatus(String text) {
            }

            public void onTableReady(String opponentName, String opponentAddress, boolean white) {
            }

            public void onRemoteMove(String uci, int ply) {
            }

            public void onRemoteResign() {
            }

            public void onRemoteLeft() {
            }

            public void onError(String text) {
                error[0] = text;
                rejected.countDown();
            }

            public void onMatchRecord(info.litedoge.wallet.arcade.Matches.Match match) {
            }
        });
        host2.host(secondPort);
        Thread.sleep(250);
        // Forge the guest greeting with a different key but the guest's claimed address.
        java.net.Socket forged = new java.net.Socket("127.0.0.1", secondPort);
        java.io.PrintWriter out = new java.io.PrintWriter(
                new java.io.OutputStreamWriter(forged.getOutputStream()), true);
        out.println("HELLO|1|" + code + "|" + guestKey.getAddress() + "|"
                + info.litedoge.wallet.core.Hashes.hex(forger.getPublicKey()) + "|Mallory");
        check("forged greeting rejected", rejected.await(5, TimeUnit.SECONDS), true, "");
        check("rejection names the key", error[0] != null && error[0].contains("key"), true, "");
        forged.close();
        host2.close();

        host.close();
        guest.close();

        String invite = TableLink.invite("10.0.2.15", TableLink.DEFAULT_PORT, "AB12");
        check("invite round trip", TableLink.invite("10.0.2.15", TableLink.DEFAULT_PORT,
                TableLink.parseInvite(invite)[2]), invite, "");
        check("invite parses the host",
                TableLink.parseInvite(invite)[0], "10.0.2.15", "");
        check("bad invite refused", TableLink.parseInvite("hello there") == null, true, "");
    }

    private static void check(String name, long actual, long expected, String extra) {
        if (actual == expected) {
            System.out.println("  ok   " + name + (extra.length() > 0 ? "  (" + extra + ")" : ""));
        } else {
            failures++;
            System.out.println("  FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }

    private static void check(String name, String actual, String expected, String extra) {
        boolean same = actual == null ? expected == null : actual.equals(expected);
        if (same) {
            System.out.println("  ok   " + name + (extra.length() > 0 ? "  (" + extra + ")" : ""));
        } else {
            failures++;
            System.out.println("  FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }

    private static void check(String name, boolean actual, boolean expected, String extra) {
        if (actual == expected) {
            System.out.println("  ok   " + name + (extra.length() > 0 ? "  (" + extra + ")" : ""));
        } else {
            failures++;
            System.out.println("  FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }
}
