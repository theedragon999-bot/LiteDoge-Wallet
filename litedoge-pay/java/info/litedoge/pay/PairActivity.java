package info.litedoge.pay;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.pay.core.NodeRpc;
import info.litedoge.pay.core.NodeStore;

/**
 * First run: pair the checkout with the merchant's litedoged.
 *
 * <p>The test is deliberately read-only (getinfo, getblockcount, getstakinginfo). A successful
 * test means the node is reachable and the RPC credentials are correct; it does not unlock or
 * modify the node wallet.
 */
public final class PairActivity extends android.app.Activity {

    private NodeStore store;
    private ExecutorService io;
    private Handler main;

    private TextView tvStatus;
    private TextView tvStatusDetail;
    private TextView tvDot;
    private TextView tvBadge;
    private EditText etHost;
    private EditText etPort;
    private EditText etUser;
    private EditText etPass;
    private Button btnTest;
    private TextView tvTestResult;
    private View cardReady;
    private TextView tvReady;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // The pairing screen contains the node RPC password; keep it out of screenshots and
        // screen recordings. The sale screen remains normal so receipts can be captured.
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_pair);
        applyInsets();

        store = new NodeStore(this);
        io = Executors.newSingleThreadExecutor();
        main = new Handler(Looper.getMainLooper());

        tvStatus = findViewById(R.id.tvStatus);
        tvStatusDetail = findViewById(R.id.tvStatusDetail);
        tvDot = findViewById(R.id.tvDot);
        tvBadge = findViewById(R.id.tvBadge);
        etHost = findViewById(R.id.etHost);
        etPort = findViewById(R.id.etPort);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        btnTest = findViewById(R.id.btnTest);
        tvTestResult = findViewById(R.id.tvTestResult);
        cardReady = findViewById(R.id.cardReady);
        tvReady = findViewById(R.id.tvReady);

        etHost.setText(store.getHost());
        etPort.setText(String.valueOf(store.getPort()));
        etUser.setText(store.getUser());
        etPass.setText(store.getPassword());

        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                testNode();
            }
        });

        findViewById(R.id.btnNewSale).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PairActivity.this, SaleActivity.class));
            }
        });

        if (store.hasNode()) {
            testNode();
        }
    }

    private void testNode() {
        String host = etHost.getText().toString().trim();
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString();
        int port;
        try {
            port = parsePort(etPort.getText().toString());
        } catch (NumberFormatException e) {
            showTestError("RPC port must be a number between 1 and 65535.");
            return;
        }
        if (host.length() == 0) {
            showTestError("Enter the host or IP of your litedoged node.");
            return;
        }

        btnTest.setEnabled(false);
        btnTest.setText("Testing…");
        tvTestResult.setText("");
        tvTestResult.setTextColor(color(R.color.muted));
        tvStatus.setText("Connecting");
        tvStatusDetail.setText("Asking the node for its height, peers and staking state.");
        tvDot.setTextColor(color(R.color.gold_dark));
        cardReady.setVisibility(View.GONE);

        final String fHost = host;
        final int fPort = port;
        final String fUser = user;
        final String fPass = pass;

        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    NodeRpc rpc = new NodeRpc(fHost, fPort, fUser, fPass);
                    JSONObject info = rpc.getInfo();
                    long height = rpc.getBlockCount();
                    JSONObject staking = null;
                    try {
                        staking = rpc.getStakingInfo();
                    } catch (Exception ignored) {
                        // Older builds may not expose getstakinginfo; the checkout still works.
                    }

                    int peers = info.optInt("connections", 0);
                    int protocol = info.optInt("protocolversion", 0);
                    boolean hasNetworkFlag = info.has("testnet");
                    boolean testnet = info.optBoolean("testnet", false);
                    String stakingText = "";
                    if (staking != null) {
                        boolean on = staking.optBoolean("staking", false);
                        stakingText = " · staking " + (on ? "on" : "off");
                    }

                    final String status = "Connected · block " + height;
                    final String detail = peers + " peer" + (peers == 1 ? "" : "s")
                            + (protocol > 0 ? " · protocol " + protocol : "")
                            + stakingText;
                    // getinfo on a 0.9-era node often omits testnet entirely. Do not claim
                    // MAINNET when the node did not actually say so.
                    final String badge = hasNetworkFlag ? (testnet ? "TESTNET" : "MAINNET") : "NODE";
                    final int badgeColor = hasNetworkFlag
                            ? (testnet ? R.color.ember : R.color.ok) : R.color.muted;
                    final int heightValue = (int) Math.min(Integer.MAX_VALUE, height);
                    final String readyText = testnet
                            ? "Node ready · testnet block " + heightValue
                              + "\nTestnet m… addresses are not payable by LiteDoge Wallet. "
                              + "Pair a mainnet node for real sales."
                            : "Node ready · block " + heightValue
                              + "\nThe wallet can stay locked; LiteDoge Pay never holds a key.";

                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) {
                                return;
                            }
                            btnTest.setEnabled(true);
                            btnTest.setText("Save & test");
                            tvStatus.setText(status);
                            tvStatusDetail.setText(detail);
                            tvDot.setTextColor(color(R.color.ok));
                            tvBadge.setText(badge);
                            tvBadge.setTextColor(color(badgeColor));
                            if (!store.setNode(fHost, fPort, fUser, fPass)) {
                                showTestError("The node answered, but this device could not "
                                        + "securely store the RPC password. No credentials "
                                        + "were changed.");
                                return;
                            }
                            tvTestResult.setTextColor(color(R.color.ok));
                            tvTestResult.setText("Node reachable at block " + heightValue + ".");
                            tvReady.setText(readyText);
                            cardReady.setVisibility(View.VISIBLE);
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) {
                                return;
                            }
                            btnTest.setEnabled(true);
                            btnTest.setText("Save & test");
                            showTestError(friendly(e));
                        }
                    });
                }
            }
        });
    }

    private void showTestError(String message) {
        tvStatus.setText("Not connected");
        tvStatusDetail.setText("Fix the node settings and test again.");
        tvDot.setTextColor(color(R.color.danger));
        tvBadge.setText("NODE");
        tvBadge.setTextColor(color(R.color.muted));
        tvTestResult.setTextColor(color(R.color.danger));
        tvTestResult.setText(message);
        cardReady.setVisibility(View.GONE);
    }

    private static String friendly(Exception e) {
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            message = e.getClass().getSimpleName();
        }
        return message;
    }

    private static int parsePort(String text) {
        String value = text == null ? "" : text.trim();
        if (value.length() == 0) {
            return NodeRpc.DEFAULT_PORT;
        }
        int port = Integer.parseInt(value);
        if (port < 1 || port > 65535) {
            throw new NumberFormatException("port out of range");
        }
        return port;
    }

    private int color(int id) {
        return getResources().getColor(id);
    }

    private void applyInsets() {
        final View root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(v.getPaddingLeft(), insets.getSystemWindowInsetTop(),
                        v.getPaddingRight(), insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (io != null) {
            io.shutdownNow();
        }
        if (main != null) {
            main.removeCallbacksAndMessages(null);
        }
    }
}
