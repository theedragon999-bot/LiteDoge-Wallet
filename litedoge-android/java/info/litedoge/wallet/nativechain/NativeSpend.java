package info.litedoge.wallet.nativechain;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import info.litedoge.wallet.core.Hashes;

/**
 * Builds and signs one native P2PKH spend. Kept outside the Activity so the coin-selection,
 * change/dust and signing rules can be checked headlessly before a transaction is broadcast.
 */
public final class NativeSpend {

    private NativeSpend() {
    }

    /** The relay floor in the chain's smallest unit per estimated byte. */
    public static long minimumFee(NativeChain chain, int inputs, int outputs) {
        long perByte = chain == NativeChain.BTC ? 1L : 100000L;
        return perByte * (NativeTx.OVERHEAD + NativeTx.INPUT_SIZE * inputs
                + NativeTx.OUTPUT_SIZE * outputs);
    }

    public static final class Result {
        public final NativeTx tx;
        public final long fee;
        public final long change;
        public final long collected;
        public final String from;
        public final String to;

        Result(NativeTx tx, long fee, long change, long collected, String from, String to) {
            this.tx = tx;
            this.fee = fee;
            this.change = change;
            this.collected = collected;
            this.from = from;
            this.to = to;
        }
    }

    public static Result build(NativeChain chain, NativeNetwork network, NativeKey key,
                               String to, long amount, long requestedFee,
                               List<NativeUtxo> available) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero.");
        }
        if (requestedFee <= 0) {
            throw new IllegalArgumentException("Fee must be greater than zero.");
        }
        if (available == null || available.isEmpty()) {
            throw new IllegalStateException("No spendable outputs for this address.");
        }
        String from = key.getAddress(chain, network);
        byte[] ourScript = NativeKey.addressToScript(from, chain, network);
        String ourScriptHex = Hashes.hex(ourScript);
        byte[] toScript = NativeKey.addressToScript(to, chain, network);

        NativeTx tx = new NativeTx();
        tx.version = chain.txVersion;
        long collected = 0;
        long needed = amount + requestedFee;
        Set<String> seen = new HashSet<String>();
        for (NativeUtxo utxo : available) {
            if (collected >= needed) {
                break;
            }
            if (!seen.add(utxo.txid + ":" + utxo.vout)) {
                continue;
            }
            if (utxo.scriptHex != null && utxo.scriptHex.length() > 0
                    && !utxo.scriptHex.equalsIgnoreCase(ourScriptHex)) {
                throw new IllegalStateException("An output is not a P2PKH output for this "
                        + "address. It was not spent.");
            }
            tx.inputs.add(new NativeTx.Input(Hashes.fromHex(utxo.txid), utxo.vout));
            collected += utxo.value;
        }
        if (collected < needed) {
            throw new IllegalStateException("Not enough funds: have "
                    + NativeTx.formatAmount(collected) + ", need "
                    + NativeTx.formatAmount(needed) + " (amount + fee).");
        }
        tx.outputs.add(new NativeTx.Output(amount, toScript));

        long change = collected - needed;
        long actualFee = requestedFee;
        if (change > chain.dustThreshold) {
            tx.outputs.add(new NativeTx.Output(change, ourScript));
        } else {
            // Dust change would be uneconomical; leave it to the miner.
            actualFee += change;
            change = 0;
        }
        // A fee below the chain's relay floor is rejected by nodes. Bitcoin relays at 1 sat/vB;
        // Dogecoin's standard fee is 1 DOGE per 1000 bytes (100,000 koinu per byte). The signed
        // size is larger than the unsigned one, so estimate it from the input/output counts.
        long minimumFee = minimumFee(chain, tx.inputs.size(), tx.outputs.size());
        if (actualFee < minimumFee) {
            throw new IllegalStateException("Fee is too low for a " + tx.inputs.size()
                    + "-input transaction: this chain needs at least "
                    + NativeTx.formatAmount(minimumFee) + " " + chain.feeUnit()
                    + " at the relay minimum. Raise the fee and try again.");
        }
        for (int i = 0; i < tx.inputs.size(); i++) {
            tx.signInput(i, key, ourScript);
        }
        return new Result(tx, actualFee, change, collected, from, to);
    }
}
