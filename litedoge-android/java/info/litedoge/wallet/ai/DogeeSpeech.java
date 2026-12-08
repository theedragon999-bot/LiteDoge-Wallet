package info.litedoge.wallet.ai;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Turns a model answer into something safe and pleasant to say out loud.
 *
 * <p>This is the last line of defence for a wallet app: people paste code, logs and sometimes keys
 * into the prompt, and a spoken answer must never read a private key, a seed phrase or a full
 * address aloud. Everything here is pure Java so the self-tests can cover it without a device.
 */
public final class DogeeSpeech {

    private static final int MAX_SPOKEN = 300;

    /** Written "Dogee", said "Doe-Ghee". The hyphen and the ghee spelling force the hard G. */
    private static final String SPOKEN_NAME = "Doe-Ghee";
    private static final Pattern NAME_WORD =
            Pattern.compile("\\bDogee\\b", Pattern.CASE_INSENSITIVE);
    /** "Macgregor" read as Mac-Greg-or; the hyphens make the TTS land on the right syllables. */
    private static final Pattern CREATOR_WORD =
            Pattern.compile("\\bMacgregor\\b", Pattern.CASE_INSENSITIVE);
    private static final String SPOKEN_CREATOR = "Mac-Greg-or";

    /** A line made only of 12–24 short words, which is what a recovery phrase looks like. */
    private static final Pattern SEED_LINE =
            Pattern.compile("(?m)^\\s*(?:[a-z]{3,8}\\s+){11,23}[a-z]{3,8}\\s*$");
    private static final Pattern SECRET_LABEL =
            Pattern.compile("(?i)(private key|secret key|seed phrase|mnemonic|recovery phrase)"
                    + "\\s*[:=]?\\s*\\S+");
    private static final Pattern WIF_KEY =
            Pattern.compile("\\b[5KL][1-9A-HJ-NP-Za-km-z]{50,51}\\b");
    private static final Pattern HEX_SECRET =
            Pattern.compile("\\b(?:0x)?[0-9a-fA-F]{32,}\\b");
    private static final Pattern BASE58_ADDRESS =
            Pattern.compile("\\b[1-9A-HJ-NP-Za-km-z]{26,35}\\b");

    private DogeeSpeech() {
    }

    /**
     * Cleans an answer for speech: drops fenced and inline code, strips markdown, hides secrets,
     * collapses whitespace, caps the length and replaces the written name with its sound.
     */
    public static String speakable(String text) {
        String spoken = NAME_WORD.matcher(clean(text)).replaceAll(SPOKEN_NAME);
        return CREATOR_WORD.matcher(spoken).replaceAll(SPOKEN_CREATOR);
    }

    /** The same cleaning for the screen and sharing, but keeps the written name as Dogee. */
    public static String display(String text) {
        return clean(text);
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        String spoken = text.replaceAll("(?s)```.*?```", " code block. ");
        spoken = spoken.replace("`", "");
        // Remove line-leading markdown markers, but leave C# and similar names alone.
        spoken = spoken.replaceAll("(?m)^[#>*_\\-\\s]+", " ");
        spoken = spoken.replaceAll("[*_]", "");
        spoken = redact(spoken);
        spoken = spoken.replaceAll("\\s+", " ").trim();
        if (spoken.length() == 0 || spoken.equalsIgnoreCase("code block.")) {
            return "";
        }
        if (spoken.length() > MAX_SPOKEN) {
            int cut = spoken.lastIndexOf(". ", MAX_SPOKEN);
            spoken = (cut > 80 ? spoken.substring(0, cut + 1) : spoken.substring(0, MAX_SPOKEN))
                    + "\u2026";
        }
        return spoken;
    }

    /** How a name should be said: the default Dogee becomes Doe-Ghee, custom names stay as written. */
    public static String pronounce(String name) {
        if (name == null || name.trim().length() == 0
                || name.trim().equalsIgnoreCase("Dogee")) {
            return SPOKEN_NAME;
        }
        return name.trim();
    }

    /** Replaces anything that looks like a key, seed phrase or address with a spoken placeholder. */
    public static String redact(String text) {
        if (text == null) {
            return "";
        }
        String safe = SEED_LINE.matcher(text).replaceAll("[seed phrase hidden]");
        safe = SECRET_LABEL.matcher(safe).replaceAll("$1 [hidden]");
        safe = WIF_KEY.matcher(safe).replaceAll("[private key hidden]");
        safe = HEX_SECRET.matcher(safe).replaceAll("[key or hash hidden]");
        safe = BASE58_ADDRESS.matcher(safe).replaceAll("[address hidden]");
        return safe;
    }

    /** True when the request reads like a question, which is when Dogee answers out loud. */
    public static boolean looksLikeQuestion(String input) {
        if (input == null) {
            return false;
        }
        String text = input.trim().toLowerCase(Locale.US);
        if (text.length() == 0) {
            return false;
        }
        if (text.indexOf('?') >= 0) {
            return true;
        }
        String[] starters = {"what", "why", "how", "who", "when", "where", "which",
                "explain", "teach", "can you", "could you", "is ", "are ", "does ", "do "};
        for (int i = 0; i < starters.length; i++) {
            if (text.startsWith(starters[i])) {
                return true;
            }
        }
        return false;
    }
}
