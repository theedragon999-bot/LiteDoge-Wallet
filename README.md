# LiteDoge Wallet — Android and Desktop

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

## Which wallet do I need?

| You want | Download | Runs on |
|---|---|---|
| LiteDoge, Bitcoin and Dogecoin on a phone | [LiteDoge 3.14.0.0 APK](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/tag/android-v3.14.0.0) | Android 5.0+, arm64 |
| LiteDoge on a computer, with a web dashboard and a local API | [Desktop 1.0.0](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/tag/desktop-v1.0.0) | Windows x64, Linux x86_64 |
| The core LiteDoge GUI wallet and `litedoged` daemon | [LiteDoge 3.6.1.9](https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/tag/3.6.1.9) | Windows 64-bit and 32-bit, Linux, macOS |

All of them move LDOGE on the original chain. They do not share keys. Back up each wallet
separately.

## LiteDoge Core 3.6.1.9

The LiteDoge core development repository published **3.6.1.9** on 12 December 2026. It is newer
than the last release in [`ldoge/LDOGE`](https://github.com/ldoge/LDOGE) (3.6.0.1, June 2022).
The [3.6.1.9 release](https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/tag/3.6.1.9) brings:

- **222 checkpoints**, the genesis block plus every 25,000 blocks to 5,525,000 (was 146, to
  3,694,000). A node now rejects a fork below block 5,525,000, so an old fake chain is harder to
  pass off.
- **Builds for every main platform**: LiteDoge-Qt and `litedoged` for Windows 64-bit and
  32-bit, Linux x86_64 (Ubuntu 22.04, plus an Ubuntu 18.04 build for older systems), and macOS
  on Apple Silicon and Intel.
- **A theme fix**: Options > Display now saves LiteDoge and Light, instead of storing Dark.

How this repository lines up with it:

- **Android 3.14.0.0 is a client, not a node.** It speaks the standard `litedoged` JSON-RPC on
  port 17015. It was tested against `v3.6.0.1LiteDoge`, and against the **official 3.6.1.9
  daemon**: all ten calls the app makes (`getinfo`, `getblockcount`, `getblockhash`,
  `getblock`, `getrawtransaction`, `getstakinginfo`, `listunspent`, `validateaddress`,
  `importprivkey`, `sendrawtransaction`) answered. [NODE.md](NODE.md) has the run and what it
  does not cover. The app does not stake and does not download the chain.
- **Desktop 1.0.0 bundles its own node**, built from the `vashshawn/ldoge` tree at version
  3.6.0.1. It adds a web dashboard and a local REST API. It is not the official LiteDoge-Qt,
  and there is no macOS build of it.
- **Use 3.6.1.9** if you want the classic LiteDoge-Qt wallet, a macOS build, 32-bit Windows, or
  the newest checkpoints. Then point the Android app at that daemon.

The Android app, the desktop wallet and 3.6.1.9 all use the same chain and the same `d…`
addresses. Do not copy a wallet file between them while a node is running.

## Android signed builds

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

## Desktop wallet (Windows and Linux)

The `desktop/` folder is a separate local-first LiteDoge wallet. It runs a full
`litedoged` node and CLI, a native Windows wallet window, and a Shiba-themed
web wallet on `127.0.0.1`. It also has a local REST API for platforms and bots.
Keys stay on the computer. It does not share keys with the Android app.

The bundled node is LiteDoge **3.6.0.1**, built from the `vashshawn/ldoge` tree. It is not the
official LiteDoge-Qt. For the official GUI wallet and daemon, including macOS and 32-bit
Windows, use the [LiteDoge 3.6.1.9 release](https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/tag/3.6.1.9).

Desktop builds are in the
[desktop-v1.0.0 release](https://github.com/theedragon999-bot/LiteDoge-Wallet/releases/tag/desktop-v1.0.0).
Read [desktop/README.md](desktop/README.md) for setup, warnings, and API details.

This repository collects the Android app, the Windows/Linux desktop wallet, the LiteDoge Pay
starter, the terminal app, the reference LiteDoge core trees, screenshots, patches, build logs,
and a curated record of the session that produced them.

The wallet is built against the original LiteDoge (LDOGE) chain — the 2015 scrypt PoW/PoS
chain in [`ldoge/LDOGE`](https://github.com/ldoge/LDOGE), not the later Solana token. Core
development continues in
[`nerdlabs-dev/LDOGE-DEV-2`](https://github.com/nerdlabs-dev/LDOGE-DEV-2) at 3.6.1.9.

## Warnings for users

> [!WARNING]
> This is experimental wallet software. Use small amounts first. Back up every key and seed.
> There is no password recovery.

- LiteDoge here is the original 2015 scrypt PoW/PoS chain, not the later Solana token.
- Download builds only from this repository's Releases. Check the SHA-256 before you install.
- **Android:** the APK is sideload-only. Do not install it from an unknown source.
- **Android:** the app has no node. Node mode needs your own `litedoged` on the LAN or a VPN.
  On a public network, use `https://` and not plain HTTP.
- **Android:** light mode trusts an explorer for address history. It is not SPV. The phone does
  not stake; staking is done by a node.
- **Android:** on API 21–22, key storage falls back to app-private plaintext. Back up every WIF.
- **Desktop:** the web API is local-only. Do not expose port 8080 to the internet.
- **Desktop:** the Windows programs are not code-signed. Windows SmartScreen may warn.
- **Desktop:** staking needs an unlocked wallet. Use a mint-only unlock. A spending unlock can
  move coins.
- Run one node per wallet. Do not copy a wallet while its node is running.
- No warranty. This is not financial advice.

## Layout

| Path | Contents |
|---|---|
| `litedoge-android/` | Native Java wallet source, resources, self-tests, store listing, screenshots |
| `desktop/` | Windows/Linux desktop wallet, full node, web GUI, REST API, and build scripts |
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

## Build commands

### Android

The Android app uses plain `aapt2`/`javac`/`d8`/`zipalign`/`apksigner`. There is no Gradle,
Kotlin or AndroidX.

Prerequisites:

- JDK 17.
- Android SDK platform 36 and build-tools 34.0.0.
- `litedoge-android/libs/core-3.5.3.jar`.
- Optional: `bundletool-all.jar` for the AAB.

Build the terminal component first. The wallet bundles its APK:

```sh
cd litedoge-terminal
./build.sh
cp LiteDogeTerminal-1.0.0.1.apk ../litedoge-android/assets/LiteDogeTerminal.apk
```

Build the wallet and run the self-tests:

```sh
cd ../litedoge-android
BUNDLETOOL_JAR="$HOME/android-tools/bundletool.jar" ./build.sh
./selftest/run.sh
```

Outputs: `LiteDoge-3.14.0.0.apk` and, when bundletool is present,
`LiteDoge-3.14.0.0.aab`.

Install both components with a non-incremental install:

```sh
adb install --no-incremental -r ../litedoge-terminal/LiteDogeTerminal-1.0.0.1.apk
adb install --no-incremental -r LiteDoge-3.14.0.0.apk
```

Release signing uses `release/upload.keystore` and `release/upload-key.properties`. Without
them, `build.sh` signs with a debug key and says so. The keystore and its passwords are not in
this repository.

Optional independent crypto check:

```sh
python3 -m venv ~/venv
~/venv/bin/pip install pycryptodome ecdsa base58
~/venv/bin/python selftest/reference.py selftest-output.txt
```

See `litedoge-android/README.md` for the full prerequisites and `litedoge-pay/HANDOFF.md` for
the Pay starter.

### Desktop

Prerequisites:

- Linux x86_64 build host with `make` and a C++ toolchain.
- The local `depends` tree. The scripts keep tools and output inside `desktop/`.
- For Windows: a MinGW-w64 cross compiler. The build does not use Wine.

Build the Linux node, CLI, web wallet, and package:

```sh
cd desktop
make -C depends HOST=x86_64-pc-linux-gnu
./build-linux.sh
```

Outputs: `dist/LiteDoge-Linux-x86_64/` and `LiteDoge-Linux-x86_64.tar.gz`.

Build the Windows x64 node, native wallet, web wallet, and package:

```sh
make -C depends -j4 HOST=x86_64-w64-mingw32 \
    NO_QT=1 NO_ZMQ=1 NO_UPNP=1 NO_NATPMP=1
./build-node-win.sh
```

Outputs: `dist/LiteDoge-Windows-x64/` and `LiteDoge-Windows-x64.zip`.

Build only the native Windows wallet or only the web wallet:

```sh
./build-wallet-win.sh
./build-web.sh linux
./build-web.sh windows
```

Run the Linux package from the repository root:

```sh
cd desktop
tar xzf LiteDoge-Linux-x86_64.tar.gz
cd LiteDoge-Linux-x86_64
./litedoge-web
```

On Windows, extract `LiteDoge-Windows-x64.zip` and run `litedoge-wallet.exe` or
`litedoge-web.exe`. Keep the `web` folder next to `litedoge-web.exe`.

Test the Windows package on a clean Windows VM. Run this from `desktop/`:

```powershell
powershell -ExecutionPolicy Bypass -File contrib/windows/test-wallet-vm.ps1
```

See [desktop/README.md](desktop/README.md) for package details, API examples, and test notes.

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
