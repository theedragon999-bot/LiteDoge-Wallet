import info.litedoge.wallet.ai.DeepSeekEngine;

/** Host smoke test; not part of the APK. See jni/README.md for the command. */
public final class DeepSeekHostTest {
    public static void main(String[] args) throws Exception {
        // The library is found through -Djava.library.path so the same load path as the app is
        // exercised; args[0] is the GGUF file.
        DeepSeekEngine engine = DeepSeekEngine.acquire();
        try {
            engine.load(args[0], 4);

            final StringBuilder first = new StringBuilder();
            boolean firstDone = engine.generate("Write a Java hello world program.", 48, true,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            first.append(piece);
                            return true;
                        }
                    });
            System.out.println("OUTPUT_START");
            System.out.println(first);
            System.out.println("OUTPUT_END");
            if (!firstDone || first.length() == 0) {
                throw new IllegalStateException("blocking generate returned nothing");
            }

            final int[] seen = {0};
            boolean stopped = engine.generate("Count from one to one hundred.", 128, true,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            seen[0]++;
                            return seen[0] < 5;
                        }
                    });
            System.out.println("CANCEL_PIECES=" + seen[0]);
            System.out.println("CANCEL_COMPLETE=" + stopped);
            if (stopped || seen[0] != 5) {
                throw new IllegalStateException("the sink could not stop generation");
            }

            // engine.cancel() must also end a run whose screen has gone away.
            final DeepSeekEngine self = engine;
            final int[] cancelled = {0};
            boolean cancelDone = engine.generate("Count from one to fifty.", 96, true,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            cancelled[0]++;
                            if (cancelled[0] == 3) {
                                self.cancel();
                            }
                            return true;
                        }
                    });
            System.out.println("ENGINE_CANCEL_PIECES=" + cancelled[0]);
            System.out.println("ENGINE_CANCEL_COMPLETE=" + cancelDone);
            if (cancelDone || cancelled[0] != 3) {
                throw new IllegalStateException("engine.cancel did not stop generation");
            }

            final StringBuilder fim = new StringBuilder();
            boolean fimDone = engine.fim(
                    "public class Hello {\n"
                            + "    public static void main(String[] args) {\n        ",
                    48, true,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            fim.append(piece);
                            return true;
                        }
                    });
            System.out.println("FIM_COMPLETE=" + fimDone);
            System.out.println("FIM_START");
            System.out.println(fim);
            System.out.println("FIM_END");
            if (fim.length() == 0) {
                throw new IllegalStateException("fill-in-the-middle returned nothing");
            }
            if (fim.indexOf("\uFF3Cfim\u2581end\uFF3C") >= 0) {
                throw new IllegalStateException("fill-in-the-middle ran past its end sentinel");
            }

            // Two turns in one context: the second call must not clear the first.
            engine.resetContext();
            if (engine.turnCount() != 0) {
                throw new IllegalStateException("resetContext did not clear the turn count");
            }
            engine.generate("Write a Java method that adds two ints.", 32, true,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            return true;
                        }
                    });
            engine.generate("Now add a Javadoc comment to it.", 32, false,
                    new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            return true;
                        }
                    });
            System.out.println("TURNS=" + engine.turnCount());
            if (engine.turnCount() != 2) {
                throw new IllegalStateException("multi-turn context did not advance");
            }
            engine.resetContext();
            if (engine.turnCount() != 0) {
                throw new IllegalStateException("resetContext did not clear the turn count");
            }
            System.out.println("PASS DeepSeekHostTest");
        } finally {
            DeepSeekEngine.release(engine);
        }
    }
}
