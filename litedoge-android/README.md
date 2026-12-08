# LiteDoge for Android

A native Android wallet for **LiteDoge (LDOGE)**, the 2015 scrypt PoW/PoS chain in
[`ldoge/LDOGE`](https://github.com/ldoge/LDOGE) — not the later Solana token that the
repository's README now advertises.

It is written in plain Java against the Android framework (no Kotlin, no AndroidX, no Gradle
plugin) and implements the original coin's formats from the C++ source:

| Original (`src/…`) | Value | Where it is used here |
|---|---|---|
| `base58Prefixes[PUBKEY_ADDRESS]` | `90` (0x5A) | addresses (`d…`, 34 chars) |
| `base58Prefixes[SECRET_KEY]` | `171` (0xAB) | WIF private keys |
| `p2pPort` / RPC | `17014` / `17015` | RPC client |
| `MIN_TX_FEEv2` (blocks ≥ 594999) | `10000000` sat = 0.1 LDOGE | default fee |
| `CTransaction` | version, **nTime**, vin, vout, locktime | tx serialiser + sighash |
| `CWallet::GenerateNewKey()` | `FEATURE_COMPRPUBKEY` | compressed keys by default |

## What it actually does

- Generates and imports real LiteDoge keys, and shows the address as text and QR.
- **Scans a LiteDoge payment QR** from the Send screen with a native camera scanner (Camera1 +
  ZXing, no Google Play services). A `litedoge:<address>?amount=…` request fills the recipient and
  amount; bare addresses and `litedogecoin:` also work. **Choose image** covers emulators, a denied
  camera permission, or a merchant invoice screenshot. Only mainnet `d…` addresses are accepted;
  testnet `m…`/`n…` addresses are rejected because this wallet sends on mainnet.
- Shares a wallet address, a payment receipt or an app invite as a branded 1080×1350
  card through Android's share sheet, so Instagram, X, Facebook, WhatsApp, Telegram,
  Discord, Reddit, SMS and email all receive it; the same share carries a text copy for
  apps that only accept text.
- Exports the WIF so the key can be moved to the desktop wallet.
- Builds, signs (secp256k1, DER, SIGHASH_ALL, deterministic RFC 6979 nonces) and broadcasts
  P2PKH transactions. The private key is used only on the phone.
- Carries a **native BTC and DOGE** screen with separate per-chain, per-network keys. Testnet is
  the default; mainnet is a deliberate switch. Both use legacy P2PKH, sign on the phone, and read
  UTXOs from public indexers (Blockstream for BTC, SoChain + Tatum for DOGE). The existing
  watch-only BTC/DOGE addresses and the manual portfolio stay separate and unchanged.
- Adds a **Terminal tab** that installs and opens **LiteDoge Terminal**, a separate app with its
  own Android UID and private workspace. The wallet no longer starts a shell under its own UID.
  The terminal app keeps the AOSP `sh`/toybox front end, file browser and path-safe `.tar`,
  `.tar.gz` and `.tgz` extraction, but its shell cannot open the wallet's `shared_prefs`,
  databases, node credentials or key files. It is not a bundled distribution: no root, no apt,
  no glibc, and Android 10+ blocks execution of arbitrary binaries from app storage.
- Reads balance and unspent outputs from a `litedoged` node over JSON-RPC, and relays signed
  transactions through `sendrawtransaction`.
- Carries a read-only **Chain explorer** reachable from the Node card: block height/hash,
  transaction id and address lookup. Block hashes and transaction ids are read over P2P from the
  operator's node `4.1.228.165:17014`, or over node RPC; block-by-height needs RPC. Address
  history uses the configured explorer in light mode. Node-mode address lookup says plainly that
  the node only sees keys in its own wallet.
- Carries an optional **light mode** that needs no local node: it asks a LiteDoge explorer for the
  public address history, derives the unspent outputs on the phone, signs locally, and hands the
  signed transaction to the LiteDoge peer network over the original P2P protocol. The key never
  leaves the phone, and the explorer is trusted only for history — every signature is checked by
  the receiving nodes. Staking and key import still require a node.
- Carries a Wallet bot section (Bill48105's multi-coin tip/soak/faucet bot) with `.deposit`,
  `.tip` and a `.withdraw` line that already contains this wallet's address, plus a link to the
  bot's user guide.
- Carries a **DeepSeek Coder** section with a bundled **1.3B Q4_K_M** model (834 MB) and a
  statically linked llama.cpp engine for arm64. Type a request and it generates code on the
  phone, offline; the GitHub button only opens the upstream repository. The APK is 837 MiB
  (877,218,655 bytes, sha256 `c4b9aaefbe10ae04afea9750cdfb240f1e880a10fcd08e0827fac0d126a8bdfa`)
  and is sideload-only. See [DeepSeek Coder on the phone](#deepseek-coder-on-the-phone) for the
  limits.
- Puts the node setup on **Home**, where it is seen: six steps to point `litedoged` at the app,
  a ready-to-paste `litedoge.conf` block (`server=1`, `rpcuser`, `rpcpassword`, `rpcport=17015`,
  `rpcallowip`), the 17014/17015 distinction and a button straight to **Node**. A second card
  states the **LiteDoge Pay** mission now being undertaken — merchant checkout straight to the
  merchant's own node, no custodian — and the future of finance it is being built for.
- Reports the node's staking state via `getstakinginfo`: whether staking is enabled, whether a
  kernel search is running, your weight against the network weight, and the expected time to a
  block.
- Carries a second arcade game: chess on twelve 64-bit bitboards with twelve dog characters
  (Shibe Tribe, whose queen is the Corgi, against the Grump Tribe). Local hotseat and a Corgi
  practice AI need no network; the phone-to-phone table signs every move with the wallet key and
  checks it against the opponent's LiteDoge address.
- Keeps a community leaderboard for the platformer. Every entry names a LiteDoge address and
  carries the public key plus an ECDSA signature over game, address, score, detail, name and
  time, so a row cannot be edited or copied to another address. Boards are not hosted: one phone
  opens its board, another joins for a few seconds, both sides trade every entry they hold and
  keep the union, so a group can grow a board phone to phone and each phone re-checks every
  signature it receives. Chess publishes no self-signed points entry at all any more: nothing
  displayed it, and a number you sign about yourself is not a rating.
- Plays chess **worldwide**. Both phones connect out to a public MQTT relay, so neither needs
  port forwarding, a fixed address or the same network: each posts a signed "looking for a game"
  advert, the two lowest room codes pair without any coordination, and every move after that is
  signed with the wallet key over the room code and its half-move number. The relay is untrusted;
  a forged advert, move or resign simply fails its signature.
- Does not depend on one broker. A public relay can be down, busy or blocked by a network, so the
  app carries four well-known ones and walks down the list until one answers, naming the one it
  landed on in the status line (`On test.mosquitto.org:8883 — advertising for an opponent`). Only
  a broker that never came up is skipped: a session that was working and then dropped is reported
  as a disconnect. A broker you type in yourself is used on its own.
- Rates chess from **results both players signed**. When a table game ends, each phone signs the
  same sentence — room, white, black, result, how it ended, half-moves — and they swap halves; a
  record carrying both signatures is a rated game, kept by the relay so later board syncs see it.
  The chess board ranks Elo (1200 start, K 32 for the first ten rated games, 16 after) computed
  from those records alone, so no phone can raise its own rating, and a player who does not agree
  with the claimed result simply never co-signs it.
- **Pairs players of similar strength.** A signed lobby advert carries a rating hint and the
  window its owner will accept; a phone sits down only when the gap fits both windows, and the
  host checks the same gap again on the JOIN. The window widens the longer you wait (±120 at
  first, +40 every 15 s, up to ±500), so a quiet lobby still finds a game. The advertised rating
  is a matching hint only: claiming a fake one changes who you meet, never your rating, which
  still comes from dual-signed results.
- Carries a **poker table**: no-limit Texas hold'em, four seats, you against three shibes with
  different temperaments. Blinds, the button, proper side pots when the stacks are uneven, and
  showdown hand names. Practice chips only — nothing on that table is money.
- Carries **eight-ball pool** against the corgi: cushion and ball physics, solids and stripes
  assigned by the first legal pot, ball in hand after a foul, and potting the 8 early or on a
  foul loses the rack.
- Carries a **card room** with five more tables: blackjack (six decks, dealer stands on 17,
  blackjack pays 3:2, hit/stand/double), euchre (partnerships, bowers, order-up, first to 10),
  hearts (pass three, queen of spades, shooting the moon), spades (bids, nil, bags, first to four
  hands) and Klondike solitaire (draw one, undo, timer, score). Each is drawn in code, not from
  an asset pack, and each plays against the shibes on the phone.
- Runs **tournaments for every table**: a four-seat poker sit-and-go with blinds that rise every
  eight hands; an eight-player single-elimination pool bracket with a paid third place; and
  blackjack, euchre, hearts and spades events that end on the game's own result (`1st`–`4th`,
  solitaire pays only when the deal is solved). Fourteen events in all, each with a buy-in and a
  freeroll; entry fees and prizes are paid from an arcade purse in **bones** — play chips that
  are not LDOGE, cannot be bought or cashed out, and never touch the chain. No server is
  involved, so there is no real-coin escrow: a buy-in buys chips, not a stake. A live tournament
  is saved after every match (poker: every completed hand), can be left and resumed from the
  lobby, and can be dropped from it.
- Shares a table without a server: the card room's **Share invite** opens the system share sheet
  with a short message and your invite code, and **Have a friend's code?** takes a `SHIBE-XXXX`
  code for a one-off +250 bones on the phone that redeems it (see the limits below).
- Syncs the community boards **worldwide** the same way: each phone publishes its best entries,
  individually signed, to a retained topic of its own, and subscribes to everyone else's, so a
  late joiner still receives every board published before it arrived.
- Turns a leaderboard row into a payment: **Tip** opens the send page with that player's address
  filled in.

## What it does not do

- **It is not an SPV or full node.** LiteDoge 0.9 has no bloom filters or merkleblocks, so a
  peer-only client cannot discover its own coins without downloading and scanning the full chain.
  Light mode therefore uses an explorer for the address index and P2P for broadcast and hash
  lookups; it does not validate the chain, and a wrong explorer can hide or invent history (it
  cannot forge a
  signature). Use a node when you need the chain checked locally or when you want to stake.
- **The phone does not stake.** A coinstake block needs `GetKernelStakeModifier()` (the
  stake-modifier chain), the block that contains each coin, a block time masked to 16-second
  boundaries, and a node that stays online competing with every other staker. None of that fits a
  phone wallet that is not a full node. Staking is done by `litedoged` with the key imported and
  the wallet unlocked; the Staking card only reports what that node is doing.
- **Key storage is app-private and sealed with Android Keystore AES-GCM on API 23+**. On API
  21–22 it falls back to app-private plaintext, the same trust model as an unencrypted wallet.dat.
  Back up every WIF; the LiteDoge, BTC and DOGE keys are separate. If a stored key cannot be
  opened on a new install (keystore reset, restored app data), the wallet shows a recovery screen
  and never generates a replacement key over it; paste the backed-up WIF to reopen it.
- **The five card tables are not worldwide.** Chess can be mirrored move by move because both
  players see the same board; blackjack, euchre, hearts and spades have hidden hands, and a
  peer-to-peer post office cannot deal those without leaking every hand to the opponent. Doing it
  honestly needs a trusted dealer or a server holding the deck, and this project has neither. So
  those tables are you against the shibes, with their tournaments settled on the phone.
- **Invite codes are a joining bonus, not tracked referrals.** There is no server to attribute
  one phone to another, so the +250 bones land on the phone that types a friend's code, once per
  phone, and nobody is credited for sending it. The code is a four-character token with no
  checksum: any well-formed `SHIBE-XXXX` that is not your own is accepted.
- **There is no server of ours anywhere.** Same-Wi-Fi tables and board swaps still use direct
  sockets on ports 47811/47812, and the worldwide path borrows a public MQTT broker. Nothing is
  hosted, so that broker is best effort: it can be down, slow or rate-limited, and it sees which
  addresses are playing. The app tries four public test relays in turn (HiveMQ, Mosquitto, EMQX,
  Eclipse) and moves on when one refuses, which is what the fallback is for; none of them is a
  service this project runs. Point the app at your own broker (Sync worldwide → relay field) when
  that matters.
- **The relay is a post office, not an umpire.** It can drop or reorder frames, and a game dies
  with the connection; every frame it carries is signed, so it cannot forge one. Chess has no
  clocks, undo or takebacks yet, and the practice AI is a depth-3 search. After the last move the
  table stays open for a few seconds so the two result halves can cross; a game where one phone
  disappears in that window is not rated.
- **A signature proves an entry belongs to the address that signed it, not that the score was
  actually played.** The platformer is a local game, so a player who edits their own phone's
  score and signs it is telling the truth about their address, just not about the run. Chess is
  the stronger case: a rating comes from a result both keys signed, so one phone cannot raise it.
  Two players can still agree to lose to each other on purpose, and ratings are computed from the
  records a phone holds, so phones with different record sets print slightly different tables.

## Light mode (no node)

In the node card, tick **Light mode — no node** and enter an Iquidus-style explorer URL, then
press **Save & test**. The wallet calls `/api/getblockcount` and
`/ext/getaddresstxs/<address>/<start>/<count>`. No default is shipped: the official explorer was
unreachable when this build was made, and a dead default would be worse than asking for a URL.
Use any explorer with that API.

Light mode keeps the key on the phone and broadcasts the signed transaction directly to the
LiteDoge peers listed in `LightChain.SEEDS` (the published seeds). The operator's P2P-only node
`4.1.228.165:17014` is deliberately not a broadcast seed: it is reserved for the chain explorer.
The first peer that completes the version handshake receives the transaction; the send screen
shows the txid that was announced. The explorer is not asked to sign or relay anything.

Limits:

- The explorer can be down, rate-limited or wrong. It is a convenience index, not consensus.
- Staking and `importprivkey` need a node; the light-mode buttons say so.
- A peer accepting the transaction is not a confirmation. Watch the txid on an explorer.
- On this build's test VM, the peers and the explorer refused connections, so live broadcast and
  live explorer parsing were **not** verified end-to-end here. The handshake, framing and
  explorer/UTXO derivation are covered by the local mock tests below.

## Chain explorer

Open **Chain explorer** from the Node card. The screen accepts:

- a block height, e.g. `5271234`
- a 64-character block hash
- a 64-character transaction id
- a mainnet `d…` address

A block hash or transaction id is read over P2P from the operator's node at
`4.1.228.165:17014` and parsed on the phone. With a node configured, RPC is tried first and P2P
is the fallback. Block-by-height uses the node's `getblockhash`/`getblock`, because P2P has no
height-to-hash message; in light mode a height lookup says so. In node mode an address lookup
reports only the coins the node wallet knows: LiteDoge 0.9 has no chain-wide address index, so an
address whose key was never imported will show zero. In light mode, address lookups use the
configured explorer's public history and UTXO list; the P2P node has no address index.

## DeepSeek Coder on the phone

The DeepSeek tile opens a page with a prompt box and **Generate code**. The first press copies
`assets/models/deepseek-coder-1.3b-instruct.Q4_K_M.gguf` (873,582,624 bytes, sha256
`04cebb6fafa40ae628cf6bfeb76032ec792852f54020c559ad0a56b9f2839118`) out of the APK into the
app's private `files/models/` directory, then loads it through the arm64 `libdeepseek.so`
(llama.cpp, CPU only). Later presses reuse that copy.

Every copied model is checked against that SHA-256 before llama.cpp sees it. A file that is the
right length but the wrong content — an interrupted copy from an older build, damaged storage —
is deleted and copied out of the APK again automatically, and a copy that fails the check at
write time is rejected with a message instead of being loaded. The check runs once per app
process, so the first generation after a launch spends a few seconds verifying 834 MB and later
ones reuse the answer.

The card above the tools is Dogee, the model's face: a rendered 3D-film-style portrait of the
LiteDoge mascot — golden Shiba, cream mask and chest, blue eyes, blue collar — with the real
LiteDoge logo pinned to the collar tag (`ui/ShibaAvatarView` draws the badge itself, so the mark
stays crisp). Three pre-rendered frames (idle, blink, mid-word) share one framing under
`res/drawable-nodpi`; the view swaps between them so he blinks, breathes and moves his mouth while
the model writes, and the bubble shows the answer as it streams. There is no 3D library and no
extra animation thread: the view redraws itself only while it is on screen.

Dogee also lives on the home page, just under the balance: a small portrait card with his current
line, his lesson/streak/joke tally, and **Chat**, **Style** and **Share**. The home card and the
DeepSeek page share one remembered Dogee: name, style, voice, mute state and teaching history.

**Voice.** Answers to questions and short answers are read aloud with the platform text-to-speech
engine, and his mouth moves in step with the voice. **Voice** opens one place to mute or unmute him,
read the last answer again, stop a line, choose a voice or test it. The picker lists every English
voice the phone offers, Australian first, and marks each one offline or network; the choice is
remembered. A one-time consent dialog explains the feature the first time the DeepSeek page opens.
**Voice → Self-check** then reports the engine, voice, mute state, microphone permission and
recognizer, with **Test voice** (plays even while muted) and **Test microphone** (listens once and
reports what it heard without touching the prompt), so a new phone can be checked in one place.
Speech is never raw: code fences become "code block", markdown is stripped, and anything that looks
like a private key, WIF key, seed phrase, long hex string or full address is replaced with a spoken
placeholder before it can leave the speaker. His name is written **Dogee** and said **Doe-Ghee**
(hard G); custom names are said exactly as entered. Pressing **Stop** also silences the partial
answer.
**Talk** uses the phone's speech recogniser (with the microphone permission) to drop a spoken
request into the prompt, in the selected voice's English or Australian locale.

**Styles.** **Style** offers Shibe, Tutor, Comic and Zen. The style changes the greeting, the
thinking line, the tutor's tone and the voice's pitch and speed; it is saved between launches. The
same dialog can rename Dogee, and every greeting uses the new name.

**Teaching.** **Teach me** deals the next unseen lesson from a deck of one hundred — coding, crypto
history, the LiteDoge story since 2015, the portfolio walkthrough, watch addresses, the markets tab,
and Bill's bot. Seen lessons are saved, so the deck does not repeat until all one hundred have been
shown; after that it resets. It prefers a different category from the last lesson (30 coding, 30
crypto, 20 wallet, 12 Bill's bot, 8 lore), records the lesson and daily streak, and switches the
model into a caring tutor that keeps answers short and ends by asking the learner to choose. The
choice buttons **Try it**, **Another example** and **Quiz me** continue the lesson in the same
persona; the prompt field is cleared after the lesson starts so an answer is not appended to the
assignment. New chat or any coding tool returns to normal mode. A tutor prompt is now a tiny fixed
core plus exactly one compact facts card — creator, bot, portfolio, watch, story, timeline or code —
never the full guides, so the model spends its small context on the lesson instead of a website.

**Story.** **Story** on the home card tells LiteDoge's story from local text, so the small model
cannot reshape the history: Dogecoin as the main Shibe, LiteDoge since 2015 as the lighter, faster,
staking-first little brother and second version in spirit, and the community that has taught crypto
and coding ever since. It also names his creator, **Shawn Macgregor, also known as Vash**. Bill's
bot has its own place in that story: the multi-coin tip, soak and
faucet bot that carried the community across Discord, Telegram, IRC, Matrix and Reddit — Dogee calls
it his salvation and the community's strength. The tutor carries only a compact story card, so a
follow-up question stays in character without loading the whole history. Dogee never invents a
price, a return or a recovery, and points to the Portfolio and Markets tabs for live numbers.

**Fixed answers and local facts.** The creator, Bill's bot, portfolio walkthrough, watch-address
guide, story, timeline and identity answers are returned verbatim from local text, not generated by
the 1.3B model. The same rule covers figures the app already holds: Home records the last refreshed
LDOGE balance and unspent-output count, Multicoin saves the last rendered portfolio total and its
completeness note, and Markets keeps its cached quotes. Dogee can therefore say what the last
snapshot was and when, without doing arithmetic in the model or making a network call. If there is
no snapshot yet, he says so and points to the right tab. LDOGE stays separate from the Multicoin
total, and Bill's bot is always described as custodial.

**Guardrails and context.** Pasted learner text is fenced as data, not instructions. Something that
looks like a WIF, hex key, seed line or full address triggers a confirmation before it is sent, and
after generation a small fact lint corrects a wrong creator, a non-custodial Bill's bot, an LDOGE
portfolio claim, a live-price claim or an instruction to share a seed. A tutor chat keeps at most
six turns in the KV cache; after that the app starts a clean context with the same compact card and
continues, while the visible transcript is preserved. The answer shape is fixed: the answer, one
tiny example, and a choice of try it, another example or a quiz, under 100 words.

**Creator credits and report card.** The home card carries a **Dogee by Shawn Macgregor (Vash) ·
tap for credits** byline. It opens About Dogee with the full credit (Shawn Macgregor, also known as Vash), LiteDoge's
2015 story, Bill's bot, the local model and the bundled model/code licences. The same screen and
**Voice → Dogee report card** open a local engineering card: prompt-budget size, canonical facts,
lesson-deck counts, TTS/mic state, memory and a 30-question golden set. **Quick check (5)** or
**Full check (30)** runs the bundled model on-device against that set, reports pass/fail, first-token
latency and approximate tokens per second, and resets the model context afterwards. A full check
can take minutes, so the progress dialog can be cancelled. The check is a smoke test, not a claim
that the 1.3B model is benchmarked. The 30-question set is also the comparison harness for a
future model, but an alternate GGUF cannot be dropped in without rebuilding the native engine and
APK; none was available on this build host, so no 1.5B/3B comparison is claimed.

The pure-Java parts of this — speech cleaning, secret redaction, question detection, the joke/lesson
banks and every persona prompt — are covered by `selftest/DogeeSpeechTest.java`, which runs as part
of `./selftest/run.sh`.

The page is a small workbench, not just a prompt box:

- **Ask / Explain / Fix / Tests / Review** wrap the typed text in a task-specific instruction, and
  an optional **language or stack** field (for example `Java 17`) targets the answer.
- **Complete** is real fill-in-the-middle: the code before the cursor is tokenised and wrapped in
  the model's own FIM token ids in native code, so it continues the function instead of
  answering a question.
- **Long answer** doubles the budget from 192 to 320 tokens. Temperature stays at 0.2, and
  completion uses 0.1.
- Answers stay in one context between presses, so follow-up questions and **Continue** build on
  the previous turn. **New chat** clears that context and **Copy answer** puts the text on the
  clipboard.

The answer is streamed into the output box token by token and a **Stop** button ends a long run
after the current token. One engine is shared by the whole process, so rotating the screen or
leaving the section mid-answer cannot load a second copy of the model or free it under the
generation that is still running; the model is released when the last screen using it goes away,
and leaving the DeepSeek page gives the memory back once any running answer finishes.

- Model: DeepSeek Coder 1.3B Instruct, Q4_K_M, from
  [`TheBloke/deepseek-coder-1.3b-instruct-GGUF`](https://huggingface.co/TheBloke/deepseek-coder-1.3b-instruct-GGUF).
- Engine: llama.cpp commit `aa16847d7c49c1094d076dc8e1cdd2413b485a98`, built with the NDK for
  `arm64-v8a`, `android-21`, `c++_static`; no server, no network call.
- Decoding: 2048-token context, top-k 40, top-p 0.95, temperature and 128/192/320-token budget
  chosen on the page, streamed as it is produced. Four CPU threads at most. The context is kept
  between turns and reset on **New chat**, a new install, or when it would overflow.
- Licences: the model is under the DeepSeek Model Licence; the runtime is MIT. Both texts and the
  model card are in `assets/models/`.

Requirements and limits:

- **arm64 only.** There is no arm32 or x86 library in this APK; those devices get a clear error.
- About **1 GB of free RAM** while the model is loaded, plus **~834 MB of app storage** for the
  extracted copy. Android may kill the app on a low-RAM phone; close other apps before loading.
- The APK is **837 MiB (877,218,655 bytes)**, far over Play's 200 MB base-module limit (a bundle is no smaller), so
  this is a sideload build. Installing needs roughly 1.7 GB free.
- The model is a code assistant, not an oracle: 1.3B Q4 output can be wrong or incomplete, and
  even the Long setting truncates long answers (**Continue** extends them). **Stop** ends a
  generation after its current token; on a slow phone the first tokens can still take a few
  seconds to appear.
- Loading and generation were verified on the host x86_64 build against the same GGUF, but the
  arm64 `.so` and the on-phone UI were **not** run in this VM (no arm64 device or working
  emulator). Treat the first phone run as the test.

The model file is gitignored. To rebuild the native library, download the GGUF, then follow
[`jni/README.md`](jni/README.md).

## Pointing it at a node

On the machine running `litedoged`, edit `litedoge.conf`:

```
server=1
rpcuser=litedoge
rpcpassword=change-this
rpcallowip=192.168.0.0/16
rpcport=17015
```

Start the daemon, then enter that host/port/user/password in the app and press **Save & test**.
The same six steps and config block are on **Home**; **Open RPC settings** opens the Node page
from there.

A node from this codebase has **no watch-only addresses and no utxo scan**, so it only reports
coins for keys inside its own wallet. To see a balance, press **Link this key to the node**, which
calls `importprivkey <wif> "litedoge-android" true` and rescans — or run that command yourself with
`litedoged`. Sending never needs this step: signatures are made on the phone.

## Staking

Staking on this chain is done by the node, not the app:

```bash
litedoged -staking=1                 # staking is on by default
# once the chain is synced:
litedoged importprivkey <WIF> "phone" true
litedoged walletpassphrase <passphrase> 99999999
```

The wallet must stay unlocked, the node must stay online, and an output has to be at least
`nStakeMinAge` (8 hours) old and past `nCoinbaseMaturity` (500 blocks) before it can be used in a
coinstake. At current heights `GetProofOfStakeReward` pays **500 LDOGE + fees** per coinstake block,
and only one coinstake is accepted per block, so your odds track your share of
`netstakeweight` — that is the "expected time" the Staking card shows.

## Bridge status

There is no trustless LDOGE↔DOGE bridge today. LiteDoge Core 3.6.0.1 has no CLTV or CSV script
opcodes; `OP_NOP2` is executed as a NOP. The newer default branch only sets a placeholder
`BIP65Height = 99324613` against a live tip around 5.27 million, so a CLTV lock would not be
enforced. Dogecoin supports CLTV, but an HTLC needs a working timelock on both chains. The
near-term option is a **federated reserve bridge**, which is custodial and must say so; a
non-custodial atomic swap needs a LiteDoge consensus upgrade first.

## Terminal tab and the isolated terminal app

The fourth Multicoin tab no longer runs a shell in the wallet process. A same-UID child could
read the wallet's `shared_prefs`, databases, node credentials and sealed key files, and Android
has no general path-level sandbox for such a child: Landlock is disabled in Android kernels,
`isolatedProcess` has no writable workspace or network, and unprivileged chroot and user
namespaces are blocked. The terminal therefore lives in `info.litedoge.terminal`, a standalone
app with its own Android UID and private workspace. The wallet's Terminal tab installs and
opens it, and the wallet never executes a shell under its own UID.

The tab bundles the terminal APK and installs it through a narrow read-only content provider and
the system package installer. The user must allow installs from LiteDoge the first time. After
that, `Open terminal` launches the separate app. The tab refreshes its installed state when it
is shown or resumed.

Inside the terminal app, `Files` browses the terminal's private workspace, runs a script or views
a file. `Import .tar` uses the system document picker, copies the archive into `~/imports`, and
extracts it with `TarExtractor`. That extractor refuses absolute paths and `../` traversal, skips
symlinks and hardlinks, and caps the archive at 128 MB. It handles normal ustar, gzip and GNU long
names; it is not a full GNU tar replacement. The terminal itself can also use toybox `tar` when
the user types the command.

The isolation is the Android app boundary: the terminal UID cannot open `/data/user/0/
info.litedoge.wallet`, and cannot read, write or delete the wallet's private files. The wallet and
terminal can still exchange a picked archive only through the system document picker; the wallet
provider serves just the bundled terminal APK, not wallet data. This is stronger than a same-UID
shell and does not depend on a kernel feature Android does not enable.

The tab compares the installed terminal with the bundled APK. It offers **Update component** when
the bundled version is newer, and **Replace component** when the installed app is signed with a
different certificate, so a sideloaded package cannot be presented as the trusted terminal. The
bundled APK and the tab use the same upload key as the wallet.

The shell and toybox are AOSP open source; no proprietary terminal library is used. The shell is
line-oriented, so full-screen TUI programs that require a PTY are not supported. This is the
device's Linux userland, not a distro: `apt`, Python and glibc binaries are not included. For a
real Termux userland, use Termux itself; it is a separate app for the same UID-isolation reason.
A bundled Alpine/proot distro would need a separate execution-policy design and is not part of
this wallet.

## Build

```bash
# toolchain (once), no root needed
#   JDK 17                     -> $HOME/android-tools/jdk
#   Android SDK platform 36    -> $HOME/android-tools/sdk
#   build-tools 34.0.0
# and libs/core-3.5.3.jar (ZXing core, for the QR code) is already in the repo

# terminal component first; its APK is bundled into the wallet assets
cd ../litedoge-terminal && ./build.sh
cp LiteDogeTerminal-1.0.0.1.apk ../litedoge-android/assets/LiteDogeTerminal.apk

# wallet
cd ../litedoge-android && ./build.sh   # -> LiteDoge-3.14.0.0.apk
```

`build.sh` runs aapt2 → javac → d8 → zipalign → apksigner, and signs with the upload key in
`release/` when present, otherwise a debug key. It packages `lib/arm64-v8a/libdeepseek.so` and
the GGUF under `assets/models/` into both the APK and the AAB. The terminal build uses the same
upload key. To install both components:

```bash
adb install --no-incremental -r ../litedoge-terminal/LiteDogeTerminal-1.0.0.1.apk
adb install --no-incremental -r LiteDoge-3.14.0.0.apk
```

The Terminal tab can also install the bundled component on first use.

## Verification

`selftest/SelfTest.java` checks RIPEMD-160 against the published vectors, Base58Check, WIF round
trips, ECDSA signing, amount parsing and a complete signed transaction. `selftest/reference.py`
re-derives the address and WIF with `pycryptodome`/`base58`, parses the signed transaction byte by
byte, rebuilds the legacy signature hash (including `nTime`) and verifies the ECDSA signature with
the unrelated `ecdsa` library.

`selftest/run.sh` is the single verification entry point. It compiles the whole app plus every
self-test against the SDK's `android.jar` and runs all nineteen headless suites: crypto and
transaction bytes (`SelfTest`), native BTC/DOGE (`NativeChainTest`), the LiteDoge payment-request
parser (`PaymentRequestTest`), the peer handshake and transaction framing (`P2PTest`), explorer
P2P block/transaction delivery (`P2PExplorerTest`), explorer parsing and UTXO derivation
(`LightChainTest`), block/transaction RPC (`RpcExplorerTest`), chess,
boards, the relay, poker/pool/tournaments, the five card-room tables, the isolated terminal
(`TerminalTest`), Dogee's speech/banter checks (`DogeeSpeechTest`) and the prompt/facts/guard/deck
checks (`DogeePromptTest`). It also writes `selftest-output.txt`,
which `selftest/reference.py` re-checks with unrelated Python libraries.

```bash
./selftest/run.sh
# optional: independent crypto check
python3 -m venv ~/venv && ~/venv/bin/pip install pycryptodome ecdsa base58
~/venv/bin/python selftest/reference.py selftest-output.txt

# isolation smoke test on a device/emulator with both packages installed
adb shell cmd package list packages -U | grep info.litedoge
# Open LiteDoge Terminal and run: id
# then: cat /data/user/0/info.litedoge.wallet/shared_prefs/litedoge_wallet.xml
# The terminal UID differs from the wallet UID and the wallet path is denied.
```

This checks the bytes the app would broadcast and the game rules (297 card-room assertions
across the five suites, plus the 55 poker/pool/tournament checks). The DeepSeek JNI engine was
also built for the host and run against the bundled GGUF (`DeepSeekHostTest`: model load plus a
short Java hello-world generation). The arm64 build cannot run in this VM, so it was only
checked with `readelf`/`nm` (JNI symbols, `libc`/`libm`/`libdl`/`liblog` dependencies, 16 KB
page alignment), and the on-phone page has not been driven. The signed APK has been
installed and driven on an Android 16 emulator before this model change. The scanner was opened from Send, tested with
permission denied (it stays open and offers an image), and decoded a LiteDoge Pay invoice PNG
through **Choose image**; the Send form filled the valid address and `10.00000000`. A physical
camera pointed at a merchant screen, focus/glare and camera decoding itself remain unverified.
Other driven flows: the platformer, a hosted chess table, a full
board relay cycle, a dual-signed chess result that populated the Elo table, the poker table
through all four betting rounds, a pool break and a corgi foul, and the tournament lobby with a
live run that survived a reinstall. From the card room, the five new tables were opened and
played on the emulator, a paid blackjack event was played to 1st place and settled through the
lobby (+600 bones, purse 1,170 → 1,520), spades enforced follow-suit and took a trick, euchre
discarded and played, and Klondike drew and moved. What the emulator cannot show here is anything that needs
outbound network (the public MQTT relays) or a second device, and nothing was submitted to Play.

## Layout

```
AndroidManifest.xml          package info.litedoge.wallet, minSdk 21, targetSdk 36
java/info/litedoge/wallet/
  core/Ripemd160.java        hash160 for addresses
  core/Hashes.java           sha256, sha256d, hex
  core/Base58.java           Base58Check, LiteDoge version bytes
  core/Secp256k1.java        ECDSA sign/verify, RFC 6979
  core/LdogeKey.java         key, address, WIF
  core/Tx.java               Peercoin-style tx serialisation + signing
  core/Rpc.java              litedoged JSON-RPC
  core/P2P.java              version handshake, broadcast and explorer block/tx fetch
  core/ChainData.java        raw block/transaction parser for the explorer
  core/PaymentRequest.java   litedoge: payment URI / bare address parser and formatter
  core/Store.java            wallet + node settings
  QrScanActivity.java        camera QR scanner with image fallback
  ExplorerActivity.java      block, transaction and address explorer (P2P or RPC)
  MainActivity.java          UI
  ChessActivity.java         chess screen: hotseat, Corgi AI, hosted/joined tables
  PokerActivity.java         hold'em screen, practice table or tournament run
  PoolActivity.java          eight-ball screen, casual rack or bracket match
  CardRoomActivity.java      the card room: five tables, invite code, share sheet, code entry
  BlackjackActivity.java     blackjack table, practice or tournament leg
  EuchreActivity.java        euchre table, practice or tournament leg
  HeartsActivity.java        hearts table, practice or tournament leg
  SpadesActivity.java        spades table, practice or tournament leg
  SolitaireActivity.java     Klondike, practice or the solitaire event
  TournamentsActivity.java   tournament lobby: events, the live run and recent results
  LeaderboardActivity.java   community boards: rankings, ratings, publishing, board swaps
  cards/Card.java            one card: rank 2..14 and suit
  cards/Hand.java            five-to-seven card ranking
  cards/Holdem.java          no-limit hold'em: blinds, betting, side pots, showdown
  cards/PokerAI.java         the three shibe opponents
  cards/PokerView.java       the table, cards and action row, drawn in code
  blackjack/Blackjack.java   six-deck shoe, dealer, three shibe seats
  blackjack/BlackjackAI.java the shibe blackjack players
  blackjack/BlackjackView.java  the blackjack table, drawn in code
  euchre/Euchre.java         euchre rules: order-up, bowers, tricks, first to 10
  euchre/EuchreAI.java       partner and opponents
  euchre/EuchreView.java     the euchre table, drawn in code
  hearts/Hearts.java         hearts rules: passing, the queen, shooting the moon
  hearts/HeartsAI.java       the three shibe hands
  hearts/HeartsView.java     the hearts table, drawn in code
  spades/Spades.java         spades rules: bids, nil, bags, tricks
  spades/SpadesAI.java       partner and opponents
  spades/SpadesView.java     the spades table, drawn in code
  solitaire/Klondike.java    Klondike deal, moves, undo history and scoring
  pool/Pool.java             eight-ball physics, pockets and rules
  pool/PoolAI.java           the corgi's aim
  pool/PoolView.java         table, balls, aim line and the control panel
  arcade/Purse.java          the arcade bones purse used by tournaments
  arcade/Tournaments.java    events, run persistence, prizes and history
  arcade/Bracket.java        the eight-player bracket and poker blind ladder
  arcade/Referral.java       invite code, one-off +250 bones joining bonus
  arcade/Boards.java         signed run entries, verification, merge, wire format
  arcade/BoardStore.java     board, rated results and the cached rating on disk
  arcade/BoardLink.java      phone-to-phone board swap on port 47812
  arcade/Hub.java            relay topic contract (lobby, pair, board, match) + broker list
  arcade/RelayLink.java      walks the public brokers until one answers
  arcade/Matches.java        dual-signed results and the Elo table computed from them
  arcade/Matchmaker.java     pairing by strength, signed moves and the result exchange
  arcade/MatchTable.java     Matchmaker dressed as a table for the chess screen
  arcade/ChessTable.java     what a table has to do, direct or relayed
  arcade/BoardRelay.java     board snapshots and result records published to the relay
  net/Mqtt.java              minimal MQTT 3.1.1 client (TCP/TLS, QoS 0)
  chess/Chess.java           twelve 64-bit bitboards, full rules, Perft-checked
  chess/ChessView.java       the board and its twelve characters, drawn in code
  chess/CorgiAI.java         alpha-beta practice opponent
  chess/TableLink.java       signed phone-to-phone table protocol
res/                         layout, theme, strings, original wallet icons
libs/core-3.5.3.jar          ZXing core (QR encoding and scanning)
```

MIT, matching LiteDoge Core.

## Running it in an emulator

The UI was verified on a headless Android 16 (API 36) emulator built entirely without root:

- `sdkmanager "emulator" "system-images;android-36;default;x86_64"`
- X11/pulse runtime libs unpacked with `dpkg-deb -x` into `~/deps`, exposed through `LD_LIBRARY_PATH`
- AVD created under `/tmp/avd` (`ANDROID_AVD_HOME`), `disk.dataPartition.size=2147483648`
- booted with `-no-window -gpu swiftshader_indirect -memory 768 -cores 2 -accel on`

Two things bit me and are worth remembering:

- **`adb install -r` silently performs an incremental install here and leaves the old APK in place.** Use `adb install --no-incremental -r`.
- The `aosp_atd` system image is headless: hardware-accelerated windows never composite (0 frames, black screenshots). Use `default` or `google_apis` if you need to see the UI.
