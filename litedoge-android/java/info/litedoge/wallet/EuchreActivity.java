package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import info.litedoge.wallet.euchre.Euchre;
import info.litedoge.wallet.euchre.EuchreView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/**
 * Euchre at the shibe table, casually or as the euchre leg of a tournament run. In tournament
 * mode the place is returned to the lobby with the result code; the lobby settles the purse.
 */
public class EuchreActivity extends ArcadeTableActivity implements EuchreView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private EuchreView view;
    private boolean tournament;
    private boolean settled;

    @Override
    protected String tableKey() {
        return "euchre";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);

        view = new EuchreView(this, tournament, this);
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
    public void onMatchOver(boolean humanWon) {
        if (settled) {
            return;
        }
        settled = true;
        tableResult(humanWon);
        if (tournament) {
            setResult(RESULT_FIRST_USER + (humanWon ? 1 : 3));
            finish();
            return;
        }
        Euchre g = view.game();
        new AlertDialog.Builder(this)
                .setTitle(humanWon ? "Table won" : "Table lost")
                .setMessage(resultMessage((humanWon ? "You and Chonk took the match "
                        : "Doge and Howl took it ") + g.score[0] + "\u2013" + g.score[1] + "."))
                .setPositiveButton("Play again", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        settled = false;
                        view.startMatch();
                    }
                })
                .setNegativeButton("Leave", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .show();
    }
}
