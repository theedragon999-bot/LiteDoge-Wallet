# LiteDoge Desktop Wallet API

The web wallet exposes a small local REST API for a crypto platform, bot,
exchange, or back-office tool. It uses the same local node as the browser
page. The server binds to `127.0.0.1` only.

Base URL:

```text
http://127.0.0.1:8080/api/v1
```

The OpenAPI 3.0 description is at:

```text
http://127.0.0.1:8080/api/v1/openapi.json
```

## Response format

A success reply:

```json
{ "ok": true, "result": { } }
```

A failure reply:

```json
{ "ok": false, "error": { "code": "invalid_amount", "message": "amount must be a positive number" } }
```

The HTTP status says whether the call worked. `2xx` is success. `4xx` is a
bad request. `5xx` means the local node or wallet failed.

The API is local and has no API key. It uses a strict same-origin check
instead. The `Host` header must be `127.0.0.1` or `localhost` with the wallet
port. A browser `Origin` must match that local address. A missing `Origin` is
allowed for a local server-to-server client. Do not expose the web port to the
internet. For a remote platform, use a private tunnel or a separate proxy with
its own authentication.

## Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/health` | API name and local paths |
| `GET` | `/status` | Chain, network, and wallet state |
| `GET` | `/balance` | Wallet balance and wallet details |
| `GET` | `/transactions` | Last 100 wallet transactions |
| `POST` | `/address` | Make a new legacy receiving address |
| `POST` | `/wallet/ensure` | Load or create the default wallet |
| `POST` | `/send` | Send LDOGE |
| `GET` | `/staking` | Minting outputs and chances |
| `POST` | `/staking/unlock` | Unlock for minting only |
| `POST` | `/staking/lock` | Lock the wallet |
| `POST` | `/backup` | Save a wallet backup in the data folder |
| `POST` | `/node/start` | Start the packaged node if it is stopped |

## Examples

Health:

```sh
curl http://127.0.0.1:8080/api/v1/health
```

Status:

```sh
curl http://127.0.0.1:8080/api/v1/status
```

Make an address:

```sh
curl -X POST http://127.0.0.1:8080/api/v1/address
```

Send LDOGE:

```sh
curl -X POST http://127.0.0.1:8080/api/v1/send \
  -H 'Content-Type: application/json' \
  -d '{"address":"L...","amount":1.25}'
```

If the wallet is encrypted and locked, add the passphrase:

```json
{"address":"L...","amount":1.25,"passphrase":"your passphrase"}
```

The send call unlocks the wallet for 120 seconds, sends, then locks it again.
Use this only on a trusted local computer.

Unlock for staking:

```sh
curl -X POST http://127.0.0.1:8080/api/v1/staking/unlock \
  -H 'Content-Type: application/json' \
  -d '{"passphrase":"your passphrase","days":7}'
```

Backup:

```sh
curl -X POST http://127.0.0.1:8080/api/v1/backup
```

## Cross-site protection

Every request is checked before it reaches `/rpc` or the API:

- The `Host` header must be the local wallet host and port.
- A browser `Origin` must be `http://127.0.0.1:<port>` or
  `http://localhost:<port>`.
- A browser `Referer` must come from the same local host.
- `Sec-Fetch-Site` must be `same-origin` or `none` when it is present.
- A request with no `Origin` and no `Referer` is treated as a local
  command-line or platform client.

This blocks a web page on another site from calling the wallet. The `Host`
check also blocks DNS rebinding.

## Platform notes

- Call `/wallet/ensure` before wallet methods after a fresh install.
- Wait for `/status` to show a synced chain before you use balances.
- Read amounts in LDOGE (not satoshis).
- Check `ok` and the HTTP status in every reply.
- Keep the wallet passphrase in the platform secret store. Do not log it.
- The API returns node values without rounding. Format amounts in your own
  display layer.
- The wallet is local-first. The platform must handle its own user accounts,
  audit log, rate limits, and access control.

## Error codes

| Code | Meaning |
| --- | --- |
| `invalid_request` | A required field is missing |
| `invalid_amount` | The amount is not a positive number |
| `wallet_unavailable` | The node wallet is not loaded |
| `wallet_error` | Wallet create/load failed |
| `wallet_locked` | The passphrase did not unlock the wallet |
| `send_failed` | The node rejected the payment |
| `unlock_failed` | The staking unlock failed |
| `lock_failed` | The lock failed |
| `backup_failed` | The backup failed |
| `node_unavailable` | The node is not running or not reachable |
| `node_start_failed` | The packaged node did not start |
| `not_found` | The API file or route is missing |
