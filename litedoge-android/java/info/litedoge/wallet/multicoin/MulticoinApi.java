package info.litedoge.wallet.multicoin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Read-only data for the multicoin section. Everything here is public chain or market data:
 * CoinGecko for the market table, Blockstream/Dogechain/Koios/Solana RPC for watch addresses,
 * and DexScreener for live pairs. No private key is ever used by this class.
 */
public final class MulticoinApi {

    public static final String BTC = "bitcoin";
    public static final String DOGE = "dogecoin";
    public static final String ADA = "cardano";
    public static final String SOL = "solana";

    private static final String MARKETS_BASE = "https://api.coingecko.com/api/v3/coins/markets"
            + "?vs_currency=usd&order=market_cap_desc&sparkline=true"
            + "&price_change_percentage=24h";
    private static final String MARKETS_URL = MARKETS_BASE + "&per_page=50&page=1";
    private static final String SEARCH_URL = "https://api.coingecko.com/api/v3/search?query=";
    private static final String GLOBAL_URL = "https://api.coingecko.com/api/v3/global";
    private static final String DEX_URL = "https://api.dexscreener.com/latest/dex/search?q=";

    private MulticoinApi() {
    }

    public static String marketsJson() throws IOException {
        try {
            return Http.get(MARKETS_URL);
        } catch (IOException e) {
            throw friendly(e);
        }
    }

    public static List<MarketCoin> markets() throws IOException {
        return parseMarkets(marketsJson());
    }

