package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.Store;
import info.litedoge.wallet.multicoin.DexPair;
import info.litedoge.wallet.multicoin.GlobalStats;
import info.litedoge.wallet.multicoin.Holding;
import info.litedoge.wallet.multicoin.HoldingState;
import info.litedoge.wallet.multicoin.HoldingTransaction;
import info.litedoge.wallet.multicoin.MarketCoin;
import info.litedoge.wallet.multicoin.MulticoinApi;
import info.litedoge.wallet.multicoin.MulticoinStore;
import info.litedoge.wallet.multicoin.SparklineView;
import info.litedoge.wallet.terminal.TerminalView;

/**
 * A non-custodial multicoin desk: manual positions for any CoinGecko-listed coin, optional watch
 * addresses for BTC, DOGE, ADA and SOL, a market-cap table with seven-day sparklines, and a live
 * DEX pair explorer.
 *
 * <p>This screen still cannot sign for the watch-only addresses. A separate Native BTC &amp; DOGE
 * screen owns its own keys and signing path; ADA/SOL here remain watch-only. Keys are not
 * invented from the LiteDoge key, and the LDOGE WIF is never reused. Public addresses are sent
 * to public indexers to read balances; manual positions are just quantities and optional cost
 * basis entered by the user.
 */
public class MulticoinActivity extends Activity {

    private static final String[] COINS = {
            MulticoinApi.BTC, MulticoinApi.DOGE, MulticoinApi.ADA, MulticoinApi.SOL
    };
    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int OK = 0xFF5FD68A;
    private static final int DANGER = 0xFFFF6B5E;
    private static final int REQ_ADD_COIN = 7001;

    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final Map<String, MarketCoin> marketById = new HashMap<String, MarketCoin>();
    private final Map<String, MarketCoin> customMarkets = new HashMap<String, MarketCoin>();
    private final Map<String, Double> balances = new HashMap<String, Double>();
    private final Map<String, String> balanceErrors = new HashMap<String, String>();
    private final Map<String, Integer> balanceSeq = new HashMap<String, Integer>();
    private final Set<String> balanceLoading = new HashSet<String>();
    private final List<MarketCoin> markets = new ArrayList<MarketCoin>();
    private final List<DexPair> dexPairs = new ArrayList<DexPair>();

    private MulticoinStore store;
    private String ldogeAddress = "";
    private String dexQuery = "SOL";
    private String marketError = "";
    private long marketsAt;
    private boolean marketsLoading;
    private boolean globalLoading;
    private boolean dexLoading;
    private boolean holdingsLoading;
    private String holdingsError = "";
    private int dexSeq;
    private int holdingsSeq;
    private int tab;

