package info.litedoge.wallet.arcade;

/**
 * What {@link info.litedoge.wallet.ChessActivity} needs from a table, so the same screen can play
 * a direct phone-to-phone game or a game relayed across the world.
 */
public interface ChessTable {

    interface Listener {
        void onStatus(String text);

        void onTableReady(String opponentName, String opponentAddress, boolean youAreWhite);

        void onRemoteMove(String uci, int ply);

        void onRemoteResign();

        void onRemoteLeft();

        void onError(String text);

        /**
         * Both phones signed the same result: a rated game. Arrives shortly after the last move,
         * before the table closes.
         */
        void onMatchRecord(Matches.Match match);
    }

    void sendMove(int ply, String uci);

    void resign();

    /** Shares this side's half of the result; the table pairs it with the other side's. */
    void reportResult(String result, String ending, int plies);

    /** How this table reaches the other phone, for the detail line. */
    String transport();

    void close();

    String opponentAddress();
}
