package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import info.litedoge.wallet.arcade.Purse;
import info.litedoge.wallet.arcade.Tournaments;
import info.litedoge.wallet.pool.PoolView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Eight-ball against the corgi, casually or as a bracket match. */
public class PoolActivity extends ArcadeTableActivity implements PoolView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private PoolView view;
    private boolean tournament;
    private Tournaments.Run run;
    private boolean settled;

    @Override
    protected String tableKey() {
        return "pool";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);
        if (tournament) {
            run = Tournaments.current(this);
            if (run == null || run.done || run.event.game != Tournaments.POOL) {
                Toast.makeText(this, "No pool tournament is running", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }
        view = new PoolView(this, this);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        frame.requestApplyInsets();
        setContentView(frame);
    }

    @Override
    public void onMatchOver(boolean humanWon) {
        if (settled) {
            return;
        }
        tableResult(humanWon);
        if (!tournament) {
            new AlertDialog.Builder(this)
                    .setTitle(humanWon ? "Rack won" : "Rack lost")
                    .setMessage(resultMessage(humanWon ? "The 8 went down clean."
                            : "The corgi got there first."))
                    .setPositiveButton("Play again", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            view.restart();
                        }
                    })
                    .setNegativeButton("Leave", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            finish();
                        }
                    })
                    .setCancelable(false)
                    .show();
            return;
        }
        settled = true;
        boolean over = Tournaments.poolResult(this, run, humanWon);
        if (over) {
            String prize = run.won > 0 ? "+" + run.won + " bones" : "no prize";
            new AlertDialog.Builder(this)
                    .setTitle(run.place == 1 ? "Tournament won" : "Tournament over")
                    .setMessage(Tournaments.placeName(run.place) + " place · " + prize
                            + "\nPurse: " + Purse.format(Purse.balance(this)) + brokeLine())
                    .setCancelable(false)
                    .setPositiveButton("Back to tournaments",
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int which) {
                                    finish();
                                }
                            })
                    .show();
        } else {
            String next = Tournaments.roundName(run) + " vs " + Tournaments.opponentName(run);
            new AlertDialog.Builder(this)
                    .setTitle(humanWon ? "Through" : "Dropped down")
                    .setMessage("Next: " + next + ".\nPurse: " + Purse.format(Purse.balance(this)))
                    .setCancelable(false)
                    .setPositiveButton("Back to tournaments",
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int which) {
                                    finish();
                                }
                            })
                    .show();
        }
    }
}
