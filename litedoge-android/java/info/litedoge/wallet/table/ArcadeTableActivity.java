package info.litedoge.wallet.table;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;

import info.litedoge.wallet.arcade.Purse;

/**
 * The common shell around every canvas table: pause the bots when the activity leaves the
 * foreground, restore the same hand after process death, keep a tablet from stretching the table,
 * offer a back-button table menu with rules/settings, and give every tap a little feedback.
 */
public abstract class ArcadeTableActivity extends Activity {

    private static final String STATE_GAME = "table.game";
    private static final String STATE_BONES = "table.start_bones";
    private static final String STATE_TIME = "table.start_time";

    private View surface;
    private TableSession session;
    private int startBones;
    private long startTime;
    private boolean paused;
    private boolean restored;
    private boolean menuShowing;
    private boolean rulesScheduled;
    private Object backCallback;

    protected abstract String tableKey();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Phones keep the tall table canvas; tablets, foldables and desktop-size windows may rotate.
        if (getResources().getConfiguration().smallestScreenWidthDp < 600) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        startBones = Purse.balance(this);
        startTime = System.currentTimeMillis();
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = Api33.register(this);
        }
    }

    @Override
    public void setContentView(View view) {
        if (view instanceof TableFrame) {
            super.setContentView(view);
        } else {
            super.setContentView(new TableFrame(this, view));
        }
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        findSurface();
        if (savedInstanceState != null) {
            startBones = savedInstanceState.getInt(STATE_BONES, startBones);
            startTime = savedInstanceState.getLong(STATE_TIME, startTime);
            restoreSnapshot(savedInstanceState.getByteArray(STATE_GAME));
        }
        installFeedback();
        announceState();
        scheduleFirstRules();
    }

    private void findSurface() {
        session = null;
        surface = null;
        View root = findViewById(android.R.id.content);
        TableSession found = findSession(root);
        if (found instanceof View) {
            session = found;
            surface = (View) found;
        }
    }

    private TableSession findSession(View view) {
        if (view instanceof TableSession) {
            return (TableSession) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TableSession found = findSession(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void installFeedback() {
        if (surface == null) {
            return;
        }
        surface.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    TableFeedback.tap(v);
                }
                return false;
            }
        });
    }

    private void announceState() {
        if (surface == null || session == null) {
            return;
        }
        String status = session.tableStatus();
        surface.setContentDescription(TableRules.title(tableKey())
                + " table. " + (status == null ? "" : status));
    }

    private void scheduleFirstRules() {
        if (rulesScheduled || restored || !TablePrefs.tips(this)
                || getIntent().getBooleanExtra("onboarding", false) == false
                || TablePrefs.rulesSeen(this, tableKey())) {
            return;
        }
        rulesScheduled = true;
        long wait = TablePrefs.reduceMotion(this) ? 0L : 420L;
        getWindow().getDecorView().postDelayed(new Runnable() {
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    TablePrefs.markRulesSeen(ArcadeTableActivity.this, tableKey());
                    TableRules.show(ArcadeTableActivity.this, tableKey());
                }
            }
        }, wait);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paused && session != null) {
            paused = false;
            session.resumeTable();
            announceState();
        }
    }

    @Override
    protected void onPause() {
        if (session != null) {
            session.pauseTable();
            paused = true;
        }
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_BONES, startBones);
        outState.putLong(STATE_TIME, startTime);
        if (session == null) {
            return;
        }
        Serializable snapshot = session.tableSnapshot();
        if (snapshot == null) {
            return;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ObjectOutputStream out = new ObjectOutputStream(bytes);
            out.writeObject(snapshot);
            out.close();
            outState.putByteArray(STATE_GAME, bytes.toByteArray());
        } catch (Exception ignored) {
            // A table that cannot be serialised simply starts fresh rather than crashing.
        }
    }

    private void restoreSnapshot(byte[] bytes) {
        if (bytes == null || session == null) {
            return;
        }
        try {
            ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes));
            Serializable state = (Serializable) in.readObject();
            in.close();
            session.restoreTable(state);
            restored = true;
        } catch (Exception ignored) {
            restored = false;
        }
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (menuShowing || isFinishing()) {
            return;
        }
        showTableMenu();
    }

    /** Android 16 targets get predictive back, which no longer calls onBackPressed. */
    private static final class Api33 {
        static Object register(final ArcadeTableActivity activity) {
            android.window.OnBackInvokedCallback callback =
                    new android.window.OnBackInvokedCallback() {
                        public void onBackInvoked() {
                            activity.handleBack();
                        }
                    };
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return callback;
        }

        static void unregister(ArcadeTableActivity activity, Object callback) {
            if (callback instanceof android.window.OnBackInvokedCallback) {
                activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) callback);
            }
        }
    }

    private void showTableMenu() {
        menuShowing = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = TableStyle.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);

        TextView title = TableStyle.title(this, TableRules.title(tableKey()), 22);
        box.addView(title);
        TextView summary = TableStyle.body(this, sessionSummary());
        summary.setPadding(0, TableStyle.dp(this, 8), 0, TableStyle.dp(this, 8));
        box.addView(summary);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(true)
                .create();

        android.widget.Button resume = TableStyle.button(this, "Keep playing", true);
        resume.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                menuShowing = false;
                dialog.dismiss();
            }
        });
        box.addView(resume);

        android.widget.Button rules = TableStyle.button(this, "How to play", false);
        rules.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                menuShowing = false;
                dialog.dismiss();
                TableRules.show(ArcadeTableActivity.this, tableKey());
            }
        });
        box.addView(rules);

        android.widget.Button settings = TableStyle.button(this, "Table settings", false);
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                menuShowing = false;
                dialog.dismiss();
                startActivity(new Intent(ArcadeTableActivity.this, TableSettingsActivity.class));
            }
        });
        box.addView(settings);

        android.widget.Button leave = TableStyle.button(this, "Leave table", false);
        leave.setTextColor(TableStyle.DANGER);
        leave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                menuShowing = false;
                dialog.dismiss();
                finish();
            }
        });
        box.addView(leave);

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) {
                menuShowing = false;
            }
        });
        dialog.show();
    }

    /** A one-paragraph after-action line shared by every result dialog. */
    protected String resultLine() {
        long seconds = Math.max(0, (System.currentTimeMillis() - startTime) / 1000L);
        String clock = String.format(java.util.Locale.US, "%d:%02d", seconds / 60, seconds % 60);
        int net = Purse.balance(this) - startBones;
        String delta = net > 0 ? "+" + net : String.valueOf(net);
        return "\n\nThis table · " + clock + " · " + delta + " bones\nPurse "
                + Purse.format(Purse.balance(this)) + brokeLine();
    }

    protected String resultMessage(String message) {
        return message + resultLine();
    }

    protected String brokeLine() {
        int balance = Purse.balance(this);
        if (balance >= 100) {
            return "";
        }
        return "\n\nYou have " + Purse.format(balance) + " bones. Freerolls and practice tables "
                + "are always free — no LDOGE is ever at stake.";
    }

    protected void tableResult(boolean win) {
        View anchor = surface != null ? surface : getWindow().getDecorView();
        if (win) {
            TableFeedback.confirm(anchor);
        } else {
            TableFeedback.reject(anchor);
        }
    }

    private String sessionSummary() {
        String status = session == null ? "" : session.tableStatus();
        StringBuilder text = new StringBuilder();
        if (status != null && status.length() > 0) {
            text.append(status);
        }
        text.append(resultLine());
        return text.toString();
    }

    @Override
    protected void onDestroy() {
        if (backCallback != null && Build.VERSION.SDK_INT >= 33) {
            try {
                Api33.unregister(this, backCallback);
            } catch (RuntimeException ignored) {
                // The dispatcher may already have gone away with the window.
            }
        }
        TableFeedback.release();
        super.onDestroy();
    }
}
