package info.litedoge.wallet.table;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import info.litedoge.wallet.R;

/** Shared colours and small chrome builders for table menus, rules and settings. */
public final class TableStyle {

    public static final int INK = 0xFF1A1200;
    public static final int GOLD = 0xFFF7C948;
    public static final int GOLD_DARK = 0xFFC08A17;
    public static final int TEXT = 0xFFFFF7E6;
    public static final int MUTED = 0xFFA99C84;
    public static final int OK = 0xFF5FD68A;
    public static final int DANGER = 0xFFFF6B5E;
    public static final int PANEL = 0xFF120E08;

    private TableStyle() {
    }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static int strongText(Context c) {
        return TablePrefs.highContrast(c) ? 0xFFFFFFFF : TEXT;
    }

    public static int softText(Context c) {
        return TablePrefs.highContrast(c) ? 0xFFEDE4D2 : MUTED;
    }

    public static TextView title(Context c, String text, float sp) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(GOLD);
        t.setTextSize(sp * TablePrefs.textScale(c));
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        return t;
    }

    public static TextView body(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(softText(c));
        t.setTextSize(13 * TablePrefs.textScale(c));
        t.setLineSpacing(dp(c, 3), 1f);
        return t;
    }

    public static TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(TablePrefs.highContrast(c) ? GOLD : GOLD_DARK);
        t.setTextSize(10 * TablePrefs.textScale(c));
        t.setAllCaps(true);
        t.setLetterSpacing(0.16f);
        return t;
    }

    public static Button button(Context c, String text, boolean primary) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14 * TablePrefs.textScale(c));
        b.setTextColor(primary ? INK : (TablePrefs.highContrast(c) ? 0xFFFFE08A : GOLD));
        b.setBackgroundResource(primary ? R.drawable.btn_gold : R.drawable.btn_ghost);
        int pad = dp(c, 10);
        b.setPadding(pad, pad, pad, pad);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        b.setLayoutParams(lp);
        return b;
    }
}
