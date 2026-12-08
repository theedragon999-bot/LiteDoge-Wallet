package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.Toast;

import info.litedoge.wallet.arcade.Purse;
import info.litedoge.wallet.arcade.Tournaments;
import info.litedoge.wallet.cards.Holdem;
import info.litedoge.wallet.cards.PokerView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Shibe hold'em. Practice table, or the poker leg of a tournament run. */
public class PokerActivity extends ArcadeTableActivity implements PokerView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private PokerView view;
    private boolean tournament;
    private Tournaments.Run run;
    private boolean settled;

    @Override
    protected String tableKey() {
        return "poker";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);

        String[] names = Tournaments.POKER_FIELD;
        int[] stacks = {1000, 1000, 1000, 1000};
        int blind = 20;
        if (tournament) {
            run = Tournaments.current(this);
            if (run == null || run.done || run.event.game != Tournaments.POKER) {
                Toast.makeText(this, "No poker tournament is running", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            if (run.stacks != null && run.stacks.length == names.length) {
                stacks = run.stacks.clone();
            }
            blind = Tournaments.blindFor(run.level);
        } else {
            names = new String[]{"You", "Doge", "Chonk", "Howl"};
        }

        view = new PokerView(this, names, stacks, blind, tournament, this);
        view.setNextBlind(blind);
        setContentView(wrap(view));
        view.start();
    }

    private View wrap(View child) {
        FrameLayout frame = new FrameLayout(this);
        frame.addView(child, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        frame.requestApplyInsets();
        return frame;
    }

    @Override
    public void onHandDone(Holdem h) {
        if (!tournament || settled) {
            return;
        }
        int[] stacks = new int[h.seats.length];
        for (int i = 0; i < stacks.length; i++) {
            stacks[i] = h.seats[i].stack;
        }
        boolean humanOut = h.seats[0].out;
        boolean humanWon = h.gameOver && !humanOut;
        Tournaments.pokerHand(this, run, stacks, humanOut, h.liveCount(), humanWon);
        if (run.done) {
            settled = true;
            showResult();
        } else {
            view.setNextBlind(Tournaments.blindFor(run.level));
        }
    }

    @Override
    public void onGameOver(Holdem h) {
        if (tournament) {
            return;     // the hand callback has already settled the run
        }
        boolean won = !h.seats[0].out;
        tableResult(won);
        new AlertDialog.Builder(this)
                .setTitle(won ? "Table won" : "Out of chips")
                .setMessage(resultMessage(won ? "You cleaned out the table — practice chips only."
                        : "The shibes took your stack. Practice chips only."))
                .setPositiveButton("New table", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        view.newTable();
                    }
                })
                .setNegativeButton("Leave", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .show();
    }

    private void showResult() {
        String prize = run.won > 0 ? "+" + run.won + " bones" : "no prize";
        tableResult(run.place == 1);
        String message = Tournaments.placeName(run.place) + " place · " + prize
                + "\nPurse: " + Purse.format(Purse.balance(this)) + brokeLine();
        new AlertDialog.Builder(this)
                .setTitle(run.place == 1 ? "Tournament won" : "Tournament over")
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("Back to tournaments", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .show();
    }
}
