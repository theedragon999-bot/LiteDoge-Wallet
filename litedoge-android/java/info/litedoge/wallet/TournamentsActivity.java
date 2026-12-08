package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import info.litedoge.wallet.arcade.Purse;
import info.litedoge.wallet.arcade.Tournaments;

/**
 * The tournament lobby: a live run (if any), the four events, and recent results. Cards are
 * built in code so the purse and the run state can change without a pile of layout ids.
 */
public class TournamentsActivity extends Activity {

    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int REQ_GAME = 4001;

    private LinearLayout list;
    private TextView purse;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tournaments);
        list = (LinearLayout) findViewById(R.id.tourneyList);
        purse = (TextView) findViewById(R.id.tvPurse);
        final View root = findViewById(R.id.tourneyRoot);
        if (root != null) {
            final int l = root.getPaddingLeft();
            final int t = root.getPaddingTop();
            final int r = root.getPaddingRight();
            final int b = root.getPaddingBottom();
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    v.setPadding(l, t + insets.getSystemWindowInsetTop(),
                            r, b + insets.getSystemWindowInsetBottom());
                    return insets;
                }
            });
            root.requestApplyInsets();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        int balance = Purse.balance(this);
        purse.setText(Purse.format(balance));
        Tournaments.Run run = Tournaments.current(this);
        if (run != null) {
            list.addView(runCard(run));
        }
        for (Tournaments.Event e : Tournaments.EVENTS) {
            list.addView(eventCard(e, run, balance));
        }
        List<String> history = Tournaments.history(this);
        if (!history.isEmpty()) {
            list.addView(historyCard(history));
        }
        TextView note = new TextView(this);
        note.setText(R.string.tourneys_note);
        note.setTextColor(MUTED);
        note.setTextSize(10);
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(dp(4), dp(12), dp(4), 0);
        list.addView(note);
    }

    // ------------------------------------------------------------------ cards

    private View runCard(final Tournaments.Run run) {
        LinearLayout card = card();
        card.addView(label(run.done ? "RESULT" : "IN PROGRESS"));
        card.addView(title(run.event.name));
        String body;
        if (run.done) {
            body = Tournaments.placeName(run.place) + " place · "
                    + (run.won > 0 ? "+" + run.won + " bones" : "no prize");
        } else if (run.event.game == Tournaments.POKER) {
            body = "Level " + (run.level + 1) + " · blinds "
                    + (Tournaments.blindFor(run.level) / 2) + "/" + Tournaments.blindFor(run.level)
                    + "\n" + run.hands + " hands played · your stack "
                    + (run.stacks.length > 0 ? run.stacks[0] : 0);
        } else if (run.event.game == Tournaments.POOL) {
            body = Tournaments.roundName(run) + " vs " + Tournaments.opponentName(run)
                    + "\nEight players · single elimination";
        } else {
            body = "Your table is set for " + Tournaments.gameName(run.event.game)
                    + "\nLeaving the table restarts the match";
        }
        card.addView(body(body));
        if (run.done) {
            card.addView(gold("Clear result", new View.OnClickListener() {
                public void onClick(View v) {
                    Tournaments.clear(TournamentsActivity.this);
                    refresh();
                }
            }));
        } else {
            card.addView(gold(run.event.game == Tournaments.POKER ? "Resume table" : "Play match",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            open(run.event.game);
                        }
                    }));
            TextView drop = new TextView(this);
            drop.setText("Drop this event");
            drop.setTextColor(MUTED);
            drop.setTextSize(12);
            drop.setGravity(Gravity.CENTER);
            drop.setPadding(0, dp(12), 0, dp(2));
            drop.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    new AlertDialog.Builder(TournamentsActivity.this)
                            .setTitle("Drop " + run.event.name + "?")
                            .setMessage("The entry fee is not refunded and the run is cleared.")
                            .setNegativeButton("Keep playing", null)
                            .setPositiveButton("Drop it", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int which) {
                                    Tournaments.clear(TournamentsActivity.this);
                                    refresh();
                                }
                            })
                            .show();
                }
            });
            card.addView(drop);
        }
        return card;
    }

    private View eventCard(final Tournaments.Event e, Tournaments.Run run, int balance) {
        LinearLayout card = card();
        card.addView(label(e.freeroll() ? "FREEROLL" : "BUY-IN"));
        card.addView(title(e.name));
        String prizeLine = Tournaments.solo(e.game)
                ? "Prize " + e.first + " bones · solve the deal to take it"
                : "Prizes " + e.first + " / " + e.second + " / " + e.third
                        + " bones · prize pool " + e.pool();
        card.addView(body(e.sub + "\n" + prizeLine));

        boolean busy = run != null && !run.done;
        boolean shortOf = balance < e.fee;
        String text;
        if (busy) {
            text = "Finish your event first";
        } else if (shortOf) {
            text = "Need " + e.fee + " bones — the freerolls are free";
        } else {
            text = e.freeroll() ? "Enter · free" : "Enter · " + e.fee + " bones";
        }
        Button b = gold(text, new View.OnClickListener() {
            public void onClick(View v) {
                enter(e);
            }
        });
        b.setEnabled(!busy && !shortOf);
        if (!b.isEnabled()) {
            b.setAlpha(0.45f);
        }
        card.addView(b);
        return card;
    }

    private View historyCard(List<String> history) {
        LinearLayout card = card();
        card.addView(label("RECENT RESULTS"));
        StringBuilder sb = new StringBuilder();
        for (String line : history) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(line);
        }
        card.addView(body(sb.toString()));
        return card;
    }

    // ------------------------------------------------------------------ actions

    private void enter(Tournaments.Event e) {
        Tournaments.Run run = Tournaments.start(this, e);
        if (run == null) {
            Toast.makeText(this, e.freeroll()
                    ? "A tournament is already running"
                    : "You need " + e.fee + " bones — play a freeroll to top up",
                    Toast.LENGTH_LONG).show();
            return;
        }
        open(e.game);
    }

    private void open(int game) {
        if (game == Tournaments.POKER) {
            Intent intent = new Intent(this, PokerActivity.class);
            intent.putExtra(PokerActivity.EXTRA_TOURNAMENT, true);
            startActivity(intent);
        } else if (game == Tournaments.POOL) {
            Intent intent = new Intent(this, PoolActivity.class);
            intent.putExtra(PoolActivity.EXTRA_TOURNAMENT, true);
            startActivity(intent);
        } else if (game == Tournaments.BLACKJACK) {
            startTable(BlackjackActivity.class);
        } else if (game == Tournaments.EUCHRE) {
            startTable(EuchreActivity.class);
        } else if (game == Tournaments.HEARTS) {
            startTable(HeartsActivity.class);
        } else if (game == Tournaments.SPADES) {
            startTable(SpadesActivity.class);
        } else if (game == Tournaments.SOLITAIRE) {
            startTable(SolitaireActivity.class);
        }
    }

    private void startTable(Class<?> activity) {
        Intent intent = new Intent(this, activity);
        intent.putExtra("tournament", true);
        startActivityForResult(intent, REQ_GAME);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_GAME || resultCode < RESULT_FIRST_USER) {
            return;
        }
        Tournaments.Run done = Tournaments.settle(this, resultCode - RESULT_FIRST_USER);
        refresh();
        if (done != null) {
            new AlertDialog.Builder(this)
                    .setTitle(done.place == 1 ? "Tournament won" : "Tournament over")
                    .setMessage(Tournaments.placeName(done.place) + " place · "
                            + (done.won > 0 ? "+" + done.won + " bones" : "no prize")
                            + "\nPurse: " + Purse.format(Purse.balance(this)))
                    .setPositiveButton("Nice", null)
                    .show();
        }
    }

    // ------------------------------------------------------------------ view helpers

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.card_bg);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(GOLD_DARK);
        t.setTextSize(11);
        t.setAllCaps(true);
        t.setLetterSpacing(0.18f);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(TEXT);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(MUTED);
        t.setTextSize(12);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private Button gold(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(INK);
        b.setBackgroundResource(R.drawable.btn_gold);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
