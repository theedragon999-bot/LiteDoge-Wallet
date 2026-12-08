# Session record

This is a curated record of the Freebuff session that produced this repository. It preserves
every user request from the session and the delivered outcomes. Raw tool output is summarized;
credentials, GitHub device codes, signing passwords and private keys are omitted.

Date: **2026-12-08**

## Project rules

- Native Java against the Android framework only. No Gradle, Kotlin or AndroidX.
- Preserve the existing wallet behavior while adding features.
- Creator credit stays: **Shawn Macgregor aka vash**. Bill's bot remains Dogee's
  "salvation and strength to the community 💪".
- The Dogee assistant keeps its **100 distinct lessons** at 100.
- Rebuild the signed APK and handoff ZIP whenever code or docs change.
- No device or emulator was available, so on-device behavior is reported as unverified.
- No git commits or pushes were made during the build phase. Publishing began only when the
  user explicitly asked for it.

## Earlier work: ten Dogee improvements

Before the Home-screen request, the session completed ten improvements to the in-app Dogee
assistant and its surrounding UI:

- a report card and tiny prompt/card treatments;
- canonical answers and a facts bridge;
- creator UI and guardrails;
- a no-repeat deck and a context cap;
- an answer-shape contract;
- a 30-question golden set.

All 19 self-test suites passed after these changes, ending with `ALL SELF-TESTS PASSED`,
including `DogeePromptTest` and `TerminalTest`.

## Home-screen node RPC and LiteDoge Pay

**User request:**

> also give home instructions on how to rpc your litedoge node to the app and explain we are in
> the process of undertaking litedoge pay app and being the future of finance

**Delivered on Home:**

- `cardNodeGuide` — **RUN YOUR OWN NODE**, subtitled "Point this app at your litedoged".
  - Explains that the synced `litedoged` daemon is the node and the app is the client.
  - Provides a selectable monospace config block:
    `server=1`, `rpcuser`, `rpcpassword`, `rpcport=17015`,
    `rpcallowip=192.168.1.0/24`.
  - Explains LAN IP discovery, the Node page, **Save & test**, and the difference between
    port **17015** (RPC) and **17014** (P2P).
  - Notes the `importprivkey` step for watching an existing address.
  - Warns that plain HTTP is only for localhost/LAN and that `https://` is required
    off-network.
  - Adds `btnOpenNodeSettings`, which opens the Node page
    (`showPage(R.id.pageNode, R.string.nav_node)`).
- `cardLiteDogePay` — **LITEDOGE PAY · IN PROGRESS**, subtitled
  "The future of finance, built in the open".
  - Frames LiteDoge Pay as merchant checkout paid directly to the merchant's own node, with no
    custodian.
  - Says the Pay app is being built in the open and is the future-of-finance direction.
  - Avoids financial promises or price claims.

**Files changed:** `res/layout/activity_main.xml`, `res/values/strings.xml`,
`java/info/litedoge/wallet/MainActivity.java`, `litedoge-android/README.md`,
`litedoge-pay/HANDOFF.md`.

**Verification:** all 19 self-test suites passed. The APK and handoff ZIP were rebuilt and
hash-verified. `aapt2` confirmed the new IDs and decoded strings. The new Home UI was not viewed
on a device.

Artifacts from this build:

- APK: 877,218,655 bytes,
  `c4b9aaefbe10ae04afea9750cdfb240f1e880a10fcd08e0827fac0d126a8bdfa`
- ZIP: 957,482,611 bytes,
  `578c3e29ca2802309a6db03a0cb290dd624799bbc3dabb57e1f97bc5798de2b4`
- Upload certificate:
  `B0:9B:F5:9F:88:B9:65:87:7E:DA:82:B7:D3:66:0E:C5:1A:FF:5B:DA:AA:7B:AA:C6:7E:3D:B6:AC:09:8A:83:4B`

## APK availability

**User:**

> is the apk ready to download

**Response:** Yes. The signed APK was present and readable at
`litedoge-android/LiteDoge-3.14.0.0.apk`, 877,218,655 bytes, SHA-256
`c4b9aaef…a8bdfa`. It is arm64-only, Android 5.0+, sideload-only, and contains the 834 MB
offline model. A device install was still required for visual and functional verification.

