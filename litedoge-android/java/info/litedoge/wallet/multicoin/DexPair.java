package info.litedoge.wallet.multicoin;

/** One live pool returned by the public DexScreener search API. */
public final class DexPair {

    public final String chainId;
    public final String chain;
    public final String dex;
    public final String base;
    public final String quote;
    public final double priceUsd;
    public final double change24h;
    public final double liquidity;
    public final double volume24h;
    public final String url;

    public DexPair(String chainId, String chain, String dex, String base, String quote,
                   double priceUsd, double change24h, double liquidity, double volume24h,
                   String url) {
        this.chainId = chainId;
        this.chain = chain;
        this.dex = dex;
        this.base = base;
        this.quote = quote;
        this.priceUsd = priceUsd;
        this.change24h = change24h;
        this.liquidity = liquidity;
        this.volume24h = volume24h;
        this.url = url;
    }
}
