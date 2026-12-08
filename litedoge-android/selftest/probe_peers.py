#!/usr/bin/env python3
"""Connect to LiteDoge peers and read their version/height using the Bitcoin 0.9 wire protocol.

Magic bytes come from src/chainparams.cpp (pchMessageStart = 65 44 15 06).
Nothing is mutated: this is the same handshake every node does on connect.
"""
import hashlib
import socket
import struct
import sys

MAGIC = bytes([0x65, 0x44, 0x15, 0x06])
ZERO_HASH = b"\x00" * 32


def varint(n):
    if n < 0xFD:
        return bytes([n])
    if n <= 0xFFFF:
        return b"\xfd" + struct.pack("<H", n)
    if n <= 0xFFFFFFFF:
        return b"\xfe" + struct.pack("<I", n)
    return b"\xff" + struct.pack("<Q", n)


def message(command, payload):
    checksum = hashlib.sha256(hashlib.sha256(payload).digest()).digest()[:4]
    return (MAGIC + command.encode().ljust(12, b"\x00")
            + struct.pack("<I", len(payload)) + checksum + payload)


def recv_exact(sock, n):
    buf = b""
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise ConnectionError("peer closed the connection")
        buf += chunk
    return buf


def read_message(sock):
    header = recv_exact(sock, 24)
    magic, command, length, _checksum = (
        header[:4], header[4:16].rstrip(b"\x00").decode("ascii", "replace"),
        struct.unpack("<I", header[16:20])[0], header[20:24],
    )
    if magic != MAGIC:
        raise ConnectionError("wrong network magic %s (not LiteDoge mainnet)" % magic.hex())
    payload = recv_exact(sock, length) if length else b""
    return command, payload


def parse_version(payload):
    protocol = struct.unpack("<i", payload[0:4])[0]
    services = struct.unpack("<Q", payload[4:12])[0]
    timestamp = struct.unpack("<q", payload[12:20])[0]
    offset = 80  # after addr_recv, addr_from, nonce
    ua_len = payload[offset]
    offset += 1
    user_agent = payload[offset:offset + ua_len].decode("ascii", "replace")
    offset += ua_len
    height = struct.unpack("<i", payload[offset:offset + 4])[0]
    return protocol, services, timestamp, user_agent, height


def version_payload(protocol):
    addr = struct.pack("<Q", 1) + b"\x00" * 10 + b"\xff\xff" + socket.inet_aton("0.0.0.0") + struct.pack(">H", 17014)
    return (struct.pack("<i", protocol) + struct.pack("<Q", 1)
            + struct.pack("<q", int(__import__("time").time()))
            + addr + addr + struct.pack("<Q", 0x1234567890ABCDEF)
            + varint(11) + b"/LDOGE-probe"
            + struct.pack("<i", 0))


def probe(host, port, timeout=8.0):
    result = {"host": host, "port": port}
    try:
        sock = socket.create_connection((host, port), timeout=timeout)
        sock.settimeout(timeout)
    except Exception as exc:
        result["error"] = "connect failed: %s" % exc
        return result

    try:
        # Peers announce themselves as soon as they accept.
        command, payload = read_message(sock)
        if command != "version":
            result["error"] = "first message was '%s', not version" % command
            return result
        protocol, services, timestamp, user_agent, height = parse_version(payload)
        result.update(protocol=protocol, services=services, user_agent=user_agent, height=height)

        # Answer with our own version + verack so the peer considers the handshake done.
        send_protocol = min(protocol, 60069)
        sock.sendall(message("version", version_payload(send_protocol)))
        sock.sendall(message("verack", b""))
        # Request headers from genesis to confirm the chain is LiteDoge's.
        genesis = bytes.fromhex("0000032101032f27e7cdddb1196353f7fc9e1b6294717432135add95534f67c6")
        locator = genesis[::-1]  # locator hashes go on the wire little-endian
        getheaders = struct.pack("<i", send_protocol) + varint(1) + locator + ZERO_HASH
        sock.sendall(message("getheaders", getheaders))
        result["handshake"] = "ok"

        # Read a few messages; a real peer answers verack and may send headers/ping.
        seen = []
        for _ in range(6):
            try:
                command, payload = read_message(sock)
            except Exception as exc:
                seen.append("read ended: %s" % exc)
                break
            seen.append("%s(%d B)" % (command, len(payload)))
            if command == "headers":
                result["headers_received"] = len(payload)
                break
            if command == "ping":
                sock.sendall(message("pong", payload))
        result["messages"] = ", ".join(seen)
    except Exception as exc:
        result.setdefault("error", "%s: %s" % (type(exc).__name__, exc))
    finally:
        try:
            sock.close()
        except Exception:
            pass
    return result


def check_rpc(host, port=17015, timeout=4.0):
    try:
        s = socket.create_connection((host, port), timeout=timeout)
        s.close()
        return "open"
    except Exception as exc:
        return "closed (%s)" % exc.__class__.__name__


if __name__ == "__main__":
    peers = [(a.split(":")[0], int(a.split(":")[1])) for a in sys.argv[1:]]
    for host, port in peers:
        r = probe(host, port)
        print("=== %s:%d ===" % (host, port))
        if "error" in r:
            print("  error: %s" % r["error"])
        if "protocol" in r:
            print("  protocol=%d services=0x%x height=%d" % (r["protocol"], r["services"], r["height"]))
            print("  user_agent=%r" % r["user_agent"])
            print("  handshake=%s messages=%s" % (r.get("handshake"), r.get("messages")))
        print("  rpc 17015: %s" % check_rpc(host))
        print()
