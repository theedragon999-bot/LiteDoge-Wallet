LiteDoge node and wallet for Linux x64
======================================

This package contains the LiteDoge node (litedoged), its command-line client
(litedoge-cli), and the local web wallet (litedoge-web). It is built from the
vashshawn/ldoge source tree.

Files
-----
litedoged              The node, wallet and RPC server.
litedoge-cli           Command-line client for the node.
litedoge-web           The local web wallet server.
web/index.html         The browser page. Keep the web folder next to the
                       litedoge-web program.
web/assets/            Shiba artwork for the web page.
web/api/openapi.json   Local REST API description.
litedoge.conf.example  Example configuration.

Quick start
-----------
1. Extract the whole folder to a local folder, for example ~/LiteDoge.
   Keep the web folder next to the programs.
2. Back up any existing ~/.litedoge folder first.
3. Start the web wallet:

       ./litedoge-web

   The program creates ~/.litedoge/litedoge.conf with a random local RPC
   password if the file does not exist. It also starts litedoged when the
   node is not running. Open this address in a browser:

       http://127.0.0.1:8080/

   The server listens on 127.0.0.1 only. The RPC password stays on the
   computer and is never sent to the browser.

4. Stop the program with Ctrl+C. The node keeps running in the background.
   Stop the node with:

       ./litedoge-cli stop

5. Allow TCP port 17014 through the firewall so other nodes can connect to
   you. Outbound connections work without a firewall rule.

Advanced start
--------------
Start the node alone:

    ./litedoged -server

Start the web wallet and use the node that is already running:

    ./litedoge-web --no-start

Use a different data folder or port:

    ./litedoge-web --datadir /path/to/data --port 8080

Use a different node program:

    ./litedoge-web --node /path/to/litedoged

Useful RPC commands
-------------------
Run these in the package folder while the node is running:

    ./litedoge-cli getblockchaininfo
    ./litedoge-cli getnetworkinfo
    ./litedoge-cli getwalletinfo
    ./litedoge-cli getbalance
    ./litedoge-cli listminting
    ./litedoge-cli stop

If RPC asks for a password, use the rpcuser and rpcpassword from
~/.litedoge/litedoge.conf.

Staking
-------
Minting is on by default. The wallet must hold mature coins and must be
unlocked for minting. The Staking page shows the mintable outputs and the
24-hour chance. For an encrypted wallet:

    ./litedoge-cli walletpassphrase "your passphrase" 999999 true

The last parameter (true) unlocks only for minting, not for spending.
Check the mintable outputs with:

    ./litedoge-cli listminting

Keep the node online and synced.

Log and troubleshooting
-----------------------
The log is ~/.litedoge/debug.log. If you see no peers, check that port 17014
is not blocked and that the system clock is correct. The node dials the
built-in seeds automatically.

Web wallet
----------
The web wallet has pages for the overview, send, receive, transactions,
staking and settings. It can create a wallet, make legacy addresses, send
coins, back up the wallet, and unlock the wallet for minting. It talks to the
node over local RPC.

Web API
-------
The web wallet also exposes a local REST API for a platform or bot:

    http://127.0.0.1:8080/api/v1

The OpenAPI file is web/api/openapi.json. The API is local only and has no
remote authentication. Every request checks the local Host and browser
Origin; cross-site requests are rejected. See API.md in the source tree for
endpoints and examples. Do not expose the web port to the internet.

Back up the wallet before you move it to another wallet program. The backup
button writes a wallet database file in the data folder. Also keep a copy of
the whole wallets folder.
