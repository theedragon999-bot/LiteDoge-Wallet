package info.litedoge.wallet.table;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * The small physical answer a table gives to a tap. Haptics are on by default; tones are opt-in.
 * Feedback is deliberately short and quiet so it confirms a card without becoming a soundtrack.
 */
public final class TableFeedback {

    private static ToneGenerator tones;

    private TableFeedback() {
    }

    public static void tap(View view) {
        if (view == null) {
            return;
        }
        Context c = view.getContext();
        if (TablePrefs.haptics(c)) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
        if (TablePrefs.sound(c)) {
            play(ToneGenerator.TONE_PROP_BEEP, 28);
        }
    }

    /** A firmer answer for a settled hand or a won table. */
    public static void confirm(View view) {
        if (view == null) {
            return;
        }
        Context c = view.getContext();
        if (TablePrefs.haptics(c)) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
        if (TablePrefs.sound(c)) {
            play(ToneGenerator.TONE_PROP_ACK, 90);
        }
    }

    /** A soft refusal for a move the table cannot accept. */
    public static void reject(View view) {
        if (view == null) {
            return;
        }
        Context c = view.getContext();
        if (TablePrefs.haptics(c)) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
        if (TablePrefs.sound(c)) {
            play(ToneGenerator.TONE_PROP_NACK, 70);
        }
    }

    private static synchronized void play(int tone, int durationMs) {
        try {
            if (tones == null) {
                tones = new ToneGenerator(AudioManager.STREAM_MUSIC, 28);
            }
            tones.startTone(tone, durationMs);
        } catch (RuntimeException ignored) {
            // A device without a tone generator simply stays quiet.
        }
    }

    public static synchronized void release() {
        if (tones != null) {
            try {
                tones.release();
            } catch (RuntimeException ignored) {
                // Nothing to do.
            }
            tones = null;
        }
    }
}
