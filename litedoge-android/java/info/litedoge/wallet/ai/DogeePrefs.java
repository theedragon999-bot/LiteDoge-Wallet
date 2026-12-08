package info.litedoge.wallet.ai;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * What Dogee remembers between launches: his name, voice, style, how many lessons he has taught
 * and the current daily streak. Kept apart from the wallet's own storage.
 */
public final class DogeePrefs {

    private static final String FILE = "dogee";
    private static final String KEY_NAME = "name";
    private static final String KEY_STYLE = "style";
    private static final String KEY_VOICE_ON = "voice_on";
    private static final String KEY_VOICE_TAG = "voice_tag";
    private static final String KEY_LESSONS = "lessons";
    private static final String KEY_STREAK = "streak";
    private static final String KEY_LAST_DAY = "last_day";
    private static final String KEY_JOKES = "jokes";
    private static final String KEY_CONSENT = "voice_consent";
    private static final String KEY_SEEN = "seen_lessons";
    private static final String KEY_LAST_CATEGORY = "last_lesson_category";

    private final SharedPreferences prefs;
    private final SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);

    public DogeePrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public String name() {
        return prefs.getString(KEY_NAME, "Dogee");
    }

    public void setName(String value) {
        String name = value == null ? "" : value.trim();
        prefs.edit().putString(KEY_NAME, name.length() == 0 ? "Dogee" : name).apply();
    }

    public int style() {
        return prefs.getInt(KEY_STYLE, DogeePersona.SHIBE);
    }

    public void setStyle(int value) {
        prefs.edit().putInt(KEY_STYLE, value).apply();
    }

    public boolean voiceOn() {
        return prefs.getBoolean(KEY_VOICE_ON, true);
    }

    public void setVoiceOn(boolean value) {
        prefs.edit().putBoolean(KEY_VOICE_ON, value).apply();
    }

    public String voiceTag() {
        return prefs.getString(KEY_VOICE_TAG, "");
    }

    public void setVoiceTag(String tag) {
        prefs.edit().putString(KEY_VOICE_TAG, tag == null ? "" : tag).apply();
    }

    public boolean voiceConsentShown() {
        return prefs.getBoolean(KEY_CONSENT, false);
    }

    public void setVoiceConsentShown() {
        prefs.edit().putBoolean(KEY_CONSENT, true).apply();
    }

    public int lessons() {
        return prefs.getInt(KEY_LESSONS, 0);
    }

    public int streak() {
        return prefs.getInt(KEY_STREAK, 0);
    }

    public int jokes() {
        return prefs.getInt(KEY_JOKES, 0);
    }

    /**
     * Returns the next unseen lesson, preferring a different category from the last one. When
     * all 100 have been seen the deck resets and starts again.
     */
    public int nextLessonIndex() {
        int count = DogeeBanter.lessonCount();
        if (count <= 0) {
            return -1;
        }
        boolean[] seen = new boolean[count];
        String raw = prefs.getString(KEY_SEEN, "");
        if (raw.length() > 0) {
            String[] parts = raw.split(",");
            for (String part : parts) {
                try {
                    int value = Integer.parseInt(part.trim());
                    if (value >= 0 && value < count) {
                        seen[value] = true;
                    }
                } catch (NumberFormatException ignored) {
                    // A stale or hand-edited preference must not stop the next lesson.
                }
            }
        }
        boolean all = true;
        for (boolean value : seen) {
            if (!value) {
                all = false;
                break;
            }
        }
        if (all) {
            seen = new boolean[count];
        }
        int last = prefs.getInt(KEY_LAST_CATEGORY, -1);
        int index = DogeeLessonDeck.pick(seen, last);
        if (index < 0) {
            seen = new boolean[count];
            index = DogeeLessonDeck.pick(seen, last);
        }
        if (index < 0) {
            return -1;
        }
        seen[index] = true;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < seen.length; i++) {
            if (!seen[i]) {
                continue;
            }
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(i);
        }
        prefs.edit()
                .putString(KEY_SEEN, out.toString())
                .putInt(KEY_LAST_CATEGORY, DogeeBanter.categoryAt(index))
                .apply();
        return index;
    }

    public int seenLessonCount() {
        String raw = prefs.getString(KEY_SEEN, "");
        if (raw.length() == 0) {
            return 0;
        }
        int count = 0;
        for (String part : raw.split(",")) {
            if (part.trim().length() > 0) {
                count++;
            }
        }
        return Math.min(count, DogeeBanter.lessonCount());
    }

    /** Counts a joke, so the home card can show the running tally. */
    public void recordJoke() {
        prefs.edit().putInt(KEY_JOKES, jokes() + 1).apply();
    }

    /** Counts a lesson and advances the daily streak when the day changes. */
    public void recordLesson() {
        long now = System.currentTimeMillis();
        String today = day.format(new Date(now));
        String last = prefs.getString(KEY_LAST_DAY, "");
        int streak = 0;
        if (today.equals(last)) {
            streak = streak();
        } else if (yesterday().equals(last)) {
            streak = streak() + 1;
        } else {
            streak = 1;
        }
        prefs.edit()
                .putInt(KEY_LESSONS, lessons() + 1)
                .putInt(KEY_STREAK, streak)
                .putString(KEY_LAST_DAY, today)
                .apply();
    }

    private String yesterday() {
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_YEAR, -1);
        return day.format(calendar.getTime());
    }
}
