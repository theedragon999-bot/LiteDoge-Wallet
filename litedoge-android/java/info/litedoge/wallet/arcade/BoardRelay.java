package info.litedoge.wallet.arcade;

import java.util.ArrayList;
import java.util.List;

import info.litedoge.wallet.core.LdogeKey;

/**
 * The community board, worldwide.
 *
 * <p>Each phone publishes its best entries to its own retained topic on a public relay, and
 * subscribes to everyone else's. The broker keeps the last snapshot per address, so a phone that
 * joins late still receives every board that was published before it arrived — no server, no
 * account, and no room full of phones. Dual-signed chess results travel the same way, one retained
 * topic per game, and they are what the ratings are computed from.
 *
 * <p>Snapshots are unsigned envelopes around entries that are individually signed, so nothing is
 * trusted on arrival: board entries are re-verified against the address that claims them, and a
 * match record has to carry two signatures that both check out.
 *
 * <p>One public broker may be down, so the session walks a short list of them ({@link RelayLink})
 * and the screen is told which one answered.
 */
public final class BoardRelay {

    /** How many entries one snapshot carries: the cream of each board, not the whole store. */
    private static final int PER_GAME = 24;
    /** How many match records to republish when the session comes up. */
    private static final int REPUBLISH_MATCHES = 60;

    public interface Listener {
        void onStatus(String text);

        void onEntries(List<Boards.Entry> entries);

        void onMatches(List<Matches.Match> matches);

        void onError(String text);
    }

    private final LdogeKey key;
    private final Listener listener;
    private List<Boards.Entry> mine = new ArrayList<Boards.Entry>();
    private List<Matches.Match> matches = new ArrayList<Matches.Match>();
    private volatile RelayLink relay;

    public BoardRelay(LdogeKey key, Listener listener) {
        this.key = key;
        this.listener = listener;
    }

    /**
     * Connects, listens for every published board and match, and publishes this phone's snapshot
     * so the people already listening pick it up. TLS is decided by the port ({@link Hub#tls}), so
     * {@code tls} is only kept for callers that already know their own port.
     */
    public void open(final String host, final int port, final boolean tls,
                     final List<Boards.Entry> entries, final List<Matches.Match> matchList) {
        close();
        mine = entries == null ? new ArrayList<Boards.Entry>() : new ArrayList<Boards.Entry>(entries);
        matches = matchList == null ? new ArrayList<Matches.Match>()
                : new ArrayList<Matches.Match>(matchList);
        final RelayLink link = new RelayLink(new RelayLink.Handler() {
            public void onTrying(String label, int attempt, int total) {
                listener.onStatus(total > 1
                        ? "Reaching relay " + attempt + "/" + total + " · " + label
                        : "Reaching the relay " + label + " …");
            }

            public void onUp(RelayLink up) {
                listener.onStatus("On " + up.label() + " — exchanging boards");
                // The board and match filters were registered before connect, so the broker's
                // retained messages arrive on that subscribe; asking again would replay them.
                List<Boards.Entry> snapshot = best(mine);
                if (!snapshot.isEmpty()) {
                    up.publish(Hub.board(address()), Boards.serialize(snapshot), true);
                }
                publishMatches(up, matches);
            }

            public void onMessage(String topic, String payload) {
                if (Hub.isMatch(topic)) {
                    Matches.Match match = Matches.parse(payload);
                    if (match != null && Matches.verify(match)) {
                        List<Matches.Match> one = new ArrayList<Matches.Match>(1);
                        one.add(match);
                        listener.onMatches(one);
                    }
                    return;
                }
                List<Boards.Entry> parsed = Boards.parseAll(payload);
                if (parsed.isEmpty()) {
                    return;
                }
                List<Boards.Entry> kept = new ArrayList<Boards.Entry>();
                for (int i = 0; i < parsed.size(); i++) {
                    Boards.Entry entry = parsed.get(i);
                    if (Boards.verify(entry)) {
                        kept.add(entry);
                    }
                }
                if (!kept.isEmpty()) {
                    listener.onEntries(kept);
                }
            }

            public void onDown(String reason) {
                listener.onError("Relay closed: " + reason);
            }

            public void onExhausted(String reason) {
                listener.onError("No public relay answered (" + reason + ")");
            }
        }, Hub.plan(host, port));
        relay = link;
        link.subscribe(Hub.BOARD_ALL);
        link.subscribe(Hub.MATCH_ALL);
        link.start();
        listener.onStatus("Reaching the relay …");
    }

    /** Republishes this phone's snapshot, for after a new score is signed. */
    public void publish(List<Boards.Entry> entries) {
        RelayLink link = relay;
        if (link == null || !link.isConnected()) {
            return;
        }
        mine = entries == null ? new ArrayList<Boards.Entry>() : new ArrayList<Boards.Entry>(entries);
        List<Boards.Entry> snapshot = best(mine);
        if (!snapshot.isEmpty()) {
            link.publish(Hub.board(address()), Boards.serialize(snapshot), true);
        }
    }

    /**
     * Republishes dual-signed results. Returns true only when a live relay actually took them,
     * so a screen never claims a share that did not happen.
     */
    public boolean publishMatches(List<Matches.Match> all) {
        RelayLink link = relay;
        if (link == null || !link.isConnected() || all == null || all.isEmpty()) {
            return false;
        }
        matches = new ArrayList<Matches.Match>(all);
        publishMatches(link, matches);
        return true;
    }

    private void publishMatches(RelayLink link, List<Matches.Match> all) {
        List<Matches.Match> ordered = Matches.merge(null, all);
        int from = Math.max(0, ordered.size() - REPUBLISH_MATCHES);
        for (int i = from; i < ordered.size(); i++) {
            Matches.Match match = ordered.get(i);
            if (match == null) {
                continue;
            }
            // Kept by the broker: a phone that syncs later still sees the game.
            link.publish(Hub.match(match.room), match.line(), true);
        }
    }

    /** The broker carrying the session, or "" while still dialling. */
    public String label() {
        RelayLink link = relay;
        return link == null ? "" : link.label();
    }

    public void close() {
        RelayLink link = relay;
        relay = null;
        if (link != null) {
            link.stop();
        }
    }

    private String address() {
        return key.getAddress();
    }

    private static List<Boards.Entry> best(List<Boards.Entry> entries) {
        List<Boards.Entry> out = new ArrayList<Boards.Entry>();
        out.addAll(Boards.top(Boards.merge(null, entries), Boards.RUN, PER_GAME));
        return out;
    }

}
