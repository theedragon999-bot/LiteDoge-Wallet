# Archive manifest

Captured **2026-12-08** from the Freebuff workspace for the LiteDoge Android / LiteDoge Pay
session. This repository is the readable, cloneable part of the archive; the three large signed
artifacts live in the `android-v3.14.0.0` release.

## What is included

| Path | Notes |
|---|---|
| `litedoge-android/` | Wallet source, resources, `selftest/`, `store/`, `screenshots/`, `shots/`, native `lib/`, `libs/` |
| `litedoge-pay/` | Pay starter, `HANDOFF.md`, small debug APK/AAB builds |
| `litedoge-terminal/` | Separate terminal app source |
| `ldoge-src/` | Reference LiteDoge core source, working-tree changes included, `.git` removed |
| `litedoge-tag/` | Core source at the release tag, `src/obj/` and built daemon removed |
| `screenshots/` | Shared screenshots |
| `logs/` | `build-daemon*.log`, `build-node-relink.log`, `build-node-seeds.log` |
| `NODE.md` | Node setup and RPC guide |
| `litedoge-core-fixes.patch` | Core fixes prepared during the session |
| `litedoge-staking-seeds-on-tag.patch` | Staking and seed changes for the release tag |
| `litedoged-linux-x86_64` | Linux x86-64 `litedoged` binary built during the session (10.7 MB) |
| `shiba-avatar-preview.png` | Avatar preview |
| `CHAT.md` | Curated session record |

The checked-in payload is about **108 MB**. No included file is over 50 MB.

## Release assets

Release: <https://github.com/theedragon999-bot/LiteDoge-Android/releases/tag/android-v3.14.0.0>

| Asset | Bytes | SHA-256 |
|---|---:|---|
| `LiteDoge-3.14.0.0.apk` | 877,218,655 | `c4b9aaefbe10ae04afea9750cdfb240f1e880a10fcd08e0827fac0d126a8bdfa` |
| `LiteDoge-3.14.0.0.aab` | 859,973,796 | `aa11b966ff31f647017b5e0129b6c40e54045856395d6af92d91f5b71eace860` |
| `LiteDogePay-Handoff.zip` | 957,482,611 | `578c3e29ca2802309a6db03a0cb290dd624799bbc3dabb57e1f97bc5798de2b4` |

GitHub's stored `sha256` digest for each uploaded asset matches these values. A public
`HEAD` request for the APK returns `Content-Length: 877218655` and
`Content-Type: application/vnd.android.package-archive`.

The APK is signed with the LiteDoge upload certificate
(`SHA-256 B0:9B:F5:9F:88:B9:65:87:7E:DA:82:B7:D3:66:0E:C5:1A:FF:5B:DA:AA:7B:AA:C6:7E:3D:B6:AC:09:8A:83:4B`).
`zipalign -c -p 4` and `apksigner verify` passed before upload.

## What was excluded, and why

### Secrets and private material

| Excluded | Reason |
|---|---|
| `litedoge-android/release/upload.keystore` | Release signing private key |
| `litedoge-android/release/upload-key.properties` | Keystore passwords and alias |
| `litedoge-pay/debug.keystore` | Debug signing key |
| `litedoge-android/local.properties` | Machine-specific SDK path |
| `litedoge-android/screenshots/native-backup.png` | Shows a testnet BTC WIF private key |

The source files named `keystore.cpp`, `keystore.h` and `NativeKeyStore.java` are application
code, not key material, and are included.

### Large artifacts

| Excluded | Bytes | Where it is |
|---|---:|---|
| `LiteDoge-3.14.0.0.apk` | 877,218,655 | Release asset |
| `LiteDoge-3.14.0.0.aab` | 859,973,796 | Release asset |
| `LiteDogePay-Handoff.zip` | 957,482,611 | Release asset |
| `litedoge-android/assets/models/deepseek-coder-1.3b-instruct.Q4_K_M.gguf` | 873,582,624 | Bundled inside the APK; not committed or uploaded separately |

### Build output and noise

| Excluded | Reason |
|---|---|
| `litedoge-android/build/` (about 4.1 GB) | Intermediates, unsigned/aligned APKs, copied model |
| `litedoge-android/build-test-all/` | Compiled self-test classes |
| `litedoge-terminal/build/` | Compiled terminal classes and intermediate APK |
| `litedoge-tag/src/obj/` (about 246 MB) | Object files |
| `litedoge-tag/src/litedoged` (about 91 MB) | Built daemon binary; the Linux x86-64 build is included separately |
| `ldoge-src/.git/` | Nested repository history |
| `*.class`, `*.o`, `*.a`, `*.so`, `*.P`, `*.deps` | Compiled output |
| `*.idsig` | APK signature sidecars |
| `litedoge-3.14.0.0` intermediates | Rebuildable |

## Reproducing the checks

```sh
# APK
cd litedoge-android
BUNDLETOOL_JAR="$HOME/android-tools/bundletool.jar" ./build.sh
./selftest/run.sh

# Pay starter
cd ../litedoge-pay
./build.sh
```

The Android build expects `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` from an Android
SDK. The self-test entry point is `litedoge-android/selftest/run.sh`.

## Session verification

- All **19 self-test suites** passed, ending with `ALL SELF-TESTS PASSED`, including
  `DogeePromptTest` and `TerminalTest`.
- `zipalign -c -p 4` passed.
- `apksigner verify` passed with the upload certificate above.
- `aapt2` confirmed the expected package/resource IDs and the new Home-card strings.
- The APK, AAB and ZIP hashes above match the files in the source workspace and GitHub's
  stored release-asset digests.

## Known limitations

- No Android device or emulator was available. The APK was not installed, launched or visually
  inspected. The new Home node-RPC card, the LiteDoge Pay card and the `Open RPC settings`
  button were not exercised on a device.
- No alternate 1.5B/3B GGUF model was available, so no model-upgrade benchmark was performed.
- The raw Freebuff tool transcript is not stored in the workspace. `CHAT.md` is a curated
  record of every user request and the delivered outcomes, not a byte-for-byte export.