## Publishing the APK

**User:**

> can you upload this to the LiteDoge repository

**User:**

> https://github.com/ldoge/LDOGE

The session authenticated to GitHub with the GitHub CLI. The account was
**`theedragon999-bot`**. GitHub's repository API reported `"push": false` for
`ldoge/LDOGE`, and creating even a draft release returned HTTP 404. The repository belongs to
the `ldoge` organization, and its latest commit is by `vashshawn`. No upload was possible under
that account.

**User:**

> can I publish it under my own realease

**User:**

> im not @vashshawn

The user confirmed that `theedragon999-bot` is their own account and that they are not
`vashshawn`. A new public repository was created under that account:

- Repository: `theedragon999-bot/LiteDoge-Wallet`
- Release: `android-v3.14.0.0`
- Title: **LiteDoge for Android v3.14.0.0**

The APK was uploaded as a draft, verified against GitHub's stored digest
(`sha256:c4b9aaef…a8bdfa`), and then published. The AAB and the full handoff ZIP were attached
afterward, and their stored digests also match the local files.

## Archiving the session

**User:**

> I want all of this chats files pictures and messages put into repo

**Delivered:**

- Wallet source, resources, self-tests, store listing, screenshots and gameplay shots.
- LiteDoge Pay starter and handoff notes.
- The separate terminal app.
- Reference LiteDoge core trees, with `.git` and build outputs stripped.
- Build logs, patches, `NODE.md`, the Linux x86-64 daemon and the avatar preview.
- This curated conversation record.
- Release assets for the APK, AAB and handoff ZIP.

**Excluded:** the upload keystore and password properties, the debug keystore, the 873 MB GGUF
model (bundled in the APK), build trees, nested `.git` history, and
`screenshots/native-backup.png`, which displays a testnet private key.

See `ARCHIVE.md` for the full manifest and hashes.

## Title and description

**User:**

> give this a interesting and catching title and description don't forget to mention it is a
> bitcoin and Dogecoin native wallet also with portfolio watching

The repository was renamed from `LiteDoge-Android` to `LiteDoge-Wallet`. The README heading and
GitHub description now lead with:

- **Title:** LiteDoge Wallet — Bitcoin, Dogecoin & LDOGE in Your Pocket
- **Description:** A native Android wallet for Bitcoin, Dogecoin and LiteDoge (LDOGE):
  non-custodial keys, on-device signing, portfolio watching, watch-only addresses, node RPC and
  an offline code assistant. Signed APK + full source archive.

The release title was updated to **LiteDoge Wallet v3.14.0.0 — Bitcoin, Dogecoin & LDOGE**, and
topics were added for Bitcoin, Dogecoin, LiteDoge, Android wallet, non-custodial and portfolio
tracking.

## README screenshot strip

**User:**

> Add a screenshot strip near the top of the README showing the wallet, the BTC/DOGE screen and
> portfolio watching, using the existing screenshots.

Added a three-image strip under the introduction using:

- `litedoge-android/screenshots/home.png` — the wallet home screen
- `litedoge-android/screenshots/native-chains-final.png` — the native BTC/DOGE screen
- `litedoge-android/screenshots/multicoin-portfolio-live.png` — watch-only portfolio watching

## Verification summary

- 19 self-test suites: passed.
- `zipalign -c -p 4`: passed.
- `apksigner verify`: passed with the upload certificate.
- `aapt2` resource/string check: passed.
- GitHub release asset sizes and SHA-256 digests: match the local files.
- Public release page: HTTP 200.
- Public APK download: HTTP 200, `Content-Length: 877218655`,
  `Content-Type: application/vnd.android.package-archive`.

## Known limitations

- No Android device or emulator was available. The APK was never installed or launched here.
  The Home node guide, LiteDoge Pay card and node-settings button were not exercised on a
  device, and the new Home layout was not visually inspected.
- No alternate 1.5B/3B GGUF model was available, so no model-upgrade benchmark was performed.
- The raw chat tool transcript is not stored in the workspace. This file is the preserved
  record of user requests and delivered outcomes, not a byte-for-byte export.
