package info.litedoge.wallet.multicoin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Per-coin watch addresses, manual holdings and cached market snapshots, kept on the phone. */
public final class MulticoinStore {

    private static final String FILE = "multicoin";
    private static final String MARKET_JSON = "market_json";
    private static final String MARKET_AT = "market_at";
    private static final String CUSTOM_MARKET_JSON = "custom_market_json";
    private static final String CUSTOM_MARKET_AT = "custom_market_at";
    private static final String HOLDINGS_JSON = "holdings_json";
    private static final String PORTFOLIO_TOTAL = "portfolio_total";
    private static final String PORTFOLIO_META = "portfolio_meta";
    private static final String PORTFOLIO_AT = "portfolio_at";

    private final SharedPreferences prefs;

    public MulticoinStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public String address(String coin) {
        return prefs.getString("address_" + coin, "");
    }

    public void setAddress(String coin, String address) {
        SharedPreferences.Editor edit = prefs.edit();
        if (address == null || address.trim().length() == 0) {
            edit.remove("address_" + coin);
        } else {
            edit.putString("address_" + coin, address.trim());
        }
        edit.apply();
    }

    public int addressCount() {
        int count = 0;
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("address_")) {
                Object value = prefs.getAll().get(key);
                if (value instanceof String && ((String) value).trim().length() > 0) {
                    count++;
                }
            }
        }
        return count;
    }

    public String marketJson() {
        return prefs.getString(MARKET_JSON, "");
    }

    public long marketAt() {
        return prefs.getLong(MARKET_AT, 0L);
    }

    public void saveMarket(String json) {
        prefs.edit().putString(MARKET_JSON, json).putLong(MARKET_AT, System.currentTimeMillis()).apply();
    }

    public String customMarketJson() {
        return prefs.getString(CUSTOM_MARKET_JSON, "");
    }

    public long customMarketAt() {
        return prefs.getLong(CUSTOM_MARKET_AT, 0L);
    }

    public void saveCustomMarket(String json) {
        prefs.edit().putString(CUSTOM_MARKET_JSON, json)
                .putLong(CUSTOM_MARKET_AT, System.currentTimeMillis()).apply();
    }

    /** The last rendered portfolio total in USD, with its completeness note and time. */
    public void savePortfolio(double total, String meta) {
        prefs.edit()
                .putString(PORTFOLIO_TOTAL, Double.toString(total))
                .putString(PORTFOLIO_META, meta == null ? "" : meta)
                .putLong(PORTFOLIO_AT, System.currentTimeMillis())
                .apply();
    }

    public double portfolioTotal() {
        try {
            return Double.parseDouble(prefs.getString(PORTFOLIO_TOTAL, "0"));
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    public String portfolioMeta() {
        return prefs.getString(PORTFOLIO_META, "");
    }

    public long portfolioAt() {
        return prefs.getLong(PORTFOLIO_AT, 0L);
    }

    public List<Holding> holdings() {
        List<Holding> out = new ArrayList<Holding>();
        String raw = prefs.getString(HOLDINGS_JSON, "");
        if (raw == null || raw.length() == 0) {
            return out;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                Holding holding = Holding.fromJson(array.optJSONObject(i));
                if (holding != null) {
                    out.add(holding);
                }
            }
        } catch (JSONException ignored) {
            // Treat a malformed local cache as an empty list rather than crashing the portfolio.
        }
        return out;
    }

    public Holding holding(String coinId) {
        if (coinId == null) {
            return null;
        }
        for (Holding holding : holdings()) {
            if (coinId.equals(holding.coinId)) {
                return holding;
            }
        }
        return null;
    }

    public void upsertHolding(Holding holding) {
        if (holding == null) {
            return;
        }
        List<Holding> list = holdings();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (holding.coinId.equals(list.get(i).coinId)) {
                list.set(i, holding);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(holding);
        }
        saveHoldings(list);
    }

    public void removeHolding(String coinId) {
        if (coinId == null) {
            return;
        }
        List<Holding> list = holdings();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (coinId.equals(list.get(i).coinId)) {
                list.remove(i);
            }
        }
        saveHoldings(list);
    }

    private void saveHoldings(List<Holding> list) {
        JSONArray array = new JSONArray();
        try {
            for (Holding holding : list) {
                array.put(holding.toJson());
            }
        } catch (JSONException ignored) {
            return;
        }
        prefs.edit().putString(HOLDINGS_JSON, array.toString()).apply();
    }
}
