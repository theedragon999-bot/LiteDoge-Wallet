package info.litedoge.wallet.nativechain;

/**
 * The two UTXO chains supported by the native wallet.
 *
 * <p>Both use compressed-key P2PKH outputs. Bitcoin uses version 2 transactions; Dogecoin uses
 * version 1. Dogecoin has no SegWit, and this first phase deliberately keeps Bitcoin on legacy
 * P2PKH too, so one small, auditable serializer covers both chains.
 */
public enum NativeChain {
    BTC("BTC", "Bitcoin", "\u20BF",
            0x00, 0x6F, 0x80, 0xEF,
            2, 546L, 1000L),

    DOGE("DOGE", "Dogecoin", "\u00D0",
            0x1E, 0x71, 0x9E, 0xF1,
            // Dogecoin's dust limit is 0.01 DOGE, not 1 DOGE: 1 DOGE change was being handed
            // to miners on ordinary sends.
            1, 1000000L, 100000000L);

    public final String symbol;
    public final String name;
    public final String glyph;
    private final int mainnetAddress;
    private final int testnetAddress;
    private final int mainnetWif;
    private final int testnetWif;
    public final int txVersion;
    /** Change at or below this value is left to the miner instead of becoming a dust output. */
    public final long dustThreshold;
    /** Default absolute fee in the chain's smallest unit. The user can edit it before sending. */
    public final long defaultFee;

    NativeChain(String symbol, String name, String glyph,
                int mainnetAddress, int testnetAddress, int mainnetWif, int testnetWif,
                int txVersion, long dustThreshold, long defaultFee) {
        this.symbol = symbol;
        this.name = name;
        this.glyph = glyph;
        this.mainnetAddress = mainnetAddress;
        this.testnetAddress = testnetAddress;
        this.mainnetWif = mainnetWif;
        this.testnetWif = testnetWif;
        this.txVersion = txVersion;
        this.dustThreshold = dustThreshold;
        this.defaultFee = defaultFee;
    }

    public int addressVersion(NativeNetwork network) {
        return network == NativeNetwork.MAINNET ? mainnetAddress : testnetAddress;
    }

    public int wifVersion(NativeNetwork network) {
        return network == NativeNetwork.MAINNET ? mainnetWif : testnetWif;
    }

    public String explorerAddress(NativeNetwork network, String address) {
        if (this == BTC) {
            return network == NativeNetwork.MAINNET
                    ? "https://blockstream.info/address/" + address
                    : "https://blockstream.info/testnet/address/" + address;
        }
        return network == NativeNetwork.MAINNET
                ? "https://blockchair.com/dogecoin/address/" + address
                : "https://sochain.com/address/DOGETEST/" + address;
    }

    public String explorerTx(NativeNetwork network, String txid) {
        if (this == BTC) {
            return network == NativeNetwork.MAINNET
                    ? "https://blockstream.info/tx/" + txid
                    : "https://blockstream.info/testnet/tx/" + txid;
        }
        return network == NativeNetwork.MAINNET
                ? "https://blockchair.com/dogecoin/transaction/" + txid
                : "https://sochain.com/tx/DOGETEST/" + txid;
    }

    public String feeUnit() {
        return this == BTC ? "sat" : "DOGE";
    }
}
