package info.litedoge.wallet.table;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Pace, feedback, display aids and the rules library for every arcade table. */
public final class TableSettingsActivity extends Activity {

    private TextView relaxed;
    private TextView brisk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(info.litedoge.wallet.R.drawable.bg_gradient);
        scroll.setFillViewport(true);
        final LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = TableStyle.dp(this, 16);
        column.setPadding(pad, pad, pad, TableStyle.dp(this, 28));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        scroll.requestApplyInsets();
        setContentView(scroll);

        TextView back = new TextView(this);
        back.setText("‹  Card room");
        back.setTextColor(TableStyle.MUTED);
        back.setTextSize(14);
        back.setPadding(0, 0, 0, TableStyle.dp(this, 6));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        column.addView(back);

        TextView title = TableStyle.title(this, "Table settings", 28);
        column.addView(title);
        TextView sub = TableStyle.body(this,
                "These choices follow you from table to table. The live tables keep their fitted "
                        + "canvas layout; text and contrast aids apply to rules, menus and summaries.");
        sub.setPadding(0, TableStyle.dp(this, 6), 0, TableStyle.dp(this, 10));
        column.addView(sub);

        section(column, "PACE");
        LinearLayout pace = new LinearLayout(this);
        pace.setOrientation(LinearLayout.HORIZONTAL);
        pace.setGravity(Gravity.CENTER);
        relaxed = paceButton("Relaxed", TablePrefs.RELAXED);
        brisk = paceButton("Brisk", TablePrefs.BRISK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = TableStyle.dp(this, 4);
        pace.addView(relaxed, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = TableStyle.dp(this, 4);
        pace.addView(brisk, lp2);
        column.addView(pace);
        column.addView(note("Relaxed keeps the original bot and deal timing. Brisk shortens it."));

        section(column, "FEEDBACK");
        column.addView(toggle("Haptics", "A short tap and result vibration.",
                TablePrefs.haptics(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setHaptics(TableSettingsActivity.this, on);
                    }
                }));
        column.addView(toggle("Sound", "Quiet table tones, off by default.",
                TablePrefs.sound(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setSound(TableSettingsActivity.this, on);
                    }
                }));

        section(column, "DISPLAY AIDS");
        column.addView(toggle("Large text", "Scale rules, menus and summaries up.",
                TablePrefs.largeText(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setLargeText(TableSettingsActivity.this, on);
                    }
                }));
        column.addView(toggle("High contrast", "Brighter rules, menu and summary text.",
                TablePrefs.highContrast(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setHighContrast(TableSettingsActivity.this, on);
                    }
                }));
        column.addView(toggle("Reduce motion", "Skip the short pause before first-visit rules.",
                TablePrefs.reduceMotion(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setReduceMotion(TableSettingsActivity.this, on);
                    }
                }));

        section(column, "TIPS");
        column.addView(toggle("First-visit rules", "Show a game's rules the first time you open it from the card room.",
                TablePrefs.tips(this), new Toggle() {
                    public void set(boolean on) {
                        TablePrefs.setTips(TableSettingsActivity.this, on);
                    }
                }));
        Button reset = TableStyle.button(this, "Reset first-visit tips", false);
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TablePrefs.resetTips(TableSettingsActivity.this);
                android.widget.Toast.makeText(TableSettingsActivity.this,
                        "First-visit rules will show again", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        column.addView(reset);

        section(column, "RULES LIBRARY");
        for (String key : TableRules.keys()) {
            Button b = TableStyle.button(this, TableRules.title(key) + " rules", false);
            final String rulesKey = key;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    TableRules.show(TableSettingsActivity.this, rulesKey);
                }
            });
            column.addView(b);
        }

        Button done = TableStyle.button(this, "Back to arcade", true);
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        column.addView(done);

        refreshPace();
    }

    private interface Toggle {
        void set(boolean on);
    }

    private Button paceButton(String label, final int pace) {
        Button b = TableStyle.button(this, label, false);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TablePrefs.setPace(TableSettingsActivity.this, pace);
                refreshPace();
            }
        });
        return b;
    }

    private void refreshPace() {
        boolean on = TablePrefs.brisk(this);
        if (relaxed != null) {
            relaxed.setText("Relaxed" + (on ? "" : " ✓"));
            relaxed.setTextColor(on ? TableStyle.GOLD : TableStyle.TEXT);
        }
        if (brisk != null) {
            brisk.setText("Brisk" + (on ? " ✓" : ""));
            brisk.setTextColor(on ? TableStyle.TEXT : TableStyle.GOLD);
        }
    }

    private void section(LinearLayout column, String text) {
        TextView label = TableStyle.label(this, text);
        label.setPadding(0, TableStyle.dp(this, 18), 0, TableStyle.dp(this, 4));
        column.addView(label);
    }

    private TextView note(String text) {
        TextView t = TableStyle.body(this, text);
        t.setTextSize(11 * TablePrefs.textScale(this));
        t.setPadding(0, TableStyle.dp(this, 4), 0, 0);
        return t;
    }

    private View toggle(String title, String detail, boolean checked, final Toggle toggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, TableStyle.dp(this, 8), 0, TableStyle.dp(this, 8));
        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextColor(TableStyle.strongText(this));
        sw.setTextSize(15 * TablePrefs.textScale(this));
        sw.setTypeface(Typeface.DEFAULT_BOLD);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                toggle.set(isChecked);
            }
        });
        row.addView(sw);
        TextView d = TableStyle.body(this, detail);
        d.setTextSize(11 * TablePrefs.textScale(this));
        d.setPadding(TableStyle.dp(this, 2), 0, 0, 0);
        row.addView(d);
        return row;
    }
}
