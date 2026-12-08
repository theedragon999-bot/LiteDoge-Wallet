import java.math.BigInteger;

import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.nativechain.NativeChain;
import info.litedoge.wallet.nativechain.NativeKey;
import info.litedoge.wallet.nativechain.NativeNetwork;
import info.litedoge.wallet.nativechain.NativeSpend;
import info.litedoge.wallet.nativechain.NativeTx;
import info.litedoge.wallet.nativechain.NativeUtxo;

/**
 * Headless known-vector checks for the native BTC/DOGE core. Run with:
 *   java -cp build-native-test NativeChainTest
 *
 * <p>The address/WIF vectors use private key 1. The transaction vectors are an independently
 * serialized one-input/one-output transaction. No Android classes are loaded here.
 */
public final class NativeChainTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        keys();
        transactions();
        spends();
        amounts();
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void keys() {
        NativeKey key = NativeKey.fromPrivateKey(BigInteger.ONE, true);
        expect("BTC mainnet address", "1BgGZ9tcN4rm9KBzDn7KprQz87SZ26SAMH",
                key.getAddress(NativeChain.BTC, NativeNetwork.MAINNET));
        expect("BTC testnet address", "mrCDrCybB6J1vRfbwM5hemdJz73FwDBC8r",
                key.getAddress(NativeChain.BTC, NativeNetwork.TESTNET));
        expect("DOGE mainnet address", "DFpN6QqFfUm3gKNaxN6tNcab1FArL9cZLE",
                key.getAddress(NativeChain.DOGE, NativeNetwork.MAINNET));
        expect("DOGE testnet address", "nesRpRaAbTDmZHwmzBkLd2AtF7Z9L9z5S2",
                key.getAddress(NativeChain.DOGE, NativeNetwork.TESTNET));

        expect("BTC mainnet WIF",
                "KwDiBf89QgGbjEhKnhXJuH7LrciVrZi3qYjgd9M7rFU73sVHnoWn",
                key.getWif(NativeChain.BTC, NativeNetwork.MAINNET));
        expect("BTC testnet WIF",
                "cMahea7zqjxrtgAbB7LSGbcQUr1uX1ojuat9jZodMN87JcbXMTcA",
                key.getWif(NativeChain.BTC, NativeNetwork.TESTNET));
        expect("DOGE mainnet WIF",
                "QNcdLVw8fHkixm6NNyN6nVwxKek4u7qrioRbQmjxac5TVoTtZuot",
                key.getWif(NativeChain.DOGE, NativeNetwork.MAINNET));
        expect("DOGE testnet WIF",
                "cejxntqoC3o8qiC8HG8DrwoNyiRDBrMCEU8QrUVpLKdXsGy8LpTM",
                key.getWif(NativeChain.DOGE, NativeNetwork.TESTNET));

        NativeKey roundTrip = NativeKey.fromWif(
                key.getWif(NativeChain.BTC, NativeNetwork.TESTNET),
                NativeChain.BTC, NativeNetwork.TESTNET);
        expect("BTC WIF round trip", key.getAddress(NativeChain.BTC, NativeNetwork.TESTNET),
                roundTrip.getAddress(NativeChain.BTC, NativeNetwork.TESTNET));
        check("wrong network WIF rejected", rejectsWif(
                key.getWif(NativeChain.BTC, NativeNetwork.MAINNET),
                NativeChain.BTC, NativeNetwork.TESTNET));
        check("wrong chain WIF rejected", rejectsWif(
                key.getWif(NativeChain.BTC, NativeNetwork.TESTNET),
                NativeChain.DOGE, NativeNetwork.TESTNET));

        check("valid BTC testnet address accepted",
                NativeKey.validateAddress(key.getAddress(NativeChain.BTC, NativeNetwork.TESTNET),
                        NativeChain.BTC, NativeNetwork.TESTNET) == null);
        check("BTC address rejected on DOGE",
                NativeKey.validateAddress(key.getAddress(NativeChain.BTC, NativeNetwork.TESTNET),
                        NativeChain.DOGE, NativeNetwork.TESTNET) != null);
    }

    private static boolean rejectsWif(String wif, NativeChain chain, NativeNetwork network) {
        try {
            NativeKey.fromWif(wif, chain, network);
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static void transactions() {
        byte[] prevHash = new byte[32];
        java.util.Arrays.fill(prevHash, (byte) 0x11);
        byte[] script = NativeKey.p2pkhScript(new byte[20]);
        java.util.Arrays.fill(script, 3, 23, (byte) 0x22);

        NativeTx doge = new NativeTx();
        doge.version = 1;
        doge.inputs.add(new NativeTx.Input(prevHash, 0));
        doge.outputs.add(new NativeTx.Output(100000000L, script));
        expect("DOGE serialization",
                "010000000111111111111111111111111111111111111111111111111111111111111111"
                        + "110000000000ffffffff0100e1f505000000001976a914222222222222222222222222"
                        + "222222222222222288ac00000000",
                Hashes.hex(doge.serialize()));
        expect("DOGE sighash",
                "4e4fccfedbcc8ca261dba5d4628171120346c4dfac285d0c3b28958f81910a2f",
                Hashes.hex(doge.signatureHash(0, script)));

        NativeTx btc = new NativeTx();
        btc.version = 2;
        btc.inputs.add(new NativeTx.Input(prevHash, 0));
        btc.outputs.add(new NativeTx.Output(100000000L, script));
        expect("BTC serialization",
                "020000000111111111111111111111111111111111111111111111111111111111111111"
                        + "110000000000ffffffff0100e1f505000000001976a914222222222222222222222222"
                        + "222222222222222288ac00000000",
                Hashes.hex(btc.serialize()));
        expect("BTC sighash",
                "c9ace48fb2345d32a3d45f96bbf188dcd4fdb5c13592984b0f64f9dc2f6df3bf",
                Hashes.hex(btc.signatureHash(0, script)));

        NativeKey key = NativeKey.fromPrivateKey(BigInteger.ONE, true);
        btc.signInput(0, key, script);
        byte[] serialized = btc.serialize();
        check("signed tx has a 32-byte hash",
                btc.getTxId().matches("[0-9a-f]{64}"));
        check("signed tx has a signature script", serialized.length > doge.serialize().length);
        byte[] signature = extractSignature(btc.inputs.get(0).script);
        check("signed tx verifies", signature != null
                && info.litedoge.wallet.core.Secp256k1.verify(
                        btc.signatureHash(0, script), signature, key.getPublicKey()));
    }

    private static byte[] extractSignature(byte[] script) {
        if (script.length < 2) {
            return null;
        }
        int sigLen = script[0] & 0xFF;
        if (sigLen < 9 || sigLen + 1 > script.length) {
            return null;
        }
        // The final byte is SIGHASH_ALL, not part of the DER signature.
        byte[] sig = new byte[sigLen - 1];
        System.arraycopy(script, 1, sig, 0, sigLen - 1);
        return sig;
    }

    private static void spends() {
        NativeKey key = NativeKey.fromPrivateKey(BigInteger.ONE, true);
        NativeKey recipient = NativeKey.fromPrivateKey(BigInteger.valueOf(2), true);
        String to = recipient.getAddress(NativeChain.BTC, NativeNetwork.TESTNET);
        String scriptHex = Hashes.hex(NativeKey.p2pkhScript(key.getPubKeyHash()));
        java.util.List<NativeUtxo> one = new java.util.ArrayList<NativeUtxo>();
        one.add(new NativeUtxo(Hashes.hex(new byte[32]), 0, 100000000L, scriptHex));

        NativeSpend.Result result = NativeSpend.build(NativeChain.BTC, NativeNetwork.TESTNET,
                key, to, 50000000L, 1000L, one);
        check("spend has one input", result.tx.inputs.size() == 1);
        check("spend has recipient and change", result.tx.outputs.size() == 2);
        expect("spend recipient amount", "50000000",
                Long.toString(result.tx.outputs.get(0).value));
        expect("spend change", "49999000", Long.toString(result.tx.outputs.get(1).value));
        expect("spend fee", "1000", Long.toString(result.fee));
        expect("spend from", key.getAddress(NativeChain.BTC, NativeNetwork.TESTNET), result.from);
        byte[] signature = extractSignature(result.tx.inputs.get(0).script);
        check("spend signature verifies", signature != null
                && info.litedoge.wallet.core.Secp256k1.verify(
                        result.tx.signatureHash(0, NativeKey.p2pkhScript(key.getPubKeyHash())),
                        signature, key.getPublicKey()));

        java.util.List<NativeUtxo> doge = new java.util.ArrayList<NativeUtxo>();
        doge.add(new NativeUtxo(Hashes.hex(new byte[32]), 1, 300000000L, scriptHex));
        NativeSpend.Result dogeResult = NativeSpend.build(NativeChain.DOGE,
                NativeNetwork.TESTNET, key,
                recipient.getAddress(NativeChain.DOGE, NativeNetwork.TESTNET),
                50000000L, 100000000L, doge);
        check("DOGE tx version is 1", dogeResult.tx.version == 1);
        expect("DOGE fee", "100000000", Long.toString(dogeResult.fee));

        check("insufficient funds rejected", rejectsSpend(key, to, 99000000L, 2000000L, one));
        check("wrong-script UTXO rejected", rejectsWrongScript(key, to, one));

        java.util.List<NativeUtxo> duplicate = new java.util.ArrayList<NativeUtxo>();
        duplicate.add(one.get(0));
        duplicate.add(one.get(0));
        NativeSpend.Result deduped = NativeSpend.build(NativeChain.BTC,
                NativeNetwork.TESTNET, key, to, 50000000L, 1000L, duplicate);
        check("duplicate UTXOs are not double-spent", deduped.tx.inputs.size() == 1);

        java.util.List<NativeUtxo> dust = new java.util.ArrayList<NativeUtxo>();
        dust.add(new NativeUtxo(Hashes.hex(new byte[32]), 0, 100500L, scriptHex));
        NativeSpend.Result dustResult = NativeSpend.build(NativeChain.BTC,
                NativeNetwork.TESTNET, key, to, 99000L, 1000L, dust);
        expect("dust change becomes fee", "1500", Long.toString(dustResult.fee));
        check("dust change is not an output", dustResult.tx.outputs.size() == 1);

        java.util.List<NativeUtxo> many = new java.util.ArrayList<NativeUtxo>();
        for (int i = 0; i < 10; i++) {
            many.add(new NativeUtxo(Hashes.hex(new byte[32]), i, 100000000L, scriptHex));
        }
        check("underpriced multi-input spend rejected",
                rejectsSpend(key, to, 950000000L, 1000L, many));
        NativeSpend.Result priced = NativeSpend.build(NativeChain.BTC,
                NativeNetwork.TESTNET, key, to, 950000000L, 3000L, many);
        check("multi-input spend above the relay floor is accepted", priced.tx.inputs.size() == 10);
        check("fee floor scales with size",
                NativeSpend.minimumFee(NativeChain.BTC, 10, 2)
                        > NativeSpend.minimumFee(NativeChain.BTC, 1, 2));
    }

    private static boolean rejectsSpend(NativeKey key, String to, long amount, long fee,
                                        java.util.List<NativeUtxo> utxos) {
        try {
            NativeSpend.build(NativeChain.BTC, NativeNetwork.TESTNET, key, to, amount, fee, utxos);
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean rejectsWrongScript(NativeKey key, String to,
                                              java.util.List<NativeUtxo> utxos) {
        java.util.List<NativeUtxo> wrong = new java.util.ArrayList<NativeUtxo>();
        wrong.add(new NativeUtxo(utxos.get(0).txid, 0, utxos.get(0).value, "00"));
        try {
            NativeSpend.build(NativeChain.BTC, NativeNetwork.TESTNET, key, to,
                    50000000L, 1000L, wrong);
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static void amounts() {
        expect("parse 1.23456789", "123456789",
                Long.toString(NativeTx.parseAmount("1.23456789")));
        expect("format 123456789", "1.23456789",
                NativeTx.formatAmount(123456789L));
        expect("parse 0.00000001", "1", Long.toString(NativeTx.parseAmount("0.00000001")));
        check("parse rejects overflow", rejectsAmount("999999999999"));
        check("parse rejects nine decimals", rejectsAmount("0.123456789"));
        check("DOGE dust is 0.01 DOGE", NativeChain.DOGE.dustThreshold == 1000000L);
        check("BTC dust is 546 sat", NativeChain.BTC.dustThreshold == 546L);
    }

    private static boolean rejectsAmount(String text) {
        try {
            NativeTx.parseAmount(text);
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static void expect(String label, String expected, String actual) {
        if (expected.equals(actual)) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + label + "\n  expected " + expected + "\n  actual   "
                    + actual);
        }
    }

    private static void check(String label, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + label);
        }
    }
}