    private TextView totalValue;
    private TextView portfolioMeta;
    private TextView holdingsMeta;
    private TextView status;
    private TextView globalCap;
    private TextView globalVolume;
    private TextView globalBtc;
    private TextView marketNote;
    private TextView dexStatus;
    private LinearLayout portfolioList;
    private LinearLayout holdingsList;
    private LinearLayout marketList;
    private LinearLayout dexList;
    private EditText dexSearch;
    private Button tabPortfolio;
    private Button tabMarkets;
    private Button tabDex;
    private Button tabTerminal;
    private View portfolioPage;
    private View marketsPage;
    private View dexPage;
    private TerminalView terminalPage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new MulticoinStore(this);
        loadLdogeAddress();
        setContentView(build());
        loadCachedMarkets();
        renderPortfolio();
        renderMarkets();
        renderDex();
        refreshAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (terminalPage != null && tab == 3) {
            terminalPage.refresh();
        }
    }

    private void loadLdogeAddress() {
        try {
            Store wallet = new Store(this);
            String wif = wallet.getWif();
            if (wif != null && wif.length() > 0) {
                ldogeAddress = LdogeKey.fromWif(wif).getAddress();
            }
        } catch (RuntimeException ignored) {
            ldogeAddress = "";
        }
    }

    // ------------------------------------------------------------------ shell

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_gradient);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(16), dp(8), dp(16), 0);

        LinearLayout backRow = new LinearLayout(this);
        backRow.setOrientation(LinearLayout.HORIZONTAL);
        backRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹  LDOGE wallet");
        back.setTextColor(MUTED);
        back.setTextSize(14);
        back.setPadding(0, dp(4), 0, dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        backRow.addView(back, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = new TextView(this);
        refresh.setText("Refresh  ↻");
        refresh.setTextColor(GOLD);
        refresh.setTextSize(13);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(10), dp(6), dp(10), dp(6));
        refresh.setContentDescription("Refresh market and balance data");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshAll();
            }
        });
        backRow.addView(refresh);
        top.addView(backRow);

        TextView title = new TextView(this);
        title.setText("Multicoin");
        title.setTextColor(GOLD);
        title.setTextSize(29);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        top.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Any coin · markets & DEX · native BTC/DOGE · Linux shell");
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        sub.setPadding(0, 0, 0, dp(8));
        top.addView(sub);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabPortfolio = tabButton("Portfolio");
        tabMarkets = tabButton("Markets");
        tabDex = tabButton("DEX");
        tabTerminal = tabButton("Terminal");
        tabPortfolio.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setTab(0);
            }
        });
        tabMarkets.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setTab(1);
            }
        });
        tabDex.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setTab(2);
            }
        });
        tabTerminal.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setTab(3);
            }
        });
        addWeighted(tabs, tabPortfolio, 0, 2);
        addWeighted(tabs, tabMarkets, 2, 2);
        addWeighted(tabs, tabDex, 2, 2);
        addWeighted(tabs, tabTerminal, 2, 0);
        top.addView(tabs);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(11);
        status.setPadding(0, dp(7), 0, dp(4));
        top.addView(status);
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout host = new FrameLayout(this);
        portfolioPage = page();
        marketsPage = page();
        dexPage = page();
        terminalPage = new TerminalView(this);
        host.addView(portfolioPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(marketsPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(dexPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(terminalPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(host, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        buildPortfolio((LinearLayout) ((ScrollView) portfolioPage).getChildAt(0));
        buildMarkets((LinearLayout) ((ScrollView) marketsPage).getChildAt(0));
        buildDex((LinearLayout) ((ScrollView) dexPage).getChildAt(0));
        setTab(0);
        return root;
    }

    private Button tabButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setPadding(dp(6), dp(8), dp(6), dp(8));
        return b;
    }

    private void addWeighted(LinearLayout row, View child, int left, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(left);
        lp.rightMargin = dp(right);
        row.addView(child, lp);
    }

    private ScrollView page() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(4), dp(16), dp(30));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void setTab(int which) {
        tab = which;
        portfolioPage.setVisibility(which == 0 ? View.VISIBLE : View.GONE);
        marketsPage.setVisibility(which == 1 ? View.VISIBLE : View.GONE);
        dexPage.setVisibility(which == 2 ? View.VISIBLE : View.GONE);
        terminalPage.setVisibility(which == 3 ? View.VISIBLE : View.GONE);
        if (which == 3) {
            terminalPage.refresh();
        }
        styleTab(tabPortfolio, which == 0);
        styleTab(tabMarkets, which == 1);
        styleTab(tabDex, which == 2);
        styleTab(tabTerminal, which == 3);
    }

    private void styleTab(Button button, boolean selected) {
        button.setBackgroundResource(selected ? R.drawable.btn_gold : R.drawable.btn_ghost);
        button.setTextColor(selected ? INK : GOLD);
    }

    // ------------------------------------------------------------------ portfolio

    private void buildPortfolio(LinearLayout column) {
        LinearLayout hero = card();
        hero.addView(label("TOTAL PORTFOLIO"));
        totalValue = new TextView(this);
        totalValue.setText("$0.00");
        totalValue.setTextColor(GOLD);
        totalValue.setTextSize(34);
        totalValue.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        totalValue.setPadding(0, dp(2), 0, dp(2));
        hero.addView(totalValue);
        portfolioMeta = body("No positions yet. Add any coin or watch an address. "
                + "LDOGE stays in the main wallet.");
        hero.addView(portfolioMeta);
        column.addView(hero, topMargin(dp(8)));

        LinearLayout note = card();
        note.addView(label("NO CUSTODY"));
        note.addView(body("Track any CoinGecko-listed coin on any chain with a manual buy/sell "
                + "history. Quantity, average cost and realized P&L are calculated from that "
                + "history; no key is imported or stored for these positions. BTC and DOGE have "
                + "a separate native screen for locally signed sends; ADA and SOL here remain "
                + "watch-only. LDOGE lives in the main wallet."));
        column.addView(note, topMargin(dp(10)));

        column.addView(label("MANUAL HOLDINGS"), topMargin(dp(16)));
        holdingsMeta = body("Search any listed coin and record buys or sells. "
                + "No keys, no custody.");
        column.addView(holdingsMeta);
        column.addView(ghost("＋  Search any coin", new View.OnClickListener() {
            public void onClick(View v) {
                openAddCoin();
            }
        }), topMargin(dp(6)));
        holdingsList = new LinearLayout(this);
        holdingsList.setOrientation(LinearLayout.VERTICAL);
        column.addView(holdingsList);

        LinearLayout ldoge = card();
        LinearLayout ldogeHead = new LinearLayout(this);
        ldogeHead.setOrientation(LinearLayout.HORIZONTAL);
        ldogeHead.setGravity(Gravity.CENTER_VERTICAL);
        ldogeHead.addView(badge("Ð", GOLD, INK));
        LinearLayout ldogeNames = new LinearLayout(this);
        ldogeNames.setOrientation(LinearLayout.VERTICAL);
        ldogeNames.setPadding(dp(10), 0, 0, 0);
        TextView lname = new TextView(this);
        lname.setText("LiteDoge");
        lname.setTextColor(TEXT);
        lname.setTextSize(16);
        lname.setTypeface(Typeface.DEFAULT_BOLD);
        ldogeNames.addView(lname);
        TextView lsub = new TextView(this);
        lsub.setText("LDOGE · spendable in the main wallet");
        lsub.setTextColor(MUTED);
        lsub.setTextSize(11);
        ldogeNames.addView(lsub);
        ldogeHead.addView(ldogeNames, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ldoge.addView(ldogeHead);
        TextView laddress = new TextView(this);
        laddress.setText(ldogeAddress.length() == 0 ? "No LDOGE key yet." : ldogeAddress);
        laddress.setTextColor(MUTED);
        laddress.setTextSize(10);
        laddress.setTypeface(Typeface.MONOSPACE);
        laddress.setTextIsSelectable(true);
        laddress.setPadding(0, dp(8), 0, dp(4));
        ldoge.addView(laddress);
        ldoge.addView(body("Balance, receive and send live in the LDOGE wallet. "
                + "This page does not duplicate those keys."));
        ldoge.addView(ghost("Back to LDOGE wallet", new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        }));
        column.addView(ldoge, topMargin(dp(10)));

        LinearLayout nativeCard = card();
        nativeCard.addView(label("NATIVE KEYS · BTC & DOGE"));
        nativeCard.addView(body("Send and receive BTC and DOGE with keys generated on this phone "
                + "and sealed in Android Keystore. Testnet is the default; mainnet is a "
                + "deliberate switch. These keys are separate from the LDOGE WIF and from the "
                + "watch-only addresses below."));
        nativeCard.addView(ghost("Open native BTC & DOGE", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MulticoinActivity.this, NativeChainsActivity.class));
            }
        }));
        column.addView(nativeCard, topMargin(dp(10)));

        column.addView(label("WATCH ADDRESSES"), topMargin(dp(16)));
        portfolioList = new LinearLayout(this);
        portfolioList.setOrientation(LinearLayout.VERTICAL);
        column.addView(portfolioList);

        column.addView(ghost("Refresh watch balances", new View.OnClickListener() {
            public void onClick(View v) {
                refreshAllBalances();
            }
        }), topMargin(dp(6)));
    }

    private void renderPortfolio() {
        if (portfolioList == null) {
            return;
        }
        List<Holding> held = store.holdings();
        portfolioList.removeAllViews();
        double total = 0;
        int addressCount = 0;
        int positionCount = held.size();
        int valuedPositions = 0;

        for (String coin : COINS) {
            String address = store.address(coin);
            MarketCoin market = priceFor(coin);
            Double balance = balances.get(coin);
            if (address.length() > 0) {
                addressCount++;
                positionCount++;
                if (balance != null && (balance <= 0
                        || (market != null && finite(market.price)))) {
                    if (balance > 0) {
                        total += balance * market.price;
                    }
                    valuedPositions++;
                }
            }
            portfolioList.addView(coinCard(coin, address, market), topMargin(dp(10)));
        }

        for (Holding holding : held) {
            HoldingState state = holding.state();
            MarketCoin market = priceFor(holding.coinId);
            if (state.quantity <= 0) {
                // A closed position has no current value to wait for; its history is still shown.
                valuedPositions++;
            } else if (market != null && finite(market.price)) {
                total += state.quantity * market.price;
                valuedPositions++;
            }
        }

        renderHoldings(held);

        if (positionCount == 0) {
            String emptyMeta = "No positions yet · add any coin or watch an address · "
                    + "LDOGE excluded";
            totalValue.setText("$0.00");
            portfolioMeta.setText(emptyMeta);
            portfolioMeta.setTextColor(MUTED);
            store.savePortfolio(0d, emptyMeta);
            return;
        }

        // Show the sum of everything already loaded. The note below says when it is incomplete,
        // rather than hiding the whole number until every quote and balance arrives.
        boolean partial = valuedPositions < positionCount;
        totalValue.setText(usd(total));
        StringBuilder meta = new StringBuilder();
        if (!held.isEmpty()) {
            meta.append(held.size()).append(held.size() == 1
                    ? " manual holding" : " manual holdings");
        }
        if (addressCount > 0) {
            if (meta.length() > 0) {
                meta.append(" · ");
            }
            meta.append(addressCount).append(addressCount == 1
                    ? " watch address" : " watch addresses");
        }
        if (partial) {
            meta.append(" · partial data · ").append(valuedPositions).append(" of ")
                    .append(positionCount).append(" positions valued");
        }
        meta.append(" · LDOGE excluded");
        portfolioMeta.setText(meta.toString());
        portfolioMeta.setTextColor(partial ? GOLD_DARK : MUTED);
        store.savePortfolio(total, meta.toString());
    }

    private void renderHoldings(List<Holding> held) {
        if (holdingsList == null) {
            return;
        }
        holdingsList.removeAllViews();
        if (held.isEmpty()) {
            TextView empty = body("No manual holdings yet. Search any CoinGecko-listed coin "
                    + "and add your first buy.");
            empty.setPadding(dp(4), dp(8), dp(4), dp(12));
            holdingsList.addView(empty);
        } else {
            for (Holding holding : held) {
                holdingsList.addView(holdingCard(holding, holding.state()),
                        topMargin(dp(10)));
            }
        }
        if (holdingsMeta == null) {
            return;
        }
        String meta = held.isEmpty()
                ? "Track any listed coin with buys and sells. No keys, no custody."
                : held.size() + (held.size() == 1 ? " manual position" : " manual positions")
                + " · buy/sell history, no keys";
        if (holdingsLoading) {
            meta += " · updating quotes…";
        }
        if (holdingsError.length() > 0) {
            meta += " · " + holdingsError;
        }
        holdingsMeta.setText(meta);
        holdingsMeta.setTextColor(holdingsError.length() > 0 ? DANGER : MUTED);
    }

    private View holdingCard(final Holding holding, final HoldingState state) {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        int color = holdingColor(holding.coinId);
        head.addView(badge(shortSymbol(holding.symbol), color, holdingBadgeInk(holding.coinId)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(10), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(holding.name);
        name.setTextColor(TEXT);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        names.addView(name);
        TextView ticker = new TextView(this);
        ticker.setText(holding.symbol + " · manual history · no custody");
        ticker.setTextColor(MUTED);
        ticker.setTextSize(10);
        names.addView(ticker);
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        MarketCoin market = priceFor(holding.coinId);
        LinearLayout priceBox = new LinearLayout(this);
        priceBox.setOrientation(LinearLayout.VERTICAL);
        priceBox.setGravity(Gravity.RIGHT);
        TextView price = new TextView(this);
        price.setText(market == null ? "—" : usdPrecise(market.price));
        price.setTextColor(TEXT);
        price.setTextSize(14);
        price.setGravity(Gravity.RIGHT);
        priceBox.addView(price);
        TextView change = new TextView(this);
        change.setText(market == null ? "no quote" : pct(market.change24h));
        change.setTextColor(market == null ? MUTED : changeColor(market.change24h));
        change.setTextSize(11);
        change.setGravity(Gravity.RIGHT);
        priceBox.addView(change);
        head.addView(priceBox);
        card.addView(head);

        TextView quantity = new TextView(this);
        if (state.quantity > 0) {
            quantity.setText(formatCoin(state.quantity) + " " + holding.symbol);
            quantity.setTextColor(GOLD);
            quantity.setTextSize(19);
        } else {
            quantity.setText("Position closed");
            quantity.setTextColor(MUTED);
            quantity.setTextSize(17);
        }
        quantity.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        quantity.setPadding(0, dp(8), 0, 0);
        card.addView(quantity);

        if (state.quantity > 0) {
            if (market != null && finite(market.price)) {
                double value = state.quantity * market.price;
                TextView worth = body("Value " + usd(value) + " · live CoinGecko quote");
                worth.setTextColor(TEXT);
                worth.setTextSize(12);
                card.addView(worth);
            } else {
                card.addView(body(holdingsLoading ? "Fetching a live quote…"
                        : "No live quote available yet. Prices retry when you refresh."));
            }
            TextView basis = body("Avg cost " + usdPrecise(state.averageCost) + " · "
                    + holding.transactions.size()
                    + (holding.transactions.size() == 1 ? " entry" : " entries"));
            card.addView(basis);
            if (market != null && finite(market.price) && state.averageCost > 0) {
                double pnl = state.quantity * market.price - state.costBasis;
                double pnlPercent = state.costBasis > 0 ? pnl / state.costBasis * 100 : 0;
                TextView line = body("Unrealized P&L " + signedUsd(pnl) + " ("
                        + pct(pnlPercent) + ")");
                line.setTextColor(changeColor(pnl));
                card.addView(line);
            }
        } else {
            card.addView(body("No open quantity. The buy/sell history is still available."));
        }

        TextView realized = body("Realized P&L " + signedUsd(state.realizedPnl)
                + (state.sellCount == 0 ? " · no sells yet"
                : " · " + state.sellCount + (state.sellCount == 1 ? " sell" : " sells")));
        realized.setTextColor(state.sellCount == 0 ? MUTED : changeColor(state.realizedPnl));
        card.addView(realized);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button buy = smallButton("Add buy");
        buy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showTransactionDialog(holding.coinId, holding.symbol, holding.name, holding);
            }
        });
        actions.addView(buy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button sell = smallButton("Add sell");
        boolean canSell = state.quantity > 0;
        sell.setEnabled(canSell);
        sell.setAlpha(canSell ? 1f : 0.45f);
        sell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showTransactionDialog(holding.coinId, holding.symbol, holding.name, holding);
            }
        });
        LinearLayout.LayoutParams sellLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sellLp.leftMargin = dp(6);
        actions.addView(sell, sellLp);
        card.addView(actions);

        LinearLayout historyActions = new LinearLayout(this);
        historyActions.setOrientation(LinearLayout.HORIZONTAL);
        Button history = smallButton("History · " + holding.transactions.size());
        history.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showHistory(holding);
            }
        });
        historyActions.addView(history, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button remove = smallButton("Remove");
        remove.setTextColor(DANGER);
        remove.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmRemoveHolding(holding);
            }
        });
        LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        removeLp.leftMargin = dp(6);
        historyActions.addView(remove, removeLp);
        card.addView(historyActions, topMargin(dp(6)));
        return card;
    }

    private void openAddCoin() {
        startActivityForResult(new Intent(this, AddCoinActivity.class), REQ_ADD_COIN);
    }

    private void showTransactionDialog(final String coinId, final String symbol,
                                       final String name, final Holding existing) {
        final Holding current = store.holding(coinId);
        final HoldingState currentState = current == null ? null : current.state();
        final boolean canSell = currentState != null && currentState.quantity > 0;
        final boolean[] buySelected = {true};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        final TextView intro = body("Add a buy or sell. Quantity, average cost and realized P&L "
                + "are recalculated from the full history. No private key is requested.");
        box.addView(intro);

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button buy = smallButton("Buy");
        final Button sell = smallButton("Sell");
        styleTransactionType(buy, sell, true);
        sell.setEnabled(canSell);
        sell.setAlpha(canSell ? 1f : 0.45f);
        buy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buySelected[0] = true;
                styleTransactionType(buy, sell, true);
                intro.setText("Add a buy. Quantity increases and the weighted average cost is "
                        + "recalculated from the full history.");
            }
        });
        sell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buySelected[0] = false;
                styleTransactionType(buy, sell, false);
                intro.setText("Add a sell. Quantity falls at the current average cost and the "
                        + "difference becomes realized P&L.");
            }
        });
        typeRow.addView(buy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams sellLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sellLp.leftMargin = dp(6);
        typeRow.addView(sell, sellLp);
        box.addView(typeRow, topMargin(dp(6)));

        TextView currentLine;
        if (currentState == null) {
            currentLine = body("No position yet. Start with your first buy.");
        } else if (currentState.quantity > 0) {
            currentLine = body("Holding " + formatCoin(currentState.quantity) + " " + symbol
                    + " · avg " + usdPrecise(currentState.averageCost)
                    + " · realized " + signedUsd(currentState.realizedPnl));
        } else {
            currentLine = body("Position closed · realized "
                    + signedUsd(currentState.realizedPnl));
        }
        currentLine.setTextColor(GOLD_DARK);
        box.addView(currentLine, topMargin(dp(6)));

        box.addView(label("QUANTITY"), topMargin(dp(8)));
        final EditText quantity = new EditText(this);
        quantity.setSingleLine(true);
        quantity.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        quantity.setTextColor(TEXT);
        quantity.setTextSize(14);
        quantity.setHintTextColor(0x66A99C84);
        quantity.setHint("e.g. 1250.5");
        quantity.setBackgroundResource(R.drawable.field_bg);
        quantity.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.addView(quantity);

        box.addView(label("PRICE PER COIN · USD"), topMargin(dp(10)));
        final EditText price = new EditText(this);
        price.setSingleLine(true);
        price.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        price.setTextColor(TEXT);
        price.setTextSize(14);
        price.setHintTextColor(0x66A99C84);
        price.setHint("e.g. 0.000012");
        price.setBackgroundResource(R.drawable.field_bg);
        price.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.addView(price);
        box.addView(body("The date is recorded automatically. Entries are stored on this phone "
                + "only; fees are not modelled."));

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(current == null ? "Track " + symbol : symbol + " transaction")
                .setView(box)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                double amount;
                                try {
                                    amount = Double.parseDouble(
                                            quantity.getText().toString().trim());
                                } catch (NumberFormatException e) {
                                    quantity.setError("Enter a quantity greater than zero.");
                                    return;
                                }
                                if (!finite(amount) || amount <= 0) {
                                    quantity.setError("Enter a quantity greater than zero.");
                                    return;
                                }
                                double unitPrice;
                                try {
                                    unitPrice = Double.parseDouble(
                                            price.getText().toString().trim());
                                } catch (NumberFormatException e) {
                                    price.setError("Enter the USD price per coin.");
                                    return;
                                }
                                if (!finite(unitPrice) || unitPrice < 0) {
                                    price.setError("Enter the USD price per coin.");
                                    return;
                                }

                                Holding latest = store.holding(coinId);
                                HoldingState latestState = latest == null ? null : latest.state();
                                if (!buySelected[0]) {
                                    if (latestState == null || latestState.quantity <= 0) {
                                        quantity.setError("There is no open quantity to sell.");
                                        return;
                                    }
                                    double tolerance = Math.max(1e-12,
                                            latestState.quantity * 1e-9);
                                    if (amount > latestState.quantity + tolerance) {
                                        quantity.setError("You only hold "
                                                + formatCoin(latestState.quantity) + " "
                                                + symbol + ".");
                                        return;
                                    }
                                }

                                HoldingTransaction entry = HoldingTransaction.create(
                                        buySelected[0] ? HoldingTransaction.BUY
                                                : HoldingTransaction.SELL,
                                        amount, unitPrice, "");
                                Holding updated;
                                if (latest == null) {
                                    List<HoldingTransaction> entries =
                                            new ArrayList<HoldingTransaction>();
                                    entries.add(entry);
                                    updated = new Holding(coinId, symbol, name,
                                            System.currentTimeMillis(), entries);
                                } else {
                                    updated = latest.withTransaction(entry);
                                }
                                store.upsertHolding(updated);
                                holdingsError = "";
                                renderPortfolio();
                                dialog.dismiss();
                                refreshCustomMarkets();
                            }
                        });
            }
        });
        dialog.show();
    }

    private void styleTransactionType(Button buy, Button sell, boolean buySelected) {
        buy.setBackgroundResource(buySelected ? R.drawable.btn_gold : R.drawable.btn_ghost);
        buy.setTextColor(buySelected ? INK : GOLD);
        sell.setBackgroundResource(buySelected ? R.drawable.btn_ghost : R.drawable.btn_gold);
        sell.setTextColor(buySelected ? GOLD : INK);
    }

    private void showHistory(final Holding holding) {
        HoldingState state = holding.state();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        TextView summary = body("Quantity " + formatCoin(state.quantity) + " " + holding.symbol
                + "\nAvg cost " + usdPrecise(state.averageCost)
                + "\nRealized P&L " + signedUsd(state.realizedPnl));
        summary.setTextColor(TEXT);
        box.addView(summary);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        List<HoldingTransaction> entries = new ArrayList<HoldingTransaction>(
                holding.transactions);
        for (int i = entries.size() - 1; i >= 0; i--) {
            HoldingTransaction entry = entries.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView type = new TextView(this);
            type.setText(entry.isBuy() ? "BUY" : "SELL");
            type.setTextColor(entry.isBuy() ? OK : DANGER);
            type.setTextSize(11);
            type.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(type, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView date = new TextView(this);
            date.setText(clockDate(entry.timestamp));
            date.setTextColor(MUTED);
            date.setTextSize(9);
            date.setGravity(Gravity.RIGHT);
            top.addView(date);
            row.addView(top);

            TextView detail = body(formatCoin(entry.quantity) + " " + holding.symbol
                    + " @ " + usdPrecise(entry.price));
            detail.setTextColor(TEXT);
            detail.setTextSize(12);
            row.addView(detail);

            TextView total = body((entry.isBuy() ? "Cost " : "Proceeds ")
                    + usd(entry.quantity * entry.price));
            total.setTextSize(10);
            row.addView(total);

            if (!entry.isBuy()) {
                Double realized = state.realizedByTransaction.get(entry.id);
                double amount = realized == null ? 0 : realized;
                TextView line = body("Realized P&L " + signedUsd(amount));
                line.setTextColor(changeColor(amount));
                row.addView(line);
            }
            if (entry.note.length() > 0) {
                TextView note = body(entry.note);
                note.setTextColor(GOLD_DARK);
                row.addView(note);
            }
            list.addView(row);
            if (i > 0) {
                list.addView(divider());
            }
        }
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        scrollLp.topMargin = dp(8);
        box.addView(scroll, scrollLp);

        new AlertDialog.Builder(this)
                .setTitle(holding.symbol + " history")
                .setView(box)
                .setPositiveButton("Close", null)
                .show();
    }

    private void confirmRemoveHolding(final Holding holding) {
        new AlertDialog.Builder(this)
                .setTitle("Remove " + holding.symbol + "?")
                .setMessage("This removes the manual position and its buy/sell history from this "
                        + "phone. It does not touch any real wallet or assets.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        store.removeHolding(holding.coinId);
                        holdingsError = "";
                        renderPortfolio();
                        refreshCustomMarkets();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_ADD_COIN || resultCode != RESULT_OK || data == null) {
            return;
        }
        String coinId = data.getStringExtra(AddCoinActivity.EXTRA_COIN_ID);
        String symbol = data.getStringExtra(AddCoinActivity.EXTRA_COIN_SYMBOL);
        String name = data.getStringExtra(AddCoinActivity.EXTRA_COIN_NAME);
        if (coinId == null || coinId.trim().length() == 0) {
            Toast.makeText(this, "That coin had no CoinGecko id.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (symbol == null || symbol.trim().length() == 0) {
            symbol = coinId.toUpperCase(Locale.US);
        }
        if (name == null || name.trim().length() == 0) {
            name = symbol;
        }
        Holding existing = store.holding(coinId);
        if (existing != null) {
            Toast.makeText(this, "Already tracking " + symbol
                    + " — add a buy or sell.", Toast.LENGTH_SHORT).show();
            showTransactionDialog(existing.coinId, existing.symbol, existing.name, existing);
        } else {
            showTransactionDialog(coinId, symbol.toUpperCase(Locale.US), name, null);
        }
    }

    private View coinCard(final String coin, String address, MarketCoin market) {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        int color = coinColor(coin);
        head.addView(badge(MulticoinApi.symbol(coin), color, badgeInk(coin)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(10), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(MulticoinApi.name(coin));
        name.setTextColor(TEXT);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        names.addView(name);
        TextView ticker = new TextView(this);
        ticker.setText(MulticoinApi.symbol(coin) + " · " + MulticoinApi.balanceSource(coin));
        ticker.setTextColor(MUTED);
        ticker.setTextSize(10);
        names.addView(ticker);
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout priceBox = new LinearLayout(this);
        priceBox.setOrientation(LinearLayout.VERTICAL);
        priceBox.setGravity(Gravity.RIGHT);
        TextView price = new TextView(this);
        price.setText(market == null ? "—" : usd(market.price));
        price.setTextColor(TEXT);
        price.setTextSize(14);
        price.setGravity(Gravity.RIGHT);
        priceBox.addView(price);
        TextView change = new TextView(this);
        change.setText(market == null ? "no quote" : pct(market.change24h));
        change.setTextColor(market == null ? MUTED : changeColor(market.change24h));
        change.setTextSize(11);
        change.setGravity(Gravity.RIGHT);
        priceBox.addView(change);
        head.addView(priceBox);
        card.addView(head);

        TextView addr = new TextView(this);
        addr.setText(address.length() == 0 ? "No watch address set." : address);
        addr.setTextColor(address.length() == 0 ? MUTED : 0xFFD9CDB4);
        addr.setTextSize(10);
        addr.setTypeface(Typeface.MONOSPACE);
        addr.setTextIsSelectable(true);
        addr.setPadding(0, dp(9), 0, dp(3));
        card.addView(addr);

        TextView amount = new TextView(this);
        Double value = balances.get(coin);
        if (balanceLoading.contains(coin)) {
            amount.setText("Reading balance…");
            amount.setTextColor(MUTED);
        } else if (balanceErrors.containsKey(coin)) {
            amount.setText("Balance unavailable");
            amount.setTextColor(DANGER);
        } else if (value != null) {
            amount.setText(formatCoin(value) + " " + MulticoinApi.symbol(coin));
            amount.setTextColor(GOLD);
        } else {
            amount.setText(address.length() == 0 ? "Add an address to read a balance."
                    : "Tap refresh to read this balance.");
            amount.setTextColor(MUTED);
        }
        boolean hasAmount = value != null && !balanceLoading.contains(coin)
                && !balanceErrors.containsKey(coin);
        amount.setTextSize(hasAmount ? 19 : 12);
        amount.setTypeface(Typeface.MONOSPACE, hasAmount ? Typeface.BOLD : Typeface.NORMAL);
        amount.setPadding(0, dp(2), 0, 0);
        card.addView(amount);

        if (balanceErrors.containsKey(coin)) {
            TextView error = body(balanceErrors.get(coin));
            error.setTextColor(DANGER);
            card.addView(error);
        } else if (value != null && market != null) {
            TextView worth = body(usd(value * market.price) + " at the current market price");
            card.addView(worth);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button edit = smallButton(address.length() == 0 ? "Add address" : "Change address");
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                editAddress(coin);
            }
        });
        actions.addView(edit, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (address.length() > 0) {
            Button explorer = smallButton("Explorer");
            explorer.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    String current = store.address(coin);
                    if (current.length() > 0) {
                        openLink(MulticoinApi.explorer(coin, current));
                    }
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = dp(6);
            actions.addView(explorer, lp);
        }
        card.addView(actions);
        return card;
    }

    private void editAddress(final String coin) {
        final String current = store.address(coin);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        TextView hint = body("Watch-only. Paste a public " + MulticoinApi.name(coin)
                + " address. No private key is stored or requested; this build cannot spend "
                + MulticoinApi.symbol(coin) + ".");
        box.addView(hint);
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(12);
        input.setTextColor(TEXT);
        input.setHintTextColor(0x66A99C84);
        input.setText(current);
        input.setHint(MulticoinApi.name(coin) + " address");
        input.setPadding(0, dp(10), 0, dp(4));
        box.addView(input);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(MulticoinApi.name(coin) + " watch address")
                .setView(box)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (current.length() > 0) {
            builder.setNeutralButton("Remove", null);
        }
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                String candidate = input.getText().toString().trim();
                                String error = MulticoinApi.validateAddress(coin, candidate);
                                if (error != null) {
                                    input.setError(error);
                                    return;
                                }
                                store.setAddress(coin, candidate);
                                balances.remove(coin);
                                balanceErrors.remove(coin);
                                renderPortfolio();
                                dialog.dismiss();
                                refreshBalance(coin);
                            }
                        });
                if (current.length() > 0) {
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(
                            new View.OnClickListener() {
                                public void onClick(View v) {
                                    store.setAddress(coin, "");
                                    balances.remove(coin);
                                    balanceErrors.remove(coin);
                                    renderPortfolio();
                                    dialog.dismiss();
                                }
                            });
                }
            }
        });
        dialog.show();
    }

    // ------------------------------------------------------------------ markets

    private void buildMarkets(LinearLayout column) {
        LinearLayout global = card();
        global.addView(label("GLOBAL MARKET"));
        globalCap = new TextView(this);
        globalCap.setText("—");
        globalCap.setTextColor(GOLD);
        globalCap.setTextSize(27);
        globalCap.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        global.addView(globalCap);
        globalVolume = body("24h volume —");
        globalBtc = body("BTC dominance —");
        global.addView(globalVolume);
        global.addView(globalBtc);
        column.addView(global, topMargin(dp(8)));

        TextView note = label("TOP 50 BY MARKET CAP");
        column.addView(note, topMargin(dp(16)));
        marketNote = body("Live prices and seven-day sparklines from CoinGecko. "
                + "Tap any row to search its DEX pairs.");
        column.addView(marketNote);

        marketList = new LinearLayout(this);
        marketList.setOrientation(LinearLayout.VERTICAL);
        marketList.setBackgroundResource(R.drawable.card_bg);
        marketList.setPadding(dp(12), dp(6), dp(12), dp(6));
        column.addView(marketList, topMargin(dp(8)));

        column.addView(ghost("Refresh markets", new View.OnClickListener() {
            public void onClick(View v) {
                refreshMarkets();
                refreshGlobal();
            }
        }), topMargin(dp(6)));
    }

    private void renderMarkets() {
        if (marketList == null) {
            return;
        }
        marketList.removeAllViews();
        if (markets.isEmpty()) {
            TextView empty = body(marketsLoading ? "Loading market data…"
                    : "No market rows yet. Tap Refresh to try again.");
            empty.setPadding(dp(4), dp(14), dp(4), dp(14));
            marketList.addView(empty);
            return;
        }
        marketList.addView(marketHeader(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        marketList.addView(divider());
        int limit = Math.min(50, markets.size());
        for (int i = 0; i < limit; i++) {
            marketList.addView(marketRow(markets.get(i)), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < limit - 1) {
                marketList.addView(divider());
            }
        }
    }

    private View marketHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        TextView rank = label("#");
        rank.setLayoutParams(new LinearLayout.LayoutParams(dp(24),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(rank);
        TextView coin = label("COIN");
        row.addView(coin, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView price = label("PRICE / 24H");
        price.setGravity(Gravity.RIGHT);
        row.addView(price);
        return row;
    }

    private View marketRow(final MarketCoin coin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2), dp(8), dp(2), dp(8));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchDex(coin.symbol);
            }
        });
        row.setContentDescription(coin.name + ", " + usd(coin.price) + ", "
                + pct(coin.change24h) + ". Open DEX pairs.");

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView rank = new TextView(this);
        rank.setText(String.valueOf(coin.rank));
        rank.setTextColor(MUTED);
        rank.setTextSize(10);
        rank.setGravity(Gravity.CENTER);
        top.addView(rank, new LinearLayout.LayoutParams(dp(24),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(badge(coin.symbol, coinColor(coin.id), badgeInk(coin.id)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(9), 0, 0, 0);
        TextView symbol = new TextView(this);
        symbol.setText(coin.symbol);
        symbol.setTextColor(TEXT);
        symbol.setTextSize(14);
        symbol.setTypeface(Typeface.DEFAULT_BOLD);
        names.addView(symbol);
        TextView name = new TextView(this);
        name.setText(coin.name);
        name.setTextColor(MUTED);
        name.setTextSize(10);
        names.addView(name);
        top.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout prices = new LinearLayout(this);
        prices.setOrientation(LinearLayout.VERTICAL);
        prices.setGravity(Gravity.RIGHT);
        TextView price = new TextView(this);
        price.setText(usd(coin.price));
        price.setTextColor(TEXT);
        price.setTextSize(13);
        price.setGravity(Gravity.RIGHT);
        prices.addView(price);
        TextView change = new TextView(this);
        change.setText(pct(coin.change24h));
        change.setTextColor(changeColor(coin.change24h));
        change.setTextSize(10);
        change.setGravity(Gravity.RIGHT);
        prices.addView(change);
        top.addView(prices);
        row.addView(top);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(24), dp(4), 0, 0);
        TextView cap = new TextView(this);
        cap.setText("MCap " + compact(coin.marketCap));
        cap.setTextColor(MUTED);
        cap.setTextSize(9);
        bottom.addView(cap, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView volume = new TextView(this);
        volume.setText("Vol " + compact(coin.volume));
        volume.setTextColor(MUTED);
        volume.setTextSize(9);
        bottom.addView(volume);
        SparklineView spark = new SparklineView(this);
        spark.setSeries(coin.sparkline, coin.change24h >= 0);
        LinearLayout.LayoutParams sparkLp = new LinearLayout.LayoutParams(dp(78), dp(28));
        sparkLp.leftMargin = dp(8);
        bottom.addView(spark, sparkLp);
        row.addView(bottom);
        return row;
    }

    // ------------------------------------------------------------------ dex

    private void buildDex(LinearLayout column) {
        LinearLayout search = card();
        search.addView(label("LIVE DEX PAIRS"));
        search.addView(body("Search a token, symbol or pair. Results come from DexScreener "
                + "across Solana, Cardano, Base, BNB Chain and more. Check the chain badge: "
                + "a familiar ticker can be a wrapped asset on another network."));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        dexSearch = new EditText(this);
        dexSearch.setSingleLine(true);
        dexSearch.setText(dexQuery);
        dexSearch.setHint("SOL / USDC");
        dexSearch.setTextColor(TEXT);
        dexSearch.setHintTextColor(0x66A99C84);
        dexSearch.setTextSize(14);
        dexSearch.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        dexSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        dexSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    searchDex(dexSearch.getText().toString());
                    return true;
                }
                return false;
            }
        });
        search.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(dexSearch, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button go = smallButton("Search");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchDex(dexSearch.getText().toString());
            }
        });
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.leftMargin = dp(6);
        row.addView(go, goLp);
        column.addView(search, topMargin(dp(8)));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(5), 0, 0);
        addChip(chips, "BTC", 0);
        addChip(chips, "DOGE", 4);
        addChip(chips, "ADA", 4);
        addChip(chips, "SOL", 4);
        column.addView(chips);

        dexStatus = new TextView(this);
        dexStatus.setTextColor(MUTED);
        dexStatus.setTextSize(11);
        dexStatus.setPadding(0, dp(9), 0, dp(2));
        column.addView(dexStatus);

        dexList = new LinearLayout(this);
        dexList.setOrientation(LinearLayout.VERTICAL);
        dexList.setBackgroundResource(R.drawable.card_bg);
        dexList.setPadding(dp(12), dp(6), dp(12), dp(6));
        column.addView(dexList, topMargin(dp(4)));

        column.addView(body("Trading opens the selected pair in your browser. This wallet "
                + "holds no keys for these chains and cannot execute a swap. For native Cardano "
                + "pools, search a Cardano token such as SNEK."), topMargin(dp(10)));
    }

    private void addChip(LinearLayout row, final String query, int left) {
        Button chip = smallButton(query);
        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchDex(query);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(left);
        row.addView(chip, lp);
    }

    private void searchDex(String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() == 0) {
            Toast.makeText(this, "Enter a token, symbol or pair.", Toast.LENGTH_SHORT).show();
            return;
        }
        dexQuery = q;
        dexSearch.setText(q);
        dexSearch.clearFocus();
        setTab(2);
        refreshDex(q);
    }

    private void renderDex() {
        if (dexList == null) {
            return;
        }
        dexList.removeAllViews();
        if (dexLoading) {
            dexStatus.setText("Searching DexScreener for " + dexQuery + "…");
            TextView loading = body("Loading live pairs…");
            loading.setPadding(dp(4), dp(14), dp(4), dp(14));
            dexList.addView(loading);
            return;
        }
        if (dexPairs.isEmpty()) {
            dexStatus.setText("No live pairs for \"" + dexQuery + "\".");
            TextView empty = body("No pairs found. Try a token symbol such as SOL, "
                    + "DOGE, BTC, ADA or a Cardano token such as SNEK.");
            empty.setPadding(dp(4), dp(14), dp(4), dp(14));
            dexList.addView(empty);
            return;
        }
        dexStatus.setText(dexPairs.size() + " live pairs · sorted by liquidity · DexScreener");
        for (int i = 0; i < dexPairs.size(); i++) {
            dexList.addView(dexRow(dexPairs.get(i)), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < dexPairs.size() - 1) {
                dexList.addView(divider());
            }
        }
    }

    private View dexRow(final DexPair pair) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2), dp(8), dp(2), dp(8));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openLink(pair.url);
            }
        });
        row.setContentDescription(pair.base + " to " + pair.quote + " on " + pair.dex
                + ", " + pair.chain + ". Open the DEX pair.");
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView pairName = new TextView(this);
        pairName.setText(pair.base + " / " + pair.quote);
        pairName.setTextColor(TEXT);
        pairName.setTextSize(14);
        pairName.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(pairName, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView trade = new TextView(this);
        trade.setText("Trade ↗");
        trade.setTextColor(GOLD);
        trade.setTextSize(11);
        top.addView(trade);
        row.addView(top);

        TextView venue = new TextView(this);
        venue.setText(pair.chain + " · " + pair.dex);
        venue.setTextColor(MUTED);
        venue.setTextSize(10);
        venue.setPadding(0, dp(2), 0, dp(2));
        row.addView(venue);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        TextView price = new TextView(this);
        price.setText(usd(pair.priceUsd));
        price.setTextColor(TEXT);
        price.setTextSize(12);
        bottom.addView(price);
        TextView change = new TextView(this);
        change.setText("  " + pct(pair.change24h));
        change.setTextColor(changeColor(pair.change24h));
        change.setTextSize(10);
        bottom.addView(change);
        TextView metrics = new TextView(this);
        metrics.setText("Liq " + compact(pair.liquidity) + " · Vol " + compact(pair.volume24h));
        metrics.setTextColor(MUTED);
        metrics.setTextSize(9);
        metrics.setGravity(Gravity.RIGHT);
        bottom.addView(metrics, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(bottom);
        return row;
    }

    // ------------------------------------------------------------------ loading

    private void loadCachedMarkets() {
        String cached = store.marketJson();
        if (cached != null && cached.length() > 0) {
            List<MarketCoin> parsed = MulticoinApi.parseMarkets(cached);
            if (!parsed.isEmpty()) {
                markets.clear();
                markets.addAll(parsed);
                marketsAt = store.marketAt();
                status.setText("Cached · " + clock(marketsAt));
            }
        }
        loadCachedCustomMarkets();
        indexMarkets();
    }

    private void loadCachedCustomMarkets() {
        String cached = store.customMarketJson();
        if (cached == null || cached.length() == 0) {
            return;
        }
        List<MarketCoin> parsed = MulticoinApi.parseMarkets(cached);
        customMarkets.clear();
        for (MarketCoin coin : parsed) {
            customMarkets.put(coin.id, coin);
        }
    }

    private void indexMarkets() {
        marketById.clear();
        for (MarketCoin coin : markets) {
            marketById.put(coin.id, coin);
        }
        for (MarketCoin coin : customMarkets.values()) {
            marketById.put(coin.id, coin);
        }
    }

    private void refreshAll() {
        refreshMarkets();
        refreshGlobal();
        refreshDex(dexQuery);
        refreshCustomMarkets();
        refreshAllBalances();
    }

    private void refreshMarkets() {
        if (marketsLoading) {
            return;
        }
        marketsLoading = true;
        updateStatus();
        renderMarkets();
        io.execute(new Runnable() {
            public void run() {
                try {
                    final String raw = MulticoinApi.marketsJson();
                    final List<MarketCoin> fresh = MulticoinApi.parseMarkets(raw);
                    if (fresh.isEmpty()) {
                        throw new IOException("The market service returned no rows.");
                    }
                    store.saveMarket(raw);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            marketsLoading = false;
                            markets.clear();
                            markets.addAll(fresh);
                            indexMarkets();
                            marketsAt = System.currentTimeMillis();
                            marketError = "";
                            renderMarkets();
                            renderPortfolio();
                            updateStatus();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            marketsLoading = false;
                            marketError = message(e);
                            renderMarkets();
                            renderPortfolio();
                            updateStatus();
                        }
                    });
                }
            }
        });
    }

    private void refreshCustomMarkets() {
        final List<Holding> held = store.holdings();
        if (held.isEmpty()) {
            holdingsSeq++;
            holdingsLoading = false;
            holdingsError = "";
            customMarkets.clear();
            indexMarkets();
            renderPortfolio();
            return;
        }
        final int seq = ++holdingsSeq;
        holdingsLoading = true;
        holdingsError = "";
        renderPortfolio();
        final List<String> ids = new ArrayList<String>();
        for (Holding holding : held) {
            ids.add(holding.coinId);
        }
        io.execute(new Runnable() {
            public void run() {
                try {
                    final String raw = MulticoinApi.marketsByIdsJson(ids);
                    final List<MarketCoin> fresh = MulticoinApi.parseMarkets(raw);
                    if (fresh.isEmpty()) {
                        throw new IOException("No quotes returned for the held coins.");
                    }
                    store.saveCustomMarket(raw);
                    final Map<String, MarketCoin> freshById = new HashMap<String, MarketCoin>();
                    for (MarketCoin coin : fresh) {
                        freshById.put(coin.id, coin);
                    }
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != holdingsSeq) {
                                return;
                            }
                            holdingsLoading = false;
                            holdingsError = "";
                            customMarkets.clear();
                            customMarkets.putAll(freshById);
                            indexMarkets();
                            renderPortfolio();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != holdingsSeq) {
                                return;
                            }
                            holdingsLoading = false;
                            holdingsError = message(e);
                            renderPortfolio();
                        }
                    });
                }
            }
        });
    }

    private void refreshGlobal() {
        if (globalLoading) {
            return;
        }
        globalLoading = true;
        updateStatus();
        io.execute(new Runnable() {
            public void run() {
                try {
                    final GlobalStats fresh = MulticoinApi.global();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            globalLoading = false;
                            if (fresh != null) {
                                globalCap.setText(compact(fresh.totalMarketCap));
                                globalVolume.setText("24h volume " + compact(fresh.totalVolume));
                                globalBtc.setText("BTC dominance "
                                        + String.format(Locale.US, "%.1f%%", fresh.btcDominance)
                                        + " · " + fresh.activeCoins + " active coins");
                            }
                            updateStatus();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            globalLoading = false;
                            updateStatus();
                        }
                    });
                }
            }
        });
    }

    private void refreshAllBalances() {
        for (String coin : COINS) {
            refreshBalance(coin);
        }
    }

    private void refreshBalance(final String coin) {
        final String address = store.address(coin);
        if (address.length() == 0) {
            balances.remove(coin);
            balanceErrors.remove(coin);
            scanSeq(coin);
            renderPortfolio();
            return;
        }
        final int seq = scanSeq(coin);
        balanceLoading.add(coin);
        balanceErrors.remove(coin);
        renderPortfolio();
        io.execute(new Runnable() {
            public void run() {
                try {
                    final double amount = MulticoinApi.balance(coin, address);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != seqFor(coin)) {
                                return;
                            }
                            balanceLoading.remove(coin);
                            balanceErrors.remove(coin);
                            balances.put(coin, amount);
                            renderPortfolio();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != seqFor(coin)) {
                                return;
                            }
                            balanceLoading.remove(coin);
                            balanceErrors.put(coin, message(e));
                            renderPortfolio();
                        }
                    });
                }
            }
        });
    }

    private int scanSeq(String coin) {
        Integer prior = balanceSeq.get(coin);
        int next = prior == null ? 1 : prior + 1;
        balanceSeq.put(coin, next);
        return next;
    }

    private int seqFor(String coin) {
        Integer seq = balanceSeq.get(coin);
        return seq == null ? 0 : seq;
    }

    private void refreshDex(final String query) {
        final int seq = ++dexSeq;
        dexLoading = true;
        renderDex();
        io.execute(new Runnable() {
            public void run() {
                try {
                    final List<DexPair> fresh = MulticoinApi.dex(query);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != dexSeq) {
                                return;
                            }
                            dexLoading = false;
                            dexPairs.clear();
                            dexPairs.addAll(fresh);
                            renderDex();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != dexSeq) {
                                return;
                            }
                            dexLoading = false;
                            dexPairs.clear();
                            dexStatus.setText("DEX search failed · " + message(e));
                            renderDexEmptyError(message(e));
                        }
                    });
                }
            }
        });
    }

    private void renderDexEmptyError(String error) {
        if (dexList == null) {
            return;
        }
        dexList.removeAllViews();
        TextView view = body("DexScreener could not answer: " + error);
        view.setTextColor(DANGER);
        view.setPadding(dp(4), dp(14), dp(4), dp(14));
        dexList.addView(view);
    }

    private void updateStatus() {
        if (status == null) {
            return;
        }
        if (marketsLoading || globalLoading) {
            status.setText("Refreshing live market data…");
            status.setTextColor(MUTED);
            return;
        }
        if (marketsAt > 0) {
            if (marketError.length() > 0) {
                status.setText("Cached · " + clock(marketsAt) + " · " + marketError);
                status.setTextColor(DANGER);
            } else {
                status.setText("Live · " + clock(marketsAt) + " · CoinGecko + DexScreener");
                status.setTextColor(OK);
            }
        } else if (marketError.length() > 0) {
            status.setText("Market data unavailable · " + marketError);
            status.setTextColor(DANGER);
        } else {
            status.setText("Loading live market data…");
            status.setTextColor(MUTED);
        }
    }

    // ------------------------------------------------------------------ helpers

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card_bg);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        return card;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(GOLD_DARK);
        t.setTextSize(10);
        t.setAllCaps(true);
        t.setLetterSpacing(0.16f);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(11);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private Button ghost(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(GOLD);
        b.setBackgroundResource(R.drawable.btn_ghost);
        b.setPadding(dp(10), dp(9), dp(10), dp(9));
        b.setMinHeight(0);
        b.setOnClickListener(listener);
        return b;
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setTextColor(GOLD);
        b.setBackgroundResource(R.drawable.btn_ghost);
        b.setPadding(dp(8), dp(7), dp(8), dp(7));
        b.setMinHeight(0);
        b.setMinWidth(0);
        return b;
    }

    private TextView badge(String text, int color, int ink) {
        TextView badge = new TextView(this);
        badge.setText(text);
        badge.setTextColor(ink);
        badge.setTextSize(9);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        badge.setBackground(shape);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
        badge.setLayoutParams(lp);
        return badge;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(0x1FF7C948);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private LinearLayout.LayoutParams topMargin(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = margin;
        return lp;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private MarketCoin priceFor(String coinId) {
        MarketCoin custom = customMarkets.get(coinId);
        if (custom != null) {
            return custom;
        }
        return marketById.get(coinId);
    }

    private int coinColor(String coin) {
        if (MulticoinApi.BTC.equals(coin)) return 0xFFF7931A;
        if (MulticoinApi.DOGE.equals(coin)) return 0xFFC2A633;
        if (MulticoinApi.ADA.equals(coin)) return 0xFF2A7DE1;
        if (MulticoinApi.SOL.equals(coin)) return 0xFF14F195;
        return GOLD;
    }

    private int holdingColor(String coinId) {
        if (MulticoinApi.BTC.equals(coinId) || MulticoinApi.DOGE.equals(coinId)
                || MulticoinApi.ADA.equals(coinId) || MulticoinApi.SOL.equals(coinId)) {
            return coinColor(coinId);
        }
        int[] palette = {0xFF7C5CFF, 0xFF1FAE83, 0xFFDB6B2A, 0xFF3B82D0,
                0xFFC4455F, 0xFF8A6E2F, 0xFF5B4B9A, 0xFF2C7A7B};
        int hash = coinId == null ? 0 : coinId.hashCode();
        return palette[(hash & 0x7fffffff) % palette.length];
    }

    private int holdingBadgeInk(String coinId) {
        if (MulticoinApi.BTC.equals(coinId) || MulticoinApi.DOGE.equals(coinId)
                || MulticoinApi.ADA.equals(coinId) || MulticoinApi.SOL.equals(coinId)) {
            return badgeInk(coinId);
        }
        return Color.WHITE;
    }

    private String shortSymbol(String symbol) {
        if (symbol == null || symbol.length() == 0) {
            return "?";
        }
        return symbol.length() > 4 ? symbol.substring(0, 4) : symbol;
    }

    private int badgeInk(String coin) {
        if (MulticoinApi.BTC.equals(coin) || MulticoinApi.ADA.equals(coin)) {
            return Color.WHITE;
        }
        return INK;
    }

    private int changeColor(double change) {
        if (!finite(change)) return MUTED;
        return change >= 0 ? OK : DANGER;
    }

    private String usd(double value) {
        if (!finite(value)) return "—";
        if (value == 0) return "$0.00";
        if (Math.abs(value) < 0.01) {
            return String.format(Locale.US, "$%.6f", value);
        }
        if (Math.abs(value) < 1) {
            return String.format(Locale.US, "$%.4f", value);
        }
        return String.format(Locale.US, "$%,.2f", value);
    }

    /** More precision for per-coin prices and average cost, which can be far below one cent. */
    private String usdPrecise(double value) {
        if (!finite(value)) return "—";
        if (value == 0) return "$0.00";
        if (Math.abs(value) < 0.01) {
            String text = String.format(Locale.US, "%.10f", value);
            text = text.replaceAll("0+$", "");
            if (text.endsWith(".")) {
                text = text.substring(0, text.length() - 1);
            }
            return "$" + text;
        }
        return usd(value);
    }

    private String compact(double value) {
        if (!finite(value) || value == 0) return "—";
        double abs = Math.abs(value);
        if (abs >= 1e12) return String.format(Locale.US, "$%.2fT", value / 1e12);
        if (abs >= 1e9) return String.format(Locale.US, "$%.2fB", value / 1e9);
        if (abs >= 1e6) return String.format(Locale.US, "$%.2fM", value / 1e6);
        if (abs >= 1e3) return String.format(Locale.US, "$%.1fK", value / 1e3);
        return String.format(Locale.US, "$%.2f", value);
    }

    private String pct(double value) {
        if (!finite(value)) return "—";
        return String.format(Locale.US, "%+.2f%%", value);
    }

    private String signedUsd(double value) {
        if (!finite(value)) return "—";
        if (value > 0) return "+" + usd(value);
        if (value < 0) return "-" + usd(-value);
        return usd(0);
    }

    private String formatCoin(double value) {
        if (!finite(value)) return "—";
        if (value == 0) return "0";
        String s = String.format(Locale.US, "%.8f", value);
        s = s.replaceAll("0+$", "");
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private String clock(long time) {
        if (time <= 0) return "—";
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time));
    }

    private String clockDate(long time) {
        if (time <= 0) return "—";
        return new SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(new Date(time));
    }

    private String message(Exception e) {
        String text = e == null ? "" : e.getMessage();
        if (text == null || text.length() == 0) {
            return e == null ? "unknown error" : e.getClass().getSimpleName();
        }
        if (text.startsWith("HTTP ")) {
            return "service error (" + text + ")";
        }
        return text;
    }

    private boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private void openLink(String url) {
        if (url == null || url.length() == 0) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No browser installed for that link.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (terminalPage != null) {
            terminalPage.close();
        }
        io.shutdownNow();
        super.onDestroy();
    }
}
