# Financial features declaration — crypto software wallet

## What the app is
A **non-custodial software wallet** for LiteDoge (LDOGE). The key is generated and held on the
device; the developer never holds, moves or has access to user funds. There is no exchange, no
fiat on-ramp, no swap, no NFT sale and no mining — Play forbids on-device mining and this app does
none (staking runs on the user's own node, not in the app).

## Declaration to file in Play Console
*App content → Financial features → Cryptocurrency wallet.* Answer that the app is a software
wallet, **not** an exchange, and that it does not custody user assets. If the form asks whether the
app facilitates buying/selling crypto, the answer is **no**.

Do **not** select "Cryptocurrency exchange" — that triggers licensing evidence the project cannot
supply.

## Account type
Play requires **Organisation** accounts for cryptocurrency software wallets, so the developer
account needs a registered entity and a D-U-N-S number. A personal account cannot ship this app.

## Country distribution strategy
Google's per-country table asks for licences for exchanges; for software wallets several rows are
"not required", but the safest launch is to **restrict distribution to a short allowlist** and
expand only after reading the current table for each country:

1. Start with the countries where the software-wallet cell says "not required".
2. Exclude the United States, Japan, Korea, Hong Kong, Singapore, Indonesia, Israel, the UAE, the
   EU/EEA and the UK in the first release — those rows ask for named licences or CASP/MiCA
   authorisation.
3. Re-check <https://support.google.com/googleplay/android-developer/answer/16329703> immediately
   before submitting; the table changed twice in 2026.

A storefront follows the user's Play account country, not their physical location, so a country
allowlist is a distribution control, not a legal opinion.

## In-app claims reviewed for this declaration
- No promise of profit, yield or "earn while you play".
- The game's coins are score only; they are not tokenised digital assets and cannot be bought,
  sold or redeemed. Nothing in the UI suggests otherwise.
- Staking is described as something that happens **on the user's node**, with no expected return
  quoted.
