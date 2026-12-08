package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import info.litedoge.wallet.arcade.BoardStore;
import info.litedoge.wallet.arcade.ChessTable;
import info.litedoge.wallet.arcade.MatchTable;
import info.litedoge.wallet.arcade.Matches;
import info.litedoge.wallet.arcade.Matchmaker;
import info.litedoge.wallet.chess.Chess;
import info.litedoge.wallet.chess.ChessView;
import info.litedoge.wallet.chess.CorgiAI;
import info.litedoge.wallet.chess.TableLink;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Store;

/**
 * The second arcade game: chess on a 64-bit bitboard core, with twelve characters and a table
 * that two LiteDoge wallets can share. Local hotseat and the Corgi AI need no network; the
 * online table signs every move with the owner's key, so each side is a real LiteDoge address.
 */
public class ChessActivity extends Activity {

    private static final int MODE_LOCAL = 0;
    private static final int MODE_CORGI = 1;
    private static final int MODE_HOST = 2;
    private static final int MODE_JOIN = 3;
    private static final int MODE_WORLD = 4;

    /** How long the table stays open after the last move, for the result halves to cross. */
    private static final long RESULT_WINDOW_MS = 3500L;

    private static final int[] MODE_BUTTONS = {
            R.id.btnChessLocal, R.id.btnChessCorgi, R.id.btnChessHost, R.id.btnChessJoin,
            R.id.btnChessWorld};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();

    private Chess game = new Chess();
    private ChessView board;
    private TextView tvStatus;
    private TextView tvDetail;
    private TextView tvRoster;
    private Button btnNew;
    private Button btnTable;

