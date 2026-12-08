# Mock node

`mock_node.py` is a tiny JSON-RPC server for UI work. It is not a LiteDoge node and must never be
used with real funds.

```bash
python3 tools/mock_node.py
```

Emulator settings:

| Field | Value |
|---|---|
| Host | `10.0.2.2` |
| Port | `17015` |
| User | `test` |
| Password | `test` |

The mock reports block 123456, 8 peers, staking on, and a fixed **valid LiteDoge test address**
(`dZDmszWMmPQKGTv6afW167UkFzppzhZBSf`) so the wallet scanner accepts its invoice. It returns
`10.0` after four seconds and one confirmation after eight seconds. Create a 10 LDOGE invoice to
see the whole payment flow, then scan its QR with the wallet.

On a physical device, replace `10.0.2.2` with the computer's LAN address and make sure the phone
can reach port 17015. `RpcHosts` accepts private ranges without TLS; that is intentional for a
node on the same network. The fixed address is reused by every mock invoice, so do not use this
server as a model for real address generation.
