# Play Store listing

## App name (30 chars max)
LiteDoge Wallet

## Short description (80 chars max)
Self-custody LDOGE wallet: your keys on your phone, plus a shibe platformer.

## Full description (4000 chars max)

LiteDoge Wallet is a self-custody wallet for LiteDoge (LDOGE), the 2015 proof-of-stake coin, with
a small arcade game for the wait while your node syncs.

**Your keys, your coins.** The private key is generated on your phone and sealed with an
AES-256-GCM key that lives in the Android keystore. It is never uploaded, never backed up to a
cloud, and never leaves the device unless you export it yourself. There is no account to create
and no sign-in.

**Real LiteDoge, not a fork.** Same chain, same rules: address version 0x5A, WIF 0xAB, RPC port
17015, peer port 17014, and the 0.1 LDOGE minimum transaction fee that took effect at block 594999.
If your balance came from the desktop wallet, it is the same balance here.

**Works with your own node.** Point the app at a `litedoged` you run and it reads the chain from
it: balance, unspent outputs, staking state, and broadcasts payments you sign locally. The node
never sees your key — only your public address, because this 0.9-era codebase has no watch-only
addresses. Plain HTTP is refused for public hosts, so a node outside your network needs TLS.

**Receive and send.** A QR code and address to hand to anyone, and a send screen that builds,
signs and broadcasts a transaction from the device. **Scan** reads a LiteDoge payment QR with the
camera and fills the address and amount; if the camera is unavailable, **Choose image** reads an
invoice screenshot instead. You keep the change, the node only relays.

**Share anything.** Your address, a payment receipt or an invite leaves as a branded
1080×1350 card through Android's share sheet, ready for Instagram, X, Facebook, WhatsApp,
Telegram, Discord, Reddit, SMS or email. Apps that only take text still receive the address
or transaction id.

**Staking, visible.** Staking happens on the node — a coinstake block needs the stake modifier
chain, which a phone should not carry — but the app shows you the node's staking state so you can
see your weight and expected time.

**Shibe Arcade.** A 32-bit style platformer drawn entirely in code: run, jump, stomp the grumps,
collect LDOGE coins, reach the flag. Play as a shibe or a corgi, pick a seasonal outfit, and touch,
keyboard or a real gamepad all work. Your high score stays on the phone.

**Community.** The Discord hosts bill's tip bot for tips, soaks and the faucet, plus the rest of
the shibes.

This app is a wallet, not an exchange: it does not sell, buy or swap coins, and it holds no funds
of its own. Back up your key. Coins sent to a lost key are lost.

## Category
Finance

## Tags
cryptocurrency, wallet, litecoin, dogecoin, crypto

## Contact email
(maintainer to supply)

## Website / privacy policy URL
(host `store/privacy-policy.md` and put the URL here — Play requires a reachable policy link)

## Graphics to upload
- App icon 512×512 — `store/icon-512.png`
- Feature graphic 1024×500 — `store/feature-graphic-1024x500.png`
- Phone screenshots (2–8, 1080×2340): `shots/home.png`, `shots/arcade.png`,
  `shots/page-discord.png`, `shots/release-e2e.png`, `shots/game-corgi.png`
