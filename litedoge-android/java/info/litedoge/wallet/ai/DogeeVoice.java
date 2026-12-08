package info.litedoge.wallet.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dogee's voice. Wraps the platform text-to-speech engine, lists the English voices the phone
 * offers (Australian first), and lets the caller pick one and tune pitch and speed per style.
 *
 * <p>The engine loads asynchronously, so the first line is held until it is ready. Nothing here
 * needs a permission; a network voice only needs whatever the installed TTS engine needs.
 *
 * <p>The engine is created on the next main-thread turn rather than inside the constructor:
 * some engines call {@link #onInit(int)} immediately, before the field has been assigned, which
 * would leave the voice permanently "not ready".
 */
public final class DogeeVoice implements TextToSpeech.OnInitListener {

    /** Lets the avatar open and close its mouth in step with the spoken line. */
    public interface Listener {
        void onTalking(boolean talking);
    }

    /** One pickable voice, or a locale fallback when the engine cannot enumerate voices. */
    public static final class Choice {
        public final String tag;
        public final String label;

        Choice(String tag, String label) {
            this.tag = tag;
            this.label = label;
        }
    }

    private static final String LOCALE_PREFIX = "locale:";

    private final Map<String, Voice> voices = new LinkedHashMap<String, Voice>();
    private final List<Choice> choices = new ArrayList<Choice>();
    private TextToSpeech engine;
    private boolean ready;
    private boolean released;
    private String pending;
    private String currentTag = "";
    private String preferredTag = "";
    private String currentUtterance = "";
    private int utterance;
    private Listener listener;
    private float pitch = 1.06f;
    private float rate = 0.97f;

    public DogeeVoice(Context context) {
        final Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() {
                if (released) {
                    return;
                }
                try {
                    engine = new TextToSpeech(app, DogeeVoice.this);
                } catch (RuntimeException e) {
                    engine = null;
                    ready = false;
                }
            }
        });
    }

    public void setListener(Listener value) {
        listener = value;
    }

    private void notifyTalking(boolean talking) {
        if (listener != null) {
            listener.onTalking(talking);
        }
    }

    @Override
    public void onInit(int status) {
        TextToSpeech tts = engine;
        if (tts == null || released) {
            return;
        }
        if (status != TextToSpeech.SUCCESS) {
            return;
        }
        // A broken or half-installed engine must degrade to "not ready", never crash the wallet.
        try {
            int language = tts.setLanguage(Locale.US);
            if (language == TextToSpeech.LANG_MISSING_DATA
                    || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {
                    if (isCurrent(utteranceId)) {
                        notifyTalking(true);
                    }
                }

                @Override
                public void onDone(String utteranceId) {
                    if (isCurrent(utteranceId)) {
                        currentUtterance = "";
                        notifyTalking(false);
                    }
                }

                @Override
                public void onError(String utteranceId) {
                    if (isCurrent(utteranceId)) {
                        currentUtterance = "";
                        notifyTalking(false);
                    }
                }

                @Override
                public void onStop(String utteranceId, boolean interrupted) {
                    // The stop for the line being replaced arrives after the new one has started
                    // on some engines; only the current id may close the mouth.
                    if (isCurrent(utteranceId)) {
                        currentUtterance = "";
                        notifyTalking(false);
                    }
                }
            });
            tts.setPitch(pitch);
            tts.setSpeechRate(rate);
            buildChoices(tts);
            ready = true;
            if (preferredTag.length() > 0) {
                applyChoice(preferredTag);
            }
            if (pending != null) {
                String text = pending;
                pending = null;
                speak(text);
            }
        } catch (RuntimeException e) {
            ready = false;
        }
    }

    private boolean isCurrent(String utteranceId) {
        return utteranceId != null && utteranceId.equals(currentUtterance);
    }

    /** Lists every English voice, Australian first, then British, American and the rest. */
    private void buildChoices(TextToSpeech tts) {
        choices.clear();
        voices.clear();
        try {
            for (Voice voice : tts.getVoices()) {
                if (voice == null) {
                    continue;
                }
                Locale locale = voice.getLocale();
                String name = voice.getName();
                if (locale == null || name == null || name.length() == 0
                        || !"en".equals(locale.getLanguage())) {
                    continue;
                }
                voices.put(name, voice);
                choices.add(new Choice(name, labelFor(voice, locale)));
            }
        } catch (RuntimeException ignored) {
            // Some engines throw from getVoices(); the locale fallbacks below still work.
        }
        Collections.sort(choices, new Comparator<Choice>() {
            public int compare(Choice a, Choice b) {
                return rank(a.tag).compareTo(rank(b.tag));
            }
        });
        if (choices.isEmpty()) {
            choices.add(new Choice(LOCALE_PREFIX + "en-AU", "English (Australia) · system voice"));
            choices.add(new Choice(LOCALE_PREFIX + "en-GB", "English (United Kingdom) · system voice"));
            choices.add(new Choice(LOCALE_PREFIX + "en-US", "English (United States) · system voice"));
        }
    }

    private static String labelFor(Voice voice, Locale locale) {
        String country = locale.getCountry();
        String where;
        if ("AU".equals(country)) {
            where = "English (Australia)";
        } else if ("GB".equals(country)) {
            where = "English (United Kingdom)";
        } else if ("US".equals(country)) {
            where = "English (United States)";
        } else if (country.length() > 0) {
            where = "English (" + country + ")";
        } else {
            where = "English";
        }
        return where + " · " + voice.getName()
                + (voice.isNetworkConnectionRequired() ? " · network" : " · offline");
    }

    private static String rank(String tag) {
        String lower = tag.toLowerCase(Locale.US);
        if (lower.contains("-au")) {
            return "0" + lower;
        }
        if (lower.contains("-gb")) {
            return "1" + lower;
        }
        if (lower.contains("-us")) {
            return "2" + lower;
        }
        return "3" + lower;
    }

    public List<Choice> choices() {
        return choices;
    }

    /** Applies a saved choice after the engine is ready; true when it took. */
    public boolean applyChoice(String tag) {
        if (tag == null || tag.length() == 0) {
            return false;
        }
        preferredTag = tag;
        if (engine == null || !ready) {
            return false;
        }
        if (tag.startsWith(LOCALE_PREFIX)) {
            Locale locale = Locale.forLanguageTag(tag.substring(LOCALE_PREFIX.length()));
            int result = engine.setLanguage(locale);
            if (result == TextToSpeech.LANG_MISSING_DATA
                    || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                return false;
            }
            currentTag = tag;
            return true;
        }
        Voice voice = voices.get(tag);
        if (voice == null) {
            return false;
        }
        try {
            if (engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                return false;
            }
        } catch (RuntimeException e) {
            return false;
        }
        currentTag = tag;
        return true;
    }

    public String currentTag() {
        return currentTag;
    }

    public int currentIndex() {
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).tag.equals(currentTag)) {
                return i;
            }
        }
        return -1;
    }

    /** What the self-check and the Voice dialog can show for the voice in use now. */
    public String currentLabel() {
        int index = currentIndex();
        if (index >= 0) {
            return choices.get(index).label;
        }
        if (currentTag.startsWith(LOCALE_PREFIX)) {
            return "English (" + currentTag.substring(LOCALE_PREFIX.length()) + ")";
        }
        return currentTag.length() == 0 ? "System default" : currentTag;
    }

    public void setDelivery(float newPitch, float newRate) {
        pitch = newPitch;
        rate = newRate;
        if (engine != null && ready) {
            try {
                engine.setPitch(pitch);
                engine.setSpeechRate(rate);
            } catch (RuntimeException ignored) {
            }
        }
    }

    public String engineName() {
        if (engine == null) {
            return "";
        }
        try {
            String name = engine.getDefaultEngine();
            return name == null ? "" : name;
        } catch (RuntimeException e) {
            return "";
        }
    }

    public boolean isReady() {
        return ready;
    }

    /** Replaces whatever is being said with this line. */
    public void speak(String text) {
        if (text == null || text.trim().length() == 0) {
            return;
        }
        if (!ready || engine == null) {
            pending = text;
            return;
        }
        String id = "dogee-" + (++utterance);
        currentUtterance = id;
        try {
            engine.stop();
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
                currentUtterance = "";
                notifyTalking(false);
            }
        } catch (RuntimeException e) {
            currentUtterance = "";
            notifyTalking(false);
        }
    }

    public void stop() {
        pending = null;
        currentUtterance = "";
        if (engine != null) {
            try {
                engine.stop();
            } catch (RuntimeException ignored) {
            }
        }
        notifyTalking(false);
    }

    public void release() {
        released = true;
        pending = null;
        ready = false;
        currentUtterance = "";
        if (engine != null) {
            try {
                engine.stop();
                engine.shutdown();
            } catch (RuntimeException ignored) {
            }
            engine = null;
        }
        notifyTalking(false);
    }
}
