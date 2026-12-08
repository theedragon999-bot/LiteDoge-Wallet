package info.litedoge.wallet.arcade;

import info.litedoge.wallet.core.LdogeKey;

/**
 * A worldwide table: {@link Matchmaker} dressed in the same clothes as a direct
 * {@link info.litedoge.wallet.chess.TableLink}, so the chess screen does not care which one it is
 * playing on.
 */
public final class MatchTable implements ChessTable {

    private final Matchmaker matchmaker;

    public MatchTable(LdogeKey key, String playerName, int rating,
                      ChessTable.Listener listener) {
        final ChessTable.Listener outer = listener;
        matchmaker = new Matchmaker(key, playerName, Matchmaker.GAME_CHESS, rating,
                new Matchmaker.Listener() {
                    public void onStatus(String text) {
                        outer.onStatus(text);
                    }

                    public void onFound(String name, String address, boolean youAreWhite) {
                        outer.onTableReady(name, address, youAreWhite);
                    }

                    public void onMove(String uci, int ply) {
                        outer.onRemoteMove(uci, ply);
                    }

                    public void onResign() {
                        outer.onRemoteResign();
                    }

                    public void onLeft() {
                        outer.onRemoteLeft();
                    }

                    public void onError(String text) {
                        outer.onError(text);
                    }

                    public void onMatchRecord(Matches.Match match) {
                        outer.onMatchRecord(match);
                    }
                });
    }

    /** Joins the worldwide lobby and waits for a pairing. */
    public void search(String host, int port) {
        matchmaker.find(host, port, Hub.tls(port));
    }

    public void sendMove(int ply, String uci) {
        matchmaker.move(ply, uci);
    }

    public void resign() {
        matchmaker.resign();
    }

    public void reportResult(String result, String ending, int plies) {
        matchmaker.reportResult(result, ending, plies);
    }

    public String transport() {
        String label = matchmaker.relayLabel();
        return label.length() == 0 ? "relay · dialling a public broker" : "relay · " + label;
    }

    public void close() {
        matchmaker.leave();
    }

    public String opponentAddress() {
        return matchmaker.peerAddress();
    }

    public int state() {
        return matchmaker.state();
    }

    /** The broker this game is on, once one answered. */
    public String relay() {
        return matchmaker.relayLabel();
    }
}
