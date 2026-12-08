# LiteDoge Pay — build handoff

## What this is

LiteDoge Pay is the merchant-side companion to the LiteDoge Android wallet. The wallet is for
holding and sending; Pay is a checkout that a merchant can leave on a spare phone or tablet.

The product rule is simple: **Pay never holds a private key and never sends a transaction.** It
asks the merchant's `litedoged` for a fresh address, shows the QR, watches that address, and
shares a receipt. The node wallet can stay encrypted and locked.

The wallet's Home screen now names LiteDoge Pay as the next undertaking: merchant payments that
settle straight to a node the merchant runs, with no custodian in the middle — the future of
finance being built in the open, one signed transaction at a time.

## What is in this handoff

- `litedoge-pay/` — a buildable starter, version `0.1.1`, package `info.litedoge.pay`.
- `reference/litedoge-android/` — the wallet source at version `3.14.0.0`, including the new
  `QrScanActivity` and `PaymentRequest` parser used to scan invoices.
- This document — product spec, current state, next steps and open questions.
- `litedoge-pay/tools/mock_node.py` — a mock RPC node for UI work without a real node.
- `screenshots/` — a new sale, a confirmed invoice, the scanner and the wallet's scanned send form.

The starter was built with the SDK command line tools and installed on an API 36 emulator. It was
exercised against the mock node: pair → node health → 10 LDOGE invoice → QR → payment seen →
confirmed. The QR was decoded independently and then through the wallet's image scanner; the
wallet filled the recipient and amount.

The RPC surface and address format were then checked against a real `litedoged`
(`v3.6.0.1LiteDoge`), mainnet and testnet, running offline (no peers). `getinfo`
(including `testnet`), `getblockcount`, `getstakinginfo`, `getnewaddress`,
`getreceivedbyaddress` and `listunspent` returned the shapes `NodeRpc` expects. A real mainnet
node returns `d…` addresses (version `90`) and validates
`dZDmszWMmPQKGTv6afW167UkFzppzhZBSf`; a real testnet node returns `m…` addresses (version `111`)
and rejects it. A funded payment on a synced node, a real camera pointed at a screen, and a real
customer wallet payment are still untested.

## Current state (0.1.1)

Implemented:

- `PairActivity`: host, port, rpcuser, rpcpassword; tests the node with `getinfo`,
  `getblockcount` and `getstakinginfo` first, then saves the endpoint only on success; shows
  height, peers, protocol and staking.
- `NodeStore` + `KeyVault`: RPC password sealed with an Android-keystore AES-256-GCM key.
  Host/port/user are ordinary preferences. No wallet key exists in this app.
- `NodeRpc`: read-only RPC client. It has no `sendtoaddress`, `sendrawtransaction`,
  `importprivkey` or `dumpprivkey` method. Plain HTTP is refused for public hosts.
- `SaleActivity`: exact amount parsing; fresh address from `getnewaddress`; polling
  `getreceivedbyaddress` with minconf 0 and 1; partial/paid/confirmed states; txid from
  `listunspent`; copy address; text receipt via the system share sheet.
- `PaymentUri`: the QR is a `litedoge:<address>?amount=…&message=…` request, not a bare address,
  so the customer's wallet receives the amount and merchant note.
- `NodeRpc` enforces a code-level allowlist of the seven read-only methods, in addition to having
  no send/key methods. A future accidental call cannot reach a spending RPC through it.
- Every create/reset increments an invoice sequence token. Slow or asynchronous results from an
  abandoned invoice are dropped instead of overwriting the current one; a late reply also cannot
  clear the new invoice's polling flag.
- Pairing tests the entered endpoint first and only saves host/port/user/password after a
  successful test. A failed or unsealable password leaves the last working configuration intact.
- If AES sealing fails, no plaintext password is retained. The keystore blob is the only form
  written; the mock pairing was checked on-device to contain `node_pass_enc` and no `node_pass`.
- The wallet now has a native camera QR scanner (Camera1 + ZXing, no Play Services), a Send-screen
  **Scan** action, and an image fallback for emulators, denied camera permission or a photo of an
  invoice. The QR parser accepts `litedoge:`/`litedogecoin:` and bare addresses.
- No ledger, no branded receipt image, no kiosk mode, no fiat conversion.

Build:

```bash
cd litedoge-pay
JAVA_HOME=$HOME/android-tools/jdk \
ANDROID_SDK_ROOT=$HOME/android-tools/sdk \
BUNDLETOOL_JAR=$HOME/android-tools/bundletool.jar \
./build.sh
```

Current artifacts are debug-signed. Add `release/upload.keystore` and
`release/upload-key.properties` for a release build; never commit either.

## File map

