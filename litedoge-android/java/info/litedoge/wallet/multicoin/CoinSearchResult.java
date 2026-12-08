package info.litedoge.wallet.multicoin;

/** One result from CoinGecko's full-asset search endpoint. */
public final class CoinSearchResult {

    public final String id;
    public final String symbol;
    public final String name;
    public final int rank;

    public CoinSearchResult(String id, String symbol, String name, int rank) {
        this.id = id;
        this.symbol = symbol;
        this.name = name;
        this.rank = rank;
    }
}
