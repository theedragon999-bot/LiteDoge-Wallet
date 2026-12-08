# LiteDoge Wallet — Privacy Policy

Last updated: 6 December 2026

LiteDoge Wallet (`info.litedoge.wallet`) is a self-custody wallet for the LiteDoge (LDOGE)
cryptocurrency. This policy describes exactly what the app does with data. It is short because
the app collects nothing.

## What the app stores on your device

- **Your private key (WIF).** Generated on the device. Sealed with an AES-256-GCM key held in the
  Android keystore, so the stored value cannot be read without that keystore. It is never
  transmitted by the app. Choosing *Keys → Show private key* displays it to you; nothing else
  reads it.
- **Your public address.** Derived on the device from the key. It is public by design.
- **Node connection settings.** The host, port, RPC user and RPC password you type in, stored in
  the app's private storage so you do not have to retype them.
- **Game preferences.** Your high score, chosen dog and outfit.

All of this lives in the app's private storage on your device. There is no account, no sign-in and
no server belonging to the developer.

## What leaves your device

Only RPC calls to the LiteDoge node **you** configure, which carry your address and your node's
RPC credentials. That node is a program you (or an operator you chose) run; the developer operates
no node and receives none of this. Plain HTTP is refused for public hosts, so an endpoint that is
not on your own network must present a valid TLS certificate.

## What the app does not do

- No analytics, crash reporting, advertising or tracking SDKs of any kind.
- No collection of name, email, phone, contacts, location, photos, files or device identifiers.
- Camera frames and images chosen for QR scanning are processed on the device and are not stored
  or uploaded.
- No backup of your key to any cloud. Android's "backup app data" is disabled for this app.
- No cryptocurrency is mined on the device; staking happens on your node, never in the app.

## Permissions

- `INTERNET` — to reach the node you configured.
- `ACCESS_NETWORK_STATE` — to tell whether the phone is online before trying.
- `CAMERA` — optional, only while the QR scanner is open. Camera frames are decoded in memory to
  read a payment QR; no image or video is saved or transmitted. If you deny it, the scanner stays
  usable with **Choose image** or you can paste the address.

## Children

The app is not directed at children and collects no data from anyone.

## Losing your key

If you uninstall the app or factory-reset the phone, the sealed key goes with it and the coins are
unreachable unless you wrote the WIF down. The developer cannot recover it.

## Changes

Material changes to this policy will be published in this file with a new date, before the app
version that makes them takes effect.

## Contact

Open an issue on the project repository, or ask in the community Discord:
<https://discord.gg/TRrX4fGsp7>
