import info.litedoge.wallet.ai.DogeeBanter;
import info.litedoge.wallet.ai.DogeeLore;
import info.litedoge.wallet.ai.DogeePersona;
import info.litedoge.wallet.ai.DogeeSpeech;

/** Headless checks for the pure-Java Dogee pieces; no Android classes are touched. */
public final class DogeeSpeechTest {

    private static int checks;

    public static void main(String[] args) {
        // Code and markdown are not read aloud.
        String answer = "Here is the fix:\n```java\nint x = 1;\n```\nThat sets x to one.";
        String spoken = DogeeSpeech.speakable(answer);
        check(spoken.indexOf("int x") < 0, "code must not be spoken: " + spoken);
        check(spoken.indexOf("code block") >= 0, "code should be summarised: " + spoken);
        check(spoken.indexOf("sets x to one") >= 0, "prose should survive: " + spoken);
        check(DogeeSpeech.speakable("```\nonly();\ncode();\n```").length() == 0,
                "a code-only answer should be silent");

        // Secrets never reach the voice.
        String key = "deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef";
        String redactedKey = DogeeSpeech.redact("key " + key);
        check(redactedKey.indexOf("deadbeef") < 0, "hex key must be hidden: " + redactedKey);
        check(redactedKey.contains("hidden"), "hex key needs a placeholder");

        String address = "LdP8Qox1VAhCzLJNqrr74YovaWYyNBUWvL";
        String redactedAddress = DogeeSpeech.redact("send to " + address);
        check(redactedAddress.indexOf(address) < 0, "address must be hidden: " + redactedAddress);

        String wif = "5Kb8kLf9zgWQnogidDA76MzPL6TsZZY36hWXMssSzNydYXYB9KF";
        String redactedWif = DogeeSpeech.redact("wif " + wif);
        check(redactedWif.indexOf(wif) < 0, "WIF key must be hidden: " + redactedWif);

        String seed = "abandon ability able about above absent absorb abstract absurd abuse access accident";
        String redactedSeed = DogeeSpeech.redact("seed:\n" + seed);
        check(redactedSeed.indexOf("abandon ability") < 0, "seed phrase must be hidden: " + redactedSeed);

        // Ordinary text and C# are untouched.
        check("Write a C# method.".equals(DogeeSpeech.redact("Write a C# method.")),
                "C# must survive redaction");
        check("This sentence is safe and short.".equals(
                DogeeSpeech.speakable("This sentence is safe and short.")),
                "plain text should survive unchanged");

        // His name is written Dogee and said Doe-Ghee.
        check(DogeeSpeech.speakable("Ask Dogee for help.").contains("Doe-Ghee"),
                "the name must be spoken Doe-Ghee");
        check(DogeeSpeech.speakable("dogee is here").contains("Doe-Ghee"),
                "the spoken name should ignore case");
        check("Doe-Ghee".equals(DogeeSpeech.pronounce("Dogee")), "pronounce the default name");
        check("Rex".equals(DogeeSpeech.pronounce("Rex")), "custom names stay as written");
        check(DogeeSpeech.speakable("Ask Dogee.").indexOf("Dogee") < 0,
                "the written name must not reach the voice");
        check("Ask Dogee.".equals(DogeeSpeech.display("Ask Dogee.")),
                "display keeps the written name");

        // The story and the wallet map are present and use the real screens.
        check(DogeeLore.STORY.contains("2015"), "the story starts in 2015");
        check(DogeeLore.STORY.toLowerCase().contains("little brother"),
                "the story names the little brother");
        check(DogeeLore.STORY.toLowerCase().contains("staking"),
                "the story explains staking");
        check(DogeeLore.PORTFOLIO.contains("LDOGE")
                && DogeeLore.PORTFOLIO.contains("watch address"),
                "the portfolio guide uses the real sections");
        check(DogeeLore.WATCH.contains("seven-day sparkline")
                && DogeeLore.WATCH.contains("Refresh watch balances"),
                "the watch guide uses the real controls");
        check(DogeeLore.brief().toLowerCase().contains("not financial advice"),
                "the tutor is told to disclaim");
        check(DogeePersona.tutorPrompt(0, "Dogee").contains("2015"),
                "every tutor prompt carries the LiteDoge history");

        // One hundred different lessons, with Bill's bot as a pillar of the community.
        String[] lessons = DogeeBanter.lessons();
        check(lessons.length == 100, "the lesson bank should have one hundred lessons");
        java.util.HashSet<String> unique = new java.util.HashSet<String>();
        for (int i = 0; i < lessons.length; i++) {
            unique.add(lessons[i]);
        }
        check(unique.size() == 100, "every lesson should be different");
        boolean billLesson = false;
        for (int i = 0; i < lessons.length; i++) {
            if (lessons[i].contains("Bill's bot")) {
                billLesson = true;
            }
        }
        check(billLesson, "Bill's bot should be in the lesson bank");
        check(DogeeLore.STORY.contains("Bill's bot")
                && DogeeLore.STORY.contains("salvation"),
                "the story should credit Bill's bot");
        check(DogeeLore.BOT.contains("custodial")
                && DogeeLore.BOT.contains(".secret set"),
                "the bot guide should keep the safety facts");
        check(DogeeLore.CREATOR.contains("Shawn Macgregor")
                && DogeeLore.CREATOR.contains("Vash"),
                "the creator should be named");
        check(DogeeLore.STORY.contains("Shawn Macgregor")
                && DogeeLore.STORY.contains("Vash"),
                "the story should name the creator");
        check(DogeeLore.brief().contains("Shawn Macgregor"),
                "every tutor prompt should know the creator");
        boolean creatorLesson = false;
        for (int i = 0; i < lessons.length; i++) {
            if (lessons[i].contains("Shawn Macgregor")) {
                creatorLesson = true;
            }
        }
        check(creatorLesson, "the creator should have a lesson");

        // Question detection.
        check(DogeeSpeech.looksLikeQuestion("How do I sort a list?"), "question mark");
        check(DogeeSpeech.looksLikeQuestion("explain this stack trace"), "explain starter");
        check(!DogeeSpeech.looksLikeQuestion("fix this code"), "commands are not questions");
        check(!DogeeSpeech.looksLikeQuestion(""), "empty input is not a question");

        // Banter and personas are usable.
        check(DogeeBanter.joke().length() > 10, "joke must have content");
        String lesson = DogeeBanter.lesson().toLowerCase();
        check(lesson.contains("teach me") || lesson.contains("tell me")
                        || lesson.contains("explain") || lesson.contains("walk me")
                        || lesson.contains("show me"),
                "lesson should read as an assignment");
        for (int style = 0; style < DogeePersona.styleNames().length; style++) {
            check(DogeePersona.greeting(style, "Rex").contains("Rex"),
                    "greeting should use the remembered name");
            check(DogeePersona.tutorPrompt(style, "Rex").contains("choose one of three"),
                    "every tutor style must offer a choice");
        }

        System.out.println("DOGEE SPEECH OK (" + checks + " checks)");
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            throw new AssertionError(what);
        }
    }
}