    private int mode = MODE_LOCAL;
    private int mySide = Chess.WHITE;
    private LdogeKey key;
    private String playerName = "Shibe";
    private ChessTable link;
    private MatchTable world;
    private boolean linkReady;
    /** The rating this phone advertises in the worldwide lobby. */
    private int myRating = Matches.BASE_RATING;
    private String opponentName = "challenger";
    private String lastInvite;
    /** One finished table game counts once, however many callbacks arrive. */
    private boolean resultRecorded;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chess);
        applyInsets();
        bindViews();
        loadKey();
        board.setListener(new ChessView.Listener() {
            public void onSquareTapped(int square) {
                handleSquare(square);
            }
        });
        board.setGame(game);
        wireButtons();
        paintModes();
        tvRoster.setText(getString(R.string.chess_roster) + "\n\nSIGNED AS " + key.getAddress());
        updateStatus();
    }

    private void applyInsets() {
        final View root = findViewById(R.id.chessRoot);
        if (root == null) {
            return;
        }
        root.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v,
                                                                android.view.WindowInsets insets) {
                v.setPadding(v.getPaddingLeft(), insets.getSystemWindowInsetTop(),
                        v.getPaddingRight(), insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    private void bindViews() {
        board = (ChessView) findViewById(R.id.chessBoard);
        tvStatus = (TextView) findViewById(R.id.tvChessStatus);
        tvDetail = (TextView) findViewById(R.id.tvChessDetail);
        tvRoster = (TextView) findViewById(R.id.tvChessRoster);
        btnNew = (Button) findViewById(R.id.btnChessNew);
        btnTable = (Button) findViewById(R.id.btnChessTable);
    }

    private void loadKey() {
        Store store = new Store(this);
        String wif = store.getWif();
        if (wif != null) {
            try {
                key = LdogeKey.fromWif(wif);
            } catch (RuntimeException ignored) {
                // fall through to a fresh key below
            }
        }
        if (key == null) {
            if (store.hasStoredKey()) {
                // Never replace a stored key that this install cannot open: play under a
                // throwaway identity instead of destroying wallet funds.
                key = LdogeKey.generate(true);
            } else {
                key = LdogeKey.generate(true);
                store.setWif(key.getWif());
            }
        }
        SharedPreferences prefs = getSharedPreferences("shibe_arcade", MODE_PRIVATE);
        // The signed-table record lives in the same file; the board screen publishes it.
        String dog = prefs.getInt("character", 0) == 0 ? "Shibe" : "Corgi";
        String address = key.getAddress();
        playerName = dog + " " + address.substring(Math.max(0, address.length() - 4));
    }

    private void wireButtons() {
        findViewById(R.id.btnChessLocal).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startMode(MODE_LOCAL);
            }
        });
        findViewById(R.id.btnChessCorgi).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startMode(MODE_CORGI);
            }
        });
        findViewById(R.id.btnChessHost).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startMode(MODE_HOST);
            }
        });
        findViewById(R.id.btnChessJoin).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startMode(MODE_JOIN);
            }
        });
        findViewById(R.id.btnChessWorld).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startMode(MODE_WORLD);
            }
        });
        btnNew.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmNewGame();
            }
        });
        btnTable.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (mode == MODE_HOST) {
                    shareInvite();
                } else if (mode == MODE_JOIN) {
                    confirmResign();
                } else {
                    startMode(MODE_HOST);
                }
            }
        });
    }

    // ------------------------------------------------------------ modes

    private void startMode(int newMode) {
        closeTable();
        mode = newMode;
        linkReady = false;
        mySide = Chess.WHITE;
        opponentName = "challenger";
        resultRecorded = false;
        game = new Chess();
        board.setGame(game);
        board.setFlipped(false);
        paintModes();
        updateActionLabel();
        updateStatus();
        if (newMode == MODE_HOST) {
            openTable();
        } else if (newMode == MODE_JOIN) {
            promptJoin();
        } else if (newMode == MODE_WORLD) {
            openLobby();
        }
    }

    private void paintModes() {
        for (int i = 0; i < MODE_BUTTONS.length; i++) {
            Button button = (Button) findViewById(MODE_BUTTONS[i]);
            boolean selected = i == mode;
            button.setBackgroundResource(selected ? R.drawable.btn_gold : R.drawable.btn_ghost);
            button.setTextColor(getResources().getColor(selected ? R.color.on_gold : R.color.text));
        }
    }

    private void updateActionLabel() {
        if (mode == MODE_HOST) {
            btnTable.setText(R.string.chess_share);
        } else if (mode == MODE_JOIN || mode == MODE_WORLD) {
            btnTable.setText(R.string.chess_resign);
        } else {
            btnTable.setText(R.string.chess_online);
        }
    }

    // ------------------------------------------------------------ board input

    private void handleSquare(int square) {
        if (game.result() != Chess.ONGOING || !canPlayNow()) {
            return;
        }
        int selected = board.getSelected();
        if (selected < 0) {
            selectIfOwn(square);
            return;
        }
        if (square == selected) {
            board.clearSelection();
            return;
        }
        if (isTarget(selected, square)) {
            moveTo(selected, square);
            return;
        }
        selectIfOwn(square);
    }

    private void selectIfOwn(int square) {
        int piece = game.pieceAt(square);
        if (piece != 0 && Chess.colourOf(piece) == game.sideToMove()
                && (mode == MODE_LOCAL || game.sideToMove() == mySide)) {
            board.select(square);
        } else {
            board.clearSelection();
        }
    }

    private boolean isTarget(int from, int to) {
        List<Integer> moves = game.legalFrom(from);
        for (int i = 0; i < moves.size(); i++) {
            if (Chess.moveTo(moves.get(i)) == to) {
                return true;
            }
        }
        return false;
    }

    private void moveTo(int from, int to) {
        List<Integer> moves = game.legalFrom(from);
        boolean promotion = false;
        for (int i = 0; i < moves.size(); i++) {
            int m = moves.get(i);
            if (Chess.moveTo(m) == to && Chess.movePromotion(m) > 0) {
                promotion = true;
            }
        }
        if (promotion) {
            askPromotion(from, to);
        } else {
            applyMove(from, to, 0);
        }
    }

    private void askPromotion(final int from, final int to) {
        final String[] labels = {"Queen", "Rook", "Bishop", "Knight"};
        final int[] codes = {4, 3, 2, 1};
        new AlertDialog.Builder(this)
                .setTitle("Promote the puppy")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        applyMove(from, to, codes[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyMove(int from, int to, int promotion) {
        int ply = game.ply();
        int move = Chess.move(from, to, promotion);
        if (!game.make(move)) {
            Toast.makeText(this, "That move is not legal here.", Toast.LENGTH_SHORT).show();
            board.clearSelection();
            return;
        }
        board.markMove(from, to);
        board.clearSelection();
        if (networked() && linkReady) {
            link.sendMove(ply, Chess.uci(move));
        }
        afterMove();
    }

    private void afterMove() {
        if (game.result() != Chess.ONGOING) {
            recordIfTableGame();
            shareResult();
            updateStatus();
            closeTableSoon();
            updateActionLabel();
            return;
        }
        if (mode == MODE_CORGI && game.sideToMove() == Chess.BLACK) {
            runCorgi();
        }
        updateStatus();
    }

    /** Only a game played across a signed table counts towards the local record. */
    private void recordIfTableGame() {
        if (!networked() || !linkReady) {
            return;
        }
        int result = game.result();
        if (result == Chess.DRAW) {
            recordTableResult(BoardStore.DRAW);
        } else if ((result == Chess.WHITE_WIN) == (mySide == Chess.WHITE)) {
            recordTableResult(BoardStore.WIN);
        } else {
            recordTableResult(BoardStore.LOSS);
        }
    }

    /**
     * Counts the game in the local W/D/L record. Nothing is signed here: the board only takes the
     * dual-signed record both phones produce, which arrives through onMatchRecord.
     */
    private void recordTableResult(int outcome) {
        if (!networked() || resultRecorded) {
            return;
        }
        resultRecorded = true;
        BoardStore.recordChess(this, outcome);
    }

    /**
     * Signs this side's view of the finished game and hands it to the table. The opponent signs
     * the same sentence, and only then is the game rated, so a result needs both keys.
     */
    private void shareResult() {
        String result = resultToken();
        if (result.length() == 0) {
            return;
        }
        String ending = game.ending();
        shareResult(result, ending.length() == 0 ? "mate" : ending);
    }

    private void shareResult(String result, String ending) {
        if (!networked() || !linkReady || link == null || result.length() == 0) {
            return;
        }
        link.reportResult(result, ending, game.ply());
    }

    /** A resignation is a loss for whoever pressed the button, and both phones know it. */
    private void shareResign(boolean iWon) {
        if (!networked() || !linkReady || link == null) {
            return;
        }
        String result;
        if (iWon) {
            result = mySide == Chess.WHITE ? Matches.WHITE_WIN : Matches.BLACK_WIN;
        } else {
            result = mySide == Chess.WHITE ? Matches.BLACK_WIN : Matches.WHITE_WIN;
        }
        link.reportResult(result, "resign", game.ply());
    }

    private String resultToken() {
        int result = game.result();
        if (result == Chess.WHITE_WIN) {
            return Matches.WHITE_WIN;
        }
        if (result == Chess.BLACK_WIN) {
            return Matches.BLACK_WIN;
        }
        if (result == Chess.DRAW) {
            return Matches.DRAW;
        }
        return "";
    }

    private void runCorgi() {
        final int ply = game.ply();
        final Chess snapshot = game.copy();
        updateStatus();
        Thread worker = new Thread(new Runnable() {
            public void run() {
                final int move = CorgiAI.chooseMove(snapshot, 3);
                ui.post(new Runnable() {
                    public void run() {
                        if (mode != MODE_CORGI || game.ply() != ply || move == 0) {
                            return;
                        }
                        if (!game.make(move)) {
                            return;
                        }
                        board.markMove(Chess.moveFrom(move), Chess.moveTo(move));
                        afterMove();
                    }
                });
            }
        }, "corgi-ai");
        worker.setDaemon(true);
        worker.start();
    }

    private boolean canPlayNow() {
        if (networked()) {
            return linkReady && game.sideToMove() == mySide;
        }
        if (mode == MODE_CORGI) {
            return game.sideToMove() == Chess.WHITE;
        }
        return true;
    }

    // ------------------------------------------------------------ status

    private void updateStatus() {
        int result = game.result();
        if (result != Chess.ONGOING) {
            tvStatus.setText(game.resultText());
            tvDetail.setText(mode == MODE_CORGI
                    ? "Tap New game for another round against the Corgi."
                    : "Tap New game to set the pieces up again.");
            return;
        }
        boolean check = game.inCheck();
        String status;
        if (networked()) {
            if (!linkReady) {
                status = mode == MODE_HOST ? "Table open — waiting for a challenger"
                        : mode == MODE_WORLD ? "Searching worldwide · rated " + myRating
                        : "Connecting to the table";
            } else if (game.sideToMove() == mySide) {
                status = "Your move" + (check ? " · check" : "");
            } else {
                status = "Waiting for " + opponentName + (check ? " · check" : "");
            }
        } else if (mode == MODE_CORGI) {
            status = game.sideToMove() == Chess.WHITE ? "Your move" : "Corgi is thinking";
            if (check) {
                status += " · check";
            }
        } else {
            status = (game.sideToMove() == Chess.WHITE ? "Shibe Tribe" : "Grump Tribe")
                    + " to move" + (check ? " · check" : "");
        }
        tvStatus.setText(status);

        if (mode == MODE_LOCAL) {
            tvDetail.setText("Hotseat · pass the phone between the tribes");
        } else if (mode == MODE_CORGI) {
            tvDetail.setText("Corgi AI plays the Grump Tribe — Corgi belongs to the Shibe Tribe");
        } else if (linkReady) {
            String via = link == null ? "" : link.transport();
            tvDetail.setText("Signed table · " + opponentName + " · " + shortAddress(link == null
                    ? "" : link.opponentAddress()) + (via.length() == 0 ? "" : "\n" + via));
        } else if (mode == MODE_HOST && lastInvite != null) {
            tvDetail.setText("Invite: " + lastInvite);
        }
    }

    private static String shortAddress(String address) {
        if (address == null || address.length() < 10) {
            return address == null ? "" : address;
        }
        return address.substring(0, 6) + "…" + address.substring(address.length() - 4);
    }

    // ------------------------------------------------------------ table

    private void openTable() {
        final ChessTable.Listener listener = tableListener();
        String code = newTableCode();
        TableLink table = new TableLink(code, key, playerName, listener);
        link = table;
        table.host(TableLink.DEFAULT_PORT);
        String host = localIpv4();
        lastInvite = TableLink.invite(host == null ? "YOUR-IP" : host,
                TableLink.DEFAULT_PORT, code);
        updateStatus();
        showInvite();
    }

    /**
     * The worldwide lobby: both phones dial a public relay, post a signed advert and pair up. No
     * port forwarding, no shared Wi-Fi and no server of ours in the middle.
     */
    private void openLobby() {
        closeTable();
        // A cached rating, so opening the lobby never waits on a few hundred signatures.
        int rating = BoardStore.myRating(this);
        myRating = rating;
        MatchTable table = new MatchTable(key, playerName, rating, tableListener());
        link = table;
        world = table;
        String host = BoardStore.relayHost(this);
        int port = BoardStore.relayPort(this);
        table.search(host, port);
        tvStatus.setText("Searching worldwide · rated " + rating);
        tvDetail.setText("Relay " + host + ":" + port
                + " · opponents within ±" + Matchmaker.window(0L) + " at first, then wider");
    }

    private void showInvite() {
        new AlertDialog.Builder(this)
                .setTitle("Your LiteDoge table")
                .setMessage("You play the Shibe Tribe (white).\n\nShare this invite:\n"
                        + lastInvite
                        + "\n\nThe other phone needs to reach this one: same Wi-Fi or hotspot, "
                        + "or a forwarded port.\n\nYour address:\n" + key.getAddress())
                .setPositiveButton("Share", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        shareInvite();
                    }
                })
                .setNeutralButton("Copy", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copy(lastInvite);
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
        send.putExtra(Intent.EXTRA_SUBJECT, "LiteDoge chess table");
        send.putExtra(Intent.EXTRA_TEXT, "Play chess on the LiteDoge arcade with me: "
                + lastInvite + "\nMy address: " + key.getAddress());
        try {
            startActivity(Intent.createChooser(send, "Share the table"));
        } catch (android.content.ActivityNotFoundException e) {
            copy(lastInvite);
            Toast.makeText(this, "Invite copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("LiteDoge table", text));
        Toast.makeText(this, "Invite copied", Toast.LENGTH_SHORT).show();
    }

    private void promptJoin() {
        final EditText input = new EditText(this);
        input.setHint("192.168.1.20:47811:AB12");
        input.setSingleLine(true);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            String pasted = String.valueOf(cm.getPrimaryClip().getItemAt(0).getText());
            if (TableLink.parseInvite(pasted) != null) {
                input.setText(pasted.trim());
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Join a LiteDoge table")
                .setMessage("Paste the invite the host sent you. You will play the Grump Tribe "
                        + "(black).")
                .setView(input)
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startMode(MODE_LOCAL);
                    }
                })
                .setPositiveButton("Join", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        joinWith(input.getText().toString());
                    }
                })
                .show();
    }

    private void joinWith(String text) {
        String[] invite = TableLink.parseInvite(text);
        if (invite == null) {
            Toast.makeText(this, "That does not look like an invite (ip:port:code).",
                    Toast.LENGTH_LONG).show();
            startMode(MODE_LOCAL);
            return;
        }
        closeTable();
        mySide = Chess.BLACK;
        game = new Chess();
        board.setGame(game);
        board.setFlipped(true);
        linkReady = false;
        resultRecorded = false;
        TableLink table = new TableLink(invite[2], key, playerName, tableListener());
        link = table;
        table.join(invite[0], Integer.parseInt(invite[1]));
        tvStatus.setText("Joining " + invite[0] + ":" + invite[1]);
        tvDetail.setText("The host plays the Shibe Tribe as white");
    }

    private ChessTable.Listener tableListener() {
        return new TableLink.Listener() {
            public void onStatus(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        tvDetail.setText(text);
                    }
                });
            }

            public void onTableReady(final String name, final String address,
                                     final boolean youAreWhite) {
                ui.post(new Runnable() {
                    public void run() {
                        opponentName = name;
                        linkReady = true;
                        mySide = youAreWhite ? Chess.WHITE : Chess.BLACK;
                        board.setFlipped(mySide == Chess.BLACK);
                        if (game.ply() == 0) {
                            game = new Chess();
                            board.setGame(game);
                        }
                        updateStatus();
                        Toast.makeText(ChessActivity.this,
                                name + " joined the table", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            public void onRemoteMove(final String uci, final int ply) {
                ui.post(new Runnable() {
                    public void run() {
                        int move = Chess.parseUci(uci);
                        if (move < 0 || ply != game.ply() || !game.legalMoves().contains(move)) {
                            tvStatus.setText("That move does not fit this board");
                            tvDetail.setText("Table closed — the opponent's board drifted");
                            closeTable();
                            return;
                        }
                        game.make(move);
                        board.markMove(Chess.moveFrom(move), Chess.moveTo(move));
                        board.clearSelection();
                        afterMove();
                    }
                });
            }

                                public void onRemoteResign() {
                ui.post(new Runnable() {
                    public void run() {
                        tvStatus.setText(opponentName + " resigned — the table is yours");
                        tvDetail.setText("Signing the result with both keys");
                        recordTableResult(BoardStore.WIN);
                        shareResign(true);
                        closeTableSoon();
                    }
                });
            }

            public void onRemoteLeft() {
                ui.post(new Runnable() {
                    public void run() {
                        boolean hosting = mode == MODE_HOST;
                        linkReady = false;
                        closeTable();
                        tvStatus.setText("Table closed");
                        tvDetail.setText(hosting
                                ? "The other phone left · tap Host table to open a new one"
                                : "The other phone left · tap Join table with a new invite");
                    }
                });
            }

            public void onError(final String text) {
                ui.post(new Runnable() {
                    public void run() {
                        tvDetail.setText(text);
                        Toast.makeText(ChessActivity.this, text, Toast.LENGTH_LONG).show();
                        linkReady = false;
                    }
                });
            }

            public void onMatchRecord(final Matches.Match match) {
                final Context context = ChessActivity.this;
                Thread worker = new Thread(new Runnable() {
                    public void run() {
                        final int added = BoardStore.mergeMatches(context,
                                Collections.singletonList(match));
                        ui.post(new Runnable() {
                            public void run() {
                                if (added > 0) {
                                    tvDetail.setText("Result signed by both phones — rated on the "
                                            + "chess board");
                                    Toast.makeText(ChessActivity.this,
                                            "Both phones signed the result — the game is rated",
                                            Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                }, "arcade-match");
                worker.setDaemon(true);
                worker.start();
            }
        };
    }

    /**
     * Keeps the table open for a moment so the two result halves can cross, then closes it. The
     * board is already over, so no move is accepted while this waits.
     */
    private void closeTableSoon() {
        linkReady = false;
        ui.postDelayed(new Runnable() {
            public void run() {
                closeTable();
            }
        }, RESULT_WINDOW_MS);
    }

    private boolean networked() {
        return mode == MODE_HOST || mode == MODE_JOIN || mode == MODE_WORLD;
    }

    private void closeTable() {
        if (link != null) {
            link.close();
            link = null;
        }
        world = null;
        linkReady = false;
    }

    private void confirmNewGame() {
        if (networked()) {
            new AlertDialog.Builder(this)
                    .setTitle("New game?")
                    .setMessage(mode == MODE_WORLD
                            ? "This leaves the worldwide lobby and searches again from the start."
                            : "This closes the table. The other phone will have to join again.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("New game", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            startMode(mode);
                        }
                    })
                    .show();
            return;
        }
        startMode(mode);
    }

    private void confirmResign() {
        new AlertDialog.Builder(this)
                .setTitle("Resign the table?")
                .setMessage("The other phone is told you resigned, and the table closes.")
                .setNegativeButton("Stay", null)
                .setPositiveButton("Resign", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (link != null) {
                            link.resign();
                        }
                        tvStatus.setText("You resigned the table");
                        recordTableResult(BoardStore.LOSS);
                        shareResign(false);
                        closeTableSoon();
                    }
                })
                .show();
    }

    private String newTableCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private String localIpv4() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (network.isLoopback() || !network.isUp()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            // no network: the invite shows a placeholder and the host can still be reached
            // by the address the phone shows in its Wi-Fi settings
        }
        return null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        closeTable();
        ui.removeCallbacksAndMessages(null);
    }
}
