package info.litedoge.wallet.ai;

/**
 * Dogee's four moods. A style changes the greeting, the thinking line, how he tutors and how his
 * voice sounds; the wallet remembers the choice.
 */
public final class DogeePersona {

    public static final int SHIBE = 0;
    public static final int TUTOR = 1;
    public static final int COMIC = 2;
    public static final int ZEN = 3;

    private static final String[] NAMES = {"Shibe", "Tutor", "Comic", "Zen"};

    private static final String[] TUTOR_FLAVOUR = {
            " Be warm and playful, with the occasional gentle woof.",
            " Be patient and precise, like a kind teacher at a whiteboard.",
            " Slip in one light dog joke, but never at the learner's expense.",
            " Be calm and unhurried; one thought at a time."
    };

    private DogeePersona() {
    }

    public static String[] styleNames() {
        return NAMES.clone();
    }

    public static String styleName(int style) {
        return NAMES[clamp(style)];
    }

    public static String greeting(int style, String name) {
        String who = name == null || name.trim().length() == 0 ? "Dogee" : name.trim();
        switch (clamp(style)) {
            case TUTOR:
                return "Hello, I am " + who + ", LiteDoge's little Shiba. Shall we learn something"
                        + " small and useful today?";
            case COMIC:
                return "Woof! " + who + " here, the little Dogecoin with jokes and code. Ask me"
                        + " anything.";
            case ZEN:
                return "Breathe. Then ask. " + who + " is here, LiteDoge's little Shiba, and runs"
                        + " offline on this phone.";
            default:
                return "Woof! " + who + " here, LiteDoge's little Shiba. Ask me for code, crypto"
                        + " history, or tap Teach me.";
        }
    }

    public static String thinking(int style) {
        switch (clamp(style)) {
            case TUTOR:
                return "Let me think this through with you…";
            case COMIC:
                return "Cooking up something useful, and a little funny…";
            case ZEN:
                return "One calm step at a time…";
            default:
                return "Sniffing out an answer…";
        }
    }

    public static String tutorPrompt(int style, String name) {
        return tutorPrompt(style, name, DogeeLore.cardFor("general"));
    }

    /** The tiny core plus exactly one compact facts card, never the full guides. */
    public static String tutorPrompt(int style, String name, String card) {
        String who = name == null || name.trim().length() == 0 ? "Dogee" : name.trim();
        return DogeeLore.core(who) + TUTOR_FLAVOUR[clamp(style)]
                + "\n\nFACTS FOR THIS LESSON:\n"
                + (card == null || card.length() == 0 ? DogeeLore.cardFor("general") : card);
    }

    public static float pitch(int style) {
        switch (clamp(style)) {
            case TUTOR:
                return 1.0f;
            case COMIC:
                return 1.12f;
            case ZEN:
                return 0.92f;
            default:
                return 1.06f;
        }
    }

    public static float rate(int style) {
        switch (clamp(style)) {
            case TUTOR:
                return 0.92f;
            case COMIC:
                return 1.02f;
            case ZEN:
                return 0.9f;
            default:
                return 0.97f;
        }
    }

    private static int clamp(int style) {
        return style < 0 || style >= NAMES.length ? 0 : style;
    }
}
