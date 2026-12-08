# Play submission checklist

## Done in this repo
- [x] `targetSdkVersion 36` (Play's floor since 31 Aug 2026), `minSdkVersion 21`, compiled against
      `platforms;android-36`.
- [x] Edge-to-edge handling: the wallet root pads itself by the system bar insets, and the game
      lifts its HUD and touch pad clear of the gesture bar. API 35+ ignores `statusBarColor`, so no
      content depends on it any more.
- [x] Android App Bundle built by `build.sh` (no Gradle), `bundletool validate` clean, and a
      universal APK generated from the bundle installs and runs on the emulator.
- [x] Release signing with a dedicated **upload key** (`release/upload.keystore`, alias `upload`,
      RSA 4096, 10 000 days). The debug key can no longer ship the app by accident: `build.sh`
      falls back to it only when the upload key is absent, and warns loudly.
- [x] Private key sealed with AES-256-GCM via the Android keystore; legacy plaintext `wif` values
      are re-sealed on first read (verified: prefs go `wif` → `wif_enc`, and the exported WIF is
      unchanged afterwards).
- [x] RPC hardening: plain HTTP refused for any non-local host, redirects refused (they would
      replay Basic credentials), caches off, explicit `Accept`, network security config added.
- [x] Node page shows its own status line, so failures are visible where the action happened.
- [x] Listing copy, privacy policy, data safety answers, financial-features declaration and the
      icon / feature graphic.
- [x] Native QR scanner on the Send screen (Camera1 + ZXing, no Play Services), with an image
      fallback and a camera-optional manifest declaration.

## Still needed before you can submit
- [ ] **Organisation developer account** with a D-U-N-S number (crypto wallets cannot use a personal
      account). US$25 one-time fee, identity verification.
- [ ] **Host the privacy policy** at a public URL and paste it into Play Console.
- [ ] **Back up `release/upload.keystore` and `release/upload-key.properties`** somewhere safe and
      offline. Losing the upload key means enrolling a new one with Google support.
- [ ] **Enrol in Play App Signing** when you create the app; upload `LiteDoge-3.14.0.0.aab`.
- [ ] **Complete App content**: financial features (crypto wallet), data safety, content rating,
      ads (none), target audience, news (no).
- [ ] **Reviewer access**: the app needs a node. Ship a build that either defaults to a public
      read-only HTTPS endpoint or opens a demo mode, and write the steps in "App access" notes.
      Without this, review is likely to fail as "app does not work".
- [ ] **Closed test** if the account is personal-type or new: 12 testers opted in for 14 days.
- [ ] **Country allowlist** per `store/financial-declarations.md`.
- [ ] Replace the placeholder icon and feature graphic with real artwork if you have it; the
      current ones are generated from code (`tools/make_store_images.py`).

## Optional next hardening
- [ ] Pin the node's certificate for a default public endpoint.
- [ ] Show a checksummed, grouped address string so a mistyped recipient is obvious.
