package info.litedoge.pay;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.litedoge.pay.core.Amounts;
import info.litedoge.pay.core.NodeRpc;
import info.litedoge.pay.core.NodeStore;
import info.litedoge.pay.core.PaymentUri;
import info.litedoge.pay.core.Qr;

/**
 * One sale at a time: ask the node for a fresh address, show the QR, poll the address until the
 * invoice amount is received, then share a receipt. There is no sending path in this app.
 *
 * <p>Every create/reset increments {@link #invoiceSeq}. Asynchronous results carry the sequence
 * they belong to, so a slow call from an abandoned invoice can never overwrite the current one.
 */
public final class SaleActivity extends android.app.Activity {

    private static final long POLL_MS = 3000L;

    private NodeStore store;
    private ExecutorService io;
    private Handler main;

    private EditText etAmount;
    private EditText etNote;
    private Button btnCreate;
    private TextView tvCreateError;
    private View cardInvoice;
    private TextView tvInvoiceAmount;
    private TextView tvInvoiceNote;
    private ImageView ivQr;
    private TextView tvInvoiceAddress;
    private TextView tvInvoiceStatus;
    private Button btnShare;

    private String invoiceAddress;
    private long invoiceSats;
    private String invoiceNoteText;
    private boolean invoiceActive;
    private boolean polling;
    private boolean paused;
    private boolean confirmed;
    private String paidTxid;
    private long paidSats;
    private int invoiceSeq;

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            pollOnce(invoiceSeq);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new NodeStore(this);
        if (!store.hasNode()) {
            Toast.makeText(this, "Connect a node before taking a sale.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        setContentView(R.layout.activity_sale);
        applyInsets();

        io = Executors.newSingleThreadExecutor();
        main = new Handler(Looper.getMainLooper());

        etAmount = findViewById(R.id.etAmount);
        etNote = findViewById(R.id.etNote);
        btnCreate = findViewById(R.id.btnCreate);
        tvCreateError = findViewById(R.id.tvCreateError);
        cardInvoice = findViewById(R.id.cardInvoice);
        tvInvoiceAmount = findViewById(R.id.tvInvoiceAmount);
        tvInvoiceNote = findViewById(R.id.tvInvoiceNote);
        ivQr = findViewById(R.id.ivQr);
        tvInvoiceAddress = findViewById(R.id.tvInvoiceAddress);
        tvInvoiceStatus = findViewById(R.id.tvInvoiceStatus);
        btnShare = findViewById(R.id.btnShare);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                createInvoice();
            }
        });
        findViewById(R.id.btnCopy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyAddress();
            }
        });
        btnShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareReceipt();
            }
        });
        findViewById(R.id.btnNewInvoice).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetInvoice();
            }
        });
    }

    private void createInvoice() {
        long sats;
        try {
            sats = Amounts.parse(etAmount.getText().toString());
        } catch (NumberFormatException e) {
            showCreateError(e.getMessage() == null ? "Enter a valid amount." : e.getMessage());
            return;
        }
        if (sats <= 0) {
            showCreateError("Amount must be greater than zero.");
            return;
        }

        final int seq = ++invoiceSeq;
        invoiceSats = sats;
        invoiceNoteText = etNote.getText().toString().trim();
        invoiceAddress = null;
        invoiceActive = false;
        confirmed = false;
        paidTxid = null;
        paidSats = 0;
        polling = false;
        main.removeCallbacks(pollRunnable);

        tvCreateError.setText("");
        btnCreate.setEnabled(false);
        btnCreate.setText("Creating invoice…");
        tvInvoiceStatus.setTextColor(color(R.color.muted));
        tvInvoiceStatus.setText("Requesting a fresh address from the node…");
        cardInvoice.setVisibility(View.VISIBLE);
        tvInvoiceAmount.setText(Amounts.format(sats) + " LDOGE");
        tvInvoiceNote.setText(invoiceNoteText);
        tvInvoiceNote.setVisibility(invoiceNoteText.length() == 0 ? View.GONE : View.VISIBLE);
        tvInvoiceAddress.setText("—");
        ivQr.setImageDrawable(null);
        btnShare.setVisibility(View.GONE);

        final long fSats = sats;
        final String note = invoiceNoteText;
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    NodeRpc rpc = new NodeRpc(store.getHost(), store.getPort(),
                            store.getUser(), store.getPassword());
                    // A testnet node returns m…/n… addresses, which this wallet (mainnet-only)
                    // rejects at scan time. Do not show an invoice QR that cannot be paid.
                    JSONObject nodeInfo = rpc.getInfo();
                    if (nodeInfo.optBoolean("testnet", false)) {
                        throw new IOException("This node is on testnet. LiteDoge Wallet only pays "
                                + "mainnet d… addresses, so a testnet invoice cannot be scanned. "
                                + "Pair a mainnet node to take sales.");
                    }
                    final String address = rpc.getNewAddress("pay-" + System.currentTimeMillis());
                    final String paymentUri = PaymentUri.forInvoice(address, fSats, note);
                    final Bitmap qr = Qr.make(paymentUri, 760);

                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || seq != invoiceSeq) {
                                return;
                            }
                            invoiceAddress = address;
                            invoiceSats = fSats;
                            invoiceActive = true;
                            btnCreate.setEnabled(true);
                            btnCreate.setText("Create invoice");
                            tvInvoiceAddress.setText(address);
                            ivQr.setImageBitmap(qr);
                            tvInvoiceStatus.setTextColor(color(R.color.muted));
                            tvInvoiceStatus.setText("Waiting for payment…");
                            startPolling(seq);
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || seq != invoiceSeq) {
                                return;
                            }
                            btnCreate.setEnabled(true);
                            btnCreate.setText("Create invoice");
                            showCreateError(friendly(e));
                            cardInvoice.setVisibility(View.GONE);
                        }
                    });
                }
            }
        });
    }

    private void startPolling(int seq) {
        if (!invoiceActive || confirmed || paused || polling || seq != invoiceSeq) {
            return;
        }
        polling = true;
        pollOnce(seq);
    }

    private void pollOnce(int seq) {
        if (!invoiceActive || paused || seq != invoiceSeq) {
            polling = false;
            return;
        }
        final String address = invoiceAddress;
        if (address == null) {
            polling = false;
            return;
        }
        final int pollSeq = seq;
        polling = true;

        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    NodeRpc rpc = new NodeRpc(store.getHost(), store.getPort(),
                            store.getUser(), store.getPassword());
                    final long received = rpc.getReceivedByAddress(address, 0);
                    final long confirmedSats = rpc.getReceivedByAddress(address, 1);
                    final String txid = firstTxid(rpc.listUnspentFor(address));

                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            // Only the current invoice may clear the polling flag. A late reply
                            // from an abandoned invoice must not make the new one look idle.
                            if (pollSeq != invoiceSeq) {
                                return;
                            }
                            polling = false;
                            if (isFinishing() || paused || !invoiceActive
                                    || !address.equals(invoiceAddress)) {
                                return;
                            }
                            onPaymentState(pollSeq, received, confirmedSats, txid);
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (pollSeq != invoiceSeq) {
                                return;
                            }
                            polling = false;
                            if (isFinishing() || paused || !invoiceActive) {
                                return;
                            }
                            tvInvoiceStatus.setTextColor(color(R.color.danger));
                            tvInvoiceStatus.setText("Node unreachable — retrying. " + friendly(e));
                            schedulePoll(pollSeq);
                        }
                    });
                }
            }
        });
    }

    private void onPaymentState(int seq, long received, long confirmedSats, String txid) {
        if (seq != invoiceSeq || !invoiceActive) {
            return;
        }
        if (txid != null && txid.length() > 0) {
            paidTxid = txid;
        }
        if (received > paidSats) {
            paidSats = received;
        }

        if (confirmedSats >= invoiceSats) {
            confirmed = true;
            tvInvoiceStatus.setTextColor(color(R.color.ok));
            tvInvoiceStatus.setText("Paid · confirmed\n" + Amounts.format(confirmedSats)
                    + " LDOGE received" + (paidTxid == null ? "" : "\n" + shortTxid(paidTxid)));
            btnShare.setVisibility(View.VISIBLE);
            return;
        }

        if (received >= invoiceSats) {
            tvInvoiceStatus.setTextColor(color(R.color.ok));
            tvInvoiceStatus.setText("Paid · waiting for confirmation\n"
                    + Amounts.format(received) + " LDOGE received");
            btnShare.setVisibility(View.VISIBLE);
            schedulePoll(seq);
            return;
        }

        if (received > 0) {
            tvInvoiceStatus.setTextColor(color(R.color.gold));
            tvInvoiceStatus.setText("Partially paid · " + Amounts.format(received)
                    + " of " + Amounts.format(invoiceSats) + " LDOGE");
        } else {
            tvInvoiceStatus.setTextColor(color(R.color.muted));
            tvInvoiceStatus.setText("Waiting for payment…");
        }
        schedulePoll(seq);
    }

    private void schedulePoll(int seq) {
        main.removeCallbacks(pollRunnable);
        if (seq == invoiceSeq && invoiceActive && !confirmed && !paused) {
            main.postDelayed(pollRunnable, POLL_MS);
        }
    }

    private static String firstTxid(JSONArray utxos) {
        if (utxos == null || utxos.length() == 0) {
            return null;
        }
        JSONObject first = utxos.optJSONObject(0);
        return first == null ? null : first.optString("txid", null);
    }

    /** Full txids are for the shared receipt; the kiosk shows a compact form. */
    private static String shortTxid(String txid) {
        if (txid == null || txid.length() <= 24) {
            return txid == null ? "" : txid;
        }
        return txid.substring(0, 10) + "…" + txid.substring(txid.length() - 8);
    }

    private void copyAddress() {
        if (invoiceAddress == null) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("LiteDoge address", invoiceAddress));
        Toast.makeText(this, "Address copied", Toast.LENGTH_SHORT).show();
    }

    private void shareReceipt() {
        if (invoiceAddress == null) {
            return;
        }
        String amount = Amounts.format(paidSats > 0 ? paidSats : invoiceSats);
        String status = confirmed ? "Confirmed" : "Payment seen";
        StringBuilder text = new StringBuilder();
        text.append("LiteDoge Pay receipt\n")
                .append("Amount: ").append(amount).append(" LDOGE\n")
                .append("Status: ").append(status).append("\n")
                .append("Address: ").append(invoiceAddress);
        if (invoiceNoteText != null && invoiceNoteText.length() > 0) {
            text.append("\nNote: ").append(invoiceNoteText);
        }
        if (paidTxid != null && paidTxid.length() > 0) {
            text.append("\nTxid: ").append(paidTxid);
        }
        text.append("\n\nPaid with LiteDoge Pay");

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "LiteDoge Pay receipt");
        send.putExtra(Intent.EXTRA_TEXT, text.toString());
        try {
            startActivity(Intent.createChooser(send, "Share receipt"));
        } catch (Exception e) {
            Toast.makeText(this, "No app can share this receipt.", Toast.LENGTH_SHORT).show();
        }
    }

    private void resetInvoice() {
        invoiceSeq++;
        invoiceActive = false;
        confirmed = false;
        polling = false;
        main.removeCallbacks(pollRunnable);
        invoiceAddress = null;
        paidTxid = null;
        paidSats = 0;
        cardInvoice.setVisibility(View.GONE);
        tvCreateError.setText("");
        btnCreate.setEnabled(true);
        btnCreate.setText("Create invoice");
        btnShare.setVisibility(View.GONE);
        etAmount.setText("");
        etNote.setText("");
        etAmount.requestFocus();
    }

    private void showCreateError(String message) {
        tvCreateError.setTextColor(color(R.color.danger));
        tvCreateError.setText(message);
    }

    private static String friendly(Exception e) {
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            message = e.getClass().getSimpleName();
        }
        return message;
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
    protected void onResume() {
        super.onResume();
        paused = false;
        if (invoiceActive && !confirmed && !polling) {
            startPolling(invoiceSeq);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        polling = false;
        main.removeCallbacks(pollRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        invoiceSeq++;
        invoiceActive = false;
        if (io != null) {
            io.shutdownNow();
        }
        if (main != null) {
            main.removeCallbacksAndMessages(null);
        }
    }
}
