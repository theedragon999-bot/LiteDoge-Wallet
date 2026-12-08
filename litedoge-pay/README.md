# LiteDoge Pay (starter)

A merchant checkout companion for LiteDoge. It pairs with a `litedoged` node, creates a fresh
receive address per sale, shows the QR, waits for the payment, and shares a receipt.

This is deliberately **not** a wallet: it never holds a private key and exposes no spending RPC.
The merchant node wallet can stay encrypted and locked.

## Status

The starter is a working vertical slice:

- Pairing screen with encrypted RPC password (`NodeStore` + `KeyVault`).
- Node test and health card: height, peers, protocol, staking state.
- New sale with exact LDOGE amount parsing.
- Fresh address from `getnewaddress`, a `litedoge:` payment URI carrying the amount and optional note, and a QR from ZXing.
- The wallet (`3.14.0.0+`) scans that QR from its Send screen and fills the recipient and amount. It also accepts an invoice image when the camera is unavailable.
- Mainnet-only checkout: a real `litedoged -testnet` returns `m…` addresses, which the wallet rejects at scan time, so the sale screen refuses to create an invoice from a testnet node instead of showing a QR that cannot be paid.
- Polling with `getreceivedbyaddress`: waiting, partial, paid, confirmed. Sequence tokens keep a slow result from an abandoned invoice out of the current one.
- Pairing saves the endpoint only after a successful test; the RPC password is sealed before any preference is written.
- Copy address and share a text receipt.
- No ledger, no branded receipt image, no kiosk mode yet. See `HANDOFF.md`.

Version `0.1.1`, package `info.litedoge.pay`, minSdk 23, targetSdk 36. API 23 is the first release with keystore-backed AES, so the RPC password is never stored in plain text.

## Build

From this directory:

```bash
JAVA_HOME=$HOME/android-tools/jdk \
ANDROID_SDK_ROOT=$HOME/android-tools/sdk \
BUNDLETOOL_JAR=$HOME/android-tools/bundletool.jar \
./build.sh
```

Requires Android SDK platform 36, build-tools 34.0.0 and JDK 17+. Without
`release/upload.keystore` + `release/upload-key.properties` the script signs with a debug key
(emulator only; Google Play rejects it). Do not commit a keystore or its passwords.

Install and launch:

```bash
adb install -r LiteDogePay-0.1.1.apk
adb shell am start -n info.litedoge.pay/.PairActivity
```

## Try it without a node

```bash
python3 tools/mock_node.py
```

Then in the emulator use host `10.0.2.2`, port `17015`, user `test`, password `test`. The mock
uses a valid mainnet LiteDoge address (`d…`), starts returning `10.0` after four seconds and one
confirmation after eight, so a 10 LDOGE invoice walks through waiting → paid → confirmed. On a
physical device use the computer's LAN IP instead of `10.0.2.2`.

Verified against the mock on an API 36 emulator: pairing with encrypted preferences, invoice
creation, paid/confirmed status and the QR. The QR decodes to
`litedoge:<address>?amount=10`, and LiteDoge Wallet `3.14.0.0` fills both fields from that image.

The RPC surface was also exercised against a real `litedoged` (`v3.6.0.1LiteDoge`), mainnet and
testnet: `getinfo` (including its `testnet` flag), `getblockcount`, `getstakinginfo`,
`getnewaddress`, `getreceivedbyaddress` (8-decimal amounts) and `listunspent` all match what
`NodeRpc` parses. A real mainnet node returns `d…` addresses (version `90`) and validates the
invoice address `dZDmszWMmPQKGTv6afW167UkFzppzhZBSf`; a real testnet node returns `m…` addresses
(version `111`) and rejects that mainnet address. The node was offline (no peers), so a funded
payment and chain sync are still untested.

## Trust model

- `NodeRpc` only calls `getinfo`, `getblockcount`, `getstakinginfo`, `getnewaddress`,
  `getreceivedbyaddress`, `listunspent` and `validateaddress`.
- Plain HTTP is refused for public hosts; loopback, private LAN ranges and `.local` names are
  allowed because a stock `litedoged` speaks HTTP.
- For production, put a small read-only RPC proxy in front of the node and allowlist those
  methods. RPC credentials alone would otherwise permit `sendtoaddress` and `dumpprivkey`.
- Back up the merchant node wallet. LiteDoge Pay cannot recover funds and has no refund path.

`litedoged` listens for peers on P2P port `17014` and for this app on RPC port `17015`
(testnet RPC `27015`). Point Pay at the RPC port, not at a peer address.

See `HANDOFF.md` for the build plan, open questions and the handoff instructions.