    /**
     * Full-universe asset search. This is how a coin on any chain can be found without adding a
     * wallet key: the result is only an id, name and symbol, and the user enters the quantity.
     */
    public static List<CoinSearchResult> searchCoins(String query) throws IOException {
        String clean = query == null ? "" : query.trim();
        if (clean.length() < 2) {
            return new ArrayList<CoinSearchResult>();
        }
        String raw;
        try {
            raw = Http.get(SEARCH_URL + URLEncoder.encode(clean, "UTF-8"));
        } catch (IOException e) {
            throw friendly(e);
        }
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray coins = root.optJSONArray("coins");
            List<CoinSearchResult> out = new ArrayList<CoinSearchResult>();
            if (coins != null) {
                for (int i = 0; i < coins.length() && out.size() < 30; i++) {
                    JSONObject coin = coins.optJSONObject(i);
                    if (coin == null) {
                        continue;
                    }
                    String id = coin.optString("id", "").trim();
                    String symbol = coin.optString("symbol", "").trim().toUpperCase(Locale.US);
                    String name = coin.optString("name", symbol).trim();
                    if (id.length() == 0 || symbol.length() == 0) {
                        continue;
                    }
                    out.add(new CoinSearchResult(id, symbol, name,
                            coin.optInt("market_cap_rank", 0)));
                }
            }
            return out;
        } catch (JSONException e) {
            throw new IOException("CoinGecko returned search data this app could not read.", e);
        }
    }

    /** Live quotes for arbitrary manually tracked coins, independent of the top-50 table. */
    public static String marketsByIdsJson(List<String> ids) throws IOException {
        if (ids == null || ids.isEmpty()) {
            return "[]";
        }
        StringBuilder joined = new StringBuilder();
        for (String id : ids) {
            if (id == null) {
                continue;
            }
            String clean = id.trim().toLowerCase(Locale.US);
            if (!clean.matches("[a-z0-9-]+")) {
                continue;
            }
            if (joined.length() > 0) {
                joined.append(',');
            }
            joined.append(clean);
        }
        if (joined.length() == 0) {
            return "[]";
        }
        try {
            return Http.get(MARKETS_BASE + "&per_page=250&ids="
                    + URLEncoder.encode(joined.toString(), "UTF-8"));
        } catch (IOException e) {
            throw friendly(e);
        }
    }

    public static List<MarketCoin> parseMarkets(String json) {
        List<MarketCoin> out = new ArrayList<MarketCoin>();
        if (json == null || json.length() == 0) {
            return out;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String id = o.optString("id", "");
                String symbol = o.optString("symbol", "").toUpperCase(Locale.US);
                String name = o.optString("name", symbol);
                double price = o.optDouble("current_price", Double.NaN);
                if (id.length() == 0 || symbol.length() == 0 || !finite(price)) {
                    continue;
                }
                JSONObject spark = o.optJSONObject("sparkline_in_7d");
                JSONArray sparkArray = spark == null ? null : spark.optJSONArray("price");
                out.add(new MarketCoin(id, symbol, name, price,
                        o.optDouble("price_change_percentage_24h", Double.NaN),
                        o.optDouble("market_cap", 0),
                        o.optDouble("total_volume", 0),
                        o.optInt("market_cap_rank", 0),
                        sample(sparkArray, 56)));
            }
        } catch (JSONException ignored) {
            // A malformed cache or response is treated as no data; the UI shows a retry.
        }
        return out;
    }

    public static GlobalStats global() throws IOException {
        String raw;
        try {
            raw = Http.get(GLOBAL_URL);
        } catch (IOException e) {
            throw friendly(e);
        }
        JSONObject root;
        try {
            root = new JSONObject(raw);
        } catch (JSONException e) {
            throw new IOException("The market service returned data this app could not read.", e);
        }
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            throw new IOException("The market service returned no global data.");
        }
        JSONObject cap = data.optJSONObject("total_market_cap");
        JSONObject volume = data.optJSONObject("total_volume");
        JSONObject dominance = data.optJSONObject("market_cap_percentage");
        return new GlobalStats(
                cap == null ? 0 : cap.optDouble("usd", 0),
                volume == null ? 0 : volume.optDouble("usd", 0),
                dominance == null ? 0 : dominance.optDouble("btc", 0),
                data.optInt("active_cryptocurrencies", 0));
    }

    /** Returns the whole-coin balance for a watch address. No key or signing is involved. */
    public static double balance(String coin, String address) throws IOException {
        String clean = address == null ? "" : address.trim();
        try {
            if (BTC.equals(coin)) {
                String raw = Http.get("https://blockstream.info/api/address/"
                        + URLEncoder.encode(clean, "UTF-8"));
                JSONObject stats = new JSONObject(raw).optJSONObject("chain_stats");
                if (stats == null) {
                    throw new IOException("Blockstream returned no chain stats.");
                }
                double sats = stats.optDouble("funded_txo_sum", 0)
                        - stats.optDouble("spent_txo_sum", 0);
                return Math.max(0, sats) / 100000000d;
            }
            if (DOGE.equals(coin)) {
                String raw = Http.get("https://dogechain.com/api/v3/address/"
                        + URLEncoder.encode(clean, "UTF-8"));
                JSONObject root = new JSONObject(raw);
                JSONObject data = root.optJSONObject("data");
                if (data == null) {
                    String error = root.optString("error_message",
                            root.optString("error", "Dogechain did not recognise that address."));
                    throw new IOException(error);
                }
                JSONObject summary = data.optJSONObject("summary");
                if (summary == null) {
                    throw new IOException("Dogechain returned no balance summary.");
                }
                return parseDouble(summary.optString("confirmed_balance", "0"));
            }
            if (ADA.equals(coin)) {
                JSONObject request = new JSONObject();
                request.put("_addresses", new JSONArray().put(clean));
                String raw = Http.post("https://api.koios.rest/api/v1/address_info",
                        request.toString());
                JSONArray array = new JSONArray(raw);
                if (array.length() == 0) {
                    throw new IOException("Koios could not find that Cardano address.");
                }
                String lovelace = array.getJSONObject(0).optString("balance", "0");
                return parseDouble(lovelace) / 1000000d;
            }
            if (SOL.equals(coin)) {
                JSONObject request = new JSONObject();
                request.put("jsonrpc", "2.0");
                request.put("id", 1);
                request.put("method", "getBalance");
                request.put("params", new JSONArray().put(clean));
                String raw = Http.post("https://api.mainnet-beta.solana.com", request.toString());
                JSONObject root = new JSONObject(raw);
                JSONObject error = root.optJSONObject("error");
                if (error != null) {
                    throw new IOException(error.optString("message", "Solana RPC error."));
                }
                JSONObject result = root.optJSONObject("result");
                if (result == null) {
                    throw new IOException("Solana RPC returned no balance.");
                }
                return result.optLong("value", 0) / 1000000000d;
            }
        } catch (JSONException e) {
            throw new IOException("The balance service returned data this app could not read.", e);
        }
        throw new IOException("Unsupported coin.");
    }

    public static List<DexPair> dex(String query) throws IOException {
        String safeQuery = query == null ? "" : query.trim();
        if (safeQuery.length() == 0) {
            return new ArrayList<DexPair>();
        }
        String raw;
        try {
            raw = Http.get(DEX_URL + URLEncoder.encode(safeQuery, "UTF-8"));
        } catch (IOException e) {
            throw friendly(e);
        }
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray pairs = root.optJSONArray("pairs");
            Map<String, DexPair> unique = new LinkedHashMap<String, DexPair>();
            if (pairs != null) {
                for (int i = 0; i < pairs.length(); i++) {
                    JSONObject pair = pairs.optJSONObject(i);
                    if (pair == null) {
                        continue;
                    }
                    String chainId = pair.optString("chainId", "?");
                    String pairAddress = pair.optString("pairAddress", "");
                    JSONObject base = pair.optJSONObject("baseToken");
                    JSONObject quote = pair.optJSONObject("quoteToken");
                    String priceUsd = pair.optString("priceUsd", "");
                    if (base == null || quote == null || priceUsd.length() == 0
                            || pairAddress.length() == 0) {
                        continue;
                    }
                    JSONObject liquidity = pair.optJSONObject("liquidity");
                    JSONObject volume = pair.optJSONObject("volume");
                    JSONObject change = pair.optJSONObject("priceChange");
                    String url = pair.optString("url", "");
                    if (url.length() == 0) {
                        url = "https://dexscreener.com/" + chainId + "/" + pairAddress;
                    }
                    DexPair row = new DexPair(chainId, chainName(chainId),
                            pair.optString("dexId", "dex"),
                            base.optString("symbol", "?"), quote.optString("symbol", "?"),
                            parseDouble(priceUsd),
                            change == null ? Double.NaN : change.optDouble("h24", Double.NaN),
                            liquidity == null ? 0 : liquidity.optDouble("usd", 0),
                            volume == null ? 0 : volume.optDouble("h24", 0),
                            url);
                    // One row per market, not per pool: concentrated-liquidity venues can
                    // return many addresses for the same pair with near-identical prices.
                    String key = chainId + "/" + pair.optString("dexId", "") + "/"
                            + base.optString("symbol", "?") + "/"
                            + quote.optString("symbol", "?");
                    DexPair prior = unique.get(key);
                    if (prior == null || row.liquidity > prior.liquidity) {
                        unique.put(key, row);
                    }
                }
            }
            List<DexPair> out = new ArrayList<DexPair>(unique.values());
            Collections.sort(out, new Comparator<DexPair>() {
                public int compare(DexPair a, DexPair b) {
                    return Double.compare(b.liquidity, a.liquidity);
                }
            });
            if (out.size() > 24) {
                return new ArrayList<DexPair>(out.subList(0, 24));
            }
            return out;
        } catch (JSONException e) {
            throw new IOException("DexScreener returned data this app could not read.", e);
        }
    }

    public static String validateAddress(String coin, String address) {
        String a = address == null ? "" : address.trim();
        if (a.length() == 0) {
            return "Enter an address first.";
        }
        if (BTC.equals(coin)) {
            if (a.startsWith("bc1") && a.length() >= 14 && a.length() <= 90) {
                return null;
            }
            if (a.matches("[13][1-9A-HJ-NP-Za-km-z]{25,34}")) {
                return null;
            }
            return "That does not look like a Bitcoin address.";
        }
        if (DOGE.equals(coin)) {
            if (a.matches("[DA9][1-9A-HJ-NP-Za-km-z]{29,40}")) {
                return null;
            }
            return "That does not look like a Dogecoin address.";
        }
        if (ADA.equals(coin)) {
            String lower = a.toLowerCase(Locale.US);
            if ((lower.startsWith("addr1") || lower.startsWith("stake1"))
                    && lower.length() >= 20 && lower.length() <= 120
                    && lower.matches("[a-z0-9]+")) {
                return null;
            }
            return "That does not look like a Cardano address.";
        }
        if (SOL.equals(coin)) {
            if (a.matches("[1-9A-HJ-NP-Za-km-z]{32,44}")) {
                return null;
            }
            return "That does not look like a Solana address.";
        }
        return "Unsupported coin.";
    }

    public static String symbol(String coin) {
        if (BTC.equals(coin)) return "BTC";
        if (DOGE.equals(coin)) return "DOGE";
        if (ADA.equals(coin)) return "ADA";
        if (SOL.equals(coin)) return "SOL";
        return coin.toUpperCase(Locale.US);
    }

    public static String name(String coin) {
        if (BTC.equals(coin)) return "Bitcoin";
        if (DOGE.equals(coin)) return "Dogecoin";
        if (ADA.equals(coin)) return "Cardano";
        if (SOL.equals(coin)) return "Solana";
        return coin;
    }

    public static String explorer(String coin, String address) {
        String encoded;
        try {
            encoded = URLEncoder.encode(address == null ? "" : address.trim(), "UTF-8");
        } catch (Exception e) {
            encoded = address == null ? "" : address.trim();
        }
        if (BTC.equals(coin)) return "https://mempool.space/address/" + encoded;
        if (DOGE.equals(coin)) return "https://dogechain.info/address/" + encoded;
        if (ADA.equals(coin)) return "https://cardanoscan.io/address/" + encoded;
        if (SOL.equals(coin)) return "https://solscan.io/account/" + encoded;
        return "";
    }

    public static String balanceSource(String coin) {
        if (BTC.equals(coin)) return "Blockstream";
        if (DOGE.equals(coin)) return "Dogechain";
        if (ADA.equals(coin)) return "Koios";
        if (SOL.equals(coin)) return "Solana RPC";
        return "public chain";
    }

    private static float[] sample(JSONArray array, int cap) {
        if (array == null || array.length() == 0) {
            return new float[0];
        }
        int size = Math.min(cap, array.length());
        if (size < 2) {
            size = array.length();
        }
        float[] out = new float[size];
        if (array.length() == 1) {
            out[0] = (float) array.optDouble(0, 0);
            return out;
        }
        for (int i = 0; i < size; i++) {
            int index = size == array.length() ? i
                    : Math.round(i * (array.length() - 1) / (float) (size - 1));
            out[i] = (float) array.optDouble(index, 0);
        }
        return out;
    }

    private static String chainName(String id) {
        if ("solana".equals(id)) return "Solana";
        if ("cardano".equals(id)) return "Cardano";
        if ("ethereum".equals(id)) return "Ethereum";
        if ("bsc".equals(id)) return "BNB Chain";
        if ("base".equals(id)) return "Base";
        if ("arbitrum".equals(id)) return "Arbitrum";
        if ("polygon".equals(id)) return "Polygon";
        if ("tron".equals(id)) return "TRON";
        if ("bitcoin".equals(id)) return "Bitcoin";
        if ("dogechain".equals(id)) return "Dogechain";
        if ("xrpl".equals(id)) return "XRP Ledger";
        if (id.length() == 0) return "Unknown chain";
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static IOException friendly(IOException e) {
        if (e instanceof Http.HttpException) {
            int status = ((Http.HttpException) e).status;
            if (status == 429) {
                return new IOException("The public data service is rate-limited. Try again in a minute.");
            }
            if (status == 401 || status == 403) {
                return new IOException("The public data service refused this request (HTTP " + status + ").");
            }
            if (status >= 500) {
                return new IOException("The data service is having trouble (HTTP " + status + ").");
            }
        }
        return e;
    }
}
