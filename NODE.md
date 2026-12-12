# LiteDoge node + Android wallet handoff

> **Core version:** this handoff built `v3.6.0.1LiteDoge`. The LiteDoge core development
> repository now ships
> [3.6.1.9](https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/tag/3.6.1.9) with 222
> checkpoints and builds for Windows, Linux and macOS. The RPC calls the wallet uses were run
> against the official 3.6.1.9 daemon and all answered, so this guide still applies. Use 3.6.1.9
> for a new node.

This is the node half of the handoff. The wallet already has a **Light mode** that needs no node;
the node is still the way to validate the chain, import a key for staking, or use the original
RPC path.

## What was changed

- `litedoge-tag/src/chainparamsseeds.h` now contains these fixed mainnet seeds, in addition to
  the upstream list:
  - `47.215.186.179:17014`
  - `4.1.228.165:17014`
  - `174.22.198.14:17014`
  - `47.215.187.26:17014`
  - `183.96.98.169:17014`
  - `66.129.156.184:17014`
  - `46.105.78.216:17014`
  - `137.184.45.155:17014`
  - `95.217.77.209:17014`
  - `5.180.25.86:17014`
- `litedoged-linux-x86_64` is a stripped Linux x86-64 build from that source:

  ```
  size    10666888 bytes
  sha256  eb6c1e19b09e24470616f9f787d5884e7f3d0dd51eeab74173bc6663b9b0c815
  version v3.6.0.1LiteDoge (protocol 60068)
  ```

- `LightChain.SEEDS` in the Android wallet contains the published seeds and is used for direct
  transaction broadcast. The operator's P2P-only node at `4.1.228.165:17014` is deliberately
  absent: it is reserved for the wallet's chain explorer, which reads a block or transaction by
  hash over P2P and parses it on the phone. The same endpoint remains in the node's seed list so
  `litedoged` can sync from it when it is reachable.

## Status in this VM

The daemon is running:

```bash
./litedoged-linux-x86_64 -datadir=$HOME/ld-main -daemon
```

RPC is on `127.0.0.1:18114` in this test datadir. `getinfo` returns:

```
"version" : "v3.6.0.1LiteDoge",
"blocks" : 0,
"connections" : 0,
"testnet" : false
```

The seed injection is working: a fresh datadir logged `Adding fixed seed nodes as DNS doesn't
seem to be available.` and attempted the fixed IPs on port 17014. **Every supplied endpoint and
published seed refused the connection from this cloud VM.** That is why the node has no
connections and height 0 here. The binary and seed list are correct; this host simply cannot
reach the LiteDoge P2P network. Move the binary/datadir to a host with outbound access to port
17014, or run it on the same LAN as the wallet.

The running datadir also has the supplied peers as `addnode=` entries, so the daemon keeps
retrying them while it runs.

## Tested with the official 3.6.1.9 daemon

On 12 December 2026 the official Linux x86_64 daemon was downloaded and started on a fresh
datadir:

```bash
curl -sSLO https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/download/3.6.1.9/litedoged-3.6.1.9-linux-x86_64.zip
sha256sum litedoged-3.6.1.9-linux-x86_64.zip
# c4fac4fb7616d927090de1cacd42cc32af75d5aed617c86349a2353b4e518fa0
unzip litedoged-3.6.1.9-linux-x86_64.zip
./litedoged -datadir=$PWD/data -daemon
```

`getinfo` returned `"version": "v3.6.1.9"`, `"protocolversion": 60069`, `"blocks": 0` and
`"testnet": false`.

The Android wallet's own `Rpc` client (`litedoge-android/java/info/litedoge/wallet/core/Rpc.java`)
was compiled on the JVM and pointed at that daemon. Every call it makes answered:

| Wallet call | Result on `v3.6.1.9` |
|---|---|
| `getinfo` | version `v3.6.1.9`, protocol 60069, blocks 0 |
| `getblockcount` | `0` |
| `getblockhash 0` | genesis `0000032101032f27…4f67c6` |
| `getblock <genesis>` | height 0, one transaction |
| `getrawtransaction <txid> 1` | error `-5` for the genesis coinbase |
| `getstakinginfo` | `enabled: true`, `staking: false`, `weight: 0`, `netstakeweight: 0` |
| `listunspent 0 9999999` | empty list, before and after the import |
| `validateaddress d…` | `isvalid: true`, `ismine: true`; testnet `m…` returned `isvalid: false` |
| `importprivkey <WIF> <label> false` | accepted, no rescan |
| `sendrawtransaction 00` | error `-22 TX decode failed` |

The client also mapped a wrong `rpcpassword` to `Node rejected rpcuser/rpcpassword (HTTP 401)`.

Limits of this test:

- The daemon had no peers, so it stayed at height 0. There were no coins, so a funded
  `sendrawtransaction` and a real stake are untested.
