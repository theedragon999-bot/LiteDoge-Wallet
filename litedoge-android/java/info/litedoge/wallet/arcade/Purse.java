package info.litedoge.wallet.arcade;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Arcade chip purse. These are play chips for tournament buy-ins and prizes — they are not
 * LDOGE, cannot be bought, sold or withdrawn, and no chain transaction ever touches them.
 */
public final class Purse {

    public static final int START = 500;
    private static final String FILE = "shibe_arcade";
    static final String KEY = "bones";

    private Purse() {
    }

    public static int balance(Context c) {
        return Math.max(0, prefs(c).getInt(KEY, START));
    }

    public static boolean spend(Context c, int bones) {
        if (bones <= 0) {
            return true;
        }
        int have = balance(c);
        if (have < bones) {
            return false;
        }
        prefs(c).edit().putInt(KEY, have - bones).apply();
        return true;
    }

    public static void add(Context c, int bones) {
        if (bones != 0) {
            prefs(c).edit().putInt(KEY, Math.max(0, balance(c) + bones)).apply();
        }
    }

    public static void set(Context c, int bones) {
        prefs(c).edit().putInt(KEY, Math.max(0, bones)).apply();
    }

    public static String format(int bones) {
        return String.format(Locale.US, "%,d bones", bones);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
