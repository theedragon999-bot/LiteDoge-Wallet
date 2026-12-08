package info.litedoge.wallet;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.wallet.multicoin.CoinSearchResult;
import info.litedoge.wallet.multicoin.MulticoinApi;

/**
 * Full-screen asset search. The user can find any coin listed by CoinGecko, then return to the
 * portfolio to enter a manual quantity. This screen never asks for a key or a seed phrase.
 */
public class AddCoinActivity extends Activity {

    public static final String EXTRA_COIN_ID = "info.litedoge.wallet.extra.COIN_ID";
    public static final String EXTRA_COIN_SYMBOL = "info.litedoge.wallet.extra.COIN_SYMBOL";
    public static final String EXTRA_COIN_NAME = "info.litedoge.wallet.extra.COIN_NAME";

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int DANGER = 0xFFFF6B5E;

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<CoinSearchResult> results = new ArrayList<CoinSearchResult>();
    private final Runnable pendingSearch = new Runnable() {
        public void run() {
            runSearch();
        }
    };

    private EditText search;
    private ScrollView resultScroll;
    private LinearLayout resultList;
    private TextView status;
    private int searchSeq;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(build());
        search.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16), dp(8), dp(16), dp(4));

        TextView back = new TextView(this);
        back.setText("‹  Multicoin");
        back.setTextColor(MUTED);
        back.setTextSize(14);
        back.setPadding(0, dp(4), 0, dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(back);

        TextView title = new TextView(this);
        title.setText("Add any coin");
        title.setTextColor(GOLD);
        title.setTextSize(28);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        header.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Search CoinGecko's full asset list. Manual buy/sell history — no keys, "
                + "no custody, any chain.");
        sub.setTextColor(MUTED);
        sub.setTextSize(11);
        sub.setLineSpacing(dp(2), 1f);
        sub.setPadding(0, 0, 0, dp(10));
        header.addView(sub);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(TEXT);
        search.setHintTextColor(0x66A99C84);
        search.setHint("Bitcoin, PEPE, SNEK…");
        search.setTextSize(14);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackgroundResource(R.drawable.field_bg);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                scheduleSearch(s == null ? "" : s.toString());
            }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    ui.removeCallbacks(pendingSearch);
                    runSearch();
                    return true;
                }
                return false;
            }
        });
        searchRow.addView(search, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button go = new Button(this);
        go.setText("Search");
        go.setAllCaps(false);
        go.setTextSize(12);
        go.setTextColor(INK);
        go.setBackgroundResource(R.drawable.btn_gold);
        go.setMinHeight(0);
        go.setMinWidth(0);
        go.setPadding(dp(10), dp(8), dp(10), dp(8));
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ui.removeCallbacks(pendingSearch);
                runSearch();
            }
        });
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.leftMargin = dp(6);
        searchRow.addView(go, goLp);
        header.addView(searchRow);

        status = new TextView(this);
        status.setText("Type at least 2 characters to search.");
        status.setTextColor(MUTED);
        status.setTextSize(11);
        status.setPadding(0, dp(8), 0, 0);
        header.addView(status);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        resultScroll = scroll;
        resultList = new LinearLayout(this);
        resultList.setOrientation(LinearLayout.VERTICAL);
        resultList.setBackgroundResource(R.drawable.card_bg);
        resultList.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(dp(16), dp(6), dp(16), dp(30));
        holder.addView(resultList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(holder, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void scheduleSearch(String raw) {
        ui.removeCallbacks(pendingSearch);
        final String query = raw == null ? "" : raw.trim();
        scrollResultsToTop();
        if (query.length() < 2) {
            searchSeq++;
            status.setText("Type at least 2 characters to search.");
            status.setTextColor(MUTED);
            resultList.removeAllViews();
            return;
        }
        status.setText("Searching…");
        status.setTextColor(MUTED);
        ui.postDelayed(pendingSearch, 450);
    }

    private void runSearch() {
        ui.removeCallbacks(pendingSearch);
        final String query = search.getText().toString().trim();
        if (query.length() < 2) {
            status.setText("Type at least 2 characters to search.");
            status.setTextColor(MUTED);
            return;
        }
        final int seq = ++searchSeq;
        status.setText("Searching CoinGecko for \"" + query + "\"…");
        status.setTextColor(MUTED);
        scrollResultsToTop();
        resultList.removeAllViews();
        resultList.addView(body("Searching the full CoinGecko list…"));
        io.execute(new Runnable() {
            public void run() {
                try {
                    final List<CoinSearchResult> fresh = MulticoinApi.searchCoins(query);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != searchSeq) {
                                return;
                            }
                            renderResults(fresh);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (seq != searchSeq) {
                                return;
                            }
                            status.setText("Search failed · " + message(e));
                            status.setTextColor(DANGER);
                            resultList.removeAllViews();
                            TextView error = body("Could not search CoinGecko: " + message(e));
                            error.setTextColor(DANGER);
                            resultList.addView(error);
                        }
                    });
                }
            }
        });
    }

    private void renderResults(List<CoinSearchResult> fresh) {
        results.clear();
        if (fresh != null) {
            results.addAll(fresh);
        }
        scrollResultsToTop();
        resultList.removeAllViews();
        if (results.isEmpty()) {
            status.setText("No coins matched. Try a name, symbol or a different spelling.");
            status.setTextColor(MUTED);
            resultList.addView(body("No results."));
            return;
        }
        status.setText(results.size() + (results.size() == 1 ? " match" : " matches")
                + " · CoinGecko");
        status.setTextColor(MUTED);
        for (int i = 0; i < results.size(); i++) {
            resultList.addView(resultRow(results.get(i)), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < results.size() - 1) {
                resultList.addView(divider());
            }
        }
    }

    private View resultRow(final CoinSearchResult coin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(2), dp(9), dp(2), dp(9));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent data = new Intent();
                data.putExtra(EXTRA_COIN_ID, coin.id);
                data.putExtra(EXTRA_COIN_SYMBOL, coin.symbol);
                data.putExtra(EXTRA_COIN_NAME, coin.name);
                setResult(RESULT_OK, data);
                finish();
            }
        });
        row.setContentDescription("Add " + coin.name + ", " + coin.symbol);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(badge(shortSymbol(coin.symbol), coinColor(coin.id)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(10), 0, 0, 0);
        TextView symbol = new TextView(this);
        symbol.setText(coin.symbol);
        symbol.setTextColor(TEXT);
        symbol.setTextSize(14);
        symbol.setTypeface(Typeface.DEFAULT_BOLD);
        names.addView(symbol);
        TextView name = new TextView(this);
        name.setText(coin.name);
        name.setTextColor(MUTED);
        name.setTextSize(11);
        names.addView(name);
        top.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView rank = new TextView(this);
        rank.setText(coin.rank > 0 ? "#" + coin.rank : "—");
        rank.setTextColor(GOLD_DARK);
        rank.setTextSize(10);
        rank.setGravity(Gravity.RIGHT);
        top.addView(rank);
        row.addView(top);

        TextView id = new TextView(this);
        id.setText("CoinGecko id · " + coin.id);
        id.setTextColor(0x99A99C84);
        id.setTextSize(9);
        id.setPadding(dp(42), dp(3), 0, 0);
        row.addView(id);
        return row;
    }

    private void scrollResultsToTop() {
        if (resultScroll != null) {
            resultScroll.scrollTo(0, 0);
        }
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(11);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(dp(4), dp(14), dp(4), dp(14));
        return t;
    }

    private TextView badge(String text, int color) {
        TextView badge = new TextView(this);
        badge.setText(text);
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(9);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        badge.setBackground(shape);
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        return badge;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(0x1FF7C948);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private String shortSymbol(String symbol) {
        if (symbol == null || symbol.length() == 0) {
            return "?";
        }
        return symbol.length() > 4 ? symbol.substring(0, 4) : symbol;
    }

    private int coinColor(String id) {
        if (MulticoinApi.BTC.equals(id)) return 0xFFF7931A;
        if (MulticoinApi.DOGE.equals(id)) return 0xFFC2A633;
        if (MulticoinApi.ADA.equals(id)) return 0xFF2A7DE1;
        if (MulticoinApi.SOL.equals(id)) return 0xFF14F195;
        int[] palette = {0xFF7C5CFF, 0xFF1FAE83, 0xFFDB6B2A, 0xFF3B82D0,
                0xFFC4455F, 0xFF8A6E2F, 0xFF5B4B9A, 0xFF2C7A7B};
        int hash = id == null ? 0 : id.hashCode();
        return palette[(hash & 0x7fffffff) % palette.length];
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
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

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(pendingSearch);
        io.shutdownNow();
        super.onDestroy();
    }
}
