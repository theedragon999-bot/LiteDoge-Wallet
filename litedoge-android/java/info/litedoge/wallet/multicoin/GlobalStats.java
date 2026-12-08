package info.litedoge.wallet.multicoin;

/** Aggregate crypto market numbers shown above the market table. */
public final class GlobalStats {

    public final double totalMarketCap;
    public final double totalVolume;
    public final double btcDominance;
    public final int activeCoins;

    public GlobalStats(double totalMarketCap, double totalVolume, double btcDominance,
                       int activeCoins) {
        this.totalMarketCap = totalMarketCap;
        this.totalVolume = totalVolume;
        this.btcDominance = btcDominance;
        this.activeCoins = activeCoins;
    }
}