| Path | Role |
|---|---|
| `java/info/litedoge/pay/PairActivity.java` | Node pairing, health test, ready card |
| `java/info/litedoge/pay/SaleActivity.java` | Invoice creation, QR, payment polling, receipt text |
| `java/info/litedoge/pay/core/NodeRpc.java` | Read-only JSON-RPC client (derived from wallet `Rpc`) with a method allowlist |
| `java/info/litedoge/pay/core/RpcHosts.java` | Plain-HTTP host policy: loopback/private/LAN names only |
| `java/info/litedoge/pay/core/PaymentUri.java` | BIP21-style `litedoge:` invoice URI for the QR |
| `java/info/litedoge/pay/core/NodeStore.java` | Node endpoint storage |
| `java/info/litedoge/pay/core/KeyVault.java` | Keystore sealing for the RPC password |
| `java/info/litedoge/pay/core/Amounts.java` | Exact 8-decimal LDOGE parsing/formatting |
| `java/info/litedoge/pay/core/Qr.java` | ZXing QR bitmap |
| `res/layout/activity_pair.xml` | Pairing screen |
| `res/layout/activity_sale.xml` | Sale + invoice screen |
| `res/values/{colors,styles,strings}.xml` | Wallet design tokens and copy |
| `tools/mock_node.py` | Mock RPC for the payment loop |

`reference/litedoge-android/` is the wallet source at version `3.14.0.0`. Useful files:
`core/Rpc.java`, `core/KeyVault.java`, `core/PaymentRequest.java`, `QrScanActivity.java`,
`ui/ShareCard.java`, `ui/Share.java`, `ui/ShareImageProvider.java`, `res/values/styles.xml`,
`build.sh`.

## Next milestones, in order

### 1. Validate against a real node (do this first)

- Run `litedoged` on mainnet or testnet; create a dedicated merchant wallet.
- Encrypt the node wallet and leave it locked. Confirm `getnewaddress`,
  `getreceivedbyaddress` and `listunspent` work while locked.
- Pair from a phone on the same LAN (private IP, no TLS is allowed by design) and from a
  TLS endpoint over the internet.
- Send a small real payment from the LiteDoge wallet. Confirm the paid/confirmed transition and
  that the txid is correct.
- Scan the invoice with wallet `3.14.0.0` using both the camera and **Choose image**, and confirm
  the address and amount are filled. The image path is verified; a real camera view of a display
  is still untested.
- Check the address the node returns is accepted by the wallet's send screen. A testnet node may
  return an address prefix the wallet does not accept; Pay should stay mainnet until that is
  checked. The mock now returns a valid LiteDoge address so this path can be exercised.

### 2. Local sales ledger and daily totals

Keep it on the device; no account and no cloud.

- Model: `id`, `address`, `amountSats`, `note`, `createdAt`, `paidAt`, `txid`, `confirmations`,
  `status`.
- Store as a small JSON file in app-private storage, or SQLite if the list grows. A JSON file is
  enough for the first version and is easy to export.
- History screen: today's total, count, last sale; list grouped by day.
- CSV export through `ACTION_CREATE_DOCUMENT` (no storage permission).
- Do not store customer names or contact data. A note is merchant-only.

### 3. Branded receipt card

The wallet already has the exact machinery; port it rather than inventing a new design.

- Copy `ShareCard.java`, `Share.java` and `ShareImageProvider.java` into Pay.
- Change the package to `info.litedoge.pay`, the provider authority to
  `info.litedoge.pay.share`, and the branding/footer to **LiteDoge Pay**.
- Receipt card: amount, “PAID” or “CONFIRMED”, address, short txid, timestamp, optional note.
- Keep the 1080×1350 size and the wallet's dark/gold typography.
- The provider must serve only generated PNGs, never preferences or credentials.
- `Share` should use `ACTION_SEND` + `createChooser`; text fallback if image sharing fails.
- Add a “Share today's total” card later, not in the first receipt pass.

### 4. Kiosk mode

- Full-screen, keep-screen-on, landscape option, large QR and amount.
- Hide system bars after a timeout; tap to wake the controls.
- Burn-in-safe layout: no static bright pixels in the same place for hours.
- Do not use a wake lock longer than the sale screen is visible.
- A “Lock checkout” action that requires the device credential would be a later addition; do not
  add a custom PIN.

### 5. Payment UX polish

- Distinct sound/vibration on payment seen and confirmed (use `ToneGenerator`/`Vibrator`; no
  notification permission needed while the activity is visible).
- Configurable confirmation policy: 0 for small amounts, 1 for normal, N for high value.
- Explicit underpayment state: show “received X of Y” and keep waiting; do not mark paid.
- Overpayment: mark paid, show the received amount, and note the overpayment in the receipt.
- Timeout/expiry: an invoice should stop polling after a configurable window and be marked
  expired. A fresh address per invoice means an expired invoice can still be paid; keep the
  address visible and let the merchant decide.
