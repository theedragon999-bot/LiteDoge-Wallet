package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.wallet.arcade.BoardLink;
import info.litedoge.wallet.arcade.BoardRelay;
import info.litedoge.wallet.arcade.BoardStore;
import info.litedoge.wallet.arcade.Boards;
import info.litedoge.wallet.arcade.Hub;
import info.litedoge.wallet.arcade.Matches;
import info.litedoge.wallet.core.LdogeKey;

/**
 * The community boards for both arcade games.
 *
 * <p>Two rankings, one per game, built from signed entries: the address on a row is the key that
 * signed that score. Boards travel three ways — phone to phone on the same Wi-Fi with
 * {@link BoardLink}, worldwide through a public relay with {@link BoardRelay}, or as plain text
 * copied between two people — and every entry is re-checked on arrival whichever road it took.
 *
 * <p>Checking a few hundred signatures is real work, so loading, merging and publishing all run
 * on one background thread; only the finished list reaches the screen.
 */
public class LeaderboardActivity extends Activity {

    private static final int ROWS = 20;
    /** The chess tab; the run board is the only board that holds entries now. */
    private static final String CHESS_TAB = "CHESS";

    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView tvList;
    private TextView tvYou;
    private TextView tvStatus;
    private Button btnRun;
    private Button btnChess;
    private Button btnWorld;
    private Button btnPublish;

