package info.litedoge.wallet.ai;

import java.util.Random;

/**
 * Picks a lesson the learner has not seen, preferring a different category from the last one.
 * The deck is just the 100-lesson bank; the caller stores the seen flags and clears them when
 * every lesson has been shown.
 */
public final class DogeeLessonDeck {

    private DogeeLessonDeck() {
    }

    /**
     * Returns an unseen lesson index, preferring {@code lastCategory}, or -1 when every lesson
     * has been seen. The caller resets the deck and tries again after -1.
     */
    public static int pick(boolean[] seen, int lastCategory) {
        return pick(seen, lastCategory, new Random());
    }

    public static int pick(boolean[] seen, int lastCategory, Random random) {
        if (seen == null || random == null) {
            return -1;
        }
        int total = Math.min(seen.length, DogeeBanter.lessonCount());
        if (total <= 0) {
            return -1;
        }
        int preferred = 0;
        int any = 0;
        for (int i = 0; i < total; i++) {
            if (seen[i]) {
                continue;
            }
            any++;
            if (lastCategory < 0 || DogeeBanter.categoryAt(i) != lastCategory) {
                preferred++;
            }
        }
        if (any == 0) {
            return -1;
        }
        int target = preferred > 0 ? preferred : any;
        int wanted = random.nextInt(target);
        for (int i = 0; i < total; i++) {
            if (seen[i]) {
                continue;
            }
            boolean counts = preferred == 0
                    || lastCategory < 0
                    || DogeeBanter.categoryAt(i) != lastCategory;
            if (counts) {
                if (wanted == 0) {
                    return i;
                }
                wanted--;
            }
        }
        // The loop above always returns when target > 0; this is a defensive fallback.
        for (int i = 0; i < total; i++) {
            if (!seen[i]) {
                return i;
            }
        }
        return -1;
    }
}