- A “new sale” action should be reachable with one tap after payment.

### 6. Fiat display (optional)

- Primary amount is always LDOGE. Fiat is a secondary line.
- Start with a manual rate in settings; do not add a backend.
- If you add a price API, cache the rate, show its timestamp, and never let a rate failure block a
  sale. Do not send the invoice address or amount to the price service.

### 7. Node health in the checkout

- Keep the pairing health card.
- Add a compact status chip on the sale screen: synced height, peers, last update.
- If the node is unreachable, show a clear retry state; never pretend a payment is confirmed.
- A stale node (height not advancing) should warn, not silently accept invoices.

## Security non-negotiables

- No private key, WIF, seed or wallet.dat in this app.
- No spending RPC. If a future feature needs a refund, it must be a separate, explicit design;
  do not add `sendtoaddress` to `NodeRpc`.
- Keep the node wallet encrypted and locked. The checkout only needs address generation and read
  calls. Back up the node wallet separately.
- For an internet-facing node, run a small read-only RPC proxy that allowlists:
  `getinfo`, `getblockcount`, `getstakinginfo`, `getnewaddress`, `getreceivedbyaddress`,
  `listunspent`, `validateaddress`. Put TLS in front. Never expose the raw RPC port.
- Never log the RPC password, full RPC URL with credentials, or the Authorization header.
- Keep `allowBackup="false"`. Do not add clipboard history for the password.
- Treat a merchant tablet as a shared device: no customer data, no auto-filled passwords in
  fields that save state.
- Do not add analytics, crash reporting or cloud sync without an explicit product decision.

## Open questions and things to verify

1. **Address compatibility.** The wallet scanner now accepts a valid LiteDoge address and amount
   from the mock invoice. Still test every prefix a real `getnewaddress` returns, including
   testnet; if testnet addresses are rejected, document that Pay is mainnet-only for real sales.
2. **`listunspent` address field.** The starter assumes the 0.9-era response includes `address`.
   Verify against the real node. If it does not, use `getreceivedbyaddress` for the paid state and
   find the txid through `listtransactions`/`gettransaction`, or show the receipt without a txid.
3. **Confirmation depth.** Pick a default and make it visible. One confirmation is a reasonable
   default for a small merchant; zero is acceptable for low-value events if the UI says so.
4. **Invoice expiry and late payments.** A fresh address per invoice makes matching reliable, but
   a customer can pay after the UI stops polling. Keep a “check again” path.
5. **Camera scan on real hardware.** The scanner launches and the image fallback decodes the
   invoice, but no physical camera has been pointed at a merchant screen. Check focus, glare,
   rotation and dark-mode brightness on the target phone.
6. **Node wallet ownership.** The merchant's node wallet holds the keys. Make backup and rotation
   part of onboarding; Pay cannot recover funds.
7. **Multiple cashiers/devices.** A second tablet would need its own node credentials or a proxy.
   Do not share the raw RPC password between devices without a plan.
8. **Receipt identity.** The first receipt should be generic (“LiteDoge Pay”); a merchant name
   belongs in settings later and must not be invented per sale.

## Design language

Use the wallet's tokens, not a new palette:

- Background `#07060A` with the radial warm gradient.
- Gold `#F7C948`, light gold `#FFE79A`, dark gold `#C08A17`.
- Text `#FFF7E6`, muted `#A99C84`, ok `#5FD68A`, danger `#FF6B5E`.
- Cards use `card_bg` / `hero_card_bg`; fields use `field_bg`; buttons use `btn_gold` and
  `btn_ghost`.
- Typography: system sans, bold wordmark, 10–11sp uppercase letterspaced labels, 13–15sp body,
  large gold amount.
- Keep the pixel rhythm: 20dp page padding, 18–22dp card padding, 14dp corner radius on fields,
  16dp on buttons, 22dp on cards.
- The kiosk invoice should be readable at arm's length; 34sp amount and a 220dp+ QR are the
  starting points, not the ceiling.

## How to continue in a new session

1. Download `LiteDogePay-Handoff.zip` from the chat where this was prepared.
2. Start a new Freebuff chat in the same project.
3. Upload the zip and say: “Extract this LiteDoge Pay handoff, read HANDOFF.md and the starter,
   then continue with milestone 1/2/3.”
4. The new session will have its own workspace; the zip is the source of truth. Do not assume the
   old chat's uncommitted files are visible.
5. If the new session has an artifact search, look for **“LiteDoge Pay — Build Handoff”**; the
   same spec is stored there.

