package info.litedoge.wallet.multicoin;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.UUID;

/** One buy or sell entry in a manually tracked position. No chain transaction is involved. */
public final class HoldingTransaction {

    public static final String BUY = "buy";
    public static final String SELL = "sell";

    public final String id;
    public final String type;
    public final double quantity;
    public final double price;
    public final long timestamp;
    public final String note;

    public HoldingTransaction(String id, String type, double quantity, double price,
                              long timestamp, String note) {
        this.id = id == null || id.length() == 0 ? UUID.randomUUID().toString() : id;
        this.type = SELL.equals(type) ? SELL : BUY;
        this.quantity = quantity;
        this.price = price;
        this.timestamp = timestamp > 0 ? timestamp : System.currentTimeMillis();
        this.note = note == null ? "" : note;
    }

    public static HoldingTransaction create(String type, double quantity, double price,
                                            String note) {
        return new HoldingTransaction(UUID.randomUUID().toString(), type, quantity, price,
                System.currentTimeMillis(), note);
    }

    public boolean isBuy() {
        return BUY.equals(type);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("type", type);
        o.put("quantity", quantity);
        o.put("price", price);
        o.put("timestamp", timestamp);
        o.put("note", note);
        return o;
    }

    public static HoldingTransaction fromJson(JSONObject o) {
        if (o == null) {
            return null;
        }
        String type = o.optString("type", BUY).trim().toLowerCase(Locale.US);
        if (!BUY.equals(type) && !SELL.equals(type)) {
            return null;
        }
        double quantity = o.optDouble("quantity", 0);
        double price = o.optDouble("price", 0);
        if (!finite(quantity) || quantity <= 0 || !finite(price) || price < 0) {
            return null;
        }
        return new HoldingTransaction(o.optString("id", ""), type, quantity, price,
                o.optLong("timestamp", 0L), o.optString("note", ""));
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }
}
