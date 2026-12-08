package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import info.litedoge.wallet.solitaire.SolitaireView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Klondike, casually or as a tournament deal that pays when all four suits go home. */
public final class SolitaireActivity extends ArcadeTableActivity implements SolitaireView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private SolitaireView view;
    private boolean tournament;
    private boolean settled;

    @Override
    protected String tableKey() {
        return "solitaire";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);
        view = new SolitaireView(this, tournament, this);
        setContentView(wrap(view));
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
    public void onSolved(final int seconds, int moves, int score) {
        if (settled) {
            return;
        }
        settled = true;
        tableResult(true);
        if (tournament) {
            Intent result = new Intent();
            result.putExtra("seconds", seconds);
            setResult(RESULT_FIRST_USER + 1, result);
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Dealt out")
                .setMessage(resultMessage("All four suits home in " + seconds + " seconds.\n"
                        + moves + " moves · " + score + " points"))
                .setCancelable(false)
                .setPositiveButton("New deal", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        settled = false;
                        view.newDeal();
                    }
                })
                .setNegativeButton("Leave", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .show();
    }

    @Override
    public void onLeave() {
        finish();
    }
}
