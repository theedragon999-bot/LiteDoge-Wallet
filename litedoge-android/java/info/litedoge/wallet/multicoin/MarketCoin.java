package info.litedoge.wallet.multicoin;

/** One row from the public CoinGecko markets endpoint, already parsed and sparkline-sampled. */
public final class MarketCoin {

    public final String id;
    public final String symbol;
    public final String name;
    public final double price;
    public final double change24h;
    public final double marketCap;
    public final double volume;
    public final int rank;
    public final float[] sparkline;

    public MarketCoin(String id, String symbol, String name, double price, double change24h,
                      double marketCap, double volume, int rank, float[] sparkline) {
        this.id = id;
        this.symbol = symbol;
        this.name = name;
        this.price = price;
        this.change24h = change24h;
        this.marketCap = marketCap;
        this.volume = volume;
        this.rank = rank;
        this.sparkline = sparkline == null ? new float[0] : sparkline;
    }
}
