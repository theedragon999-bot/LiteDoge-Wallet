package info.litedoge.wallet.multicoin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * A manually tracked position built from buy/sell entries. Persisted metadata never contains a
 * current quantity or average cost: both are recomputed from the history so the ledger stays the
 * single source of truth. No chain keys or custody are involved.
 */
public final class Holding {

    public final String coinId;
    public final String symbol;
    public final String name;
    public final long addedAt;
    public final List<HoldingTransaction> transactions;

    public Holding(String coinId, String symbol, String name, long addedAt,
                   List<HoldingTransaction> transactions) {
        this.coinId = coinId;
        this.symbol = symbol;
        this.name = name;
        List<HoldingTransaction> copy = transactions == null
                ? new ArrayList<HoldingTransaction>()
                : new ArrayList<HoldingTransaction>(transactions);
        Collections.sort(copy, new Comparator<HoldingTransaction>() {
            public int compare(HoldingTransaction a, HoldingTransaction b) {
                return Long.compare(a.timestamp, b.timestamp);
            }
        });
        this.transactions = Collections.unmodifiableList(copy);
        long first = copy.isEmpty() ? 0 : copy.get(0).timestamp;
        this.addedAt = addedAt > 0 ? addedAt : first;
    }

    public HoldingState state() {
        return HoldingState.compute(transactions);
    }

    public Holding withTransaction(HoldingTransaction transaction) {
        List<HoldingTransaction> copy = new ArrayList<HoldingTransaction>(transactions);
        if (transaction != null) {
            copy.add(transaction);
        }
        return new Holding(coinId, symbol, name, addedAt, copy);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("coin_id", coinId);
        o.put("symbol", symbol);
        o.put("name", name);
        o.put("added_at", addedAt);
        JSONArray array = new JSONArray();
        for (HoldingTransaction transaction : transactions) {
            array.put(transaction.toJson());
        }
        o.put("transactions", array);
        return o;
    }

    public static Holding fromJson(JSONObject o) {
        if (o == null) {
            return null;
        }
        String id = o.optString("coin_id", "").trim();
        if (id.length() == 0) {
            return null;
        }
        String symbol = o.optString("symbol", "").trim().toUpperCase(Locale.US);
        String name = o.optString("name", "").trim();
        if (symbol.length() == 0) {
            symbol = id.toUpperCase(Locale.US);
        }
        if (name.length() == 0) {
            name = symbol;
        }
        long addedAt = o.optLong("added_at", 0L);
        List<HoldingTransaction> transactions = new ArrayList<HoldingTransaction>();
        JSONArray array = o.optJSONArray("transactions");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                HoldingTransaction transaction = HoldingTransaction.fromJson(
                        array.optJSONObject(i));
                if (transaction != null) {
                    transactions.add(transaction);
                }
            }
        }
        if (transactions.isEmpty()) {
            // Migration from the first version of the manual portfolio, which stored only a
            // quantity and an optional average cost. Preserve it as the opening buy entry.
            double legacyQuantity = o.optDouble("quantity", 0);
            double legacyCost = o.optDouble("average_cost", 0);
            if (!finite(legacyQuantity) || legacyQuantity <= 0) {
                return null;
            }
            if (!finite(legacyCost) || legacyCost < 0) {
                legacyCost = 0;
            }
            long openingAt = addedAt > 0 ? addedAt : System.currentTimeMillis();
            transactions.add(new HoldingTransaction("opening-" + id,
                    HoldingTransaction.BUY, legacyQuantity, legacyCost, openingAt,
                    "Opening balance (imported)"));
        }
        return new Holding(id, symbol, name, addedAt, transactions);
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }
}
