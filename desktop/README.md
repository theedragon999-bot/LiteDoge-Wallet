# LiteDoge Desktop Wallet

**A simple, local-first LiteDoge wallet for Windows and Linux.**

This repository builds a complete LiteDoge desktop wallet package from the
[vashshawn/ldoge](https://github.com/vashshawn/ldoge) source tree. It includes
the full node, the command-line client, a native Windows wallet window, and a
warm LiteDoge and Shiba-themed web wallet for both systems.

**Core version:** LiteDoge 3.6.0.1, built from the `vashshawn/ldoge` tree. This is not the
official LiteDoge-Qt wallet. For the official GUI wallet and `litedoged` builds, including
macOS and 32-bit Windows, use the
[LiteDoge 3.6.1.9 release](https://github.com/nerdlabs-dev/LDOGE-DEV-2/releases/tag/3.6.1.9).

The wallet talks to its own node over local RPC. It does not use a hosted
service, and it does not send the RPC password to the browser. The web wallet
also has a stable local REST API for platform and bot integrations.

![LiteDoge desktop web wallet](docs/web-wallet.png)

This is the desktop wallet part of `theedragon999-bot/LiteDoge-Wallet`. It lives in the
`desktop/` folder. It is separate from the Android app and does not share keys with it.

## Warnings for users

> [!WARNING]
> This is experimental wallet software. Use small amounts first. Back up every key and the
> wallet folder. There is no password recovery.

- The web API is local-only. Do not expose port 8080 to the internet.
- The Windows programs are not code-signed. Windows SmartScreen may warn.
- Staking needs an unlocked wallet. Use a mint-only unlock. A spending unlock can move coins.
- Download builds only from this repository's Releases. Check the SHA-256 before you install.
- LiteDoge here is the original 2015 scrypt PoW/PoS chain, not the later Solana token.
- Run one node per wallet. Do not copy a wallet while its node is running.
- The Windows build is cross-compiled. Test it on a clean Windows VM before you use it with
  real coins.
- No warranty. This is not financial advice.

## What is included

- **Full LiteDoge node** (`litedoged`) and **CLI** (`litedoge-cli`).
- **Native Windows GUI** (`litedoge-wallet.exe`) with balance, send, receive,
  transactions, staking, backup, and settings pages.
- **Local web GUI** (`litedoge-web`) for Linux and Windows. It runs a small
  HTTP server on `127.0.0.1` and serves a responsive, Shiba-themed dashboard.
- **Web pages**: Overview, Send, Receive, Transactions, Staking, Settings.
- **First-run steps**: start the node, load the wallet, and back it up.
- **Send review** before a payment, copy helpers, and an amount privacy switch.
- **Local REST API v1** with an OpenAPI description for platforms and bots.
- **Wallet creation and loading**, including the old `wallet.dat` format.
- **Legacy receiving addresses** for wide wallet compatibility.
- **Staking controls**: unlock for minting, lock, mintable outputs, coin-day
  weight, and 24-hour chance.
- **Wallet backup** from the GUI.
- **Ready-to-run packages** for Windows x64 and Linux x86_64.

## Quick start

### Windows x64

1. Download `LiteDoge-Windows-x64.zip` and extract the whole folder.
2. Run `litedoge-wallet.exe` for the native window, or `litedoge-web.exe` for
   the browser dashboard.
3. The program creates `%APPDATA%\LiteDoge` on the first run. Click **Start
   node** and wait for the chain to sync.
4. Open `http://127.0.0.1:8080/` for the web wallet.

The web server listens on localhost only. Keep the `web` folder next to
`litedoge-web.exe`.

### Linux x86_64

```sh
tar xzf LiteDoge-Linux-x86_64.tar.gz
cd LiteDoge-Linux-x86_64
./litedoge-web
```

Open `http://127.0.0.1:8080/`. The program creates `~/.litedoge/litedoge.conf`
with a random RPC password and starts the node when needed.

To use the node without the web page:

```sh
./litedoged -server
./litedoge-cli getblockchaininfo
```

## Build from source

The project uses the Bitcoin Core depends system. The scripts keep all build
tools and output in the repository folder so the host system stays clean.

### Prerequisites

- Linux x86_64 build host with `make`, `git`, and a C++ toolchain.
- The local `depends` tree. It is built inside `desktop/`.
- For Windows: a MinGW-w64 cross compiler. The build does not use Wine.
- Enough disk space for the depends tree, build folders, and packages.

Run the commands from the `desktop/` folder.

### Linux

```sh
make -C depends -j"$(nproc)" HOST=x86_64-pc-linux-gnu
./build-linux.sh
```

This builds `litedoged`, `litedoge-cli`, and `litedoge-web`. It creates
`dist/LiteDoge-Linux-x86_64/` and `LiteDoge-Linux-x86_64.tar.gz`.

Run the package:

```sh
tar xzf LiteDoge-Linux-x86_64.tar.gz
cd LiteDoge-Linux-x86_64
./litedoge-web
```

### Windows x64 cross-build

```sh
make -C depends -j"$(nproc)" HOST=x86_64-w64-mingw32 \
    NO_QT=1 NO_ZMQ=1 NO_UPNP=1 NO_NATPMP=1
./build-node-win.sh
```

This builds the node, CLI, native wallet, and web wallet. It creates
`dist/LiteDoge-Windows-x64/` and `LiteDoge-Windows-x64.zip`. The package includes
the needed MinGW runtime DLLs. The build does not use Wine.

### Native Windows wallet only

```sh
./build-wallet-win.sh
```

This creates `dist/LiteDoge-Windows-x64/litedoge-wallet.exe`. It needs the
MinGW-w64 compiler.

### Web wallet only

```sh
./build-web.sh linux
./build-web.sh windows
```

This creates `dist/LiteDoge-Linux-x86_64/litedoge-web` or
`dist/LiteDoge-Windows-x64/litedoge-web.exe` and copies the `web/` assets.

### Test the Windows package

Run this on a clean Windows VM:

```powershell
powershell -ExecutionPolicy Bypass -File contrib/windows/test-wallet-vm.ps1
```

The script starts the wallet and node, checks the first-run config, and checks
the local RPC calls. The Linux package is tested with the node, web wallet, API,
backup, and page flows described below.

## Configuration

The node uses the standard LiteDoge data folder:

- Windows: `%APPDATA%\LiteDoge`
- Linux: `~/.litedoge`

The web wallet reads `litedoge.conf` from the data folder. If it is missing,
the web wallet creates one with a random local RPC password. The default RPC
port is `17015`; the default P2P port is `17014`.

Example configuration:

```ini
server=1
rpcuser=litedogerpc
rpcpassword=CHANGE_THIS_PASSWORD
rpcallowip=127.0.0.1
rpcport=17015
listen=1
```

Keep the config file private. The web server binds to `127.0.0.1` only.

## Platform API

The web wallet has a local REST API for a crypto platform, bot, or exchange:

```text
http://127.0.0.1:8080/api/v1
```

It has endpoints for health, status, balance, transactions, address creation,
wallet setup, send, staking, backup, and node start. Every reply uses a small
`ok`/`result` or `ok`/`error` envelope. The OpenAPI file is at
`/api/v1/openapi.json`. All routes use the strict local Host and Origin check.

See [API.md](API.md) for endpoints, examples, error codes, and security notes.

## Staking

Minting is on by default. The wallet needs mature coins and must be unlocked
for minting. From the CLI:

```sh
litedoge-cli walletpassphrase "your passphrase" 999999 true
litedoge-cli listminting
```

The last `true` unlocks the wallet for minting only, not for spending. The
Staking page shows the mature outputs, coin-day weight, and the estimated
24-hour chance.

## Security notes

- The web wallet is for the local computer. Do not expose its port to the
  internet.
- Every `/rpc` and API request checks the local `Host` and browser `Origin`.
  Cross-site requests are rejected.
- The RPC password stays in `litedoge-web`; the browser only talks to the
  local proxy.
- Back up the wallet before moving it to another program. Use the Settings
  page or copy the whole wallets folder while the node is stopped.
- Run only one node on a wallet at a time.

## Testing

Linux x86_64 is tested with the packaged node and web wallet:

- node start and RPC;
- wallet creation;
- legacy address creation;
- transactions query;
- minting query;
- wallet backup;
- web page navigation, Receive, Staking, Settings, Start node, and Backup;
- Shiba artwork and the web asset route;
- REST API health, status, balance, address, staking, backup, and OpenAPI;
- send validation and the payment review dialog.

The API send success path is not tested here because the test wallet has no
coins. The Windows test script covers the local page and API against the
package build.

The Windows programs are cross-built and their imports are checked. Run
`contrib/windows/test-wallet-vm.ps1` on a clean Windows VM to test the native
GUI and the Windows web wallet. The script starts the wallet and node, checks
the first-run config, and checks the local RPC calls.

## Project layout

```text
contrib/windows/        Windows wallet, package notes, VM test
contrib/web-wallet/     Local web wallet server, page, artwork, and OpenAPI
API.md                  REST API guide for platforms
contrib/linux/          Linux package notes and example config
build-linux.sh          Linux node, CLI, web wallet, and package
build-node-win.sh       Windows x64 cross-build and package
build-wallet-win.sh     Native Windows GUI only
build-web.sh            Web wallet for Linux or Windows
```

## Credits

LiteDoge is derived from Bitcoin, Peercoin, NovaCoin, and BlackCoin. The node
source is based on [vashshawn/ldoge](https://github.com/vashshawn/ldoge).
LiteDoge Core is released under the MIT license. See [COPYING](COPYING).

## Links

- Website: <https://litedogeofficial.org>
- Source: <https://github.com/vashshawn/ldoge>
- Explorer: <https://chainz.cryptoid.info/ldoge/>
