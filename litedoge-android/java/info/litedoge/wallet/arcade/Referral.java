package info.litedoge.wallet.arcade;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.Random;

/**
 * Invite codes for the arcade. A code is created once per install and can be shared with anyone;
 * a friend who types it into the card room gets a one-off bone bonus on their own phone. There is
 * no server here, so the code is checked and the bonus lands on the phone that redeems it — it is
 * a joining bonus, not tracked attribution.
 */
public final class Referral {

    public static final int BONUS = 250;

    private static final String FILE = "shibe_arcade";
    private static final String KEY_CODE = "invite_code";
    private static final String KEY_BY = "invited_by";

    private Referral() {
    }

    /** This phone's code, created on first use: SHIBE-4K7Q. */
    public static String code(Context c) {
        SharedPreferences p = prefs(c);
        String existing = p.getString(KEY_CODE, "");
        if (existing != null && existing.length() == 10 && existing.startsWith("SHIBE-")) {
            return existing;
        }
        String alphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
        Random r = new Random();
        StringBuilder sb = new StringBuilder("SHIBE-");
        for (int i = 0; i < 4; i++) {
            sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        }
        String code = sb.toString();
        p.edit().putString(KEY_CODE, code).apply();
        return code;
    }

    public static String invitedBy(Context c) {
        String v = prefs(c).getString(KEY_BY, "");
        return v == null ? "" : v;
    }

    /**
     * Redeems a friend's code: normalises it, rejects this phone's own code and a second
     * redemption, credits the bonus and remembers who invited you. Returns the bones granted.
     */
    public static int redeem(Context c, String raw) {
        if (raw == null) {
            return 0;
        }
        String input = raw.trim().toUpperCase(Locale.US);
        if (input.length() == 0) {
            return 0;
        }
        if (!input.startsWith("SHIBE-")) {
            input = "SHIBE-" + input;
        }
        if (input.length() != 10 || input.equals(code(c))) {
            return 0;
        }
        for (int i = 6; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (!(ch >= '0' && ch <= '9') && !(ch >= 'A' && ch <= 'Z')) {
                return 0;
            }
        }
        SharedPreferences p = prefs(c);
        if (p.getString(KEY_BY, "").length() > 0) {
            return 0;
        }
        p.edit().putString(KEY_BY, input).apply();
        Purse.add(c, BONUS);
        return BONUS;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
