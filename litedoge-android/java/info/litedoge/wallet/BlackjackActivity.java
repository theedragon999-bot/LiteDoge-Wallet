package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import info.litedoge.wallet.blackjack.Blackjack;
import info.litedoge.wallet.blackjack.BlackjackView;
import info.litedoge.wallet.table.ArcadeTableActivity;

/** Blackjack: the practice table, or the blackjack leg of a tournament run. */
public class BlackjackActivity extends ArcadeTableActivity implements BlackjackView.Listener {

    public static final String EXTRA_TOURNAMENT = "tournament";

    private BlackjackView view;
    private boolean tournament;
    private boolean finished;

    @Override
    protected String tableKey() {
        return "blackjack";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tournament = getIntent().getBooleanExtra(EXTRA_TOURNAMENT, false);
        view = new BlackjackView(this, tournament, this);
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
    public void onHandSettled(Blackjack bj) {
        // Nothing to do between hands: the table runs the eight on its own.
    }

    @Override
    public void onMatchOver(Blackjack bj) {
        if (finished) {
            return;
        }
        finished = true;
        final int place = bj.place(0);
        tableResult(place == 1);
        String message = TournamentsText.placeName(place) + " place · "
                + bj.seats[0].chips + " chips";
        message = resultMessage(message);
        if (tournament) {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.bj_match_title))
                    .setMessage(message)
                    .setCancelable(false)
                    .setPositiveButton(R.string.bj_back,
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int which) {
                                    setResult(Activity.RESULT_FIRST_USER + place);
                                    finish();
                                }
                            })
                    .show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.bj_match_title))
                    .setMessage(message + "\n\nPractice chips only.")
                    .setCancelable(false)
                    .setPositiveButton(R.string.bj_again, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            finished = false;
                            view.newMatch();
                        }
                    })
                    .setNegativeButton(R.string.bj_leave, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            finish();
                        }
                    })
                    .show();
        }
    }

    /** Kept local so the game screen does not depend on the tournament package. */
    static final class TournamentsText {
        static String placeName(int place) {
            switch (place) {
                case 1:
                    return "1st";
                case 2:
                    return "2nd";
                case 3:
                    return "3rd";
                default:
                    return place + "th";
            }
        }

        private TournamentsText() {
        }
    }
}
