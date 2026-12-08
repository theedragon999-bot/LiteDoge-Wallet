package info.litedoge.wallet.multicoin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Computed position totals using weighted-average cost. Quantity, average cost, cost basis and
 * realized P&L all come from the buy/sell history; nothing is stored as a hand-entered total.
 */
public final class HoldingState {

    public final double quantity;
    public final double averageCost;
    public final double costBasis;
    public final double realizedPnl;
    public final int buyCount;
    public final int sellCount;
    public final Map<String, Double> realizedByTransaction;

    private HoldingState(double quantity, double averageCost, double costBasis,
                         double realizedPnl, int buyCount, int sellCount,
                         Map<String, Double> realizedByTransaction) {
        this.quantity = quantity;
        this.averageCost = averageCost;
        this.costBasis = costBasis;
        this.realizedPnl = realizedPnl;
        this.buyCount = buyCount;
        this.sellCount = sellCount;
        this.realizedByTransaction = realizedByTransaction;
    }

    public static HoldingState compute(List<HoldingTransaction> source) {
        List<HoldingTransaction> entries = new ArrayList<HoldingTransaction>();
        if (source != null) {
            entries.addAll(source);
        }
        Collections.sort(entries, new Comparator<HoldingTransaction>() {
            public int compare(HoldingTransaction a, HoldingTransaction b) {
                return Long.compare(a.timestamp, b.timestamp);
            }
        });

        double quantity = 0;
        double costBasis = 0;
        double realized = 0;
        int buys = 0;
        int sells = 0;
        Map<String, Double> realizedByTransaction = new HashMap<String, Double>();

        for (HoldingTransaction entry : entries) {
            if (entry.isBuy()) {
                quantity += entry.quantity;
                costBasis += entry.quantity * entry.price;
                buys++;
            } else {
                sells++;
                double average = quantity > 0 ? costBasis / quantity : 0;
                double sold = Math.min(entry.quantity, Math.max(0, quantity));
                double realizedThis = sold * (entry.price - average);
                costBasis -= sold * average;
                quantity -= sold;
                if (quantity < 0 && quantity > -1e-9) {
                    quantity = 0;
                }
                realized += realizedThis;
                realizedByTransaction.put(entry.id, realizedThis);
            }
        }
        return new HoldingState(quantity, quantity > 0 ? costBasis / quantity : 0,
                costBasis, realized, buys, sells, realizedByTransaction);
    }
}
