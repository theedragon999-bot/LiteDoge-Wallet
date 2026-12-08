# DeepSeek Coder native engine

`deepseek_jni.cpp` wraps llama.cpp for one bundled model. The Java side is
`java/info/litedoge/wallet/ai/DeepSeekEngine.java`; the wallet calls it from the DeepSeek page.

## Model

- File: `assets/models/deepseek-coder-1.3b-instruct.Q4_K_M.gguf`
- Size: 873,582,624 bytes
- SHA-256: `04cebb6fafa40ae628cf6bfeb76032ec792852f54020c559ad0a56b9f2839118`
- Source: <https://huggingface.co/TheBloke/deepseek-coder-1.3b-instruct-GGUF/resolve/main/deepseek-coder-1.3b-instruct.Q4_K_M.gguf>
- Licence: DeepSeek Model Licence; see `assets/models/LICENSE-MODEL` and `MODEL-CARD.md`.
  The llama.cpp runtime is MIT; see `assets/models/LICENSE-CODE`.

The GGUF is gitignored (it is 834 MB). Download it to the path above before building. The APK
`build.sh` packages the whole `assets/models/` directory and `lib/arm64-v8a/libdeepseek.so`.

## Runtime

- llama.cpp commit `aa16847d7c49c1094d076dc8e1cdd2413b485a98` (the batch API this wrapper uses).
- Single `libdeepseek.so`, statically linked C++ runtime (`c++_static`), arm64-v8a, API 21.
- 2048-token context, 512 ubatch, temperature 0.2, top-k 40, top-p 0.95, 192 new tokens max.
- Prompt template: `### Instruction:\n{prompt}\n### Response:\n`.
- `nativeGenerate(handle, prompt, maxTokens, reset, sink)` streams each decoded piece to
  `TokenSink.onToken(byte[])` on the calling thread and returns true when the model finished on
  its own, false when the sink returned false (the Stop button). The Java side joins split UTF-8
  sequences before showing text. `reset` starts a new conversation; false appends the new
  instruction to the tokens already in the context, which is how follow-ups and Continue work.
  Temperature is fixed at 0.2.
- `nativeFim(handle, prefix, maxTokens, reset, sink)` is true fill-in-the-middle. It tokenises the
  code before the cursor, then builds `[BOS] fim_pre prefix fim_mid` from the vocabulary's own
  token ids (text spelling is not used: this GGUF does not parse it), samples at 0.1, and stops
  at the FIM end token.
- `nativeReset` clears the context and the turn count; `nativeFree` frees the model.
- `DeepSeekEngine` is a process-wide singleton with a user count. An activity acquires it once
  and releases it in `onDestroy`; the native model is freed only when no generation is running,
  so a rotation cannot load a second copy or free the backend under a live generation.

## Host build and test

```bash
export JAVA_HOME="$HOME/android-tools/jdk"
cmake -S jni -B /tmp/ds-host -G Ninja \
  -DLLAMA_DIR=/tmp/llama.cpp -DCMAKE_BUILD_TYPE=Release
cmake --build /tmp/ds-host --target deepseek -j 4

javac -d /tmp/ds-host-java \
  java/info/litedoge/wallet/ai/DeepSeekEngine.java jni/DeepSeekHostTest.java
java -Djava.library.path=/tmp/ds-host -cp /tmp/ds-host-java DeepSeekHostTest \
  assets/models/deepseek-coder-1.3b-instruct.Q4_K_M.gguf
```

The test loads the model through `System.loadLibrary` (the same path the app uses), generates a
blocking answer, streams a second one, checks that a sink returning false stops generation,
completes Java code through fill-in-the-middle, and runs two generations in one context.

## Android build

```bash
export JAVA_HOME="$HOME/android-tools/jdk"
NDK="$HOME/android-tools/sdk/ndk/28.2.13676358"
cmake -S jni -B /tmp/ds-android -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-21 -DANDROID_STL=c++_static \
  -DLLAMA_DIR=/tmp/llama.cpp -DCMAKE_BUILD_TYPE=Release
cmake --build /tmp/ds-android --target deepseek -j 4

"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" \
  --strip-unneeded /tmp/ds-android/libdeepseek.so
mkdir -p lib/arm64-v8a
cp /tmp/ds-android/libdeepseek.so lib/arm64-v8a/
```

Bionic at API 21 has `madvise()` but not POSIX `posix_madvise()`; `CMakeLists.txt` maps the
POSIX names to the bionic ones for Android builds. The stripped arm64 library is 6,996,984 bytes
(sha256 `a01e16103c17a97d8f7e62030145065a7e12982dd4658eb407267f30cdaaacc6`), needs only `libc`,
`libm`, `libdl` and `liblog`, and keeps 16 KB `LOAD` alignment for Android 15+ devices.
