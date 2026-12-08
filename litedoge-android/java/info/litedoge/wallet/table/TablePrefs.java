package info.litedoge.wallet.table;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * One preference file for every canvas table: pace, feedback, display aids and first-run tips.
 * Keeping it here means a setting chosen in the card room follows the player from game to game.
 */
public final class TablePrefs {

    private static final String FILE = "table_prefs";

    public static final int RELAXED = 0;
    public static final int BRISK = 1;

    private TablePrefs() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static int pace(Context c) {
        return prefs(c).getInt("pace", RELAXED);
    }

    public static void setPace(Context c, int pace) {
        prefs(c).edit().putInt("pace", pace == BRISK ? BRISK : RELAXED).apply();
    }

    public static boolean brisk(Context c) {
        return pace(c) == BRISK;
    }

    /** Bot and deal delays scaled for the chosen table pace. */
    public static long delay(Context c, long base) {
        if (!brisk(c)) {
            return base;
        }
        return Math.max(120L, Math.round(base * 0.55f));
    }

    public static boolean haptics(Context c) {
        return prefs(c).getBoolean("haptics", true);
    }

    public static void setHaptics(Context c, boolean on) {
        prefs(c).edit().putBoolean("haptics", on).apply();
    }

    public static boolean sound(Context c) {
        return prefs(c).getBoolean("sound", false);
    }

    public static void setSound(Context c, boolean on) {
        prefs(c).edit().putBoolean("sound", on).apply();
    }

    public static boolean reduceMotion(Context c) {
        return prefs(c).getBoolean("reduce_motion", false);
    }

    public static void setReduceMotion(Context c, boolean on) {
        prefs(c).edit().putBoolean("reduce_motion", on).apply();
    }

    public static boolean largeText(Context c) {
        return prefs(c).getBoolean("large_text", false);
    }

    public static void setLargeText(Context c, boolean on) {
        prefs(c).edit().putBoolean("large_text", on).apply();
    }

    public static boolean highContrast(Context c) {
        return prefs(c).getBoolean("high_contrast", false);
    }

    public static void setHighContrast(Context c, boolean on) {
        prefs(c).edit().putBoolean("high_contrast", on).apply();
    }

    public static boolean tips(Context c) {
        return prefs(c).getBoolean("tips", true);
    }

    public static void setTips(Context c, boolean on) {
        prefs(c).edit().putBoolean("tips", on).apply();
    }

    public static boolean rulesSeen(Context c, String key) {
        return !tips(c) || prefs(c).getBoolean("seen_" + key, false);
    }

    public static void markRulesSeen(Context c, String key) {
        prefs(c).edit().putBoolean("seen_" + key, true).apply();
    }

    public static void resetTips(Context c) {
        SharedPreferences.Editor edit = prefs(c).edit();
        for (String key : TableRules.keys()) {
            edit.remove("seen_" + key);
        }
        edit.putBoolean("tips", true).apply();
    }

    /** Dialog text scales a little when the large-text aid is on. */
    public static float textScale(Context c) {
        return largeText(c) ? 1.22f : 1f;
    }
}
