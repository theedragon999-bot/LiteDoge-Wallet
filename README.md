# LiteDoge Wallet — Bitcoin, Dogecoin & LDOGE in Your Pocket

A native Android wallet for **Bitcoin**, **Dogecoin** and **LiteDoge (LDOGE)**. Keys are
non-custodial and stay on the phone, transactions are signed on-device, and the wallet includes
**portfolio watching** and watch-only address tracking. It also speaks to your own `litedoged`
node over RPC and ships an offline code assistant.

<p align="center">
  <a href="litedoge-android/screenshots/home.png"><img src="litedoge-android/screenshots/home.png" width="240" alt="LiteDoge wallet home screen"></a>
  <a href="litedoge-android/screenshots/native-chains-final.png"><img src="litedoge-android/screenshots/native-chains-final.png" width="240" alt="Native Bitcoin and Dogecoin wallet screen"></a>
  <a href="litedoge-android/screenshots/multicoin-portfolio-live.png"><img src="litedoge-android/screenshots/multicoin-portfolio-live.png" width="240" alt="Watch-only multicoin portfolio screen"></a>
</p>
<p align="center"><sub><b>Wallet</b> · <b>Native BTC &amp; DOGE</b> · <b>Portfolio watching</b></sub></p>

This repository collects the full source, the LiteDoge Pay starter, the terminal app, the
reference LiteDoge core trees, screenshots, patches, build logs, and a curated record of the
session that produced them.

The wallet is built against the original LiteDoge (LDOGE) chain — the 2015 scrypt PoW/PoS
chain in [`ldoge/LDOGE`](https://github.com/ldoge/LDOGE), not the later Solana token.

## Signed builds

All three artifacts are attached to the
[`android-v3.14.0.0` release](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/tag/android-v3.14.0.0).

| Artifact | Bytes | SHA-256 |
|---|---:|---|
| [`LiteDoge-3.14.0.0.apk`](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/download/android-v3.14.0.0/LiteDoge-3.14.0.0.apk) | 877,218,655 | `c4b9aaefbe10ae04afea9750cdfb240f1e880a10fcd08e0827fac0d126a8bdfa` |
| [`LiteDoge-3.14.0.0.aab`](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/download/android-v3.14.0.0/LiteDoge-3.14.0.0.aab) | 859,973,796 | `aa11b966ff31f647017b5e0129b6c40e54045856395d6af92d91f5b71eace860` |
| [`LiteDogePay-Handoff.zip`](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/download/android-v3.14.0.0/LiteDogePay-Handoff.zip) | 957,482,611 | `578c3e29ca2802309a6db03a0cb290dd624799bbc3dabb57e1f97bc5798de2b4` |

They are release assets rather than Git objects because the APK is about 837 MiB, the AAB
about 820 MiB, and the handoff ZIP about 913 MiB — all above GitHub's 100 MB per-file
repository limit.

The APK is arm64, Android 5.0+ (`minSdk 21`), signed with the LiteDoge upload key, and
sideload-only. Most of its size is the bundled 1.3B Q4_K_M DeepSeek Coder model.

## Layout

| Path | Contents |
|---|---|
| `litedoge-android/` | Native Java wallet source, resources, self-tests, store listing, screenshots |
| `litedoge-pay/` | LiteDoge Pay starter app, handoff notes and payment-flow sketch |
| `litedoge-terminal/` | Separate-UID terminal app used by the wallet's Terminal tab |
| `ldoge-src/` | Reference LiteDoge core tree used for formats and RPC behavior |
| `litedoge-tag/` | Core tree at the release tag, with build outputs stripped |
| `screenshots/` | Shared screenshots and the shiba avatar preview |
| `logs/` | Build logs from the core and Android builds |
| `NODE.md` | Running and connecting a LiteDoge node |
| `*.patch` | Core fixes and staking/seed changes prepared during the session |
| `litedoged-linux-x86_64` | Linux x86-64 daemon built during the session |
| `CHAT.md` | Curated record of the requests, decisions and verification |
| `ARCHIVE.md` | Manifest, exclusions, hashes and build commands |

## Build and test

The Android app uses plain `aapt2`/`javac`/`d8`/`zipalign`/`apksigner`; there is no Gradle,
Kotlin or AndroidX.

```sh
cd litedoge-android
BUNDLETOOL_JAR="$HOME/android-tools/bundletool.jar" ./build.sh
./selftest/run.sh
```

See `litedoge-android/README.md` for the full build prerequisites and `litedoge-pay/HANDOFF.md`
for the Pay starter. The 100-lesson Dogee assistant content remains at 100 distinct lessons.

## Security notes

- The signing keystore (`litedoge-android/release/upload.keystore`), its password properties,
  and the debug keystore are **not** in this repository.
- `litedoge-android/screenshots/native-backup.png` is also excluded: it displays a testnet
  private key. Testnet coins have no value, but the key should still not be published.
- The 873 MB GGUF model is not committed separately; it is bundled inside the APK.
- Build trees, `.class` files, `.idsig` files and nested `.git` directories are excluded.

## Session record

`CHAT.md` preserves every user request from the session and the delivered outcomes, with
credentials and raw tool output omitted. `ARCHIVE.md` records exactly what was included,
what was left out, and the hashes used to verify the release.