- `getrawtransaction` needs the transaction to be in the node's index. At height 0 only the
  genesis coinbase could be asked for, and the node does not index it. Let the node sync before
  you use the chain explorer.
- `getinfo` reports protocol 60069, one above the 60068 that the wallet's light-mode P2P
  handshake announces. LiteDoge peers accept older versions, but this was not tested with a
  live peer from this VM. Node mode uses RPC only and is unaffected.

## Run it on a reachable host

Create `~/.litedoge/litedoge.conf`:

```ini
server=1
rpcuser=litedoge
rpcpassword=replace-this
rpcport=17015
rpcallowip=192.168.0.0/16
listen=1
dnsseed=1
addnode=47.215.186.179:17014
addnode=4.1.228.165:17014
addnode=174.22.198.14:17014
addnode=47.215.187.26:17014
addnode=183.96.98.169:17014
addnode=66.129.156.184:17014
addnode=46.105.78.216:17014
addnode=137.184.45.155:17014
addnode=95.217.77.209:17014
addnode=5.180.25.86:17014
```

Then:

```bash
chmod +x litedoged-linux-x86_64
./litedoged-linux-x86_64 -daemon
./litedoged-linux-x86_64 getinfo
./litedoged-linux-x86_64 getpeerinfo
```

`blocks` should climb once a peer answers. Do not expose RPC to the internet; keep it on the
LAN, a VPN, or behind an authenticated TLS proxy. `rpcallowip` is the only network gate.

For a first sync, the chain is large. The node can run for hours/days; use the published
bootstrap if the project provides one, or leave it syncing.

### Point the wallet at it

In the Android wallet's node card, enter:

```
host:  <LAN IP of the node>
port:  17015
user:  the rpcuser above
pass:  the rpcpassword above
```

Press **Save & test**. The original node behavior is unchanged: the node reports coins only for
keys in its own wallet, so use **Link this key to the node** if the balance is empty (this sends
the WIF to your node and rescans). Sending signs on the phone either way.

## Light mode (no node)

In the same card, tick **Light mode — no node** and set an Iquidus-style explorer URL. The wallet
uses:

```
GET /api/getblockcount
GET /ext/getaddresstxs/<address>/<start>/<count>
```

It derives the address's unspent outputs locally, signs on the phone, and sends the raw
transaction to the peers in `LightChain.SEEDS` with the original LiteDoge P2P handshake
(`version`/`verack`, `inv`, `getdata`, `tx`). The explorer is trusted for history only; it never
sees the key and cannot forge the signature.

No explorer URL is shipped as a default. The official domain only redirects its root page and
its target host (`http://50.48.72.190:60001`) refused connections from this VM, so a dead default
would be misleading. Enter any explorer with that API; if yours uses a different API, use node
mode.

Light mode is read-only for staking and does not run `importprivkey`. It was tested against a
loopback explorer mock and a loopback peer; the live explorer and peers were unreachable from
this VM, so live broadcast was **not** verified here. Check the txid on an explorer after sending.

## Wallet chain explorer

Open **Chain explorer** from the wallet's Node card. It takes a block height, block hash,
transaction id or address:

- block hashes and transaction ids are read over P2P from `4.1.228.165:17014`, or from this
  node's `getrawtransaction`/`getblock` when one is configured (RPC first, then P2P)
- block heights use `getblockhash`/`getblock`; P2P has no height-to-hash message, so a height
  lookup needs a node. A node at height 0 only has the genesis block, so let it sync first
- address history uses the configured explorer when light mode is on; with a node it reports
  only outputs the node wallet knows, because LiteDoge 0.9 has no chain-wide address index. The
  P2P node has no address index.

## Verification performed here

- The official `litedoged-3.6.1.9-linux-x86_64` daemon started on a fresh datadir, and the
  Android wallet's `Rpc` client ran all ten of its calls against it (see the table above):
  **all answered**, one run, no failures except the two expected errors.
- Node source rebuilt successfully; binary relinked without `libminiupnpc` and stripped.
- Fresh-datadir seed test logged the fixed-seed fallback and attempted the new endpoints on
  17014, including `183.96.98.169`; the restarted daemon logged attempts to `183.96.98.169` and
  `47.215.187.26` as well.
- Real-node address checks (from the earlier session): mainnet `d…` addresses validate; the
  testnet `m…` address is rejected.
- Wallet `./selftest/run.sh`: **ALL SELF-TESTS PASSED** across all seventeen suites, including
  `P2PTest` (local version/verack + inv/getdata/tx exchange), `P2PExplorerTest` (peer version
  probe, raw block/tx delivery and parsing) and `LightChainTest` (explorer JSON + UTXO
  derivation).
- `./build.sh`: `BUILD_EXIT=0`, APK `LiteDoge-3.14.0.0.apk` (707K, rebuilt with the explorer).
- Not verified: live peer connection, live explorer response, a funded send, staking on a synced
  node, or the new UI on a device (the emulator here is missing `libX11.so.6`).
