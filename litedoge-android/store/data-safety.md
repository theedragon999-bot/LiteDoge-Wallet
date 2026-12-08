# Data safety form — answers

## Does your app collect or share any of the required user data types?
**No.** Nothing is transmitted to the developer; there is no analytics, crash or ads SDK. The only
network traffic is JSON-RPC to the node the user configures.

## Data types (all left unchecked)
Location, personal info, financial info, health, messages, photos/videos, audio, files/docs,
calendar, contacts, app activity, web browsing, app info and performance, device or other IDs — none
collected, none shared.

Note for the reviewer: the app holds the user's crypto **key** on the device. That is not "collected"
under Play's definition (it never leaves the device and the developer cannot access it), so it is not
declared as collected financial info.

## Is all of the user data encrypted in transit?
**Yes** — for anything leaving the device. RPC traffic to a public host must be HTTPS; plain HTTP is
refused by the app unless the host is loopback, a private LAN range or a `.local` name.

## Does your app provide a way to request data deletion?
No account exists, so there is nothing server-side to delete. Uninstalling the app removes every byte
it stored, including the sealed key. The in-app *Keys → Import WIF* path also replaces the key.

## Data collected by third parties
None. No third-party SDKs are bundled (`libs/core-3.5.3.jar` is ZXing, used offline to draw and
scan QR codes). Camera frames and chosen images are decoded on the device and are never uploaded.

## Permissions declaration
- `INTERNET` — RPC to the user's node.
- `ACCESS_NETWORK_STATE` — pre-flight connectivity check.
- `CAMERA` — optional QR scanning on the Send screen. Frames are decoded in memory; no photo or
  video is saved or sent. A device without a camera, or a user who denies the permission, can
  choose an invoice image or paste the address instead.

## Ads / in-app purchases
None.

## Target audience
18+ (Finance). Not designed for children; the content rating questionnaire should be answered as
"no" to all content categories, which yields the lowest rating.
