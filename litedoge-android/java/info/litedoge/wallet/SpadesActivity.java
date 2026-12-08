package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import info.litedoge.wallet.spades.Spades;
import info.litedoge.wallet.spades.SpadesView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Spades with three shibes, casually or as a tournament table. */
public class SpadesActivity extends ArcadeTableActivity implements SpadesView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private SpadesView view;
    private boolean tournament;

    @Override
    protected String tableKey() {
        return "spades";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);
        view = new SpadesView(this, tournament, this);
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
    public void onMatchOver(Spades g) {
        int team = g.winner();
        tableResult(team == 0);
        if (tournament) {
            int place = g.placeFor(0);
            setResult(RESULT_FIRST_USER + place, getIntent());
            finish();
            return;
        }
        String body = "You + Chonk " + g.score[0] + " · Doge + Howl " + g.score[1]
                + "\nBags " + g.bags[0] + " to " + g.bags[1];
        String title = team < 0 ? getString(R.string.sp_draw)
                : team == 0 ? getString(R.string.sp_won) : getString(R.string.sp_lost);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(resultMessage(body))
                .setPositiveButton(R.string.sp_play_again, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        view.restart();
                    }
                })
                .setNegativeButton(R.string.sp_leave, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        finish();
                    }
                })
                .setCancelable(false)
                .show();
    }
}
