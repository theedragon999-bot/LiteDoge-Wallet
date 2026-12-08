#!/usr/bin/env python3
"""
Independent verifier for the LiteDoge Android wallet core.

Reads the SelfTest output and re-derives everything with unrelated libraries:
  - ripemd160/sha256 from pycryptodome
  - ECDSA verification from the `ecdsa` package
  - base58 from the `base58` package

It parses the signed transaction hex byte by byte (including LiteDoge's nTime field),
rebuilds the legacy signature hash and verifies the ECDSA signature on it.
Exit code 0 only if every check passes.
"""
import hashlib
import sys

from Crypto.Hash import RIPEMD160
import base58
import ecdsa

VERSION_PUBKEY = 90
VERSION_WIF = 171


def sha256(b):
    return hashlib.sha256(b).digest()


def hash160(b):
    h = RIPEMD160.new()
    h.update(sha256(b))
    return h.digest()


def b58check(payload):
    checksum = sha256(sha256(payload))[:4]
    return base58.b58encode(payload + checksum).decode()


def parse_self_test(text):
    values = {}
    for line in text.splitlines():
        if "=" in line and not line.startswith(" "):
            key, _, value = line.partition("=")
            if key in {
                "PRIV", "PUBKEY", "ADDR", "ADDR_UNCOMPRESSED", "WIF", "WIF_UNCOMPRESSED",
                "PREVSCRIPT", "SIGHASH", "TXHEX", "TXID",
            }:
                values[key] = value.strip()
    return values


def read_varint(data, offset):
    first = data[offset]
    if first < 0xFD:
        return first, offset + 1
    if first == 0xFD:
        return int.from_bytes(data[offset + 1:offset + 3], "little"), offset + 3
    if first == 0xFE:
        return int.from_bytes(data[offset + 1:offset + 5], "little"), offset + 5
    return int.from_bytes(data[offset + 1:offset + 9], "little"), offset + 9


def parse_tx(raw):
    """Parses the LiteDoge transaction layout: version, nTime, vin, vout, locktime."""
    tx = {}
    tx["version"] = int.from_bytes(raw[0:4], "little")
    tx["time"] = int.from_bytes(raw[4:8], "little")
    offset = 8
    vin_count, offset = read_varint(raw, offset)
    vin = []
    for _ in range(vin_count):
        prev = raw[offset:offset + 32]
        outpoint_index = int.from_bytes(raw[offset + 32:offset + 36], "little")
        offset += 36
        script_len, offset = read_varint(raw, offset)
        script = raw[offset:offset + script_len]
        offset += script_len
        sequence = int.from_bytes(raw[offset:offset + 4], "little")
        offset += 4
        vin.append({
            "prev": prev, "index": outpoint_index, "script": script, "sequence": sequence,
            "script_offset": offset - script_len - 4,
        })
    vout_count, offset = read_varint(raw, offset)
    vout = []
    for _ in range(vout_count):
        value = int.from_bytes(raw[offset:offset + 8], "little", signed=True)
        offset += 8
        script_len, offset = read_varint(raw, offset)
        script = raw[offset:offset + script_len]
        offset += script_len
        vout.append({"value": value, "script": script})
    tx["locktime"] = int.from_bytes(raw[offset:offset + 4], "little")
    offset += 4
    tx["vin"] = vin
    tx["vout"] = vout
    tx["consumed"] = offset
    return tx


def build_sighash_preimage(tx, index, script_code):
    """Legacy sighash: replace the signing input's script, blank the rest."""
    out = bytearray()
    out += tx["version"].to_bytes(4, "little")
    out += tx["time"].to_bytes(4, "little")
    out += bytes([len(tx["vin"])])
    for i, vin in enumerate(tx["vin"]):
        out += bytes(reversed(vin["prev"]))
        out += vin["index"].to_bytes(4, "little")
        script = script_code if i == index else b""
        out += bytes([len(script)]) + script
        out += vin["sequence"].to_bytes(4, "little")
    out += bytes([len(tx["vout"])])
    for o in tx["vout"]:
        out += o["value"].to_bytes(8, "little", signed=True)
        out += bytes([len(o["script"])]) + o["script"]
    out += tx["locktime"].to_bytes(4, "little")
    out += (1).to_bytes(4, "little")  # SIGHASH_ALL
    return bytes(out)


def parse_pushes(script):
    pushes = []
    i = 0
    while i < len(script):
        length = script[i]
        i += 1
        if length > 75:
            raise ValueError("unexpected push length %d" % length)
        pushes.append(script[i:i + length])
        i += length
    return pushes


