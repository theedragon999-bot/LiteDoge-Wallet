package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import info.litedoge.wallet.hearts.Hearts;
import info.litedoge.wallet.hearts.HeartsView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Hearts against three shibes, casually or as a tournament table. */
public class HeartsActivity extends ArcadeTableActivity implements HeartsView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private HeartsView view;
    private boolean tournament;

    @Override
    protected String tableKey() {
        return "hearts";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);
        view = new HeartsView(this, tournament, this);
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
    public void onMatchOver(Hearts h) {
        tableResult(h.winner() == 0);
        if (tournament) {
            int place = h.placeFor(0);
            setResult(RESULT_FIRST_USER + place, getIntent());
            finish();
            return;
        }
        String body = "You " + h.score[0] + " · Doge " + h.score[1]
                + " · Chonk " + h.score[2] + " · Howl " + h.score[3];
        new AlertDialog.Builder(this)
                .setTitle(h.winner() == 0 ? "Table won" : "Table lost")
                .setMessage(resultMessage(body))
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
    }
}
