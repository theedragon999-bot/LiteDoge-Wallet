LiteDoge 3.6.0.1 node and wallet for Windows x64
================================================

This package contains the LiteDoge node (litedoged), its command-line client
(litedoge-cli), a simple native Windows wallet window
(litedoge-wallet.exe), and a local web wallet (litedoge-web.exe). It is
built from the vashshawn/ldoge source tree.

Files
-----
litedoged.exe            The node, wallet and RPC server.
litedoge-cli.exe         Command-line client for the node.
litedoge-wallet.exe      A simple native Windows wallet window.
litedoge-web.exe         Local web wallet server.
web\index.html           Browser page for litedoge-web.exe.
web\assets\             Shiba artwork for the web page.
web\api\openapi.json    Local REST API description.
litedoge.conf.example    Example configuration.
*.dll                    Required runtime libraries. Keep them next to the EXE.

Quick start
-----------
1. Extract the whole folder to a local disk, for example C:\LiteDoge.
   Do not run the EXE from inside the ZIP file.
2. Back up any existing LiteDoge data folder first.
3. Start the wallet:

       litedoge-wallet.exe

   On the first run, the wallet creates
   %APPDATA%\LiteDoge\litedoge.conf with a random local RPC password.
   Click Start node. The node syncs the chain in the background. The data
   folder is %APPDATA%\LiteDoge (for example
   C:\Users\YourName\AppData\Roaming\LiteDoge).

   On the first connection, the wallet also creates a node wallet named
   "wallet". It is stored in %APPDATA%\LiteDoge\wallets\wallet. The old
   wallet.dat format is loaded when a wallet.dat file exists in the data
   folder.

   Advanced users can start the node alone:

       litedoged.exe -server

4. To use the web wallet, start it in the same folder:

       litedoge-web.exe

   Open http://127.0.0.1:8080/ in a browser. The program starts the node if
   it is not running. The web server listens on 127.0.0.1 only. Stop it with
   Ctrl+C. The node keeps running; stop the node with litedoge-cli.exe stop.

5. Never run two nodes on the same wallet. Close the wallet before you copy
   or restore a wallet file.

6. Allow TCP port 17014 through Windows Firewall (inbound and outbound) so
   other nodes can connect to you. Outbound connections work without a
   firewall rule.

Configuration
-------------
The wallet creates litedoge.conf with a random RPC password on the first
run. To use your own settings, copy litedoge.conf.example to
%APPDATA%\LiteDoge\litedoge.conf, change rpcpassword, then click Reload
config in the wallet. The example has the local RPC settings. The node has
built-in DNS seeds, so a fresh install connects without extra peers.

Useful commands (run in the same folder, with the node running)
---------------------------------------------------------------
    litedoge-cli.exe getblockchaininfo
    litedoge-cli.exe getnetworkinfo
    litedoge-cli.exe getwalletinfo
    litedoge-cli.exe getbalance
    litedoge-cli.exe listminting
    litedoge-cli.exe stop

If RPC asks for a password, use the rpcuser/rpcpassword from litedoge.conf.

Staking
-------
Minting is on by default. The wallet must hold mature coins and must be
unlocked for minting. The Staking page shows the mintable outputs and the
24-hour chance. For an encrypted wallet:

    litedoge-cli.exe walletpassphrase "your passphrase" 999999 true

The last parameter (true) unlocks only for minting, not for spending.
Check the mintable outputs with:

    litedoge-cli.exe listminting

Keep the node online and synced.

Log and troubleshooting
-----------------------
The log is %APPDATA%\LiteDoge\debug.log. If you see no peers, check that
port 17014 is not blocked and that the system clock is correct. The node
dials the built-in seeds automatically.

GUI
---
litedoge-wallet.exe is a simple native Windows wallet. It shows the balance,
staking state and transactions. It can send coins, make a receiving address,
back up the wallet and unlock the wallet for minting. It is the original
native window and it does not need a browser.

litedoge-web.exe is the web view. It shows the overview, send, receive,
transactions, staking and settings pages in a browser. The RPC password
stays in the program and is not sent to the browser. The page can create a
wallet, make legacy addresses, send coins, back up the wallet and unlock the
wallet for minting.

Web API
-------
The web wallet also exposes a local REST API for a platform or bot:

    http://127.0.0.1:8080/api/v1

The OpenAPI file is web\api\openapi.json. The API is local only and has no
remote authentication. Every request checks the local Host and browser
Origin; cross-site requests are rejected. See API.md in the source tree for
endpoints and examples. Do not expose the web port to the internet.

Both wallets talk to the node over local RPC. They do not link the Qt code.
The wallets and the node share the same data folder. Run only one copy of
the node at a time.

This is not the Qt GUI. Back up the wallet before you move to another
wallet program. The backup command creates a database backup. Also keep a
copy of the whole wallets folder.