Do not commit or push the wallet or Pay source without the owner's explicit instruction. The
current build is `LiteDogePay-0.1.1.apk` (debug/upload key depending on `release/`) and the
wallet reference builds as `LiteDoge-3.14.0.0.apk`.

## Node + wallet light-mode addendum (2026-12-08)

This archive also carries the node and the updated wallet:

- `NODE.md` — the node build, the supplied and published fixed peers added to
  `litedoge-tag/src/chainparamsseeds.h`, how to run `litedoged-linux-x86_64`, and the RPC
  settings for the wallet.
- `LiteDoge-3.14.0.0.apk` — wallet build with the optional **Light mode** (explorer index +
  direct P2P broadcast), so it can be tried without a node, and a read-only **Chain explorer**
  opened from the Node card (block hash and transaction over P2P from `4.1.228.165:17014` or
  node RPC, block height via node RPC, address via the explorer or the node wallet), and a
  **DeepSeek Coder** page with the **1.3B Q4_K_M** model bundled in the APK (834 MB) and an
  arm64 llama.cpp engine, so prompts are answered offline on the phone. The copied model is
  checked against its SHA-256 and recopied when it is damaged, answers stream token by token
  with a **Stop** button, and a single shared engine survives rotation without loading a second
  copy. The page carries coding tools: Ask/Explain/Fix/Tests/Review instructions, fill-in-the-
  middle completion, a language/stack hint, 192/320-token budgets, multi-turn context with
  **Continue**, **New chat** and **Copy answer**, plus Dogee, a rendered 3D-film-style portrait of
  the LiteDoge Shiba on a blue logo-tagged collar. Idle, blink and mid-word frames bring him to
  life, and his speech bubble follows the answer as it streams. He also has a home-page card, four
  remembered styles (Shibe, Tutor, Comic, Zen), a picker for every English/Australian voice, replay
  and stop controls, a microphone for spoken prompts, secret redaction before anything is spoken, a
  voice/mic self-check that reports what the phone actually has, and a teaching loop with Try it /
  Another example / Quiz me, lesson counts and a daily streak. The lesson bank holds one hundred
  distinct coding, crypto, wallet and lore lessons, including twelve on Bill's bot (the multi-coin
  tip/soak/faucet bot Dogee calls his salvation and the community's strength). A Story button tells
  LiteDoge's 2015-to-today little-brother story from local text; the tutor carries a compact
  creator/bot/portfolio/watch/story/timeline/code card instead of the full guides, so lessons and
  follow-ups use the real screens without a huge prompt. Lessons come from a saved no-repeat deck:
  all one hundred are dealt before any repeats, preferring a different category each time. Fixed
  creator, bot, portfolio, watch, story and timeline questions are answered verbatim, not by the
  model; Home's last refreshed LDOGE balance, Multicoin's last portfolio snapshot and Markets' cached
  quotes can be read back with a timestamp and no model arithmetic. Pasted keys/seeds trigger a
  confirmation, and a fact lint corrects the highest-risk claims. A tutor context is trimmed after
  six turns with the card and visible transcript preserved. The home card has a **Dogee by Shawn Macgregor (Vash)**
  byline that opens About/credits and licences, and **Voice → Dogee report card** shows prompt-budget,
  lesson, TTS/mic and memory checks plus a 30-question on-device model smoke test (quick 5 or full
  30, cancellable); no alternate 1.5B/3B model was available on this build host, so no model-upgrade
  benchmark is claimed. Dogee knows his creator is Shawn Macgregor (Vash) and says so in the story and
  when asked. Home also carries the six-step **node RPC guide** (a copyable `litedoge.conf` block,
  the 17014/17015 split and a button to **Node**) and a **LiteDoge Pay** card that states the
  merchant mission now being undertaken and the future-of-finance direction behind it. The APK is
  837 MiB (877,218,655 bytes, sha256
  `c4b9aaefbe10ae04afea9750cdfb240f1e880a10fcd08e0827fac0d126a8bdfa`) and is sideload-only; the
  GitHub button only opens the upstream repository. The P2P node is
  explorer-only and is not a wallet broadcast seed. Node mode remains the default and the
  original RPC path is unchanged.
- `LiteDogePay-0.1.1.apk` — current Pay build, including the mainnet/testnet guard.

The node ran in the build VM but all peers refused port 17014 from that host, so it stayed at
height 0 with zero connections. The wallet's new peer handshake, explorer/UTXO derivation and
block/transaction RPC pass the nineteen loopback suites (the explorer's P2P fetch was tested
against a loopback peer, because `4.1.228.165:17014` was unreachable from this VM); a live peer,
live explorer, funded send
and the new UI on a device were not verified. Details and limits are in `NODE.md` and
`reference/litedoge-android/README.md`.
