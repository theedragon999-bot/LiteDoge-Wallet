package info.litedoge.wallet.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Runs the bundled DeepSeek Coder 1.3B model through the arm64 llama.cpp JNI library.
 *
 * <p>There is exactly one engine per process: {@link #acquire()} hands out the shared instance
 * and counts its users, so an activity that is recreated does not load a second copy of the
 * model, and the native backend is only freed when nobody is using it and no generation is in
 * flight.
 *
 * <p>Loading the model takes a few seconds and about a gigabyte of native memory. Generation
 * streams text to a {@link TokenSink} on the calling thread, one piece at a time, and a sink
 * that returns false stops the loop. The conversation stays in the native context until
 * {@link #resetContext()} is called, so a follow-up can build on the previous answer.
 */
public final class DeepSeekEngine {

    /** Receives generated text a piece at a time. Return false to stop generation. */
    public interface TokenSink {
        boolean onToken(String piece);
    }

    private static final Object LOCK = new Object();

    private static DeepSeekEngine shared;
    private static int users;
    private static boolean freeWhenIdle;
    private static boolean libraryLoaded;
    private static String loadError = "";
    /** Completed generations in the current context, so a rotation keeps the conversation. */
    private static int turns;

    private long handle;
    private boolean generating;
    private volatile boolean cancelRequested;

    private DeepSeekEngine() {
    }

    /**
     * Returns the single engine for this process and registers one user. Every acquire must be
     * paired with a {@link #release(DeepSeekEngine)}.
     */
    public static DeepSeekEngine acquire() {
        synchronized (LOCK) {
            if (shared == null) {
                shared = new DeepSeekEngine();
            }
            users++;
            freeWhenIdle = false;
            return shared;
        }
    }

    /**
     * Drops one user. The native model is freed when the last user leaves, unless a generation
     * is still running, in which case it is freed when that generation finishes.
     */
    public static void release(DeepSeekEngine engine) {
        if (engine == null) {
            return;
        }
        synchronized (LOCK) {
            if (engine != shared) {
                return;
            }
            if (users > 0) {
                users--;
            }
            if (users == 0) {
                if (engine.generating) {
                    // A run started by the screen that just went away is still inside llama.cpp;
                    // it frees the model itself when it returns.
                    freeWhenIdle = true;
                } else {
                    engine.trimLocked();
                }
            }
        }
    }

    public boolean isLoaded() {
        synchronized (LOCK) {
            return handle != 0;
        }
    }

    public boolean isGenerating() {
        synchronized (LOCK) {
            return generating;
        }
    }

    public void load(String modelPath, int threads) throws IOException {
        synchronized (LOCK) {
            if (handle != 0) {
                return;
            }
            if (!loadLibraryLocked()) {
                throw new IOException(loadError);
            }
            handle = nativeLoad(modelPath, threads);
            if (handle == 0) {
                throw new IOException("The model could not be loaded.");
            }
            cancelRequested = false;
            turns = 0;
        }
    }

    /**
     * Asks the running generation, if any, to stop after the current token. Safe to call from the
     * UI thread while another thread is inside {@link #generate}.
     */
    public void cancel() {
        cancelRequested = true;
    }

    /**
     * Frees the native model when nothing is running, or as soon as the running generation ends.
     * The copied GGUF is untouched, so the next run reloads it from disk.
     */
    public void trim() {
        synchronized (LOCK) {
            if (generating) {
                freeWhenIdle = true;
            } else {
                trimLocked();
            }
        }
    }

    /** Drops the conversation, so the next generation starts from a clean context. */
    public void resetContext() {
        synchronized (LOCK) {
            turns = 0;
            if (handle != 0) {
                nativeReset(handle);
            }
        }
    }

    /** Answers produced in the current context; 0 means the next run starts a new chat. */
    public int turnCount() {
        synchronized (LOCK) {
            return turns;
        }
    }

    /**
     * Answers the instruction. Returns true when the model finished on its own, false when the
     * sink stopped it. {@code reset} clears the conversation first.
     */
    public boolean generate(String prompt, int maxTokens, boolean reset, TokenSink sink)
            throws IOException {
        return run(prompt, maxTokens, reset, false, sink);
    }

    /**
     * Fills in the code that follows {@code prefix} using the model's fill-in-the-middle tokens,
     * so it completes code instead of answering an instruction.
     */
    public boolean fim(String prefix, int maxTokens, boolean reset, TokenSink sink)
            throws IOException {
        return run(prefix, maxTokens, reset, true, sink);
    }

    private boolean run(String text, int maxTokens, boolean reset, boolean fillInMiddle,
                        TokenSink sink) throws IOException {
        final long current;
        synchronized (LOCK) {
            if (generating) {
                throw new IOException("The model is already writing. Stop that run first.");
            }
            if (handle == 0) {
                throw new IOException("The model is not loaded.");
            }
            generating = true;
            cancelRequested = false;
            current = handle;
        }
        final Utf8Sink utf8 = new Utf8Sink(new TokenSink() {
            public boolean onToken(String piece) {
                // Stop is also honoured for a run whose screen was recreated by a rotation.
                return !cancelRequested && sink.onToken(piece);
            }
        });
        try {
            boolean finished = fillInMiddle
                    ? nativeFim(current, text, maxTokens, reset, utf8)
                    : nativeGenerate(current, text, maxTokens, reset, utf8);
            synchronized (LOCK) {
                turns++;
            }
            return finished;
        } finally {
            synchronized (LOCK) {
                generating = false;
                if (freeWhenIdle) {
                    trimLocked();
                }
            }
        }
    }

    private static boolean loadLibraryLocked() {
        if (libraryLoaded) {
            return true;
        }
        try {
            System.loadLibrary("deepseek");
            libraryLoaded = true;
            return true;
        } catch (UnsatisfiedLinkError e) {
            loadError = e.getMessage() == null ? "No arm64 native library in this build." : e.getMessage();
            return false;
        }
    }

    private void trimLocked() {
        freeWhenIdle = false;
        if (handle != 0) {
            nativeFree(handle);
            handle = 0;
        }
    }

    /**
     * The JNI side hands back raw token bytes. A byte-level tokenizer can split a UTF-8 sequence
     * across two pieces, so the tail of each piece is carried over until the sequence is complete
     * before any text reaches the caller.
     */
    private static final class Utf8Sink {
        private final TokenSink target;
        private byte[] carry = new byte[0];

        Utf8Sink(TokenSink target) {
            this.target = target;
        }

        public boolean onToken(byte[] piece) {
            if (piece == null || piece.length == 0) {
                return true;
            }
            byte[] data;
            if (carry.length == 0) {
                data = piece;
            } else {
                data = new byte[carry.length + piece.length];
                System.arraycopy(carry, 0, data, 0, carry.length);
                System.arraycopy(piece, 0, data, carry.length, piece.length);
            }
            int end = completeLength(data);
            if (end == 0) {
                carry = data;
                return true;
            }
            String text = new String(data, 0, end, StandardCharsets.UTF_8);
            carry = end == data.length ? new byte[0] : Arrays.copyOfRange(data, end, data.length);
            return text.length() == 0 || target.onToken(text);
        }

        /** Length of the largest prefix that ends on a full UTF-8 sequence. */
        private static int completeLength(byte[] data) {
            int i = data.length;
            int seen = 0;
            while (i > 0 && seen < 4) {
                int b = data[i - 1] & 0xFF;
                if ((b & 0xC0) != 0x80) {
                    int need;
                    if (b < 0x80) {
                        need = 1;
                    } else if ((b & 0xE0) == 0xC0) {
                        need = 2;
                    } else if ((b & 0xF0) == 0xE0) {
                        need = 3;
                    } else if ((b & 0xF8) == 0xF0) {
                        need = 4;
                    } else {
                        need = 1;
                    }
                    return seen + 1 >= need ? data.length : i - 1;
                }
                seen++;
                i--;
            }
            return data.length;
        }
    }

    private static native long nativeLoad(String path, int threads);

    private static native boolean nativeGenerate(long handle, String prompt, int maxTokens,
                                                 boolean reset, Utf8Sink sink);

    private static native boolean nativeFim(long handle, String prefix, int maxTokens,
                                            boolean reset, Utf8Sink sink);

    private static native void nativeReset(long handle);

    private static native void nativeFree(long handle);
}
