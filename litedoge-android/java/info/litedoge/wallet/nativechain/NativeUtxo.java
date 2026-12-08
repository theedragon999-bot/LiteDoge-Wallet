package info.litedoge.wallet.nativechain;

/** One spendable P2PKH output. */
public final class NativeUtxo {
    public final String txid;
    public final int vout;
    public final long value;
    public final String scriptHex;

    public NativeUtxo(String txid, int vout, long value, String scriptHex) {
        this.txid = txid;
        this.vout = vout;
        this.value = value;
        this.scriptHex = scriptHex;
    }
}
