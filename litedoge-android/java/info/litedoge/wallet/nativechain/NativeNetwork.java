package info.litedoge.wallet.nativechain;

/** Which network a native BTC/DOGE key belongs to. Keys are never shared across networks. */
public enum NativeNetwork {
    TESTNET("Testnet"),
    MAINNET("Mainnet");

    public final String label;

    NativeNetwork(String label) {
        this.label = label;
    }

    public boolean isTestnet() {
        return this == TESTNET;
    }
}