    private String game = Boards.RUN;
    private LdogeKey key;
    private String playerName = "Shibe";
    private BoardLink link;
    private volatile BoardRelay relay;
    private boolean relayOpen;
    private String lastInvite;
    private boolean inviteShown;
    private List<Boards.Entry> shown = new ArrayList<Boards.Entry>();
    private List<Boards.Entry> lastAll = new ArrayList<Boards.Entry>();
    private List<Matches.Standing> shownRatings = new ArrayList<Matches.Standing>();
    private ExecutorService boardIo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_leaderboard);
        applyInsets();
        boardIo = Executors.newSingleThreadExecutor();
        tvList = (TextView) findViewById(R.id.tvBoardList);
        tvYou = (TextView) findViewById(R.id.tvBoardYou);
        tvStatus = (TextView) findViewById(R.id.tvBoardStatus);
        btnRun = (Button) findViewById(R.id.btnBoardRun);
        btnChess = (Button) findViewById(R.id.btnBoardChess);
        btnWorld = (Button) findViewById(R.id.btnBoardWorld);
        btnPublish = (Button) findViewById(R.id.btnBoardPublish);
        key = BoardStore.key(this);
        playerName = BoardStore.playerName(this, key.getAddress());
        wire();
        paintTabs();
        refresh();
    }

    private void applyInsets() {
        final View root = findViewById(R.id.leaderboardRoot);
        if (root == null) {
            return;
        }
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v,
                                                                android.view.WindowInsets insets) {
                v.setPadding(v.getPaddingLeft(), insets.getSystemWindowInsetTop(),
                        v.getPaddingRight(), insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    private void wire() {
        btnRun.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showGame(Boards.RUN);
            }
        });
        btnChess.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showGame(CHESS_TAB);
            }
        });
        btnPublish.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                publishMine();
            }
        });
        findViewById(R.id.btnBoardHost).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openBoard();
            }
        });
        findViewById(R.id.btnBoardJoin).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                promptJoin();
            }
        });
        btnWorld.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleWorldwide();
            }
        });
        findViewById(R.id.btnBoardShare).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareBoardText();
            }
        });
        findViewById(R.id.btnBoardImport).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                promptImport();
            }
        });
        findViewById(R.id.btnBoardTip).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                promptTip();
            }
        });
    }

    private void showGame(String which) {
        game = which;
        paintTabs();
        refresh();
    }

    private void paintTabs() {
        boolean chess = CHESS_TAB.equals(game);
        styleTab(btnRun, !chess);
        styleTab(btnChess, chess);
        // "Publish my best" means nothing on a table that ranks dual-signed results.
        btnPublish.setText(chess ? R.string.boards_share_results : R.string.boards_publish);
    }

    private void styleTab(Button button, boolean selected) {
        button.setBackgroundResource(selected ? R.drawable.btn_gold : R.drawable.btn_ghost);
        button.setTextColor(getResources().getColor(selected ? R.color.on_gold : R.color.text));
    }

    // ------------------------------------------------------------ the board

    /** Loads and verifies on the background thread, then paints whatever the tab still wants. */
    private void refresh() {
        final String wanted = game;
        boardIo.execute(new Runnable() {
            public void run() {
                final List<Boards.Entry> all = BoardStore.load(LeaderboardActivity.this);
                final List<Boards.Entry> rows = Boards.top(all, Boards.RUN, ROWS);
                final List<Matches.Match> matches = BoardStore.matches(LeaderboardActivity.this);
                final List<Matches.Standing> ratings = Matches.standings(matches);
                final List<Matches.Standing> top = ratings.size() > ROWS
                        ? new ArrayList<Matches.Standing>(ratings.subList(0, ROWS)) : ratings;
                ui.post(new Runnable() {
                    public void run() {
                        if (!wanted.equals(game)) {
                            return;
                        }
                        paint(all, rows, matches, top);
                    }
                });
            }
        });
    }

    private void paint(List<Boards.Entry> all, List<Boards.Entry> rows,
                       List<Matches.Match> matches, List<Matches.Standing> ratings) {
        boolean chess = CHESS_TAB.equals(game);
        lastAll = all;
        shown = chess ? new ArrayList<Boards.Entry>() : rows;
        shownRatings = chess ? ratings : new ArrayList<Matches.Standing>();
        StringBuilder sb = new StringBuilder();
        if (chess) {
            appendRatings(sb, all, matches, ratings);
        } else {
            appendRun(sb, all, rows);
        }
        tvList.setText(sb.toString());
        tvYou.setText(yours(all, matches) + "\nSigned as " + key.getAddress());
    }

    private void appendRun(StringBuilder sb, List<Boards.Entry> all, List<Boards.Entry> rows) {
        if (rows.isEmpty()) {
            sb.append("No signed scores on this board yet.\n\n")
                    .append("Play a run and press Publish my best — then swap boards with ")
                    .append("another wallet or sync worldwide.");
            return;
        }
        sb.append("  #  PLAYER          SCORE  WHERE\n");
        for (int i = 0; i < rows.size(); i++) {
            Boards.Entry entry = rows.get(i);
            String who = entry.name.length() > 12 ? entry.name.substring(0, 12) : entry.name;
            String score = String.format(Locale.US, "%,d", entry.score);
            if (score.length() > 7) {
                score = score.substring(0, 7);
            }
            sb.append(String.format(Locale.US, "%2d. %-12s %7s  %s", i + 1, who, score,
                    entry.detail));
            if (entry.address.equals(key.getAddress())) {
                sb.append("  · you");
            }
            sb.append('\n');
        }
        int players = rows.size();
        sb.append('\n').append(players)
                .append(players == 1 ? " signed player" : " signed players")
                .append(" · ").append(all.size())
                .append(all.size() == 1 ? " entry" : " entries").append(" on this phone");
        sb.append("\n\nTip opens the send page with that player's address filled in.");
    }

    /**
     * The chess board ranks ratings, and a rating only exists because both players signed the
     * same result. Nothing on this table can be raised by editing your own phone.
     */
    private void appendRatings(StringBuilder sb, List<Boards.Entry> all,
                               List<Matches.Match> matches, List<Matches.Standing> ratings) {
        if (ratings.isEmpty()) {
            sb.append("No rated games yet.\n\n")
                    .append("Finish a table game — Host, Join or World — and both phones sign ")
                    .append("the same result. Ratings come only from those dual-signed records, ")
                    .append("so nobody can rate themselves.");
            return;
        }
        sb.append("  #  PLAYER           RATING  RECORD\n");
        for (int i = 0; i < ratings.size(); i++) {
            Matches.Standing row = ratings.get(i);
            String who = nameFor(row.address, all);
            if (who.length() > 16) {
                who = who.substring(0, 16);
            }
            sb.append(String.format(Locale.US, "%2d. %-16s %6d  %s", i + 1, who, row.rating,
                    row.record()));
            if (row.address.equals(key.getAddress())) {
                sb.append("  · you");
            }
            sb.append('\n');
        }
        sb.append('\n').append(ratings.size())
                .append(ratings.size() == 1 ? " rated player" : " rated players")
                .append(" · ").append(matches.size())
                .append(matches.size() == 1 ? " dual-signed game" : " dual-signed games");
        sb.append("\n\nTip opens the send page with that player's address filled in.");
    }

    private String yours(List<Boards.Entry> all, List<Matches.Match> matches) {
        if (CHESS_TAB.equals(game)) {
            Matches.Standing me = Matches.standingFor(matches, key.getAddress());
            if (me == null) {
                return "You have no rated games yet.";
            }
            return "Your rating: " + me.rating + " · " + me.record() + " from " + me.games
                    + (me.games == 1 ? " rated game." : " rated games.");
        }
        Boards.Entry mine = Boards.best(all, game, key.getAddress());
        if (mine == null) {
            return "You are not on this board yet.";
        }
        return "Your best: " + String.format(Locale.US, "%,d", mine.score) + " · " + mine.detail;
    }

    /** A row's player name, taken from a signed entry if that address has one. */
    private static String nameFor(String address, List<Boards.Entry> all) {
        if (all != null) {
            for (int i = 0; i < all.size(); i++) {
                Boards.Entry entry = all.get(i);
                if (entry != null && address.equals(entry.address) && entry.name.length() > 0) {
                    return entry.name;
                }
            }
        }
        String tail = address == null || address.length() < 4
                ? "?" : address.substring(address.length() - 4);
        return "Shibe " + tail;
    }

    private void publishMine() {
        if (Boards.RUN.equals(game)) {
            int high = BoardStore.runHigh(this);
            if (high <= 0) {
                Toast.makeText(this, "No run saved on this phone yet — play a level first.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            boardIo.execute(new Runnable() {
                public void run() {
                    final boolean ok = BoardStore.publishRun(LeaderboardActivity.this,
                            BoardStore.runHigh(LeaderboardActivity.this), "HIGH SCORE");
                    final List<Boards.Entry> all = BoardStore.all(LeaderboardActivity.this);
                    final BoardRelay live = relay;
                    if (ok && live != null && relayOpen) {
                        live.publish(all);
                    }
                    ui.post(new Runnable() {
                        public void run() {
                            Toast.makeText(LeaderboardActivity.this,
                                    ok ? "Signed and added to the board"
                                            : "Could not sign that score",
                                    Toast.LENGTH_SHORT).show();
                            refresh();
                        }
                    });
                }
            });
            return;
        }
        // A chess rating is not published by its owner: the button re-shares the dual-signed
        // records, and everybody computes the same table from them. Only claim a share when a
        // relay is actually up and took them.
        boardIo.execute(new Runnable() {
            public void run() {
                final List<Matches.Match> mine = BoardStore.matches(LeaderboardActivity.this);
                final BoardRelay live = relay;
                final boolean shared = live != null && live.publishMatches(mine);
                final String text;
                if (mine.isEmpty()) {
                    text = "No dual-signed results yet — finish a table game first.";
                } else if (shared) {
                    text = mine.size() + (mine.size() == 1
                            ? " signed result shared on the relay"
                            : " signed results shared on the relay");
                } else {
                    text = mine.size() + (mine.size() == 1
                            ? " signed result is on this phone — open Worldwide to share it."
                            : " signed results are on this phone — open Worldwide to share them.");
                }
                ui.post(new Runnable() {
                    public void run() {
                        Toast.makeText(LeaderboardActivity.this, text, Toast.LENGTH_LONG).show();
                        refresh();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ one player

    /** Picks one of the visible players, so a leaderboard row can become a payment. */
    private void promptTip() {
        if (CHESS_TAB.equals(game)) {
            promptTipRated();
            return;
        }
        if (shown.isEmpty()) {
            Toast.makeText(this, "No players on this board yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] labels = new String[shown.size()];
        for (int i = 0; i < shown.size(); i++) {
            Boards.Entry entry = shown.get(i);
            labels[i] = (i + 1) + ". " + entry.name + " · " + entry.score;
        }
        new AlertDialog.Builder(this)
                .setTitle("Tip a player")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < shown.size()) {
                            showPlayer(shown.get(which));
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptTipRated() {
        if (shownRatings.isEmpty()) {
            Toast.makeText(this, "No rated players on this board yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] labels = new String[shownRatings.size()];
        for (int i = 0; i < shownRatings.size(); i++) {
            Matches.Standing row = shownRatings.get(i);
            labels[i] = (i + 1) + ". " + nameFor(row.address, lastAll) + " · R " + row.rating;
        }
        new AlertDialog.Builder(this)
                .setTitle("Tip a player")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < shownRatings.size()) {
                            showRatedPlayer(shownRatings.get(which));
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPlayer(final Boards.Entry entry) {
        showPlayerSheet(entry.name, entry.address, entry.score + " · " + entry.detail + "\n\n"
                + entry.address
                + "\n\nSignatures are checked against this address's key every time the board "
                + "loads, so the row is as real as the key behind it.");
    }

    private void showRatedPlayer(final Matches.Standing row) {
        String message = "Rating " + row.rating + " · " + row.record() + " from " + row.games
                + (row.games == 1 ? " dual-signed game" : " dual-signed games") + "\n\n"
                + row.address + "\n\nThat rating is computed from results both players signed, "
                + "so it is not a number this phone published about itself.";
        showPlayerSheet(nameFor(row.address, lastAll), row.address, message);
    }

    private void showPlayerSheet(final String name, final String address, String message) {
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setMessage(message)
                .setPositiveButton("Tip", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        openSend(address);
                    }
                })
                .setNeutralButton("Copy address", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copyToClipboard(address, "Player address copied");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void openSend(String address) {
        Intent send = new Intent(this, MainActivity.class);
        send.putExtra("prefill_address", address);
        startActivity(send);
    }

    // ------------------------------------------------------------ same Wi-Fi

    private void openBoard() {
        closeLink();
        inviteShown = false;
        link = new BoardLink(key, playerName, BoardStore.all(this), linkListener());
        link.host(BoardLink.DEFAULT_PORT);
        tvStatus.setText("Opening a board on port " + BoardLink.DEFAULT_PORT + "…");
    }

    private void promptJoin() {
        final EditText input = new EditText(this);
        input.setHint("192.168.1.20:47812");
        input.setSingleLine(true);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            String pasted = String.valueOf(cm.getPrimaryClip().getItemAt(0).getText());
            if (BoardLink.parseInvite(pasted) != null) {
                input.setText(pasted.trim());
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Join a board")
                .setMessage("Paste the invite the other wallet sent you. Both boards are merged, "
                        + "and every entry is re-checked on arrival.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Join", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        joinWith(input.getText().toString());
                    }
                })
                .show();
    }

    private void joinWith(String text) {
        String[] invite = BoardLink.parseInvite(text);
        if (invite == null) {
            Toast.makeText(this, "That does not look like an invite (ip:port).",
                    Toast.LENGTH_LONG).show();
            return;
        }
        closeLink();
        link = new BoardLink(key, playerName, BoardStore.all(this), linkListener());
        link.join(invite[0], Integer.parseInt(invite[1]));
        tvStatus.setText("Joining " + invite[0] + ":" + invite[1] + "…");
    }

    private BoardLink.Listener linkListener() {
        return new BoardLink.Listener() {
            public void onStatus(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        tvStatus.setText(text);
                    }
                });
            }

            public void onListening(final int port) {
                ui.post(new Runnable() {
                    public void run() {
                        String host = BoardLink.localIpv4();
                        lastInvite = BoardLink.invite(host == null ? "YOUR-IP" : host, port);
                        tvStatus.setText("Board open · " + lastInvite);
                        if (!inviteShown) {
                            inviteShown = true;
                            showInvite();
                        }
                    }
                });
            }

            public void onPeer(final String name, final String address) {
                ui.post(new Runnable() {
                    public void run() {
                        tvStatus.setText("Swapping with " + name + " · " + shortAddress(address));
                    }
                });
            }

            public void onEntries(final List<Boards.Entry> entries) {
                mergeAsync(entries, null);
            }

            public void onDone(int received) {
                // The merge already reported the count; nothing left to say here.
            }

            public void onError(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        tvStatus.setText(text);
                        Toast.makeText(LeaderboardActivity.this, text, Toast.LENGTH_LONG).show();
                    }
                });
            }
        };
    }

    private void showInvite() {
        if (lastInvite == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Your board is open")
                .setMessage("Share this invite:\n" + lastInvite
                        + "\n\nThe other phone joins it from Leaderboards → Join board. Same Wi-Fi "
                        + "or hotspot, or a forwarded port.\n\nSigned as " + key.getAddress())
                .setPositiveButton("Share", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        shareInvite();
                    }
                })
                .setNeutralButton("Copy", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copyToClipboard(lastInvite, "Invite copied");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void shareInvite() {
        if (lastInvite == null) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "LiteDoge arcade board");
        send.putExtra(Intent.EXTRA_TEXT, "Join my LiteDoge arcade leaderboard: " + lastInvite
                + "\nMy address: " + key.getAddress());
        try {
            startActivity(Intent.createChooser(send, "Share the board"));
        } catch (android.content.ActivityNotFoundException e) {
            copyToClipboard(lastInvite, "Invite copied");
        }
    }

    // ------------------------------------------------------------ worldwide

    private void toggleWorldwide() {
        if (relayOpen) {
            closeRelay();
            tvStatus.setText("Worldwide sync stopped · " + relayOpenCount()
                    + " entries on this phone");
            return;
        }
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(BoardStore.relayLabel(this));
        new AlertDialog.Builder(this)
                .setTitle("Sync the board worldwide")
                .setMessage("Both phones meet on a public MQTT relay, so this works from any "
                        + "network — no forwarding, no account. Your signed entries are published "
                        + "to the relay and everyone else's are merged back. Leave the relay "
                        + "address unless you run your own broker.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sync", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startWorldwide(input.getText().toString());
                    }
                })
                .show();
    }

    /** "Worldwide on broker.emqx.io:8883 · " once a broker answered. */
    private String worldwidePrefix() {
        BoardRelay live = relay;
        String label = live == null ? "" : live.label();
        return label.length() == 0 ? "Worldwide · " : "Worldwide on " + label + " · ";
    }

    private void startWorldwide(String spec) {
        String host = Hub.DEFAULT_HOST;
        int port = Hub.DEFAULT_PORT;
        String[] parts = spec == null ? new String[0] : spec.trim().split(":");
        if (parts.length >= 1 && parts[0].trim().length() > 0) {
            host = parts[0].trim();
        }
        if (parts.length >= 2) {
            try {
                port = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException ignored) {
                port = Hub.DEFAULT_PORT;
            }
        }
        if (port < 1 || port > 65535) {
            port = Hub.DEFAULT_PORT;
        }
        final String relayHost = host;
        final int relayPort = port;
        BoardStore.setRelay(this, relayHost, relayPort);
        closeRelay();
        relayOpen = true;
        btnWorld.setText(R.string.boards_world_stop);
        final List<Boards.Entry> mine = BoardStore.all(this);
        final List<Matches.Match> myMatches = BoardStore.matches(this);
        relay = new BoardRelay(key, new BoardRelay.Listener() {
            public void onStatus(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        // The text already names the broker that answered, which is the point.
                        tvStatus.setText(text);
                    }
                });
            }

            public void onEntries(List<Boards.Entry> entries) {
                mergeAsync(entries, worldwidePrefix());
            }

            public void onMatches(List<Matches.Match> matches) {
                mergeMatchesAsync(matches, worldwidePrefix());
            }

            public void onError(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        tvStatus.setText(text);
                        // The session is gone, so stop pretending it is still syncing.
                        if (relayOpen) {
                            closeRelay();
                        }
                    }
                });
            }
        });
        relay.open(relayHost, relayPort, Hub.tls(relayPort), mine, myMatches);
        tvStatus.setText("Reaching " + relayHost + ":" + relayPort + " …");
    }

    private String relayOpenCount() {
        return String.valueOf(BoardStore.all(this).size());
    }

    private void closeRelay() {
        relayOpen = false;
        btnWorld.setText(R.string.boards_world);
        if (relay != null) {
            relay.close();
            relay = null;
        }
    }

    /** Merges on the board thread, so a few hundred signatures never stall the screen. */
    private void mergeAsync(final List<Boards.Entry> entries, final String prefix) {
        boardIo.execute(new Runnable() {
            public void run() {
                final int added = BoardStore.mergeIncoming(LeaderboardActivity.this, entries);
                ui.post(new Runnable() {
                    public void run() {
                        refresh();
                        if (prefix != null) {
                            tvStatus.setText(prefix + (added == 0
                                    ? "nothing new from the relay"
                                    : added + (added == 1 ? " new entry" : " new entries")));
                        }
                    }
                });
            }
        });
    }

    /** Same, for dual-signed results arriving from the relay. */
    private void mergeMatchesAsync(final List<Matches.Match> incoming, final String prefix) {
        boardIo.execute(new Runnable() {
            public void run() {
                final int added = BoardStore.mergeMatches(LeaderboardActivity.this, incoming);
                ui.post(new Runnable() {
                    public void run() {
                        refresh();
                        if (prefix != null) {
                            tvStatus.setText(prefix + (added == 0
                                    ? "no new rated games"
                                    : added + (added == 1
                                            ? " new rated game" : " new rated games")));
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ as text

    private void shareBoardText() {
        boardIo.execute(new Runnable() {
            public void run() {
                final String text = "LiteDoge arcade board\n" + Boards.serialize(
                        BoardStore.all(LeaderboardActivity.this));
                ui.post(new Runnable() {
                    public void run() {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_SUBJECT, "LiteDoge arcade board");
                        send.putExtra(Intent.EXTRA_TEXT, text);
                        try {
                            startActivity(Intent.createChooser(send, "Share the board as text"));
                        } catch (android.content.ActivityNotFoundException e) {
                            copyToClipboard(text, "Board copied");
                        }
                    }
                });
            }
        });
    }

    private void promptImport() {
        final EditText input = new EditText(this);
        input.setHint("LDGB1|RUN|d…|1234|HIGH SCORE|…");
        input.setMinLines(4);
        input.setMaxLines(8);
        input.setSingleLine(false);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            String pasted = String.valueOf(cm.getPrimaryClip().getItemAt(0).getText());
            if (pasted != null && pasted.indexOf("LDGB1|") >= 0) {
                input.setText(pasted.trim());
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Import a board")
                .setMessage("Paste a board someone sent you — the lines start with LDGB1. "
                        + "Every signature is re-checked here before an entry is kept.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        List<Boards.Entry> parsed = Boards.parseAll(input.getText().toString());
                        if (parsed.isEmpty()) {
                            Toast.makeText(LeaderboardActivity.this,
                                    "No board lines in that text.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        mergeAsync(parsed, "Imported · ");
                    }
                })
                .show();
    }

    // ------------------------------------------------------------ odds and ends

    private void copyToClipboard(String text, String toast) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            return;
        }
        cm.setPrimaryClip(ClipData.newPlainText("LiteDoge board", text));
        Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
    }

    private static String shortAddress(String address) {
        if (address == null || address.length() < 10) {
            return address == null ? "" : address;
        }
        return address.substring(0, 6) + "…" + address.substring(address.length() - 4);
    }

    private void closeLink() {
        if (link != null) {
            link.close();
            link = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        closeLink();
        closeRelay();
        if (boardIo != null) {
            boardIo.shutdownNow();
        }
        ui.removeCallbacksAndMessages(null);
    }
}
