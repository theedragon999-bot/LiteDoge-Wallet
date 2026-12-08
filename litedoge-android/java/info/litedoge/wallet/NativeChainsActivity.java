package info.litedoge.wallet;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.NativeKeyStore;
import info.litedoge.wallet.nativechain.NativeApi;
import info.litedoge.wallet.nativechain.NativeChain;
import info.litedoge.wallet.nativechain.NativeKey;
import info.litedoge.wallet.nativechain.NativeNetwork;
import info.litedoge.wallet.nativechain.NativeSpend;
import info.litedoge.wallet.nativechain.NativeTx;
import info.litedoge.wallet.nativechain.NativeUtxo;
import info.litedoge.wallet.ui.Share;

/**
 * Native, non-custodial Bitcoin and Dogecoin send/receive.
 *
 * <p>The keys on this screen are separate from the LiteDoge WIF. They are generated locally,
 * sealed with the Android Keystore, and remain on the phone; only public addresses are sent to
 * the indexers. Testnet is the default and mainnet is a deliberate switch.
 *
 * <p>This first phase uses legacy P2PKH for BTC and DOGE, with one address per chain and network.
 * The watch-only portfolio and manual holdings are a separate screen and are not touched here.
 */
public class NativeChainsActivity extends Activity {

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int OK = 0xFF5FD68A;
    private static final int DANGER = 0xFFFF6B5E;
    private static final String PREFS = "native_chains_screen_v1";
    private static final String KEY_NETWORK = "network";

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<NativeChain, NativeKey> keys =
            new EnumMap<NativeChain, NativeKey>(NativeChain.class);
    private final Map<NativeChain, List<NativeUtxo>> utxos =
            new EnumMap<NativeChain, List<NativeUtxo>>(NativeChain.class);
    private final Map<NativeChain, String> errors =
            new EnumMap<NativeChain, String>(NativeChain.class);
    private final Map<NativeChain, Integer> seqs =
            new EnumMap<NativeChain, Integer>(NativeChain.class);
    private final Set<NativeChain> loading =
            EnumSet.noneOf(NativeChain.class);
    private final Map<NativeChain, TextView> balanceViews =
            new EnumMap<NativeChain, TextView>(NativeChain.class);
    private final Map<NativeChain, TextView> statusViews =
            new EnumMap<NativeChain, TextView>(NativeChain.class);