def main():
    if len(sys.argv) > 1:
        text = open(sys.argv[1]).read()
    else:
        text = sys.stdin.read()
    v = parse_self_test(text)
    required = {"PRIV", "PUBKEY", "ADDR", "WIF", "SIGHASH", "TXHEX", "PREVSCRIPT"}
    missing = required - set(v)
    if missing:
        print("FAIL missing self-test output: %s" % ", ".join(sorted(missing)))
        return 1

    failures = 0

    def check(label, condition):
        nonlocal failures
        if condition:
            print("ok   " + label)
        else:
            failures += 1
            print("FAIL " + label)

    priv = bytes.fromhex(v["PRIV"])
    sk = ecdsa.SigningKey.from_string(priv, curve=ecdsa.SECP256k1)
    pub_expected = b"\x02" + sk.get_verifying_key().to_string()[:32] if False else None

    # --- address / WIF derived from the raw scalar, independent of the Java code
    vk = sk.get_verifying_key()
    x = vk.to_string()[:32]
    y = vk.to_string()[32:]
    compressed_pub = bytes([0x02 + (y[-1] & 1)]) + x
    check("compressed pubkey matches Java", compressed_pub.hex() == v["PUBKEY"].lower())
    expected_addr = b58check(bytes([VERSION_PUBKEY]) + hash160(compressed_pub))
    check("address matches Java (%s)" % expected_addr, expected_addr == v["ADDR"])
    expected_wif = b58check(bytes([VERSION_WIF]) + priv + b"\x01")
    check("WIF matches Java", expected_wif == v["WIF"])
    check("address uses the 0x5A prefix", expected_addr.startswith("d"))

    # uncompressed form must differ but be valid too
    uncompressed_pub = b"\x04" + x + y
    check("uncompressed address differs",
          b58check(bytes([VERSION_PUBKEY]) + hash160(uncompressed_pub)) == v["ADDR_UNCOMPRESSED"])

    # --- sighash
    raw = bytes.fromhex(v["TXHEX"])
    tx = parse_tx(raw)
    check("tx parses to exactly its own length", tx["consumed"] == len(raw))
    check("tx version is 1", tx["version"] == 1)
    check("tx nTime survived", tx["time"] == 1700000000)
    check("tx has 1 input", len(tx["vin"]) == 1)
    check("tx has 2 outputs", len(tx["vout"]) == 2)
    check("output values are 1.0 and 0.4 LDOGE",
          [o["value"] for o in tx["vout"]] == [100000000, 40000000])

    script_code = bytes.fromhex(v["PREVSCRIPT"])
    check("prev script is P2PKH", script_code.hex().startswith("76a914") and script_code.hex().endswith("88ac"))
    preimage = build_sighash_preimage(tx, 0, script_code)
    sighash = sha256(sha256(preimage))
    check("sighash matches Java", sighash.hex() == v["SIGHASH"].lower())

    pushes = parse_pushes(tx["vin"][0]["script"])
    check("scriptSig has two pushes", len(pushes) == 2)
    if len(pushes) == 2:
        sig_blob, pub = pushes
        check("scriptSig pubkey is the wallet key", pub.hex() == v["PUBKEY"].lower())
        check("sighash type is SIGHASH_ALL", sig_blob[-1] == 0x01)
        der = sig_blob[:-1]
        vk2 = ecdsa.VerifyingKey.from_string(pub, curve=ecdsa.SECP256k1)
        # verify_digest: the sighash is already hashed, do not hash it again
        ok = vk2.verify_digest(der, sighash, sigdecode=ecdsa.util.sigdecode_der)
        check("ECDSA signature verifies over the sighash", ok)

        # and the signature must NOT verify over a tampered preimage
        tampered = bytearray(preimage)
        tampered[4] ^= 0x01  # flip a bit of nTime
        bad_hash = sha256(sha256(bytes(tampered)))
        try:
            vk2.verify_digest(der, bad_hash, sigdecode=ecdsa.util.sigdecode_der)
            check("signature rejects tampered preimage", False)
        except ecdsa.BadSignatureError:
            check("signature rejects tampered preimage", True)

    # --- txid
    check("txid matches double-sha256 of the tx", sha256(sha256(raw))[::-1].hex() == v["TXID"].lower())

    print()
    if failures == 0:
        print("REFERENCE VERIFY OK")
        return 0
    print("REFERENCE VERIFY FAILED: %d" % failures)
    return 1


if __name__ == "__main__":
    sys.exit(main())
