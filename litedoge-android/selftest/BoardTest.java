package info.litedoge.wallet.arcade;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import info.litedoge.wallet.core.LdogeKey;

/**
 * Self-test for the community boards. Runs on a plain JVM, no Android:
 *
 * <pre>
 * javac --release 8 -d build-board selftest/BoardTest.java \
 *   java/info/litedoge/wallet/arcade/{Boards,BoardLink}.java \
 *   java/info/litedoge/wallet/core/{LdogeKey,Secp256k1,Hashes,Ripemd160,Base58}.java
 * java -cp build-board info.litedoge.wallet.arcade.BoardTest
 * </pre>
 */
public final class BoardTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        testSigning();
        testTampering();
        testMerge();
        testWire();
        testSwap();
        System.out.println();
        System.out.println(failed == 0
                ? "ALL " + passed + " CHECKS PASSED"
                : failed + " CHECK(S) FAILED, " + passed + " passed");
        if (failed != 0) {
            System.exit(1);
        }
    }

    private static void testSigning() {
        section("signing");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey corgi = LdogeKey.generate(true);
        long now = System.currentTimeMillis() / 1000L;

        Boards.Entry run = Boards.sign(shibe, Boards.RUN, "Shibe a1b2", 12300, "LEVEL BOSS", now);
        check("run entry signed", run != null, true);
        check("run entry verifies", Boards.verify(run), true);
        check("a chess entry is no longer signed",
                Boards.sign(corgi, "CHESS", "Corgi 9f8e", 7, "W2 D1 L0", now), null);
        check("address is the signer", run.address, shibe.getAddress());
        check("score kept", run.score, 12300);
        check("detail kept", run.detail, "LEVEL BOSS");
        check("name kept", run.name, "Shibe a1b2");

        Boards.Entry longDetail = Boards.sign(shibe, Boards.RUN, "Shibe", 5,
                "a very long level name that will be cut down", now);
        check("detail is capped", longDetail.detail.length() <= 28, true);
        check("capped detail still verifies", Boards.verify(longDetail), true);

        Boards.Entry pipe = Boards.sign(shibe, Boards.RUN, "a|b", 5, "x|y", now);
        check("pipes are neutralised", pipe.line().split("\\|", -1).length, 9);
        check("neutralised entry verifies", Boards.verify(pipe), true);
    }

    private static void testTampering() {
        section("tampering");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey thief = LdogeKey.generate(true);
        long now = System.currentTimeMillis() / 1000L;
        Boards.Entry real = Boards.sign(shibe, Boards.RUN, "Shibe a1b2", 12300, "LEVEL BOSS", now);

        Boards.Entry raised = Boards.parse(real.line().replace("|12300|", "|99999|"));
        check("raised score parses", raised != null, true);
        check("raised score is rejected", Boards.verify(raised), false);

        Boards.Entry renamed = Boards.parse(real.line().replace("Shibe a1b2", "Shibe ffff"));
        check("renamed entry parses", renamed != null, true);
        check("renamed entry is rejected", Boards.verify(renamed), false);

        // Same key, different address claim: the derived address will not match.
        Boards.Entry moved = Boards.parse(real.line().replace(shibe.getAddress(),
                thief.getAddress()));
        check("moved entry is rejected", Boards.verify(moved), false);

        Boards.Entry broken = Boards.parse(real.line().substring(0, real.line().length() - 8));
        check("truncated signature is rejected", Boards.verify(broken), false);
        check("nonsense line parses", Boards.parse("hello there"), null);
        check("empty board parses", Boards.parseAll("").size(), 0);
    }

    private static void testMerge() {
        section("merge");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey corgi = LdogeKey.generate(true);
        long now = System.currentTimeMillis() / 1000L;

        Boards.Entry low = Boards.sign(shibe, Boards.RUN, "Shibe", 1000, "LEVEL MEADOW", now);
        Boards.Entry high = Boards.sign(shibe, Boards.RUN, "Shibe", 9000, "LEVEL SKY", now + 5);
        Boards.Entry other = Boards.sign(corgi, Boards.RUN, "Corgi", 5000, "LEVEL MAZE", now);
        Boards.Entry forged = Boards.parse(other.line().replace("|5000|", "|50000|"));

        List<Boards.Entry> board = Boards.merge(Arrays.asList(low, high, other),
                Arrays.asList(low, forged));
        check("one entry per address", board.size(), 2);
        check("higher score wins", Boards.best(board, Boards.RUN, shibe.getAddress()).score, 9000);
        check("forged entry never lands", Boards.best(board, Boards.RUN, corgi.getAddress()).score,
                5000);
        check("run board ranks", Boards.top(board, Boards.RUN, 10).get(0).score, 9000);
        check("players counted", Boards.players(board, Boards.RUN), 2);

        List<Boards.Entry> before = new ArrayList<Boards.Entry>();
        check("every entry is new to an empty board", Boards.addedBy(before, board), 2);
        check("nothing is new to itself", Boards.addedBy(board, board), 0);
    }

    private static void testWire() {
        section("wire");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey corgi = LdogeKey.generate(true);
        long now = System.currentTimeMillis() / 1000L;
        Boards.Entry one = Boards.sign(shibe, Boards.RUN, "Shibe a1b2", 12300, "LEVEL BOSS", now);
        Boards.Entry two = Boards.sign(corgi, Boards.RUN, "Corgi 9f8e", 8800, "LEVEL SKY", now);
        String text = Boards.serialize(Arrays.asList(one, two));
        check("two lines written", text.split("\n").length, 2);
        List<Boards.Entry> back = Boards.parseAll(text);
        check("two entries read", back.size(), 2);
        check("score survives", back.get(0).score, 12300);
        check("time survives", back.get(1).time, now);
        check("signature survives", back.get(0).sig, one.sig);
        check("round trip verifies", Boards.verify(back.get(0)), true);
        check("merge of a round trip is stable", Boards.merge(back, back).size(), 2);
    }

    private static void testSwap() throws Exception {
        section("live board swap");
        LdogeKey shibe = LdogeKey.generate(true);
        LdogeKey corgi = LdogeKey.generate(true);
        long now = System.currentTimeMillis() / 1000L;

        Boards.Entry aRun = Boards.sign(shibe, Boards.RUN, "Shibe", 12000, "LEVEL SKY", now);
        Boards.Entry bRun = Boards.sign(corgi, Boards.RUN, "Corgi", 15000, "LEVEL BOSS", now);
        Boards.Entry forged = Boards.parse(bRun.line().replace("|15000|", "|99999|"));

        int port = freePort();
        final CountDownLatch hostDone = new CountDownLatch(1);
        final CountDownLatch guestDone = new CountDownLatch(1);
        final List<Boards.Entry> hostGot = new ArrayList<Boards.Entry>();
        final List<Boards.Entry> guestGot = new ArrayList<Boards.Entry>();

        BoardLink host = new BoardLink(shibe, "Shibe", Arrays.asList(aRun),
                new BoardLink.Listener() {
                    public void onStatus(String text) {
                    }

                    public void onListening(int bound) {
                    }

                    public void onPeer(String name, String address) {
                    }

                    public void onEntries(List<Boards.Entry> entries) {
                        hostGot.addAll(entries);
                    }

                    public void onDone(int received) {
                        hostDone.countDown();
                    }

                    public void onError(String text) {
                        System.out.println("      host error: " + text);
                        hostDone.countDown();
                    }
                });
        BoardLink guest = new BoardLink(corgi, "Corgi", Arrays.asList(bRun, forged),
                new BoardLink.Listener() {
                    public void onStatus(String text) {
                    }

                    public void onListening(int bound) {
                    }

                    public void onPeer(String name, String address) {
                    }

                    public void onEntries(List<Boards.Entry> entries) {
                        guestGot.addAll(entries);
                    }

                    public void onDone(int received) {
                        guestDone.countDown();
                    }

                    public void onError(String text) {
                        System.out.println("      guest error: " + text);
                        guestDone.countDown();
                    }
                });

        host.host(port);
        Thread.sleep(400);
        guest.join("127.0.0.1", port);
        check("host finished", hostDone.await(15, TimeUnit.SECONDS), true);
        check("guest finished", guestDone.await(15, TimeUnit.SECONDS), true);
        host.close();
        guest.close();

        // The guest sends its best plus its forged line; the forged one is dropped at merge time.
        check("host received the other board", hostGot.size(), 2);
        check("guest received the other board", guestGot.size(), 1);

        List<Boards.Entry> hostBoard = Boards.merge(Arrays.asList(aRun), hostGot);
        List<Boards.Entry> guestBoard = Boards.merge(Arrays.asList(bRun, forged), guestGot);
        check("host now holds both entries", hostBoard.size(), 2);
        check("guest now holds both entries", guestBoard.size(), 2);
        check("guest's forged entry was dropped", Boards.best(guestBoard, Boards.RUN,
                corgi.getAddress()).score, 15000);
        check("host sees the better run", Boards.top(hostBoard, Boards.RUN, 1).get(0).score, 15000);

        check("invite round trip", BoardLink.parseInvite("192.168.1.20:47812")[1], "47812");
        check("invite with words", BoardLink.parseInvite("join 10.0.0.5:47812")[0], "10.0.0.5");
        check("invite without port", BoardLink.parseInvite("192.168.1.20"), null);
        check("invite with bad port", BoardLink.parseInvite("192.168.1.20:12"), null);
    }

    private static int freePort() throws Exception {
        java.net.ServerSocket probe = new java.net.ServerSocket(0);
        int port = probe.getLocalPort();
        probe.close();
        return port;
    }

    private static void section(String name) {
        System.out.println();
        System.out.println("== " + name);
    }

    private static void check(String name, Object actual, Object expected) {
        boolean ok;
        if (actual instanceof Number && expected instanceof Number) {
            ok = ((Number) actual).longValue() == ((Number) expected).longValue();
        } else {
            ok = expected == null ? actual == null : expected.equals(actual);
        }
        if (ok) {
            passed++;
            System.out.println("  ok   " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name + " (got " + actual + ", wanted " + expected + ")");
        }
    }
}
