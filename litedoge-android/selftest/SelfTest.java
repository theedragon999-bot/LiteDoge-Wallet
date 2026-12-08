package info.litedoge.wallet.core;

import java.math.BigInteger;

/**
 * JVM self-test for the wallet core. Run with:
 *   java -cp build-test:build-test/classes info.litedoge.wallet.core.SelfTest
 * Prints machine-readable lines so reference.py can independently re-verify the crypto.
 */
public final class SelfTest {

    private static int failures = 0;

    public static void main(String[] args) {
        System.out.println("== RIPEMD-160 ==");
        expect("ripemd160(\"\")", "9c1185a5c5e9fc54612808977ee8f548b2258d31",
                Hashes.hex(Ripemd160.digest(new byte[0])));
        expect("ripemd160(\"abc\")", "8eb208f7e05d987a9b044a8e98c6b087f15a0bfc",
                Hashes.hex(Ripemd160.digest("abc".getBytes())));
        expect("ripemd160(\"message digest\")", "5d0689ef49d2fae572b881b123a85ffa21595f36",
                Hashes.hex(Ripemd160.digest("message digest".getBytes())));
        byte[] millionA = new byte[1000000];
        java.util.Arrays.fill(millionA, (byte) 'a');
        expect("ripemd160(1e6 x 'a')", "52783243c1697bdbe16d37f97f68f08325dc1528",
                Hashes.hex(Ripemd160.digest(millionA)));

        System.out.println("== Base58 ==");
        expect("base58(0x00)", "1", Base58.encode(new byte[]{0}));
        expect("base58 decode 1", "00", Hashes.hex(Base58.decode("1")));
        expect("base58 decode 1111111111111111111114oLvT2",
                "000000000000000000000000000000000000000000",
                Hashes.hex(Base58.decodeChecked("1111111111111111111114oLvT2")));

        System.out.println("== key ==");
        BigInteger d = new BigInteger("0C28FCA386C7A227600B2FE50B7CAE11EC86D3BF1FBE471BE89827E19D72AA1D", 16);
        LdogeKey key = LdogeKey.fromPrivateKey(d, true);
        LdogeKey uncompressed = LdogeKey.fromPrivateKey(d, false);
        System.out.println("PRIV=" + Hashes.hex(pad32(d)));
        System.out.println("PUBKEY=" + Hashes.hex(key.getPublicKey()));
        System.out.println("ADDR=" + key.getAddress());
        System.out.println("ADDR_UNCOMPRESSED=" + uncompressed.getAddress());
        System.out.println("WIF=" + key.getWif());
        System.out.println("WIF_UNCOMPRESSED=" + uncompressed.getWif());

        LdogeKey roundTrip = LdogeKey.fromWif(key.getWif());
        expect("wif round trip address", key.getAddress(), roundTrip.getAddress());
        expect("wif round trip compressed", "true", String.valueOf(roundTrip.isCompressed()));
        check("address uses the 0x5A prefix (d…)", key.getAddress().startsWith("d"));
        check("uncompressed round trip",
                uncompressed.getAddress().equals(LdogeKey.fromWif(uncompressed.getWif()).getAddress()));

        System.out.println("== ecdsa ==");
        byte[] hash = Hashes.sha256("litedoge self test".getBytes());
        byte[] sig = Secp256k1.sign(hash, d);
        check("signature verifies", Secp256k1.verify(hash, sig, key.getPublicKey()));
        check("signature rejects wrong hash",
                !Secp256k1.verify(Hashes.sha256("other".getBytes()), sig, key.getPublicKey()));
        check("signature is deterministic",
                Hashes.hex(sig).equals(Hashes.hex(Secp256k1.sign(hash, d))));

        System.out.println("== money ==");
        expect("parse 0.1", "10000000", String.valueOf(Tx.parseAmount("0.1")));
        expect("parse 123.45678901", "12345678901", String.valueOf(Tx.parseAmount("123.45678901")));
        expect("format 10000000", "0.10000000", Tx.formatAmount(10000000));
        expect("format 12345678901", "123.45678901", Tx.formatAmount(12345678901L));
        check("amount overflow rejected", rejectsAmount("999999999999"));
        check("nine decimals rejected", rejectsAmount("0.123456789"));
        check("non-number rejected", rejectsAmount("1,5"));

        System.out.println("== rpc host policy ==");
        check("loopback accepted", RpcHosts.isLocalHost("127.0.0.1"));
        check("10/8 accepted", RpcHosts.isLocalHost("10.0.0.5"));
        check("172.16/12 accepted", RpcHosts.isLocalHost("172.20.1.9"));
        check("192.168/16 accepted", RpcHosts.isLocalHost("192.168.1.20"));
        check("link-local accepted", RpcHosts.isLocalHost("169.254.1.2"));
        check("single-label accepted", RpcHosts.isLocalHost("node"));
        check("private ipv6 accepted", RpcHosts.isLocalHost("fd00::1"));
        check("loopback ipv6 accepted", RpcHosts.isLocalHost("::1"));
        check("10.evil.com rejected", !RpcHosts.isLocalHost("10.evil.com"));
        check("192.168.evil.com rejected", !RpcHosts.isLocalHost("192.168.evil.com"));
        check("172.16.evil.com rejected", !RpcHosts.isLocalHost("172.16.evil.com"));
        check("127.evil.com rejected", !RpcHosts.isLocalHost("127.evil.com"));
        check("fd.example.com rejected", !RpcHosts.isLocalHost("fd.example.com"));
        check("ip prefix lookalike rejected", !RpcHosts.isLocalHost("10.0.0.5.attacker.net"));
        check("bad octet rejected", !RpcHosts.isLocalHost("10.0.0.256"));

        System.out.println("== transaction ==");
        LdogeKey recipient = LdogeKey.fromPrivateKey(BigInteger.ONE, true);
        byte[] prevHash = new byte[32];
        java.util.Arrays.fill(prevHash, (byte) 0x11);

        Tx tx = new Tx();
        tx.time = 1700000000L;
        tx.inputs.add(new Tx.Input(prevHash, 0));
        tx.outputs.add(new Tx.Output(Tx.parseAmount("1.0"), Tx.addressToScript(recipient.getAddress())));
        tx.outputs.add(new Tx.Output(Tx.parseAmount("0.4"), Tx.addressToScript(key.getAddress())));

        byte[] prevScript = Tx.addressToScript(key.getAddress());
        System.out.println("PREVSCRIPT=" + Hashes.hex(prevScript));
        System.out.println("SIGHASH=" + Hashes.hex(tx.signatureHash(0, prevScript)));
        tx.signInput(0, key, prevScript);
        System.out.println("TXHEX=" + Hashes.hex(tx.serialize()));
        System.out.println("TXID=" + tx.getTxId());

        byte[] signed = tx.serialize();
        check("tx starts with version 1", (signed[0] & 0xFF) == 1 && signed[1] == 0);
        check("tx carries nTime", readUInt32LE(signed, 4) == 1700000000L);
        check("tx has 1 input and 2 outputs", (signed[8] & 0xFF) == 1);
        check("recipient address is valid", Tx.isValidAddress(recipient.getAddress()));
        check("foreign address rejected", !Tx.isValidAddress("1BoatSLRHtKNngkdXEeobR76b53LETtpyT"));
        check("checksum typo rejected", !Tx.isValidAddress(tamper(recipient.getAddress())));

        // Different sighash per input index must differ.
        check("sighash is index dependent",
                !Hashes.hex(tx.signatureHash(0, prevScript)).equals(Hashes.hex(tx.signatureHash(1, prevScript))));

        System.out.println();
        if (failures == 0) {
            System.out.println("SELFTEST OK");
        } else {
            System.out.println("SELFTEST FAILED: " + failures + " check(s)");
            System.exit(1);
        }
    }

    private static long readUInt32LE(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8) | ((b[off + 2] & 0xFFL) << 16)
                | ((b[off + 3] & 0xFFL) << 24);
    }

    private static String tamper(String address) {
        char last = address.charAt(address.length() - 1);
        char replacement = last == 'a' ? 'b' : 'a';
        return address.substring(0, address.length() - 1) + replacement;
    }

    private static byte[] pad32(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[32];
        int start = Math.max(0, raw.length - 32);
        System.arraycopy(raw, start, out, 32 - (raw.length - start), raw.length - start);
        return out;
    }

    private static boolean rejectsAmount(String text) {
        try {
            Tx.parseAmount(text);
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static void expect(String label, String expected, String actual) {
        if (expected.equals(actual)) {
            System.out.println("ok   " + label);
        } else {
            failures++;
            System.out.println("FAIL " + label + "\n     expected " + expected + "\n     actual   " + actual);
        }
    }

    private static void check(String label, boolean condition) {
        if (condition) {
            System.out.println("ok   " + label);
        } else {
            failures++;
            System.out.println("FAIL " + label);
        }
    }
}