    private NativeKeyStore keyStore;
    private SharedPreferences prefs;
    private NativeNetwork network = NativeNetwork.TESTNET;
    private LinearLayout list;
    private TextView networkStatus;
    private Button testnetButton;
    private Button mainnetButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        keyStore = new NativeKeyStore(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        network = "mainnet".equals(prefs.getString(KEY_NETWORK, "testnet"))
                ? NativeNetwork.MAINNET : NativeNetwork.TESTNET;
        setContentView(build());
        render();
        refreshAll();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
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
        back.setText("‹  Multicoin");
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
        refresh.setContentDescription("Refresh native balances");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshAll();
            }
        });
        backRow.addView(refresh);
        top.addView(backRow);

        TextView title = new TextView(this);
        title.setText("Native BTC & DOGE");
        title.setTextColor(GOLD);
        title.setTextSize(28);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        top.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Non-custodial · signed on this phone · testnet first");
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        sub.setPadding(0, 0, 0, dp(10));
        top.addView(sub);

        LinearLayout networkRow = new LinearLayout(this);
        networkRow.setOrientation(LinearLayout.HORIZONTAL);
        networkRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView networkLabel = label("NETWORK");
        networkLabel.setPadding(0, 0, dp(8), 0);
        networkRow.addView(networkLabel);
        testnetButton = smallButton("Testnet");
        mainnetButton = smallButton("Mainnet");
        testnetButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestNetwork(NativeNetwork.TESTNET);
            }
        });
        mainnetButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestNetwork(NativeNetwork.MAINNET);
            }
        });
        LinearLayout.LayoutParams testnetLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        testnetLp.rightMargin = dp(5);
        networkRow.addView(testnetButton, testnetLp);
        LinearLayout.LayoutParams mainnetLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mainnetLp.leftMargin = dp(5);
        networkRow.addView(mainnetButton, mainnetLp);
        top.addView(networkRow);

        networkStatus = new TextView(this);
        networkStatus.setTextColor(MUTED);
        networkStatus.setTextSize(11);
        networkStatus.setPadding(0, dp(7), 0, dp(4));
        top.addView(networkStatus);

        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(4), dp(16), dp(30));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout note = card();
        note.addView(label("NON-CUSTODIAL"));
        note.addView(body("Each chain has its own key on this phone, sealed with Android "
                + "Keystore. The LDOGE WIF is never reused. Only public addresses go to the "
                + "indexers; signing happens here. Testnet coins have no value. Mainnet is a "
                + "deliberate switch and uses real coins."));
        column.addView(note, topMargin(dp(8)));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        column.addView(list);

        TextView footnote = body("Legacy P2PKH addresses are used in this phase. Change returns to "
                + "the same address. Send a small test amount first and wait for confirmations. "
                + "This code has not been audited for production mainnet use.");
        footnote.setPadding(0, dp(16), 0, 0);
        column.addView(footnote);

        paintNetwork();
        return root;
    }

    private void requestNetwork(final NativeNetwork next) {
        if (next == network) {
            return;
        }
        if (next == NativeNetwork.MAINNET) {
            new AlertDialog.Builder(this)
                    .setTitle("Switch to mainnet?")
                    .setMessage("Mainnet keys are separate from testnet and control real BTC "
                            + "or DOGE. Only continue when you are ready to use real coins.")
                    .setNegativeButton("Stay on testnet", null)
                    .setPositiveButton("Use mainnet", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            applyNetwork(next);
                        }
                    })
                    .show();
            return;
        }
        applyNetwork(next);
    }

    private void applyNetwork(NativeNetwork next) {
        network = next;
        prefs.edit().putString(KEY_NETWORK,
                next == NativeNetwork.MAINNET ? "mainnet" : "testnet").apply();
        keys.clear();
        utxos.clear();
        errors.clear();
        loading.clear();
        balanceViews.clear();
        statusViews.clear();
        if (list != null) {
            list.removeAllViews();
        }
        paintNetwork();
        render();
        refreshAll();
    }

    private void paintNetwork() {
        if (networkStatus == null) {
            return;
        }
        boolean main = network == NativeNetwork.MAINNET;
        networkStatus.setText(main
                ? "MAINNET · real coins · keys are separate from testnet"
                : "TESTNET · no real value · use a faucet before testing a send");
        networkStatus.setTextColor(main ? DANGER : GOLD_DARK);
        styleNetworkButton(testnetButton, network == NativeNetwork.TESTNET);
        styleNetworkButton(mainnetButton, network == NativeNetwork.MAINNET);
    }

    private void styleNetworkButton(Button button, boolean selected) {
        if (button == null) {
            return;
        }
        button.setBackgroundResource(selected ? R.drawable.btn_gold : R.drawable.btn_ghost);
        button.setTextColor(selected ? INK : GOLD);
    }

    // ------------------------------------------------------------------ cards

    private void render() {
        if (list == null) {
            return;
        }
        list.removeAllViews();
        balanceViews.clear();
        statusViews.clear();
        for (NativeChain chain : NativeChain.values()) {
            list.addView(assetCard(chain), topMargin(dp(10)));
        }
        paintAll();
    }

    private View assetCard(final NativeChain chain) {
        final NativeKey key;
        try {
            key = keyFor(chain);
        } catch (RuntimeException e) {
            LinearLayout broken = card();
            broken.addView(label(chain.name.toUpperCase(Locale.US)));
            broken.addView(body("Could not open this key: " + e.getMessage()));
            return broken;
        }
        final String address = key.getAddress(chain, network);

        LinearLayout card = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(badge(chain.glyph, chain == NativeChain.BTC ? 0xFFF7931A : 0xFFC2A633, INK));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(10), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(chain.name);
        name.setTextColor(TEXT);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        names.addView(name);
        TextView ticker = new TextView(this);
        ticker.setText(chain.symbol + " · native P2PKH · " + network.label.toLowerCase(Locale.US));
        ticker.setTextColor(MUTED);
        ticker.setTextSize(10);
        names.addView(ticker);
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView netPill = new TextView(this);
        netPill.setText(network == NativeNetwork.MAINNET ? "MAINNET" : "TESTNET");
        netPill.setTextColor(network == NativeNetwork.MAINNET ? DANGER : GOLD);
        netPill.setTextSize(9);
        netPill.setTypeface(Typeface.DEFAULT_BOLD);
        netPill.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable pill = new GradientDrawable();
        pill.setShape(GradientDrawable.RECTANGLE);
        pill.setCornerRadius(dp(10));
        pill.setColor(0x221A1200);
        pill.setStroke(1, network == NativeNetwork.MAINNET ? DANGER : GOLD_DARK);
        netPill.setBackground(pill);
        head.addView(netPill);
        card.addView(head);

        TextView addressLabel = label("YOUR ADDRESS");
        addressLabel.setPadding(0, dp(10), 0, 0);
        card.addView(addressLabel);
        TextView addressView = new TextView(this);
        addressView.setText(address);
        addressView.setTextColor(TEXT);
        addressView.setTextSize(11);
        addressView.setTypeface(Typeface.MONOSPACE);
        addressView.setTextIsSelectable(true);
        addressView.setPadding(0, 0, 0, dp(4));
        card.addView(addressView);

        TextView balance = new TextView(this);
        balance.setTextColor(GOLD);
        balance.setTextSize(22);
        balance.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        balance.setPadding(0, dp(5), 0, 0);
        card.addView(balance);
        balanceViews.put(chain, balance);

        TextView status = body("");
        card.addView(status);
        statusViews.put(chain, status);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button receive = smallButton("Receive");
        receive.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showReceive(chain);
            }
        });
        actions.addView(receive, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button send = smallButton("Send");
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                beginSend(chain);
            }
        });
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sendLp.leftMargin = dp(6);
        actions.addView(send, sendLp);
        card.addView(actions, topMargin(dp(8)));

        LinearLayout keyActions = new LinearLayout(this);
        keyActions.setOrientation(LinearLayout.HORIZONTAL);
        Button backup = smallButton("Backup key");
        backup.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showKey(chain);
            }
        });
        keyActions.addView(backup, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button importKey = smallButton("Import key");
        importKey.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showImport(chain);
            }
        });
        LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        importLp.leftMargin = dp(6);
        keyActions.addView(importKey, importLp);
        card.addView(keyActions, topMargin(dp(6)));

        LinearLayout addressActions = new LinearLayout(this);
        addressActions.setOrientation(LinearLayout.HORIZONTAL);
        Button copyAddress = smallButton("Copy address");
        copyAddress.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copy(address, chain.symbol + " address");
            }
        });
        addressActions.addView(copyAddress, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button explorer = smallButton("Explorer");
        explorer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openLink(chain.explorerAddress(network, address));
            }
        });
        LinearLayout.LayoutParams explorerLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        explorerLp.leftMargin = dp(6);
        addressActions.addView(explorer, explorerLp);
        card.addView(addressActions, topMargin(dp(8)));
        return card;
    }

    private NativeKey keyFor(NativeChain chain) {
        NativeKey key = keys.get(chain);
        if (key == null) {
            key = keyStore.getOrCreate(chain, network);
            keys.put(chain, key);
        }
        return key;
    }

    private void paintAll() {
        for (NativeChain chain : NativeChain.values()) {
            paint(chain);
        }
    }

    private void paint(NativeChain chain) {
        TextView balance = balanceViews.get(chain);
        TextView status = statusViews.get(chain);
        if (balance == null || status == null) {
            return;
        }
        String error = errors.get(chain);
        if (loading.contains(chain)) {
            balance.setText("Reading UTXOs…");
            balance.setTextColor(MUTED);
            status.setText("Contacting " + NativeApi.providerLabel(chain, network) + "…");
            status.setTextColor(MUTED);
            return;
        }
        if (error != null && error.length() > 0) {
            balance.setText("Balance unavailable");
            balance.setTextColor(DANGER);
            status.setText(error);
            status.setTextColor(DANGER);
            return;
        }
        List<NativeUtxo> list = utxos.get(chain);
        if (list == null) {
            balance.setText("— " + chain.symbol);
            balance.setTextColor(MUTED);
            status.setText("Tap Refresh to read this balance.");
            status.setTextColor(MUTED);
            return;
        }
        long total = 0;
        for (NativeUtxo utxo : list) {
            total += utxo.value;
        }
        balance.setText(NativeTx.formatAmount(total) + " " + chain.symbol);
        balance.setTextColor(total > 0 ? GOLD : TEXT);
        String source = NativeApi.providerLabel(chain, network);
        status.setText(list.size() + (list.size() == 1 ? " unspent output" : " unspent outputs")
                + " · " + source + " · " + network.label);
        status.setTextColor(MUTED);
    }

    private void refreshAll() {
        if (list == null) {
            return;
        }
        for (NativeChain chain : NativeChain.values()) {
            refresh(chain);
        }
    }

    private void refresh(final NativeChain chain) {
        final int seq = (seqs.containsKey(chain) ? seqs.get(chain) : 0) + 1;
        seqs.put(chain, seq);
        loading.add(chain);
        errors.remove(chain);
        paint(chain);
        final NativeNetwork requested = network;
        final String address;
        try {
            address = keyFor(chain).getAddress(chain, network);
        } catch (RuntimeException e) {
            loading.remove(chain);
            errors.put(chain, e.getMessage());
            paint(chain);
            return;
        }
        io.execute(new Runnable() {
            public void run() {
                final List<NativeUtxo> fetched;
                try {
                    fetched = NativeApi.fetchUtxos(chain, requested, address);
                } catch (final IOException e) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (network != requested || seqs.get(chain) != seq) {
                                return;
                            }
                            loading.remove(chain);
                            errors.put(chain, friendly(e));
                            paint(chain);
                        }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (network != requested || seqs.get(chain) != seq) {
                            return;
                        }
                        loading.remove(chain);
                        errors.remove(chain);
                        utxos.put(chain, fetched);
                        paint(chain);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ receive

    private void showReceive(final NativeChain chain) {
        final String address;
        try {
            address = keyFor(chain).getAddress(chain, network);
        } catch (RuntimeException e) {
            toast("Could not read the key: " + e.getMessage());
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView hint = body(network == NativeNetwork.MAINNET
                ? "Mainnet address. Send only " + chain.symbol + " on the "
                        + chain.name + " mainnet."
                : "Testnet address. This has no real value.");
        box.addView(hint);

        ImageView qr = new ImageView(this);
        Bitmap bitmap = makeQr(address, 620);
        if (bitmap != null) {
            qr.setImageBitmap(bitmap);
            qr.setAdjustViewBounds(true);
            LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(dp(230), dp(230));
            qrLp.gravity = Gravity.CENTER_HORIZONTAL;
            qrLp.topMargin = dp(10);
            box.addView(qr, qrLp);
        }

        TextView addressView = new TextView(this);
        addressView.setText(address);
        addressView.setTextColor(TEXT);
        addressView.setTextSize(11);
        addressView.setTypeface(Typeface.MONOSPACE);
        addressView.setTextIsSelectable(true);
        addressView.setGravity(Gravity.CENTER);
        addressView.setPadding(0, dp(10), 0, dp(4));
        box.addView(addressView);

        Button share = goldButton("Share address");
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareAddress(chain, address);
            }
        });
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shareLp.topMargin = dp(10);
        box.addView(share, shareLp);

        new AlertDialog.Builder(this)
                .setTitle(chain.name + " receive")
                .setView(box)
                .setNegativeButton("Close", null)
                .setPositiveButton("Copy", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copy(address, chain.symbol + " address");
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ send

    private void beginSend(final NativeChain chain) {
        final String address;
        try {
            address = keyFor(chain).getAddress(chain, network);
        } catch (RuntimeException e) {
            toast("Could not read the key: " + e.getMessage());
            return;
        }
        final AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Reading " + chain.symbol + " UTXOs")
                .setMessage("Contacting " + NativeApi.providerLabel(chain, network) + "…")
                .setCancelable(false)
                .create();
        progress.show();
        final NativeNetwork requested = network;
        io.execute(new Runnable() {
            public void run() {
                final List<NativeUtxo> fetched;
                try {
                    fetched = NativeApi.fetchUtxos(chain, requested, address);
                } catch (IOException e) {
                    ui.post(new Runnable() {
                        public void run() {
                            progress.dismiss();
                            showError("Could not read UTXOs", friendly(e));
                        }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        progress.dismiss();
                        if (network != requested) {
                            return;
                        }
                        utxos.put(chain, fetched);
                        errors.remove(chain);
                        paint(chain);
                        if (fetched.isEmpty()) {
                            showError("No spendable " + chain.symbol,
                                    "This address has no UTXOs on " + network.label
                                            + ". Receive some " + chain.symbol + " first.");
                            return;
                        }
                        showSendDialog(chain, fetched);
                    }
                });
            }
        });
    }

    private void showSendDialog(final NativeChain chain, final List<NativeUtxo> available) {
        long total = 0;
        for (NativeUtxo utxo : available) {
            total += utxo.value;
        }
        final long availableTotal = total;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(body("Signs locally. Only P2PKH outputs for this address are spent. "
                + "The network fee is an absolute amount in " + chain.symbol + "."));

        box.addView(label("AVAILABLE"), topMargin(dp(8)));
        TextView availableView = body(NativeTx.formatAmount(availableTotal) + " " + chain.symbol
                + " · " + available.size() + (available.size() == 1 ? " UTXO" : " UTXOs"));
        availableView.setTextColor(TEXT);
        box.addView(availableView);

        box.addView(label("RECIPIENT"), topMargin(dp(8)));
        final EditText recipient = field(chain.name + " " + network.label + " address",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        recipient.setTypeface(Typeface.MONOSPACE);
        recipient.setTextSize(12);
        box.addView(recipient);

        box.addView(label("AMOUNT · " + chain.symbol), topMargin(dp(8)));
        final EditText amount = field("0.00000000",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(amount);

        box.addView(label("NETWORK FEE · " + chain.symbol), topMargin(dp(8)));
        final EditText fee = field(NativeTx.formatAmount(chain.defaultFee),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(fee);
        TextView feeHint = body(chain == NativeChain.BTC
                ? "Default 1,000 sat. Check a current fee estimator before a mainnet send."
                : "Default 1 DOGE. Check current Dogecoin fees before a mainnet send.");
        box.addView(feeHint);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Send " + chain.symbol + " · " + network.label)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Review", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                String to = recipient.getText().toString().trim();
                                String toError = NativeKey.validateAddress(to, chain, network);
                                if (toError != null) {
                                    recipient.setError(toError);
                                    return;
                                }
                                long amountValue;
                                try {
                                    amountValue = NativeTx.parseAmount(
                                            amount.getText().toString());
                                } catch (RuntimeException e) {
                                    amount.setError("Enter an amount greater than zero.");
                                    return;
                                }
                                long feeValue;
                                try {
                                    feeValue = NativeTx.parseAmount(fee.getText().toString());
                                } catch (RuntimeException e) {
                                    fee.setError("Enter a network fee.");
                                    return;
                                }
                                if (amountValue <= 0) {
                                    amount.setError("Enter an amount greater than zero.");
                                    return;
                                }
                                if (feeValue <= 0) {
                                    fee.setError("Enter a network fee greater than zero.");
                                    return;
                                }
                                if (amountValue > availableTotal
                                        || feeValue > availableTotal - amountValue) {
                                    amount.setError("Amount plus fee is more than the "
                                            + NativeTx.formatAmount(availableTotal) + " "
                                            + chain.symbol + " available.");
                                    return;
                                }
                                final NativeSpend.Result built;
                                try {
                                    built = NativeSpend.build(chain, network, keyFor(chain), to,
                                            amountValue, feeValue, available);
                                } catch (RuntimeException e) {
                                    showError("Cannot build transaction", e.getMessage());
                                    return;
                                }
                                dialog.dismiss();
                                confirmSend(chain, built);
                            }
                        });
            }
        });
        dialog.show();
    }

    private void confirmSend(final NativeChain chain, final NativeSpend.Result built) {
        String message = "Network: " + network.label + "\n\n"
                + "To: " + built.to + "\n"
                + "Amount: " + NativeTx.formatAmount(built.tx.outputs.get(0).value) + " "
                + chain.symbol + "\n"
                + "Fee: " + NativeTx.formatAmount(built.fee) + " " + chain.symbol + "\n"
                + "Change: " + NativeTx.formatAmount(built.change) + " " + chain.symbol + "\n\n"
                + "From: " + built.from + "\n\n"
                + "Signed on this phone. A broadcast cannot be undone.";
        new AlertDialog.Builder(this)
                .setTitle("Broadcast " + chain.symbol + "?")
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign & broadcast", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        broadcast(chain, built);
                    }
                })
                .show();
    }

    private void broadcast(final NativeChain chain, final NativeSpend.Result built) {
        final AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Broadcasting " + chain.symbol)
                .setMessage("Sending the signed transaction to "
                        + NativeApi.providerLabel(chain, network) + "…")
                .setCancelable(false)
                .create();
        progress.show();
        final NativeNetwork requested = network;
        final String raw = Hashes.hex(built.tx.serialize());
        io.execute(new Runnable() {
            public void run() {
                final String txid;
                try {
                    txid = NativeApi.broadcast(chain, requested, raw);
                } catch (final IOException e) {
                    ui.post(new Runnable() {
                        public void run() {
                            progress.dismiss();
                            showError("Broadcast failed", friendly(e));
                        }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        progress.dismiss();
                        if (network != requested) {
                            return;
                        }
                        showBroadcastResult(chain, txid, built.to,
                                NativeTx.formatAmount(built.tx.outputs.get(0).value),
                                NativeTx.formatAmount(built.fee));
                        refresh(chain);
                    }
                });
            }
        });
    }

    private void showBroadcastResult(final NativeChain chain, final String txid, final String to,
                                     final String amount, final String fee) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(body("The signed transaction was accepted by the relay. It still needs "
                + "confirmations."));
        TextView id = new TextView(this);
        id.setText(txid);
        id.setTextColor(TEXT);
        id.setTextSize(11);
        id.setTypeface(Typeface.MONOSPACE);
        id.setTextIsSelectable(true);
        id.setPadding(0, dp(10), 0, dp(6));
        box.addView(id);
        Button share = goldButton("Share receipt");
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareReceipt(chain, to, amount, fee, txid);
            }
        });
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shareLp.topMargin = dp(10);
        box.addView(share, shareLp);
        new AlertDialog.Builder(this)
                .setTitle(chain.symbol + " broadcast")
                .setView(box)
                .setNegativeButton("Close", null)
                .setNeutralButton("Explorer", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        openLink(chain.explorerTx(network, txid));
                    }
                })
                .setPositiveButton("Copy txid", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copy(txid, chain.symbol + " transaction id");
                    }
                })
                .show();
    }

    private void shareAddress(NativeChain chain, String address) {
        String net = network == NativeNetwork.MAINNET ? "mainnet" : "testnet";
        String note = network == NativeNetwork.MAINNET
                ? "Send only " + chain.symbol + " on the " + chain.name + " mainnet to this address."
                : "This is a " + chain.name + " testnet address. It has no real value.";
        Share.address(this, address, chain.symbol, chain.name + " · " + network.label,
                "My " + chain.name + " " + net + " address:\n\n" + address
                        + "\n\n" + note + "\n\nShared from LiteDoge Wallet.");
    }

    private void shareReceipt(NativeChain chain, String to, String amount, String fee,
                              String txid) {
        Share.receipt(this, chain.symbol, amount, fee, to, txid,
                "Sent " + amount + " " + chain.symbol + " to\n" + to
                        + "\n\nFee: " + fee + " " + chain.symbol
                        + "\nTransaction: " + txid
                        + "\n\nShared from LiteDoge Wallet.");
    }

    // ------------------------------------------------------------------ keys

    private void showKey(final NativeChain chain) {
        final String wif;
        try {
            wif = keyFor(chain).getWif(chain, network);
        } catch (RuntimeException e) {
            toast("Could not read the key: " + e.getMessage());
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(body("This WIF controls " + chain.symbol + " on " + network.label
                + ". Anyone who sees it can spend. Never share it or type it into a website. "
                + "It is separate from your LiteDoge key."));
        TextView value = new TextView(this);
        value.setText(wif);
        value.setTextColor(TEXT);
        value.setTextSize(12);
        value.setTypeface(Typeface.MONOSPACE);
        value.setTextIsSelectable(true);
        value.setPadding(0, dp(10), 0, dp(6));
        box.addView(value);
        new AlertDialog.Builder(this)
                .setTitle(chain.symbol + " private key · " + network.label)
                .setView(box)
                .setNegativeButton("Close", null)
                .setPositiveButton("Copy WIF", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        copy(wif, chain.symbol + " WIF");
                    }
                })
                .show();
    }

    private void showImport(final NativeChain chain) {
        final EditText input = field(chain.symbol + " " + network.label + " WIF",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(12);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(body("Import a WIF for " + chain.name + " " + network.label
                + ". It replaces the key currently on this phone for this chain and network. "
                + "The old address is not deleted from the chain; you need its WIF to spend it."));
        box.addView(input);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Import " + chain.symbol + " key")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                final NativeKey imported;
                                try {
                                    imported = NativeKey.fromWif(input.getText().toString(),
                                            chain, network);
                                } catch (RuntimeException e) {
                                    input.setError(e.getMessage());
                                    return;
                                }
                                new AlertDialog.Builder(NativeChainsActivity.this)
                                        .setTitle("Replace " + chain.symbol + " key?")
                                        .setMessage("New address:\n"
                                                + imported.getAddress(chain, network)
                                                + "\n\nSend a small test amount first.")
                                        .setNegativeButton("Cancel", null)
                                        .setPositiveButton("Replace", new DialogInterface.OnClickListener() {
                                            public void onClick(DialogInterface d2, int which) {
                                                keyStore.setWif(chain, network,
                                                        imported.getWif(chain, network));
                                                keys.put(chain, imported);
                                                utxos.remove(chain);
                                                errors.remove(chain);
                                                loading.remove(chain);
                                                dialog.dismiss();
                                                render();
                                                refresh(chain);
                                            }
                                        })
                                        .show();
                            }
                        });
            }
        });
        dialog.show();
    }

    // ------------------------------------------------------------------ helpers

    private EditText field(String hint, int inputType) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setTextColor(TEXT);
        input.setTextSize(14);
        input.setHintTextColor(0x66A99C84);
        input.setHint(hint);
        input.setBackgroundResource(R.drawable.field_bg);
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        return input;
    }

    private void copy(String value, String label) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(label, value));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No browser available.", Toast.LENGTH_SHORT).show();
        }
    }

    private void showError(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String friendly(IOException e) {
        String message = e.getMessage();
        return message == null || message.length() == 0
                ? "The public indexer could not be reached." : message;
    }

    private Bitmap makeQr(String value, int size) {
        try {
            java.util.Map<EncodeHintType, Object> hints =
                    new java.util.EnumMap<EncodeHintType, Object>(EncodeHintType.class);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, Integer.valueOf(1));
            BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE,
                    size, size, hints);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                int offset = y * size;
                for (int x = 0; x < size; x++) {
                    pixels[offset + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
        } catch (Exception e) {
            return null;
        }
    }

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

    private Button goldButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(INK);
        b.setBackgroundResource(R.drawable.btn_gold);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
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
        badge.setTextSize(15);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        badge.setBackground(shape);
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        return badge;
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
}
