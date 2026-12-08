package info.litedoge.wallet;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.Locale;
import java.util.concurrent.Executors;

import info.litedoge.wallet.ai.DeepSeekEngine;
import info.litedoge.wallet.ai.DogeeBanter;
import info.litedoge.wallet.ai.DogeeGoldenSet;
import info.litedoge.wallet.ai.DogeeGuard;
import info.litedoge.wallet.ai.DogeeLore;
import info.litedoge.wallet.ai.DogeePersona;
import info.litedoge.wallet.ai.DogeePrefs;
import info.litedoge.wallet.ai.DogeeSpeech;
import info.litedoge.wallet.ai.DogeeVoice;
import info.litedoge.wallet.core.Chain;
import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LdogeKey;
import info.litedoge.wallet.core.LightChain;
import info.litedoge.wallet.core.PaymentRequest;
import info.litedoge.wallet.core.Rpc;
import info.litedoge.wallet.core.Store;
import info.litedoge.wallet.core.Tx;
import info.litedoge.wallet.multicoin.MarketCoin;
import info.litedoge.wallet.multicoin.MulticoinApi;
import info.litedoge.wallet.multicoin.MulticoinStore;
import info.litedoge.wallet.ui.ShibaAvatarView;
import info.litedoge.wallet.ui.Share;

public class MainActivity extends Activity {

    private Store store;
    private ExecutorService io;
    private Handler ui;
    private LdogeKey key;

    private TextView tvAddress;
    private TextView tvBalance;
    private TextView tvUtxo;
    private TextView tvNodeStatus;
    private TextView tvSendResult;
    private TextView tvStaking;
    private TextView tvBotCommands;
    private volatile DeepSeekEngine deepSeek;
    private EditText etDeepSeekPrompt;
    private TextView tvDeepSeekStatus;
    private TextView tvDeepSeekOutput;
    private Button btnDeepSeekRun;
    private Button btnDeepSeekStop;
    private EditText etDeepSeekLanguage;
    private Button btnDeepSeekNewChat;
    private Button btnDeepSeekContinue;
    private Button btnDeepSeekCopy;
    private Button btnDeepSeekJoke;
    private Button btnDeepSeekTeach;
    private Button btnDeepSeekVoice;
    private ShibaAvatarView shiba;
    private DogeeVoice dogeeVoice;
    private boolean voiceOn = true;
    private boolean deepSeekAsked;
    private boolean deepSeekTutor;
    private DogeePrefs dogeePrefs;
    private int dogeeStyle;
    private String dogeeName = "Dogee";
    private String lastDogeeLine = "";
    private String lastDeepSeekAnswer = "";
    /** One compact facts card, never the full lore, for the current tutor turn. */
    private String deepSeekCard = DogeeLore.cardFor("general");
    private int deepSeekTutorTurns;
    private String deepSeekLastInput = "";
    /** Last refreshed LDOGE balance in satoshis, or -1 when Home has not refreshed it. */
    private long dogeeLdogeBalance = -1L;
    private int dogeeLdogeUtxo = -1;
    private volatile boolean dogeeReportRunning;
    private Button btnDogeeChat;
    private Button btnDogeeStory;
    private Button btnDogeeStyle;
    private Button btnDogeeShare;
    private TextView tvDogeeTitle;
    private TextView tvDogeeLine;
    private TextView tvDogeeMeta;
    private TextView tvDogeeByline;
    private Button btnDeepSeekTalk;
    private View rowDogeeChoices;
    private Button btnDogeeTry;
    private Button btnDogeeExample;
    private Button btnDogeeQuiz;
    private SpeechRecognizer recognizer;
    private boolean listening;
    private boolean micSelfCheck;
    private boolean resumed;
    private boolean deepSeekStopped;
    /** Index into DEEPSEEK_MODE_BUTTONS and DEEPSEEK_MODE_PROMPTS; 0 is Ask. */
    private int deepSeekMode;
    private boolean deepSeekLong;
    private volatile boolean deepSeekBusy;
    /** Set by Stop; read by the token sink on the inference thread. */
    private volatile boolean deepSeekCancel;
    private long deepSeekScrollAt;
    private Button btnStaking;
    private ImageView ivQr;
    private View vQrGlow;
    private TextView tvStatusDot;
    private ObjectAnimator glowAnim;
    private long shownBalance;
    private EditText etRecipient;
    private EditText etAmount;
    private EditText etFee;
    private EditText etHost;
    private EditText etPort;
    private EditText etUser;
    private EditText etPass;
    private EditText etImportWif;
    private Button btnSend;
    private Button btnRefresh;
    private Button btnSaveNode;
    private CheckBox cbLight;
    private EditText etExplorer;
    private Button btnLinkKey;
    private Button btnShareAddress;
    private Button btnScanRecipient;
    private View sendActions;
    private String lastTxid;
    private String lastRecipient;
    private long lastAmount;
    private long lastFee;
    private TextView tvNodeResult;
    /** Which section page is on screen; R.id.pageHome means the section grid. */
    private int currentPage = R.id.pageHome;
    /** Kept so the API 33 back callback can be unregistered with the activity. */
    private Object backCallback;

    private static final int REQ_SCAN = 4301;
    private static final int REQ_MIC = 4302;
    private static final String DEEPSEEK_ASSET =
            "models/deepseek-coder-1.3b-instruct.Q4_K_M.gguf";
    private static final long DEEPSEEK_MODEL_BYTES = 873582624L;
    /** Index of the Complete tool, which uses fill-in-the-middle instead of a prompt. */
    private static final int DEEPSEEK_COMPLETE = 5;
    private static final int[] DEEPSEEK_MODE_BUTTONS = {R.id.btnModeAsk, R.id.btnModeExplain,
            R.id.btnModeFix, R.id.btnModeTests, R.id.btnModeReview, R.id.btnModeComplete};
    /** One instruction per mode button, in the same order; Complete has none. */
    private static final String[] DEEPSEEK_MODE_PROMPTS = {
            "Answer the request below. Give complete, compilable code in one block, then a short"
                    + " explanation.",
            "Explain what this code does, step by step. Then list bugs, edge cases and risks.",
            "Fix the bugs in this code. Return the corrected code first, then a short list of the"
                    + " changes and why.",
            "Write thorough unit tests for this code in the same language, using a common test"
                    + " framework. Cover edge cases.",
            "Review this code for correctness, security and performance. List each problem with a"
                    + " concrete fix.",
            ""};
    private static final int DEEPSEEK_TOKENS = 192;
    private static final int DEEPSEEK_TOKENS_LONG = 320;
    private static final String DEEPSEEK_MODEL_SHA256 =
            "04cebb6fafa40ae628cf6bfeb76032ec792852f54020c559ad0a56b9f2839118";
    /** True once this process has hashed the copied model, so a second run skips 834 MB of I/O. */
    private static boolean deepSeekModelVerified;

    private static final int[] OUTFIT_BUTTONS = {R.id.btnOutfitNone, R.id.btnOutfitSpring,
            R.id.btnOutfitSummer, R.id.btnOutfitAutumn, R.id.btnOutfitWinter};
    private static final int[] LEVEL_BUTTONS = {R.id.btnLevelMeadow, R.id.btnLevelMaze,
            R.id.btnLevelReef, R.id.btnLevelSky, R.id.btnLevelBoss};
    private int dogChoice;
    private int outfitChoice;
    private int levelChoice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            startWallet();
        } catch (RuntimeException e) {
            // A crash at launch tells us nothing on a phone with no adb attached, so show the
            // trace on screen instead of dying silently. Remove once the startup path is clean.
            Log.e("LiteDoge", "startup failed", e);
            showStartupTrace(e);
        }
    }

    private void startWallet() {
        setContentView(R.layout.activity_main);
        applyInsets();

        store = new Store(this);
        io = Executors.newSingleThreadExecutor();
        ui = new Handler(Looper.getMainLooper());

        bindViews();
        deepSeek = DeepSeekEngine.acquire();
        registerBackHandler();
        fitReceiveArt();
        if (!loadOrCreateWallet()) {
            // A stored key exists but cannot be opened. The recovery screen owns the window;
            // wiring the normal wallet UI here would invite writes over an unreadable key.
            return;
        }
        dogeePrefs = new DogeePrefs(this);
        voiceOn = dogeePrefs.voiceOn();
        dogeeStyle = dogeePrefs.style();
        dogeeName = dogeePrefs.name();
        dogeeVoice = new DogeeVoice(this);
        dogeeVoice.setListener(new DogeeVoice.Listener() {
            public void onTalking(final boolean talking) {
                ui.post(new Runnable() {
                    public void run() {
                        // A voice stop posted just before a run must not close the mouth the
                        // model is about to use.
                        if (shiba != null && !(deepSeekBusy && !talking)) {
                            shiba.setSpeaking(talking);
                        }
                    }
                });
            }
        });
        if (dogeePrefs.voiceTag().length() > 0) {
            dogeeVoice.applyChoice(dogeePrefs.voiceTag());
        }
        applyDogeeStyle();
        lastDogeeLine = DogeePersona.greeting(dogeeStyle, dogeeName);
        if (shiba != null) {
            shiba.setSpeech(lastDogeeLine);
        }
        updateDogeeHome();
        fillNodeFields();
        wireButtons();
        handleIntentExtras();
        playEntrance();
        addPressFeedback();
        updateNodeStatus(store.isLight() ? "Light mode: ready to read the explorer."
                : store.hasNode() ? "Not synced yet." : getString(R.string.no_node));
    }

    /**
     * A 320 dp phone at 130% text cannot fit a 248 dp QR over two address lines and still show
     * the share row above the fold. The same is true on a small phone at Android's 115% "Large"
     * setting. In those configurations the art shrinks to 196 dp; every other phone keeps the
     * full-size QR.
     */
    private void fitReceiveArt() {
        Configuration configuration = getResources().getConfiguration();
        boolean compact = configuration.screenWidthDp < 360 || configuration.fontScale >= 1.15f;
        if (!compact) {
            return;
        }
        View frame = findViewById(R.id.qrFrame);
        View glow = findViewById(R.id.vQrGlow);
        ImageView qr = (ImageView) findViewById(R.id.ivQr);
        if (frame == null || glow == null || qr == null) {
            return;
        }
        ViewGroup.LayoutParams frameLp = frame.getLayoutParams();
        frameLp.height = dp(196);
        frame.setLayoutParams(frameLp);
        ViewGroup.LayoutParams glowLp = glow.getLayoutParams();
        glowLp.width = dp(186);
        glowLp.height = dp(186);
        glow.setLayoutParams(glowLp);
        ViewGroup.LayoutParams qrLp = qr.getLayoutParams();
        qrLp.width = dp(152);
        qrLp.height = dp(152);
        qr.setLayoutParams(qrLp);
        Button share = (Button) findViewById(R.id.btnShareAddress);
        Button copy = (Button) findViewById(R.id.btnCopy);
        if (share != null) {
            share.setMinHeight(dp(58));
        }
        if (copy != null) {
            copy.setMinHeight(dp(58));
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * API 35 and later ignore the status/navigation bar colours and draw every window edge to
     * edge, so the root pads itself by the system bars instead of hiding content under them.
     */
    private void applyInsets() {
        final View root = findViewById(R.id.root);
        if (root == null) {
            return;
        }
        root.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v,
                                                                android.view.WindowInsets insets) {
                v.setPadding(v.getPaddingLeft(), insets.getSystemWindowInsetTop(),
                        v.getPaddingRight(), insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    private void showStartupTrace(RuntimeException e) {
        TextView view = new TextView(this);
        view.setText("LiteDoge could not build its screen. Please send this text to the developer:\n\n"
                + Log.getStackTraceString(e));
        view.setTextIsSelectable(true);
        view.setTypeface(android.graphics.Typeface.MONOSPACE);
        view.setTextSize(11f);
        view.setPadding(36, 36, 36, 36);
        view.setTextColor(0xFFFFF7E6);
        view.setBackgroundColor(0xFF120E08);
        ScrollView scroller = new ScrollView(this);
        scroller.addView(view);
        setContentView(scroller);
    }

    private void bindViews() {
        tvNodeResult = (TextView) findViewById(R.id.tvNodeResult);
        tvAddress = (TextView) findViewById(R.id.tvAddress);
        tvBalance = (TextView) findViewById(R.id.tvBalance);
        tvUtxo = (TextView) findViewById(R.id.tvUtxo);
        tvNodeStatus = (TextView) findViewById(R.id.tvNodeStatus);
        tvSendResult = (TextView) findViewById(R.id.tvSendResult);
        tvStaking = (TextView) findViewById(R.id.tvStaking);
        tvBotCommands = (TextView) findViewById(R.id.tvBotCommands);
        etDeepSeekPrompt = (EditText) findViewById(R.id.etDeepSeekPrompt);
        tvDeepSeekStatus = (TextView) findViewById(R.id.tvDeepSeekStatus);
        tvDeepSeekOutput = (TextView) findViewById(R.id.tvDeepSeekOutput);
        btnDeepSeekRun = (Button) findViewById(R.id.btnDeepSeekRun);
        btnDeepSeekStop = (Button) findViewById(R.id.btnDeepSeekStop);
        etDeepSeekLanguage = (EditText) findViewById(R.id.etDeepSeekLanguage);
        btnDeepSeekNewChat = (Button) findViewById(R.id.btnDeepSeekNewChat);
        btnDeepSeekContinue = (Button) findViewById(R.id.btnDeepSeekContinue);
        btnDeepSeekCopy = (Button) findViewById(R.id.btnDeepSeekCopy);
        btnDeepSeekJoke = (Button) findViewById(R.id.btnDeepSeekJoke);
        btnDeepSeekTeach = (Button) findViewById(R.id.btnDeepSeekTeach);
        btnDeepSeekVoice = (Button) findViewById(R.id.btnDeepSeekVoice);
        btnDeepSeekTalk = (Button) findViewById(R.id.btnDeepSeekTalk);
        rowDogeeChoices = findViewById(R.id.rowDogeeChoices);
        btnDogeeTry = (Button) findViewById(R.id.btnDogeeTry);
        btnDogeeExample = (Button) findViewById(R.id.btnDogeeExample);
        btnDogeeQuiz = (Button) findViewById(R.id.btnDogeeQuiz);
        btnDogeeChat = (Button) findViewById(R.id.btnDogeeChat);
        btnDogeeStory = (Button) findViewById(R.id.btnDogeeStory);
        btnDogeeStyle = (Button) findViewById(R.id.btnDogeeStyle);
        btnDogeeShare = (Button) findViewById(R.id.btnDogeeShare);
        tvDogeeTitle = (TextView) findViewById(R.id.tvDogeeTitle);
        tvDogeeLine = (TextView) findViewById(R.id.tvDogeeLine);
        tvDogeeMeta = (TextView) findViewById(R.id.tvDogeeMeta);
        tvDogeeByline = (TextView) findViewById(R.id.tvDogeeByline);
        shiba = (ShibaAvatarView) findViewById(R.id.shibaAvatar);
        if (shiba != null) {
            shiba.setSpeech(getString(R.string.shiba_greeting));
        }
        btnStaking = (Button) findViewById(R.id.btnStakingRefresh);
        ivQr = (ImageView) findViewById(R.id.ivQr);
        vQrGlow = findViewById(R.id.vQrGlow);
        tvStatusDot = (TextView) findViewById(R.id.tvStatusDot);
        etRecipient = (EditText) findViewById(R.id.etRecipient);
        etAmount = (EditText) findViewById(R.id.etAmount);
        etFee = (EditText) findViewById(R.id.etFee);
        etHost = (EditText) findViewById(R.id.etHost);
        etPort = (EditText) findViewById(R.id.etPort);
        cbLight = (CheckBox) findViewById(R.id.cbLight);
        etExplorer = (EditText) findViewById(R.id.etExplorer);
        etUser = (EditText) findViewById(R.id.etUser);
        etPass = (EditText) findViewById(R.id.etPass);
        etImportWif = (EditText) findViewById(R.id.etImportWif);
        btnSend = (Button) findViewById(R.id.btnSend);
        btnRefresh = (Button) findViewById(R.id.btnRefresh);
        btnSaveNode = (Button) findViewById(R.id.btnSaveNode);
        btnLinkKey = (Button) findViewById(R.id.btnLinkKey);
        btnShareAddress = (Button) findViewById(R.id.btnShareAddress);
        btnScanRecipient = (Button) findViewById(R.id.btnScanRecipient);
        sendActions = findViewById(R.id.sendActions);
    }

    /**
     * Loads the stored key, creating one only on a genuinely fresh install.
     *
     * <p>A key that exists but cannot be decrypted (keystore reset, restored prefs, corrupted
     * blob) or cannot be parsed must never be replaced: that would silently destroy spendable
     * coins. Both cases show a blocking recovery screen instead and return false.
     */
    private boolean loadOrCreateWallet() {
        String wif = store.getWif();
        if (wif == null) {
            if (store.hasStoredKey()) {
                showKeyRecovery("A wallet key is stored on this phone, but this install cannot "
                        + "open it. The encryption key in the Android keystore was probably "
                        + "reset or the app data was restored from another device.");
                return false;
            }
            key = LdogeKey.generate(true);
            store.setWif(key.getWif());
        } else {
            try {
                key = LdogeKey.fromWif(wif);
            } catch (RuntimeException e) {
                showKeyRecovery("A wallet key is stored on this phone, but it is not a valid "
                        + "LiteDoge WIF. It may have been corrupted.");
                return false;
            }
        }
        showWallet();
        return true;
    }

    /**
     * Blocking screen for an unreadable key: explains what happened, keeps the stored value
     * untouched, and lets the user reopen the wallet by pasting its WIF.
     */
    private void showKeyRecovery(String message) {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * density);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad, pad, pad);
        column.setBackgroundColor(0xFF120E08);

        TextView title = new TextView(this);
        title.setText("Wallet key locked");
        title.setTextColor(0xFFF7C948);
        title.setTextSize(24);
        column.addView(title);

        TextView body = new TextView(this);
        body.setText(message + "\n\nThe stored key was not changed. Coins stay on its address. "
                + "Do not clear the app's data. Paste the WIF you backed up to open the wallet "
                + "on this install.");
        body.setTextColor(0xFFFFF7E6);
        body.setTextSize(14);
        body.setLineSpacing(Math.round(3 * density), 1f);
        body.setPadding(0, pad / 2, 0, pad / 2);
        column.addView(body);

        final EditText wifInput = new EditText(this);
        wifInput.setHint("Paste the WIF private key");
        wifInput.setSingleLine(true);
        wifInput.setTextColor(0xFFFFF7E6);
        wifInput.setHintTextColor(0x66A99C84);
        wifInput.setTypeface(android.graphics.Typeface.MONOSPACE);
        wifInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        column.addView(wifInput);

        Button open = new Button(this);
        open.setText("Open with WIF");
        open.setAllCaps(false);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String text = wifInput.getText().toString().trim();
                if (text.length() == 0) {
                    Toast.makeText(MainActivity.this, "Paste the WIF first.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                final LdogeKey restored;
                try {
                    restored = LdogeKey.fromWif(text);
                } catch (RuntimeException e) {
                    Toast.makeText(MainActivity.this, "That is not a valid LiteDoge WIF.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                store.setWif(restored.getWif());
                Toast.makeText(MainActivity.this, "Key restored for " + restored.getAddress(),
                        Toast.LENGTH_LONG).show();
                recreate();
            }
        });
        column.addView(open);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF120E08);
        scroll.addView(column);
        setContentView(scroll);
    }

    private void showWallet() {
        String address = key.getAddress();
        tvAddress.setText(address);
        Bitmap qr = makeQr(address, 640);
        if (qr != null) {
            ivQr.setImageBitmap(qr);
            ivQr.setVisibility(View.VISIBLE);
        } else {
            ivQr.setVisibility(View.GONE);
        }
        updateBotSection(address);
    }

    /**
     * Shows the Wallet bot commands with this wallet's own address in the withdraw line, so
     * coins can be pulled off the bot and into the phone without retyping it.
     */
    private void updateBotSection(String address) {
        tvBotCommands.setText(".deposit LDOGE\n"
                + ".tip <user> <amount> LDOGE\n"
                + ".withdraw " + address + " <amount> LDOGE\n"
                + ".secret set   (2FA, in a DM)");
    }

    private void openBotGuide() {
        openLink("https://bill48105.github.io/wallet/", "No browser installed to open the guide.");
    }

    /** Hands a link to whatever app can take it (Discord, a browser) and says so if nothing can. */
    private void openLink(String url, String noAppMessage) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, noAppMessage, Toast.LENGTH_LONG).show();
        }
    }

    private void fillNodeFields() {
        etHost.setText(store.getHost());
        etPort.setText(String.valueOf(store.getPort()));
        etUser.setText(store.getUser());
        etPass.setText(store.getPassword());
        etFee.setText(Tx.formatAmount(store.getFee()));
        etExplorer.setText(store.getExplorer());
        cbLight.setChecked(store.isLight());
        etExplorer.setVisibility(store.isLight() ? View.VISIBLE : View.GONE);
    }

    private void wireButtons() {
        cbLight.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                etExplorer.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                store.setLight(isChecked);
                updateNodeStatus(isChecked
                        ? "Light mode selected. Set the explorer and press Save & test."
                        : "Node mode selected. Enter the RPC settings and press Save & test.", false);
            }
        });

        findViewById(R.id.btnCopy).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("LiteDoge address", key.getAddress()));
                Toast.makeText(MainActivity.this, R.string.copied, Toast.LENGTH_SHORT).show();
            }
        });

        btnShareAddress.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareAddress();
            }
        });

        findViewById(R.id.btnCopyTxid).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (lastTxid == null) {
                    return;
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("LiteDoge txid", lastTxid));
                Toast.makeText(MainActivity.this, "Transaction id copied", Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btnShareReceipt).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareReceipt();
            }
        });

        findViewById(R.id.btnInviteFriends).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareInvite();
            }
        });

        btnRefresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refresh();
            }
        });

        btnSaveNode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveNodeAndTest();
            }
        });

        btnLinkKey.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmLinkKey();
            }
        });

        findViewById(R.id.btnOpenExplorer).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ExplorerActivity.class));
            }
        });

        btnStaking.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshStaking();
            }
        });

        findViewById(R.id.btnBotGuide).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openBotGuide();
            }
        });

        findViewById(R.id.btnPlayGame).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, GameActivity.class));
            }
        });

        findViewById(R.id.btnChessGame).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ChessActivity.class));
            }
        });

        findViewById(R.id.btnArcadeBoards).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, LeaderboardActivity.class));
            }
        });

        findViewById(R.id.btnPokerGame).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PokerActivity.class));
            }
        });

        findViewById(R.id.btnPoolGame).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PoolActivity.class));
            }
        });

        findViewById(R.id.btnCardRoom).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CardRoomActivity.class));
            }
        });

        findViewById(R.id.btnTournaments).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, TournamentsActivity.class));
            }
        });

        findViewById(R.id.btnDiscord).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openLink("https://discord.gg/TRrX4fGsp7", getString(R.string.discord_no_app));
            }
        });

        findViewById(R.id.btnDeepSeekRepo).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openLink("https://github.com/deepseek-ai/deepseek-coder",
                        getString(R.string.deepseek_no_app));
            }
        });

        btnDeepSeekRun.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runDeepSeek();
            }
        });

        btnDeepSeekStop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                deepSeekCancel = true;
                deepSeekStopped = true;
                btnDeepSeekStop.setEnabled(false);
                if (deepSeek != null) {
                    deepSeek.cancel();
                }
                if (dogeeVoice != null) {
                    dogeeVoice.stop();
                }
                setDeepSeekStatus(deepSeekBusy
                        ? "Stopping…"
                        : "Stopped the previous run.", false);
            }
        });

        wireDeepSeekTools();

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showPage(R.id.pageHome, R.string.app_name);
            }
        });

        findViewById(R.id.navMulticoin).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, MulticoinActivity.class));
            }
        });

        findViewById(R.id.btnOpenNodeSettings).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showPage(R.id.pageNode, R.string.nav_node);
            }
        });
        nav(R.id.navReceive, R.id.pageReceive, R.string.nav_receive);
        nav(R.id.navSend, R.id.pageSend, R.string.nav_send);
        nav(R.id.navArcade, R.id.pageArcade, R.string.nav_arcade);
        nav(R.id.navDiscord, R.id.pageDiscord, R.string.nav_discord);
        nav(R.id.navStaking, R.id.pageStaking, R.string.nav_staking);
        nav(R.id.navNode, R.id.pageNode, R.string.nav_node);
        nav(R.id.navKeys, R.id.pageKeys, R.string.nav_keys);
        nav(R.id.navBot, R.id.pageBot, R.string.nav_bot);
        nav(R.id.navDeepSeek, R.id.pageDeepSeek, R.string.nav_deepseek);
        setupArcadeChoices();

        btnSend.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmSend();
            }
        });
        btnScanRecipient.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, QrScanActivity.class), REQ_SCAN);
            }
        });

        findViewById(R.id.btnExportWif).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showWif();
            }
        });

        findViewById(R.id.btnImportWif).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                importWif(etImportWif.getText().toString());
            }
        });

        findViewById(R.id.btnNewWallet).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmNewWallet();
            }
        });
    }

    // ---------------------------------------------------------------- node

    private Rpc rpc() throws IllegalStateException {
        if (!store.hasNode()) {
            throw new IllegalStateException("No node configured. Fill in the node section first.");
        }
        return new Rpc(store.getHost(), store.getPort(), store.getUser(), store.getPassword());
    }

    /** Light mode reads history from the explorer; node mode keeps the original RPC path. */
    private Chain client() throws IOException {
        if (store.isLight()) {
            return new LightChain(store.getExplorer());
        }
        if (!store.hasNode()) {
            throw new IOException("No node configured. Fill in the node section first.");
        }
        return new Rpc(store.getHost(), store.getPort(), store.getUser(), store.getPassword());
    }

    /**
     * Dog and outfit are stored in the same preferences the game reads, so picking one here is
     * what the next run uses.
     */
    private void setupArcadeChoices() {
        android.content.SharedPreferences prefs =
                getSharedPreferences("shibe_arcade", MODE_PRIVATE);
        dogChoice = prefs.getInt("character", 0);
        outfitChoice = prefs.getInt("outfit", 0);
        levelChoice = prefs.getInt("level", 0);

        findViewById(R.id.btnPlayerShibe).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                chooseDog(0);
            }
        });
        findViewById(R.id.btnPlayerCorgi).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                chooseDog(1);
            }
        });

        for (int i = 0; i < OUTFIT_BUTTONS.length; i++) {
            final int which = i;
            findViewById(OUTFIT_BUTTONS[i]).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    chooseOutfit(which);
                }
            });
        }
        for (int i = 0; i < LEVEL_BUTTONS.length; i++) {
            final int which = i;
            findViewById(LEVEL_BUTTONS[i]).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    chooseLevel(which);
                }
            });
        }
        paintArcadeChoices();
    }

    private void chooseDog(int dog) {
        dogChoice = dog;
        getSharedPreferences("shibe_arcade", MODE_PRIVATE).edit()
                .putInt("character", dog).apply();
        paintArcadeChoices();
    }

    private void chooseOutfit(int outfit) {
        outfitChoice = outfit;
        getSharedPreferences("shibe_arcade", MODE_PRIVATE).edit()
                .putInt("outfit", outfit).apply();
        paintArcadeChoices();
    }

    /** Same preference file the game reads, so the next run starts in the chosen level. */
    private void chooseLevel(int level) {
        levelChoice = level;
        getSharedPreferences("shibe_arcade", MODE_PRIVATE).edit()
                .putInt("level", level).apply();
        paintArcadeChoices();
    }

    private void paintArcadeChoices() {
        int[] dogs = {R.id.btnPlayerShibe, R.id.btnPlayerCorgi};
        for (int i = 0; i < dogs.length; i++) {
            styleChoice((Button) findViewById(dogs[i]), i == dogChoice);
        }
        for (int i = 0; i < OUTFIT_BUTTONS.length; i++) {
            styleChoice((Button) findViewById(OUTFIT_BUTTONS[i]), i == outfitChoice);
        }
        for (int i = 0; i < LEVEL_BUTTONS.length; i++) {
            styleChoice((Button) findViewById(LEVEL_BUTTONS[i]), i == levelChoice);
        }
    }

    /** The chosen pill goes gold, the rest stay ghost, so the pick reads at a glance. */
    private void styleChoice(Button button, boolean selected) {
        button.setBackgroundResource(selected ? R.drawable.btn_gold : R.drawable.btn_ghost);
        button.setTextColor(selected
                ? getResources().getColor(R.color.on_gold)
                : getResources().getColor(R.color.text));
    }

    /** Each section has its own page; this swaps which one is on screen. */
    private void showPage(int page, int titleRes) {
        if (page != currentPage) {
            int[] pages = {R.id.pageHome, R.id.pageReceive, R.id.pageSend, R.id.pageArcade,
                    R.id.pageDiscord, R.id.pageStaking, R.id.pageNode, R.id.pageKeys, R.id.pageBot,
                    R.id.pageDeepSeek};
            for (int i = 0; i < pages.length; i++) {
                View view = findViewById(pages[i]);
                if (view == null) {
                    continue;
                }
                view.setVisibility(pages[i] == page ? View.VISIBLE : View.GONE);
                if (pages[i] == page && view instanceof ScrollView) {
                    ((ScrollView) view).scrollTo(0, 0);
                }
            }
            currentPage = page;
        }
        if (page != R.id.pageDeepSeek && deepSeek != null) {
            // Leaving the section gives back the ~1 GB of native memory; a running generation
            // finishes first and frees itself when it returns.
            deepSeek.trim();
        }
        if (page != R.id.pageDeepSeek) {
            if (dogeeVoice != null) {
                dogeeVoice.stop();
            }
            stopListening();
        }
        findViewById(R.id.pageBar).setVisibility(page == R.id.pageHome ? View.GONE : View.VISIBLE);
        ((TextView) findViewById(R.id.tvPageTitle)).setText(titleRes);
        if (page == R.id.pageDeepSeek) {
            maybeShowVoiceConsent();
        }
        if (page == R.id.pageHome) {
            playEntrance();
        }
    }

    private void nav(int navId, final int page, final int titleRes) {
        findViewById(navId).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showPage(page, titleRes);
            }
        });
    }

    /**
     * Android 16 turns predictive back on for apps targeting 36, which bypasses the deprecated
     * {@link #onBackPressed()}. Registering the platform callback keeps hardware back inside the
     * section grid instead of finishing the wallet from a section page.
     */
    private void registerBackHandler() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = Api33.register(this);
        }
    }

    /**
     * The window classes live in a nested class so an API 21–32 device never has to resolve them
     * while loading MainActivity.
     */
    private static final class Api33 {
        static Object register(final MainActivity activity) {
            android.window.OnBackInvokedCallback callback =
                    new android.window.OnBackInvokedCallback() {
                        public void onBackInvoked() {
                            activity.handleBack();
                        }
                    };
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return callback;
        }

        static void unregister(MainActivity activity, Object callback) {
            if (callback instanceof android.window.OnBackInvokedCallback) {
                activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) callback);
            }
        }
    }

    private void handleBack() {
        if (currentPage != R.id.pageHome) {
            showPage(R.id.pageHome, R.string.app_name);
            return;
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        // API 32 and older, or an app that opts out of predictive back.
        handleBack();
    }

    private void saveNodeAndTest() {
        if (cbLight.isChecked()) {
            saveLightAndTest();
            return;
        }
        String host = etHost.getText().toString().trim();
        int port;
        try {
            port = Integer.parseInt(etPort.getText().toString().trim());
        } catch (NumberFormatException e) {
            port = Rpc.DEFAULT_PORT;
        }

        // Accept an "ip:port" / "http://ip:port" / "https://host" string pasted from a peer list.
        // The scheme is kept: Rpc needs it to know whether this endpoint is TLS protected.
        String candidate = host;
        boolean secure = candidate.startsWith("https://");
        if (secure || candidate.startsWith("http://")) {
            candidate = candidate.substring(candidate.indexOf("//") + 2);
        }
        int colon = candidate.lastIndexOf(':');
        if (colon > 0) {
            try {
                port = Integer.parseInt(candidate.substring(colon + 1));
                candidate = candidate.substring(0, colon);
            } catch (NumberFormatException ignored) {
                // no port in the pasted string, keep the port field
            }
        }
        host = secure ? "https://" + candidate : candidate;
        if (host.length() == 0) {
            updateNodeStatus("Enter the IP or hostname of your litedoged.");
            return;
        }
        if (port == 17014) {
            updateNodeStatus("17014 is LiteDoge's peer-to-peer port, not RPC. The wallet needs the RPC port "
                    + "(17015 by default) with rpcuser/rpcpassword from litedoge.conf.", true);
            return;
        }
        store.setLight(false);
        store.setNode(host, port, etUser.getText().toString().trim(), etPass.getText().toString());

        updateNodeStatus("Contacting " + host + ":" + port + " …");
        io.execute(new Runnable() {
            public void run() {
                final StringBuilder status = new StringBuilder();
                try {
                    Rpc rpc = rpc();
                    long blocks = rpc.getBlockCount();
                    JSONObject info = rpc.getInfo();
                    int proto = info.optInt("protocolversion", 0);
                    status.append("Connected. Height ").append(blocks);
                    if (proto > 0) {
                        status.append(" · protocol ").append(proto);
                    }
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            updateNodeStatus("Connection failed: " + describe(e), true);
                        }
                    });
                    return;
                }
                final String message = status.toString();
                post(new Runnable() {
                    public void run() {
                        updateNodeStatus(message, false);
                        refresh();
                    }
                });
            }
        });
    }

    private void saveLightAndTest() {
        String url = etExplorer.getText().toString().trim();
        if (url.length() == 0) {
            updateNodeStatus("Enter an Iquidus explorer URL. The official explorer was unreachable "
                    + "from the build VM, so no default is shipped.", true);
            return;
        }
        final String explorer = url;
        updateNodeStatus("Contacting explorer " + explorer + " …");
        btnSaveNode.setEnabled(false);
        io.execute(new Runnable() {
            public void run() {
                try {
                    final LightChain chain = new LightChain(explorer);
                    final long height = chain.getBlockCount();
                    post(new Runnable() {
                        public void run() {
                            btnSaveNode.setEnabled(true);
                            store.setExplorer(chain.getExplorer());
                            store.setLight(true);
                            etExplorer.setText(chain.getExplorer());
                            updateNodeStatus("Light mode · explorer height " + height, false);
                            refresh();
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            btnSaveNode.setEnabled(true);
                            updateNodeStatus("Light mode failed: " + describe(e), true);
                        }
                    });
                }
            }
        });
    }

    private void confirmLinkKey() {
        new AlertDialog.Builder(this)
                .setTitle("Link key to node")
                .setMessage("A LiteDoge 0.9 node can only report coins for keys inside its own wallet, "
                        + "because the chain has no watch-only or utxo-scan RPC.\n\n"
                        + "This sends your WIF to your node and calls importprivkey with a full rescan, "
                        + "which can take a long time. Only do this on a node you control.\n\n"
                        + "You do not need it for sending: signatures are always made here on the phone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Link key", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        linkKey();
                    }
                })
                .show();
    }

    private void linkKey() {
        if (store.isLight()) {
            updateNodeStatus("Light mode needs no import: the key already stays on this phone.", false);
            return;
        }
        updateNodeStatus("Asking the node to rescan for this key. This can take a while …");
        btnLinkKey.setEnabled(false);
        io.execute(new Runnable() {
            public void run() {
                try {
                    Rpc rpc = rpc();
                    rpc.importPrivKey(key.getWif(), "litedoge-android", true);
                    post(new Runnable() {
                        public void run() {
                            btnLinkKey.setEnabled(true);
                            updateNodeStatus("Key imported. Refreshing balance …", false);
                            refresh();
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            btnLinkKey.setEnabled(true);
                            updateNodeStatus("Import failed: " + describe(e), true);
                        }
                    });
                }
            }
        });
    }

    private void refresh() {
        if (!store.isLight() && !store.hasNode()) {
            updateNodeStatus(getString(R.string.no_node));
            return;
        }
        btnRefresh.setEnabled(false);
        updateNodeStatus("Reading utxo set …");
        io.execute(new Runnable() {
            public void run() {
                try {
                    Chain chain = client();
                    long height = chain.getBlockCount();
                    JSONArray utxos = chain.listUnspent(key.getAddress());
                    long total = 0;
                    int spendable = 0;
                    for (int i = 0; i < utxos.length(); i++) {
                        JSONObject u = utxos.optJSONObject(i);
                        if (u == null) {
                            continue;
                        }
                        total += amountOf(u.opt("amount"));
                        spendable++;
                    }
                    final long balance = total;
                    final int count = spendable;
                    final long chainHeight = height;
                    post(new Runnable() {
                        public void run() {
                            btnRefresh.setEnabled(true);
                            animateBalance(balance);
                            dogeeLdogeBalance = balance;
                            dogeeLdogeUtxo = count;
                            tvUtxo.setText("Unspent outputs: " + count);
                            if (store.isLight()) {
                                updateNodeStatus("Light mode · explorer height " + chainHeight
                                        + ". Explorer sees " + count + " unspent output"
                                        + (count == 1 ? "" : "s") + " for this address.", false);
                            } else if (count == 0) {
                                updateNodeStatus("Connected at height " + chainHeight
                                        + ". The node sees no outputs for this address — link the key "
                                        + "to the node if you expect funds.", false);
                            } else {
                                updateNodeStatus("Connected. Height " + chainHeight + ".", false);
                            }
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            btnRefresh.setEnabled(true);
                            tvBalance.setText("— LDOGE");
                            tvUtxo.setText("Unspent outputs: ?");
                            updateNodeStatus("Refresh failed: " + describe(e), true);
                        }
                    });
                }
            }
        });
    }

    private void refreshStaking() {
        if (store.isLight()) {
            tvStaking.setText("Staking needs a LiteDoge node. Light mode is read-only.");
            return;
        }
        if (!store.hasNode()) {
            tvStaking.setText(getString(R.string.no_node));
            return;
        }
        btnStaking.setEnabled(false);
        tvStaking.setText("Reading staking state …");
        io.execute(new Runnable() {
            public void run() {
                try {
                    JSONObject info = rpc().getStakingInfo();
                    final String text = describeStaking(info);
                    post(new Runnable() {
                        public void run() {
                            btnStaking.setEnabled(true);
                            tvStaking.setText(text);
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            btnStaking.setEnabled(true);
                            tvStaking.setText("Could not read staking info: " + describe(e));
                        }
                    });
                }
            }
        });
    }

    private String describeStaking(JSONObject info) {
        boolean enabled = info.optBoolean("enabled", true);
        boolean staking = info.optBoolean("staking", false);
        long weight = info.optLong("weight", 0);
        long netWeight = info.optLong("netstakeweight", 0);
        long expected = info.optLong("expectedtime", 0);
        String errors = info.optString("errors", "");

        StringBuilder sb = new StringBuilder();
        if (!enabled) {
            sb.append("Staking is switched off on the node. Start it with -staking=1 ");
            sb.append("and make sure it is fully synced.");
        } else if (weight <= 0) {
            sb.append("The node reports no stake weight for this wallet.\n\n");
            sb.append("Import the key and unlock the wallet on the node:\n");
            sb.append("  importprivkey <WIF> \"phone\" true\n");
            sb.append("  walletpassphrase <passphrase> 99999999");
        } else if (!staking) {
            sb.append("Wallet is unlocked but not searching for a kernel yet ");
            sb.append("(still syncing, or no output is older than the 8h minimum stake age).");
        } else {
            sb.append("Staking now.");
        }

        if (weight > 0) {
            sb.append("\n\nYour weight: ").append(weight);
            if (netWeight > 0) {
                sb.append("  /  network: ").append(netWeight);
                sb.append("  (").append(formatPercent(weight, netWeight)).append(" of the network)");
            }
            if (staking && expected > 0) {
                sb.append("\nExpected block: about ").append(formatDuration(expected));
            }
        }
        if (errors != null && errors.length() > 0) {
            sb.append("\n\nNode warnings: ").append(errors);
        }
        return sb.toString();
    }

    private static String formatPercent(long part, long total) {
        if (total <= 0) {
            return "?";
        }
        double pct = (double) part * 100.0 / (double) total;
        if (pct >= 1.0) {
            return String.format(java.util.Locale.US, "%.2f%%", pct);
        }
        return String.format(java.util.Locale.US, "%.4f%%", pct);
    }

    private static String formatDuration(long seconds) {
        if (seconds <= 0) {
            return "unknown";
        }
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return Math.max(1, minutes) + "m";
    }

    // ---------------------------------------------------------------- send

    /**
     * A leaderboard row can ask for the send page with a recipient already filled in, so tipping
     * the player who just beat you is one tap and a confirm.
     */
    private void handleIntentExtras() {
        if (Build.VERSION.SDK_INT >= 30) {
            String from = getLaunchedFromPackage();
            if (from != null && !from.equals(getPackageName())) {
                // Another app must not be able to choose the recipient shown on the send page.
                return;
            }
        }
        String to = getIntent() == null ? null : getIntent().getStringExtra("prefill_address");
        if (to == null || !Tx.isValidAddress(to)) {
            return;
        }
        showPage(R.id.pageSend, R.string.nav_send);
        etRecipient.setText(to);
        etAmount.requestFocus();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SCAN || resultCode != RESULT_OK || data == null) {
            return;
        }
        String raw = data.getStringExtra(QrScanActivity.EXTRA_RESULT);
        try {
            PaymentRequest request = PaymentRequest.parse(raw);
            etRecipient.setText(request.address);
            etAmount.setText(request.hasAmount() ? Tx.formatAmount(request.amountSats) : "");
            etAmount.requestFocus();
            if (request.message != null && request.message.length() > 0) {
                Toast.makeText(this, request.message, Toast.LENGTH_LONG).show();
            }
        } catch (IllegalArgumentException e) {
            showSendError(e.getMessage() == null ? "That QR is not a LiteDoge payment request." : e.getMessage());
        }
    }

    private void confirmSend() {
        final String to = etRecipient.getText().toString().trim();
        final long amount;
        final long fee;
        try {
            amount = Tx.parseAmount(etAmount.getText().toString());
        } catch (RuntimeException e) {
            showSendError("Enter a valid amount.");
            return;
        }
        try {
            fee = Tx.parseAmount(etFee.getText().toString());
        } catch (RuntimeException e) {
            showSendError("Enter a valid fee.");
            return;
        }
        if (!Tx.isValidAddress(to)) {
            showSendError("That is not a LiteDoge address. Mainnet P2PKH addresses are 34 characters and start with 'd'.");
            return;
        }
        if (amount <= 0) {
            showSendError("Amount must be greater than zero.");
            return;
        }
        if (fee < Tx.DEFAULT_FEE) {
            showSendError("Fee below 0.1 LDOGE will be rejected by the network after block 594999.");
            return;
        }
        if (!store.isLight() && !store.hasNode()) {
            showSendError("Configure a node, or enable light mode, so the wallet can find utxos.");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Confirm payment")
                .setMessage("Send " + Tx.formatAmount(amount) + " LDOGE\n\nTo: " + to
                        + "\n\nFee: " + Tx.formatAmount(fee) + " LDOGE")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign & send", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        doSend(to, amount, fee);
                    }
                })
                .show();
    }

    private void doSend(final String to, final long amount, final long fee) {
        final boolean light = store.isLight();
        btnSend.setEnabled(false);
        tvSendResult.setText("Signing …");
        hideSendActions();
        store.setFee(fee);
        io.execute(new Runnable() {
            public void run() {
                try {
                    Chain chain = client();
                    JSONArray utxos = chain.listUnspent(key.getAddress());
                    final Tx tx = buildTx(utxos, to, amount, fee);
                    String hex = Hashes.hex(tx.serialize());
                    String txid = chain.sendRawTransaction(hex);
                    final String shown = txid;
                    post(new Runnable() {
                        public void run() {
                            btnSend.setEnabled(true);
                            lastTxid = shown;
                            lastRecipient = to;
                            lastAmount = amount;
                            lastFee = fee;
                            tvSendResult.setText((light ? "Broadcast to peer network: " : "Broadcast: ") + shown);
                            sendActions.setVisibility(View.VISIBLE);
                            etAmount.setText("");
                            refresh();
                        }
                    });
                } catch (final Exception e) {
                    post(new Runnable() {
                        public void run() {
                            btnSend.setEnabled(true);
                            tvSendResult.setText("");
                            hideSendActions();
                            showSendError(describe(e));
                        }
                    });
                }
            }
        });
    }

    private Tx buildTx(JSONArray utxos, String to, long amount, long fee) throws Exception {
        if (utxos == null || utxos.length() == 0) {
            throw new IllegalStateException("No spendable outputs for this address. Wait for the "
                    + "explorer or node to see the funding transaction.");
        }
        Tx tx = new Tx();
        tx.time = System.currentTimeMillis() / 1000L;

        long needed = amount + fee;
        long collected = 0;
        int index = 0;
        while (collected < needed && index < utxos.length()) {
            JSONObject u = utxos.getJSONObject(index++);
            long value = amountOf(u.opt("amount"));
            String txid = u.getString("txid");
            int vout = u.getInt("vout");
            tx.inputs.add(new Tx.Input(Hashes.fromHex(txid), vout));
            collected += value;
        }
        if (collected < needed) {
            throw new IllegalStateException("Not enough funds: have " + Tx.formatAmount(collected)
                    + ", need " + Tx.formatAmount(needed) + " (amount + fee).");
        }

        tx.outputs.add(new Tx.Output(amount, Tx.addressToScript(to)));

        long change = collected - needed;
        if (change > Tx.DEFAULT_FEE) {
            tx.outputs.add(new Tx.Output(change, Tx.addressToScript(key.getAddress())));
        }
        // Change smaller than the minimum fee would be dust: it is left to the miner.

        for (int i = 0; i < tx.inputs.size(); i++) {
            JSONObject u = utxos.getJSONObject(i);
            String scriptHex = u.optString("scriptPubKey", "");
            if (scriptHex.length() == 0) {
                throw new IllegalStateException("Node did not report scriptPubKey for input " + i);
            }
            byte[] script = Hashes.fromHex(scriptHex);
            if (script.length != 25 || script[0] != 0x76 || script[1] != (byte) 0xA9) {
                throw new IllegalStateException("Input " + i + " is not a P2PKH output");
            }
            tx.signInput(i, key, script);
        }
        return tx;
    }

    // ---------------------------------------------------------------- share

    private void shareAddress() {
        String address = key.getAddress();
        Share.address(this, address, "LDOGE", "MAINNET · PROOF OF STAKE",
                "My LiteDoge address:\n\n" + address
                        + "\n\nScan the code to send LDOGE. Shared from LiteDoge Wallet — "
                        + "self-custody LDOGE for Android.\n\n"
                        + "https://discord.gg/TRrX4fGsp7");
    }

    private void shareInvite() {
        Share.invite(this, "LiteDoge Wallet for Android — self-custody LDOGE, native BTC & DOGE, "
                + "and the Shibe Arcade.\n\nKeys stay on the phone. No account, no sign-in.\n\n"
                + "Join the shibes: https://discord.gg/TRrX4fGsp7");
    }

    private void shareReceipt() {
        if (lastTxid == null) {
            return;
        }
        String amount = Tx.formatAmount(lastAmount);
        String fee = Tx.formatAmount(lastFee);
        Share.receipt(this, "LDOGE", amount, fee, lastRecipient, lastTxid,
                "Sent " + amount + " LDOGE to\n" + lastRecipient
                        + "\n\nFee: " + fee + " LDOGE"
                        + "\nTransaction: " + lastTxid
                        + "\n\nShared from LiteDoge Wallet.");
    }

    private void hideSendActions() {
        lastTxid = null;
        lastRecipient = null;
        lastAmount = 0;
        lastFee = 0;
        if (sendActions != null) {
            sendActions.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- keys

    private void showWif() {
        final TextView content = new TextView(this);
        content.setText(key.getWif());
        content.setTextIsSelectable(true);
        content.setTypeface(android.graphics.Typeface.MONOSPACE);
        content.setPadding(48, 48, 48, 48);
        content.setTextSize(16f);

        new AlertDialog.Builder(this)
                .setTitle("Private key (WIF)")
                .setMessage("Anyone who sees this can spend your LDOGE. Import it into the desktop "
                        + "wallet with importprivkey to move coins there.")
                .setView(content)
                .setPositiveButton("Close", null)
                .show();
    }

    private void importWif(String text) {
        final String wif = text == null ? "" : text.trim();
        if (wif.length() == 0) {
            Toast.makeText(this, "Paste a WIF private key first.", Toast.LENGTH_SHORT).show();
            return;
        }
        final LdogeKey imported;
        try {
            imported = LdogeKey.fromWif(wif);
        } catch (RuntimeException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Not a LiteDoge key")
                    .setMessage(e.getMessage())
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Replace wallet?")
                .setMessage("Import key for " + imported.getAddress() + "?\n\nThe current key will be "
                        + "overwritten. Make sure you have its WIF backed up.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        key = imported;
                        store.setWif(key.getWif());
                        etImportWif.setText("");
                        showWallet();
                        tvBalance.setText("— LDOGE");
                        tvUtxo.setText("Unspent outputs: ?");
                        tvSendResult.setText("");
                        hideSendActions();
                        refresh();
                    }
                })
                .show();
    }

    private void confirmNewWallet() {
        new AlertDialog.Builder(this)
                .setTitle("Create a new wallet?")
                .setMessage("This generates a fresh key and replaces the one on this phone. "
                        + "Coins on the old address stay on chain, but you will need the old WIF to "
                        + "spend them.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        key = LdogeKey.generate(true);
                        store.setWif(key.getWif());
                        showWallet();
                        tvBalance.setText("— LDOGE");
                        tvUtxo.setText("Unspent outputs: ?");
                        tvNodeStatus.setText("New address. Link the new key to the node to see funds.");
                        tvSendResult.setText("");
                        hideSendActions();
                    }
                })
                .show();
    }

    // ---------------------------------------------------------------- helpers

    private void updateNodeStatus(String text) {
        updateNodeStatus(text, false);
    }

    private void updateNodeStatus(String text, boolean error) {
        tvNodeStatus.setText(text);
        tvNodeStatus.setTextColor(getResources().getColor(error ? R.color.danger : R.color.muted));
        if (tvNodeResult != null) {
            // The node page has its own copy: the hero card lives on home, which is not on screen.
            tvNodeResult.setText(text);
            tvNodeResult.setTextColor(getResources().getColor(error ? R.color.danger : R.color.muted));
        }
        if (tvStatusDot != null) {
            int color;
            if (error) {
                color = R.color.danger;
            } else if (text != null && (text.startsWith("Connected") || text.startsWith("Broadcast"))) {
                color = R.color.ok;
            } else {
                color = R.color.gold_dark;
            }
            tvStatusDot.setTextColor(getResources().getColor(color));
        }
    }

    // ---------------------------------------------------------------- motion

    /** Counts the balance up to its new value instead of snapping to it. */
    private void animateBalance(final long satoshis) {
        final long start = shownBalance;
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(900L);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                long value = start + (long) ((satoshis - start) * a.getAnimatedFraction());
                tvBalance.setText(Tx.formatAmount(value) + " LDOGE");
            }
        });
        anim.start();
        shownBalance = satoshis;
        tvBalance.animate().scaleX(1.04f).scaleY(1.04f).setDuration(180L)
                .withEndAction(new Runnable() {
                    public void run() {
                        tvBalance.animate().scaleX(1f).scaleY(1f).setDuration(220L).start();
                    }
                })
                .start();
    }

    /**
     * Fades and lifts the cards in one after another on first paint. Runs after the content is
     * attached to the window, and a watchdog forces full opacity in case an animator never starts
     * (a view that is not attached yet can leave the whole screen invisible).
     */
    private void playEntrance() {
        final ViewGroup content = (ViewGroup) findViewById(R.id.content);
        if (content == null) {
            return;
        }
        content.post(new Runnable() {
            public void run() {
                float offset = 26f * getResources().getDisplayMetrics().density;
                for (int i = 0; i < content.getChildCount(); i++) {
                    final View child = content.getChildAt(i);
                    // Start at 40% rather than 0: if the animator never runs on some device the
                    // content is still readable instead of the whole screen going blank.
                    child.setAlpha(0.4f);
                    child.setTranslationY(offset);
                    child.animate()
                            .alpha(1f)
                            .translationY(0f)
                            .setStartDelay(40L + i * 55L)
                            .setDuration(420L)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                }
                content.postDelayed(new Runnable() {
                    public void run() {
                        for (int i = 0; i < content.getChildCount(); i++) {
                            View child = content.getChildAt(i);
                            if (child.getAlpha() < 1f || child.getTranslationY() != 0f) {
                                child.animate().cancel();
                                child.setAlpha(1f);
                                child.setTranslationY(0f);
                            }
                        }
                    }
                }, 1600L);
            }
        });
    }

    /** Every button dips slightly while pressed. Returning false keeps its click working. */
    private void addPressFeedback() {
        collectPressable(findViewById(R.id.pageHost));
    }

    private void collectPressable(View view) {
        // Tiles are clickable LinearLayouts, so they get the same dip as buttons.
        if (view instanceof Button || (view instanceof ViewGroup && view.isClickable())) {
            view.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View v, MotionEvent event) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90L).start();
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start();
                    }
                    return false;
                }
            });
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectPressable(group.getChildAt(i));
            }
        }
    }

    /** Slow halo behind the QR so the receive panel breathes. */
    private void startGlow() {
        if (vQrGlow == null) {
            return;
        }
        glowAnim = ObjectAnimator.ofFloat(vQrGlow, "alpha", 0.12f, 0.75f);
        glowAnim.setDuration(2600L);
        glowAnim.setRepeatMode(ObjectAnimator.REVERSE);
        glowAnim.setRepeatCount(ObjectAnimator.INFINITE);
        glowAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        glowAnim.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (glowAnim == null) {
            startGlow();
        } else {
            glowAnim.resume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        // Do not keep talking from a pocket, and do not keep the microphone open in the
        // background. The permission dialog pauses us before listening has started, so this
        // does not cancel a permission-gated self-check.
        if (dogeeVoice != null) {
            dogeeVoice.stop();
        }
        if (listening) {
            stopListening();
        }
        if (glowAnim != null) {
            glowAnim.pause();
        }
    }

    private void showSendError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("Cannot send")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void post(Runnable r) {
        ui.post(r);
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            message = e.getClass().getSimpleName();
        }
        return message;
    }

    /** JSON numbers can arrive as 1.5 or 1.0E-5, so go through BigDecimal. */
    private long amountOf(Object value) {
        if (value == null) {
            return 0;
        }
        String text = String.valueOf(value);
        if ("null".equals(text) || text.length() == 0) {
            return 0;
        }
        try {
            return new java.math.BigDecimal(text)
                    .movePointRight(8)
                    .setScale(0, java.math.RoundingMode.DOWN)
                    .longValue();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private Bitmap makeQr(String data, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<EncodeHintType, Object>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            BitMatrix matrix = new QRCodeWriter().encode(data, BarcodeFormat.QR_CODE, size, size, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    pixels[y * width + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Copies the bundled GGUF out of assets once, so llama.cpp can mmap a real file. The APK
     * itself is not a readable model path. An existing copy is checked against
     * {@link #DEEPSEEK_MODEL_SHA256} and copied again when it does not match, so a damaged file
     * never reaches llama.cpp.
     */
    private File ensureDeepSeekModel() throws IOException {
        File dir = new File(getFilesDir(), "models");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create the model folder.");
        }
        String name = DEEPSEEK_ASSET.substring(DEEPSEEK_ASSET.lastIndexOf('/') + 1);
        File target = new File(dir, name);
        if (target.isFile() && target.length() == DEEPSEEK_MODEL_BYTES) {
            if (deepSeekModelVerified) {
                return target;
            }
            postDeepSeekStatus("Checking the 834 MB model…", false);
            if (DEEPSEEK_MODEL_SHA256.equals(sha256Hex(target))) {
                deepSeekModelVerified = true;
                return target;
            }
            // Right length, wrong bytes: a damaged or half-written file from an older install.
            // Drop it and copy the bundled asset again instead of handing it to llama.cpp.
            deepSeekModelVerified = false;
        }
        if (dir.getUsableSpace() < DEEPSEEK_MODEL_BYTES + 32L * 1024 * 1024) {
            throw new IOException("Not enough free storage for the 834 MB model.");
        }
        if (target.exists() && !target.delete()) {
            throw new IOException("Could not replace the old model file.");
        }

        File part = new File(dir, name + ".part");
        if (part.exists() && !part.delete()) {
            throw new IOException("Could not clear the partial model file.");
        }

        InputStream in = null;
        FileOutputStream out = null;
        try {
            MessageDigest digest = newSha256();
            in = getAssets().open(DEEPSEEK_ASSET);
            out = new FileOutputStream(part);
            byte[] buffer = new byte[1024 * 1024];
            long copied = 0;
            int lastPercent = -1;
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                copied += read;
                int percent = (int) (copied * 100 / DEEPSEEK_MODEL_BYTES);
                if (percent >= lastPercent + 5) {
                    lastPercent = percent;
                    postDeepSeekStatus("Copying model… " + percent + "%", false);
                }
            }
            out.getFD().sync();
            out.close();
            out = null;
            in.close();
            in = null;
            if (copied != DEEPSEEK_MODEL_BYTES) {
                throw new IOException("The bundled model is incomplete.");
            }
            if (!DEEPSEEK_MODEL_SHA256.equals(Hashes.hex(digest.digest()))) {
                throw new IOException(
                        "The bundled model failed its SHA-256 check. Reinstall the APK.");
            }
            if (!part.renameTo(target)) {
                throw new IOException("Could not finish the model copy.");
            }
            deepSeekModelVerified = true;
            return target;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
            if (part.exists() && !target.exists()) {
                part.delete();
            }
        }
    }

    private static MessageDigest newSha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable on this phone.", e);
        }
    }

    private static String sha256Hex(File file) throws IOException {
        MessageDigest digest = newSha256();
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[1024 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        } finally {
            in.close();
        }
        return Hashes.hex(digest.digest());
    }

    /** Wires the coding tools: task mode, long answers, new chat, continue and copy. */
    private void wireDeepSeekTools() {
        for (int i = 0; i < DEEPSEEK_MODE_BUTTONS.length; i++) {
            final int mode = i;
            findViewById(DEEPSEEK_MODE_BUTTONS[i]).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (deepSeekBusy) {
                        return;
                    }
                    deepSeekMode = mode;
                    deepSeekTutor = false;
                    hideTutorChoices();
                    paintDeepSeekChoices();
                }
            });
        }
        findViewById(R.id.btnDeepSeekLong).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (deepSeekBusy) {
                    return;
                }
                deepSeekLong = !deepSeekLong;
                paintDeepSeekChoices();
            }
        });

        btnDeepSeekJoke.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tellJoke();
            }
        });

        btnDeepSeekTeach.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (deepSeekBusy) {
                    return;
                }
                teachMe();
            }
        });

        btnDeepSeekVoice.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showVoiceDialog();
            }
        });

        btnDeepSeekTalk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startListening();
            }
        });

        btnDogeeTry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tutorChoice("I want to try the exercise. Give me the task and wait for my answer.");
            }
        });

        btnDogeeExample.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tutorChoice("Show me one more small example, then ask me to choose again.");
            }
        });

        btnDogeeQuiz.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tutorChoice("Quiz me: three short questions, one at a time. Wait for my answer after each.");
            }
        });

        wireDogeeHome();

        btnDeepSeekNewChat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (deepSeekBusy) {
                    return;
                }
                if (deepSeek != null) {
                    deepSeek.resetContext();
                }
                tvDeepSeekOutput.setText("");
                tvDeepSeekOutput.setVisibility(View.GONE);
                if (shiba != null) {
                    shiba.setSpeaking(false);
                    shiba.setSpeech(getString(R.string.shiba_greeting));
                }
                deepSeekTutor = false;
                deepSeekAsked = false;
                deepSeekStopped = false;
                deepSeekTutorTurns = 0;
                deepSeekLastInput = "";
                deepSeekCard = DogeeLore.cardFor("general");
                hideTutorChoices();
                lastDogeeLine = DogeePersona.greeting(dogeeStyle, dogeeName);
                if (tvDogeeLine != null) {
                    tvDogeeLine.setText(lastDogeeLine);
                }
                if (dogeeVoice != null) {
                    dogeeVoice.stop();
                }
                setDeepSeekStatus("New chat. The next answer starts from a clean context.", false);
            }
        });

        btnDeepSeekContinue.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                continueDeepSeek();
            }
        });

        btnDeepSeekCopy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CharSequence answer = tvDeepSeekOutput.getText();
                if (answer == null || answer.length() == 0) {
                    setDeepSeekStatus("There is no answer to copy yet.", true);
                    return;
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("DeepSeek Coder", answer));
                Toast.makeText(MainActivity.this, R.string.deepseek_copied,
                        Toast.LENGTH_SHORT).show();
            }
        });

        paintDeepSeekChoices();
    }

    private void paintDeepSeekChoices() {
        for (int i = 0; i < DEEPSEEK_MODE_BUTTONS.length; i++) {
            styleChoice((Button) findViewById(DEEPSEEK_MODE_BUTTONS[i]), i == deepSeekMode);
        }
        styleChoice((Button) findViewById(R.id.btnDeepSeekLong), deepSeekLong);
        etDeepSeekPrompt.setHint(deepSeekMode == DEEPSEEK_COMPLETE
                ? R.string.deepseek_complete_hint
                : R.string.deepseek_prompt_hint);
        updateVoiceButton();
    }

    private void updateVoiceButton() {
        if (btnDeepSeekVoice == null) {
            return;
        }
        btnDeepSeekVoice.setText(voiceOn ? R.string.deepseek_voice_on : R.string.deepseek_voice_off);
        btnDeepSeekVoice.setTextColor(getResources().getColor(
                voiceOn ? R.color.gold_light : R.color.muted));
    }

    /** Dogee tells one of his own jokes; the model is not involved, so the joke always lands. */
    private void tellJoke() {
        if (deepSeekBusy) {
            return;
        }
        String joke = DogeeBanter.joke();
        if (shiba != null) {
            shiba.setSpeech(joke);
        }
        lastDogeeLine = joke;
        if (dogeePrefs != null) {
            dogeePrefs.recordJoke();
        }
        updateDogeeHome();
        setDeepSeekStatus(joke, false);
        if (voiceOn && dogeeVoice != null) {
            dogeeVoice.speak(DogeeSpeech.speakable(joke));
        }
    }

    /**
     * Tells LiteDoge's story from local text, so the 1.3B model cannot reshape the history. The
     * page stays in tutor mode, so a follow-up question is answered with the same lore at hand.
     */
    private void tellDogeeStory() {
        if (deepSeekBusy) {
            Toast.makeText(this, R.string.dogee_story_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        // showPage may put up the one-time voice consent. Do not speak over it before the user
        // has answered; the story is on screen and Read the last answer is available afterwards.
        boolean consentPending = dogeePrefs != null && !dogeePrefs.voiceConsentShown();
        showPage(R.id.pageDeepSeek, R.string.nav_deepseek);
        deepSeekTutor = true;
        deepSeekAsked = true;
        deepSeekStopped = false;
        deepSeekTutorTurns = 0;
        deepSeekLastInput = "";
        deepSeekCard = DogeeLore.cardFor("story");
        if (deepSeek != null) {
            deepSeek.resetContext();
        }
        hideTutorChoices();
        lastDeepSeekAnswer = DogeeLore.STORY;
        lastDogeeLine = shortLine(DogeeLore.STORY);
        if (etDeepSeekPrompt != null) {
            etDeepSeekPrompt.setText("");
        }
        if (tvDeepSeekOutput != null) {
            tvDeepSeekOutput.setText(DogeeLore.STORY);
            tvDeepSeekOutput.setVisibility(View.VISIBLE);
        }
        if (shiba != null) {
            shiba.setSpeaking(false);
            shiba.setSpeech(getString(R.string.dogee_story_line));
        }
        setDeepSeekStatus(getString(R.string.dogee_story_status), false);
        updateDogeeHome();
        if (!consentPending && voiceOn && dogeeVoice != null) {
            dogeeVoice.speak(DogeeSpeech.speakable(getString(R.string.dogee_story_spoken)));
        }
        scrollDeepSeekToBottom();
    }

    /** Hands out a random lesson and switches the conversation into caring-tutor mode. */
    private void teachMe() {
        if (deepSeek == null) {
            setDeepSeekStatus("The model is not available in this build yet.", true);
            return;
        }
        if (deepSeekBusy) {
            setDeepSeekStatus("Dogee is still finishing the last answer.", true);
            return;
        }
        int lessonIndex = dogeePrefs == null ? DogeeBanter.randomIndex()
                : dogeePrefs.nextLessonIndex();
        if (lessonIndex < 0) {
            lessonIndex = DogeeBanter.randomIndex();
        }
        String lesson = DogeeBanter.lessonAt(lessonIndex);
        deepSeekTutor = true;
        deepSeekAsked = true;
        deepSeekTutorTurns = 0;
        deepSeekLastInput = lesson;
        deepSeekCard = DogeeLore.cardForCategory(DogeeBanter.categoryAt(lessonIndex));
        hideTutorChoices();
        if (dogeePrefs != null) {
            dogeePrefs.recordLesson();
        }
        lastDogeeLine = lesson;
        updateDogeeHome();
        setDeepSeekStatus(getString(R.string.dogee_lesson_started), false);
        startDeepSeek(DogeePersona.tutorPrompt(dogeeStyle, dogeeName, deepSeekCard)
                        + "\n\n" + lesson,
                false, true, "");
        // The lesson is in the model's context now; an empty field lets the learner answer.
        etDeepSeekPrompt.setText("");
    }

    /** Sends a follow-up in the current lesson, keeping the caring tutor persona. */
    private void tutorChoice(String instruction) {
        if (deepSeekBusy) {
            return;
        }
        deepSeekTutor = true;
        deepSeekAsked = true;
        deepSeekLastInput = instruction;
        hideTutorChoices();
        setDeepSeekStatus("Dogee is right here with you…", false);
        startDeepSeek(DogeePersona.tutorPrompt(dogeeStyle, dogeeName, deepSeekCard)
                + "\n\n" + DogeeGuard.wrap("The learner chose: " + instruction),
                false, false, "");
    }

    private void showTutorChoices() {
        if (rowDogeeChoices != null) {
            rowDogeeChoices.setVisibility(View.VISIBLE);
        }
    }

    private void hideTutorChoices() {
        if (rowDogeeChoices != null) {
            rowDogeeChoices.setVisibility(View.GONE);
        }
    }

    /**
     * Reads out answers to questions and short answers, as the model finishes. Code fences are
     * dropped so Dogee never spells out a whole file.
     */
    private void maybeSpeak(String answer) {
        if (!resumed || !voiceOn || deepSeekStopped || dogeeVoice == null || answer == null
                || answer.length() == 0) {
            return;
        }
        String spoken = DogeeSpeech.speakable(answer);
        if (spoken.length() == 0) {
            return;
        }
        if (deepSeekAsked || deepSeekTutor || spoken.length() <= 240) {
            dogeeVoice.speak(spoken);
        }
    }

    /** A one-sentence version of an answer for the home card and sharing. */
    private static String shortLine(String text) {
        String clean = DogeeSpeech.display(text);
        if (clean.length() > 120) {
            int cut = clean.indexOf(". ", 60);
            clean = cut > 0 ? clean.substring(0, cut + 1) : clean.substring(0, 120) + "\u2026";
        }
        return clean;
    }

    private void updateDogeeHome() {
        if (tvDogeeLine == null || tvDogeeMeta == null) {
            return;
        }
        tvDogeeLine.setText(lastDogeeLine.length() == 0
                ? DogeePersona.greeting(dogeeStyle, dogeeName) : lastDogeeLine);
        if (dogeePrefs != null) {
            tvDogeeMeta.setText(getString(R.string.dogee_meta_jokes,
                    dogeePrefs.lessons(), dogeePrefs.streak(), dogeePrefs.jokes()));
        }
    }

    private void applyDogeeStyle() {
        if (dogeeVoice != null) {
            dogeeVoice.setDelivery(DogeePersona.pitch(dogeeStyle), DogeePersona.rate(dogeeStyle));
        }
        if (tvDogeeTitle != null) {
            tvDogeeTitle.setText(dogeeName.toUpperCase(Locale.US) + " · "
                    + DogeePersona.styleName(dogeeStyle).toUpperCase(Locale.US));
        }
    }

    private void wireDogeeHome() {
        if (btnDogeeChat == null) {
            return;
        }
        btnDogeeChat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showPage(R.id.pageDeepSeek, R.string.nav_deepseek);
            }
        });
        if (btnDogeeStory != null) {
            btnDogeeStory.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    tellDogeeStory();
                }
            });
        }
        btnDogeeStyle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showStyleDialog();
            }
        });
        btnDogeeShare.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareDogee();
            }
        });
        if (tvDogeeByline != null) {
            tvDogeeByline.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showDogeeAbout();
                }
            });
        }
    }

    private void shareDogee() {
        String line = lastDogeeLine.length() == 0
                ? DogeePersona.greeting(dogeeStyle, dogeeName) : lastDogeeLine;
        Share.text(this, getString(R.string.dogee_share_chooser),
                getString(R.string.dogee_share_subject), line);
    }

    /** Voice controls in one place: mute, replay, stop, pick a voice, test it. */
    private void showVoiceDialog() {
        if (dogeeVoice == null) {
            setDeepSeekStatus(getString(R.string.dogee_voice_not_ready), true);
            return;
        }
        final String[] items = {
                getString(voiceOn ? R.string.dogee_voice_mute : R.string.dogee_voice_unmute),
                getString(R.string.dogee_voice_read),
                getString(R.string.dogee_voice_stop),
                getString(R.string.dogee_voice_choose),
                getString(R.string.dogee_voice_test),
                getString(R.string.dogee_self_check),
                getString(R.string.dogee_report)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_voice_title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            setVoiceEnabled(!voiceOn);
                        } else if (which == 1) {
                            String spoken = DogeeSpeech.speakable(lastDeepSeekAnswer);
                            if (spoken.length() == 0) {
                                setDeepSeekStatus("There is no answer to read yet.", true);
                            } else {
                                dogeeVoice.speak(spoken);
                            }
                        } else if (which == 2) {
                            dogeeVoice.stop();
                            setDeepSeekStatus("Dogee stopped talking.", false);
                        } else if (which == 3) {
                            showVoiceChooser();
                        } else if (which == 4) {
                            dogeeVoice.speak("Woof! This is "
                                    + DogeeSpeech.pronounce(dogeeName)
                                    + ". Shall we learn something?");
                        } else if (which == 5) {
                            runDogeeSelfCheck();
                        } else {
                            showDogeeReportCard();
                        }
                    }
                })
                .show();
    }

    /** Credits, creator, model and the bundled licence entry point. */
    private void showDogeeAbout() {
        String version = "";
        try {
            String found = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (found != null) {
                version = found;
            }
        } catch (Exception ignored) {
            // A missing version name is not worth blocking the credits screen.
        }
        String message = "Dogee is LiteDoge's little Shiba, created by Shawn Macgregor, also "
                + "known as Vash.\n\n"
                + "LiteDoge is Dogecoin's lighter, faster, staking-first little brother since "
                + "2015.\n\n"
                + "Bill's bot (Bill48105's Wallet Bot) is the community's tipping, soaking and "
                + "faucet bot. Dogee calls it his salvation and strength.\n\n"
                + "The model is DeepSeek Coder 1.3B, running locally on this phone. Prompts do "
                + "not leave the device.\n\n"
                + (version.length() == 0 ? "" : "Version " + version + "\n\n")
                + "Not financial advice.";
        new AlertDialog.Builder(this)
                .setTitle("About Dogee")
                .setMessage(message)
                .setPositiveButton(R.string.dogee_close, null)
                .setNeutralButton(R.string.dogee_report, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        showDogeeReportCard();
                    }
                })
                .setNegativeButton("Licences", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        showDogeeLicences();
                    }
                })
                .show();
    }

    private void showDogeeLicences() {
        String model = readAssetText("models/LICENSE-MODEL");
        String code = readAssetText("models/LICENSE-CODE");
        new AlertDialog.Builder(this)
                .setTitle("Dogee licences")
                .setMessage("MODEL\n\n" + model + "\n\nCODE\n\n" + code)
                .setPositiveButton(R.string.dogee_close, null)
                .show();
    }

    private String readAssetText(String path) {
        InputStream in = null;
        try {
            in = getAssets().open(path);
            byte[] buffer = new byte[4096];
            StringBuilder out = new StringBuilder();
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.append(new String(buffer, 0, read, "UTF-8"));
                if (out.length() > 14000) {
                    return out.substring(0, 14000) + "\n…";
                }
            }
            return out.toString();
        } catch (IOException e) {
            return "Could not read " + path + ": " + e.getMessage();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // Nothing useful to do on close.
                }
            }
        }
    }

    /** A local engineering card plus an optional on-device model smoke test. */
    private void showDogeeReportCard() {
        String report = buildDogeeReport();
        new AlertDialog.Builder(this)
                .setTitle("Dogee report card")
                .setMessage(report)
                .setPositiveButton("Quick check (5)", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        runDogeeModelCheck(5);
                    }
                })
                .setNeutralButton("Full check (30)", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        runDogeeModelCheck(30);
                    }
                })
                .setNegativeButton(R.string.dogee_close, null)
                .show();
    }

    private String buildDogeeReport() {
        String[] topics = {"creator", "bot", "portfolio", "watch", "story", "timeline",
                "code", "general"};
        int max = 0;
        String largest = "general";
        for (String topic : topics) {
            int length = DogeePersona.tutorPrompt(dogeeStyle, dogeeName,
                    DogeeLore.cardFor(topic)).length();
            if (length > max) {
                max = length;
                largest = topic;
            }
        }
        boolean mic = Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean tts = dogeeVoice != null && dogeeVoice.isReady();
        boolean modelLoaded = deepSeek != null && deepSeek.isLoaded();
        long totalMemory = Runtime.getRuntime().totalMemory();
        long freeMemory = Runtime.getRuntime().freeMemory();
        double usedMb = (totalMemory - freeMemory) / (1024d * 1024d);
        return "Prompt budget: " + max + " chars (~" + (max / 4) + " tokens), largest card: "
                + largest + "\n"
                + "Core + one card only; full guides stay out of the prompt\n\n"
                + "Fixed local answers: creator, Bill's bot, portfolio, watch, story, timeline\n"
                + "Canonical creator: Shawn Macgregor (Vash)\n"
                + "Portfolio rule: LDOGE excluded; bot rule: custodial\n\n"
                + "Lessons: " + DogeeBanter.lessonCount() + " distinct (30/30/20/12/8)\n"
                + "Seen this deck: " + (dogeePrefs == null ? 0 : dogeePrefs.seenLessonCount())
                + " of " + DogeeBanter.lessonCount() + "\n"
                + "Golden set: " + DogeeGoldenSet.count() + " questions\n\n"
                + "Model: " + (deepSeek == null ? "not available"
                : modelLoaded ? "loaded" : "on disk, not loaded") + "\n"
                + "Text to speech: " + (tts ? "ready" : "not ready") + " · "
                + (voiceOn ? "on" : "muted") + "\n"
                + "Microphone: " + (mic ? "permission allowed" : "permission not granted")
                + " · " + (SpeechRecognizer.isRecognitionAvailable(this) ? "recognizer" : "no recognizer")
                + "\n"
                + "Memory used: " + String.format(Locale.US, "%.1f", usedMb) + " MB\n\n"
                + "Quick check runs 5; full check runs all 30. The check clears the current "
                + "chat context and can take a few minutes on a phone.";
    }

    private void runDogeeModelCheck(final int limit) {
        if (dogeeReportRunning || deepSeekBusy
                || (deepSeek != null && deepSeek.isGenerating())) {
            Toast.makeText(this, "Wait for the current answer to finish first.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (deepSeek == null) {
            Toast.makeText(this, "The model is not available in this build.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Run the model check?")
                .setMessage("This runs " + limit + " short prompts locally, resets the current "
                        + "chat context, and can take a few minutes. No prompt leaves the phone.")
                .setPositiveButton("Run", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startDogeeModelCheck(limit);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startDogeeModelCheck(final int requested) {
        final int limit = Math.max(1, Math.min(requested, DogeeGoldenSet.count()));
        final DeepSeekEngine engine = deepSeek;
        if (engine == null) {
            return;
        }
        dogeeReportRunning = true;
        deepSeekBusy = true;
        final ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Dogee report card");
        progress.setMessage("Loading the model…");
        progress.setCancelable(true);
        progress.setCanceledOnTouchOutside(false);
        progress.setOnCancelListener(new DialogInterface.OnCancelListener() {
            public void onCancel(DialogInterface dialog) {
                dogeeReportRunning = false;
                if (deepSeek != null) {
                    deepSeek.cancel();
                }
            }
        });
        progress.show();
        io.execute(new Runnable() {
            public void run() {
                StringBuilder results = new StringBuilder();
                int passed = 0;
                int completed = 0;
                try {
                    File model = ensureDeepSeekModel();
                    engine.load(model.getAbsolutePath(),
                            Math.min(4, Runtime.getRuntime().availableProcessors()));
                    for (int i = 0; i < limit; i++) {
                        if (!dogeeReportRunning) {
                            break;
                        }
                        final int number = i + 1;
                        postDogeeProgress(progress, "Running " + number + "/" + limit + "…");
                        DogeeGoldenSet.Question question = DogeeGoldenSet.get(i);
                        String card = DogeeLore.cardFor(DogeeLore.route(question.prompt));
                        String prompt = DogeePersona.tutorPrompt(dogeeStyle, dogeeName, card)
                                + "\n\nLearner: " + question.prompt + "\n\n" + dogeeName + ":";
                        final StringBuilder answer = new StringBuilder();
                        final long[] first = {0L};
                        long started = SystemClock.uptimeMillis();
                        engine.generate(prompt, 64, true, new DeepSeekEngine.TokenSink() {
                            public boolean onToken(String piece) {
                                if (first[0] == 0L) {
                                    first[0] = SystemClock.uptimeMillis();
                                }
                                answer.append(piece);
                                return true;
                            }
                        });
                        long elapsed = Math.max(1L, SystemClock.uptimeMillis() - started);
                        long firstMs = first[0] == 0L ? elapsed : first[0] - started;
                        int tokens = Math.max(1, answer.length() / 4);
                        int perSecond = (int) (tokens * 1000L / elapsed);
                        boolean ok = question.matches(answer.toString());
                        if (ok) {
                            passed++;
                        }
                        completed++;
                        results.append(number).append(". ").append(ok ? "PASS" : "FAIL")
                                .append(" · ").append(firstMs).append(" ms first · ")
                                .append(elapsed).append(" ms · ~").append(perSecond)
                                .append(" tok/s · ").append(question.prompt).append("\n");
                    }
                    engine.resetContext();
                    final String summary = (completed < limit
                            ? "Stopped after " + completed + " of " + limit
                            : "Ran " + limit + " of " + limit)
                            + ". Passed " + passed + ".\n\n" + results;
                    ui.post(new Runnable() {
                        public void run() {
                            finishDogeeModelCheck(progress);
                            if (!isFinishing() && !isDestroyed()) {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("Model check")
                                        .setMessage(summary)
                                        .setPositiveButton(R.string.dogee_close, null)
                                        .show();
                            }
                        }
                    });
                } catch (final Throwable e) {
                    final String message = e.getMessage() == null
                            ? e.getClass().getSimpleName() : e.getMessage();
                    ui.post(new Runnable() {
                        public void run() {
                            finishDogeeModelCheck(progress);
                            if (!isFinishing() && !isDestroyed()) {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("Model check stopped")
                                        .setMessage(message)
                                        .setPositiveButton(R.string.dogee_close, null)
                                        .show();
                            }
                        }
                    });
                }
            }
        });
    }

    private void postDogeeProgress(final ProgressDialog progress, final String text) {
        ui.post(new Runnable() {
            public void run() {
                if (progress.isShowing() && !isFinishing() && !isDestroyed()) {
                    progress.setMessage(text);
                }
            }
        });
    }

    private void finishDogeeModelCheck(ProgressDialog progress) {
        dogeeReportRunning = false;
        deepSeekBusy = false;
        if (progress != null && progress.isShowing()) {
            progress.dismiss();
        }
        if (deepSeek != null) {
            deepSeek.resetContext();
        }
    }

    /**
     * Shows what this phone actually reports, then lets the user play a TTS line and run one
     * recognition pass. The microphone check reports what it heard instead of editing the prompt.
     */
    private void runDogeeSelfCheck() {
        boolean ready = dogeeVoice != null && dogeeVoice.isReady();
        String engine = dogeeVoice == null ? "" : dogeeVoice.engineName();
        if (engine.length() == 0) {
            engine = "not reported";
        }
        String voice = dogeeVoice == null ? "none" : dogeeVoice.currentLabel();
        boolean mic = Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        String message = getString(R.string.dogee_self_check_message,
                ready ? "ready" : "not ready",
                engine,
                voice,
                voiceOn ? "no" : "yes",
                mic ? "allowed" : "not granted",
                SpeechRecognizer.isRecognitionAvailable(this) ? "available" : "missing");
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_self_check_title)
                .setMessage(message)
                .setPositiveButton(R.string.dogee_test_voice,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                if (dogeeVoice == null || !dogeeVoice.isReady()) {
                                    Toast.makeText(MainActivity.this, R.string.dogee_tts_not_ready,
                                            Toast.LENGTH_LONG).show();
                                    setDeepSeekStatus(getString(R.string.dogee_tts_not_ready), true);
                                    return;
                                }
                                dogeeVoice.speak(getString(R.string.dogee_tts_working,
                                        DogeeSpeech.pronounce(dogeeName)));
                                setDeepSeekStatus("Testing the voice…", false);
                            }
                        })
                .setNeutralButton(R.string.dogee_test_mic,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                startListening(true);
                            }
                        })
                .setNegativeButton(R.string.dogee_close, null)
                .show();
    }

    private void showVoiceChooser() {
        if (dogeeVoice == null) {
            setDeepSeekStatus(getString(R.string.dogee_voice_not_ready), true);
            return;
        }
        final List<DogeeVoice.Choice> choices = dogeeVoice.choices();
        if (choices.isEmpty()) {
            setDeepSeekStatus(getString(R.string.dogee_voice_none), true);
            return;
        }
        String[] labels = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            labels[i] = choices.get(i).label;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_voice_choose)
                .setSingleChoiceItems(labels, dogeeVoice.currentIndex(),
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                DogeeVoice.Choice choice = choices.get(which);
                                boolean applied = dogeeVoice.applyChoice(choice.tag);
                                dogeePrefs.setVoiceTag(choice.tag);
                                if (applied) {
                                    setDeepSeekStatus(getString(R.string.dogee_voice_saved,
                                            choice.label), false);
                                    dogeeVoice.speak("Woof! This is my new voice.");
                                } else {
                                    setDeepSeekStatus(getString(R.string.dogee_voice_not_ready), true);
                                }
                                dialog.dismiss();
                            }
                        })
                .show();
    }

    private void setVoiceEnabled(boolean enabled) {
        voiceOn = enabled;
        if (dogeePrefs != null) {
            dogeePrefs.setVoiceOn(enabled);
        }
        updateVoiceButton();
        if (!enabled && dogeeVoice != null) {
            dogeeVoice.stop();
        }
        setDeepSeekStatus(getString(enabled ? R.string.dogee_voice_on
                : R.string.dogee_voice_off), false);
        if (enabled && dogeeVoice != null) {
            dogeeVoice.speak(getString(R.string.dogee_voice_back));
        }
    }

    /** The one-time "may Dogee talk?" explanation, shown when the DeepSeek page opens. */
    private void maybeShowVoiceConsent() {
        if (dogeePrefs == null || dogeePrefs.voiceConsentShown()) {
            return;
        }
        dogeePrefs.setVoiceConsentShown();
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_consent_title)
                .setMessage(R.string.dogee_consent_message)
                .setPositiveButton(R.string.dogee_consent_use,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                setVoiceEnabled(true);
                            }
                        })
                .setNeutralButton(R.string.dogee_consent_choose,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                setVoiceEnabled(true);
                                showVoiceChooser();
                            }
                        })
                .setNegativeButton(R.string.dogee_consent_quiet,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                setVoiceEnabled(false);
                            }
                        })
                .show();
    }

    private void showStyleDialog() {
        final String[] names = DogeePersona.styleNames();
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_choose_title)
                .setSingleChoiceItems(names, dogeeStyle, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        dogeeStyle = which;
                        if (dogeePrefs != null) {
                            dogeePrefs.setStyle(which);
                        }
                        applyDogeeStyle();
                        lastDogeeLine = DogeePersona.greeting(dogeeStyle, dogeeName);
                        updateDogeeHome();
                        if (shiba != null) {
                            shiba.setSpeech(lastDogeeLine);
                        }
                        setDeepSeekStatus("Dogee is feeling " + DogeePersona.styleName(which)
                                + ".", false);
                        dialog.dismiss();
                    }
                })
                .setNeutralButton(R.string.dogee_rename, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        renameDogee();
                    }
                })
                .show();
    }

    private void renameDogee() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setHint(R.string.dogee_rename_hint);
        input.setText(dogeeName);
        new AlertDialog.Builder(this)
                .setTitle(R.string.dogee_rename)
                .setView(input)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        dogeeName = input.getText().toString().trim();
                        if (dogeeName.length() > 18) {
                            dogeeName = dogeeName.substring(0, 18).trim();
                        }
                        if (dogeeName.length() == 0) {
                            dogeeName = "Dogee";
                        }
                        if (dogeePrefs != null) {
                            dogeePrefs.setName(dogeeName);
                        }
                        applyDogeeStyle();
                        lastDogeeLine = DogeePersona.greeting(dogeeStyle, dogeeName);
                        updateDogeeHome();
                        if (shiba != null) {
                            shiba.setSpeech(lastDogeeLine);
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Pushes a word into the prompt with the phone's speech recogniser. */
    private void startListening() {
        startListening(false);
    }

    private void startListening(boolean selfCheck) {
        micSelfCheck = selfCheck;
        if (deepSeekBusy) {
            if (selfCheck) {
                Toast.makeText(this, R.string.dogee_self_check_busy, Toast.LENGTH_LONG).show();
            }
            micSelfCheck = false;
            return;
        }
        View deepSeekPage = findViewById(R.id.pageDeepSeek);
        if (deepSeekPage == null || deepSeekPage.getVisibility() != View.VISIBLE) {
            micSelfCheck = false;
            return;
        }
        if (listening) {
            stopListening();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setDeepSeekStatus(getString(R.string.dogee_no_recognizer), true);
            if (micSelfCheck) {
                Toast.makeText(this, R.string.dogee_no_recognizer, Toast.LENGTH_LONG).show();
                micSelfCheck = false;
            }
            return;
        }
        if (recognizer == null) {
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            } catch (RuntimeException e) {
                recognizer = null;
            }
            if (recognizer == null) {
                setDeepSeekStatus(getString(R.string.dogee_no_recognizer), true);
                micSelfCheck = false;
                return;
            }
            recognizer.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle params) {
                }

                public void onBeginningOfSpeech() {
                }

                public void onRmsChanged(float rmsdB) {
                }

                public void onBufferReceived(byte[] buffer) {
                }

                public void onEndOfSpeech() {
                }

                public void onError(int error) {
                    listening = false;
                    if (btnDeepSeekTalk != null) {
                        btnDeepSeekTalk.setEnabled(true);
                    }
                    boolean wasCheck = micSelfCheck;
                    micSelfCheck = false;
                    if (wasCheck) {
                        String failed = getString(R.string.dogee_mic_test_failed, error);
                        Toast.makeText(MainActivity.this, failed, Toast.LENGTH_LONG).show();
                        setDeepSeekStatus(failed, true);
                    } else {
                        setDeepSeekStatus(getString(R.string.dogee_hear_failed), true);
                    }
                }

                public void onResults(Bundle results) {
                    listening = false;
                    if (btnDeepSeekTalk != null) {
                        btnDeepSeekTalk.setEnabled(true);
                    }
                    ArrayList<String> matches = results == null ? null
                            : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches == null || matches.isEmpty()) {
                        boolean wasCheck = micSelfCheck;
                        micSelfCheck = false;
                        if (wasCheck) {
                            Toast.makeText(MainActivity.this, R.string.dogee_hear_failed,
                                    Toast.LENGTH_LONG).show();
                        }
                        setDeepSeekStatus(getString(R.string.dogee_hear_failed), true);
                        return;
                    }
                    String heard = matches.get(0);
                    if (micSelfCheck) {
                        micSelfCheck = false;
                        String works = getString(R.string.dogee_mic_works, heard);
                        Toast.makeText(MainActivity.this, works, Toast.LENGTH_LONG).show();
                        setDeepSeekStatus(works, false);
                        return;
                    }
                    etDeepSeekPrompt.setText(heard);
                    etDeepSeekPrompt.setSelection(heard.length());
                    setDeepSeekStatus(getString(R.string.dogee_heard), false);
                }

                public void onPartialResults(Bundle partialResults) {
                }

                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, listenLocale());
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.dogee_listen_hint));
        listening = true;
        if (btnDeepSeekTalk != null) {
            btnDeepSeekTalk.setEnabled(false);
        }
        try {
            recognizer.startListening(intent);
        } catch (RuntimeException e) {
            listening = false;
            if (btnDeepSeekTalk != null) {
                btnDeepSeekTalk.setEnabled(true);
            }
            micSelfCheck = false;
            setDeepSeekStatus(getString(R.string.dogee_hear_failed), true);
            return;
        }
        setDeepSeekStatus(getString(R.string.dogee_listen), false);
    }

    private void stopListening() {
        micSelfCheck = false;
        if (recognizer != null && listening) {
            try {
                recognizer.cancel();
            } catch (RuntimeException ignored) {
            }
        }
        listening = false;
        if (btnDeepSeekTalk != null) {
            btnDeepSeekTalk.setEnabled(true);
        }
    }

    private String listenLocale() {
        String tag = dogeeVoice == null ? "" : dogeeVoice.currentTag().toLowerCase(Locale.US);
        if (tag.contains("-au")) {
            return "en-AU";
        }
        if (tag.contains("-gb")) {
            return "en-GB";
        }
        return Locale.getDefault().toLanguageTag();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MIC) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening(micSelfCheck);
        } else {
            boolean wasCheck = micSelfCheck;
            micSelfCheck = false;
            setDeepSeekStatus(getString(R.string.dogee_mic_denied), true);
            if (wasCheck) {
                Toast.makeText(this, R.string.dogee_mic_test_denied, Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Turns the typed text into the prompt for the selected tool. */
    private String deepSeekPromptFor(String input) {
        if (deepSeekMode == DEEPSEEK_COMPLETE) {
            // The native side wraps this in the vocabulary's own FIM token ids.
            return input;
        }
        if (deepSeekTutor) {
            return DogeePersona.tutorPrompt(dogeeStyle, dogeeName, deepSeekCard)
                    + "\n\n" + DogeeGuard.wrap(input) + "\n\n" + dogeeName + ":";
        }
        String language = etDeepSeekLanguage.getText().toString().trim();
        StringBuilder prompt = new StringBuilder();
        if (language.length() > 0) {
            prompt.append("Target language and stack: ").append(language).append(".\n");
        }
        return prompt.append(DEEPSEEK_MODE_PROMPTS[deepSeekMode])
                .append("\n\n").append(input).toString();
    }

    /**
     * Fixed facts and locally computed wallet figures never go through the 1.3B model. This is
     * the accuracy rule: the model teaches, but the app answers its own creator, bot, portfolio,
     * watch, balance and cached-price questions verbatim.
     */
    private String localAnswer(String input) {
        String l = input.toLowerCase(Locale.US);
        if (isPortfolioValueQuestion(l)) {
            return portfolioAnswer();
        }
        if (isWatchBalanceQuestion(l)) {
            return watchBalanceAnswer();
        }
        if (isBalanceQuestion(l)) {
            return balanceAnswer();
        }
        if (isPriceQuestion(l)) {
            return priceAnswer(l);
        }
        return DogeeLore.canonical(input, dogeeName);
    }

    private boolean isPortfolioValueQuestion(String l) {
        if (!l.contains("portfolio")) {
            return false;
        }
        if (l.contains("how do i read") || l.contains("how to read") || l.contains("explain")
                || l.contains("what is the portfolio") || l.contains("guide")) {
            return false;
        }
        return l.contains("my") || l.contains("total") || l.contains("value") || l.contains("worth")
                || l.contains("how much") || l.contains("snapshot");
    }

    private boolean isWatchBalanceQuestion(String l) {
        if (!l.contains("balance") || l.contains("ldoge")) {
            return false;
        }
        String words = " " + l.replaceAll("[^a-z0-9]+", " ") + " ";
        return l.contains("watch") || l.contains("btc") || l.contains("bitcoin")
                || l.contains("ethereum") || l.contains("solana") || l.contains("cardano")
                || l.contains("dogecoin") || words.contains(" doge ");
    }

    private String watchBalanceAnswer() {
        MulticoinStore multicoin = new MulticoinStore(this);
        long at = multicoin.portfolioAt();
        String snapshot = at <= 0 ? "" : " My last portfolio snapshot was "
                + formatUsd(multicoin.portfolioTotal()) + " at " + clockTime(at) + ".";
        return "I don't keep a separate cached balance for each watch address. Open Multicoin → "
                + "Portfolio and tap Refresh watch balances for the BTC/DOGE/ADA/SOL cards."
                + snapshot + " LDOGE is separate in the main wallet.";
    }

    private boolean isBalanceQuestion(String l) {
        if (l.contains("portfolio") || l.contains("watch") || l.contains("btc")
                || l.contains("bitcoin") || l.contains("ethereum") || l.contains("solana")
                || l.contains("cardano") || l.contains("dogecoin")) {
            return false;
        }
        String words = " " + l.replaceAll("[^a-z0-9]+", " ") + " ";
        if (words.contains(" doge ")) {
            return false;
        }
        if (l.contains("utxo") || l.contains("unspent")) {
            // "What is a UTXO?" is a lesson, not a balance request.
            return l.contains("my") || l.contains("balance") || l.contains("how many")
                    || l.contains("wallet");
        }
        return l.contains("balance") || l.contains("how much ldoge") || l.contains("my ldoge");
    }

    private boolean isPriceQuestion(String l) {
        if (l.contains("portfolio") || l.contains("balance") || l.contains("market cap")) {
            return false;
        }
        if (l.contains("price")) {
            return true;
        }
        if (!l.contains("worth") && !l.contains("how much is") && !l.contains("how much are")) {
            return false;
        }
        // Do not turn "how much is 2 + 2" into a price question.
        return l.contains("bitcoin") || l.contains("btc") || l.contains("doge")
                || l.contains("eth") || l.contains("sol") || l.contains("ada")
                || l.contains("coin") || l.contains("token") || l.contains("crypto")
                || l.contains("ldoge") || l.contains("market");
    }

    private String balanceAnswer() {
        if (dogeeLdogeBalance < 0) {
            return "I don't have a fresh LDOGE balance yet. Tap Refresh on Home, then ask me "
                    + "again. I only read the balance the wallet has already loaded.";
        }
        int outputs = Math.max(0, dogeeLdogeUtxo);
        return "Your last refreshed LDOGE balance is " + Tx.formatAmount(dogeeLdogeBalance)
                + " LDOGE across " + outputs + " unspent output" + (outputs == 1 ? "" : "s")
                + ". Tap Refresh for the latest. LDOGE is in the main wallet, separate from the "
                + "Multicoin total.";
    }

    private String portfolioAnswer() {
        MulticoinStore multicoin = new MulticoinStore(this);
        long at = multicoin.portfolioAt();
        if (at <= 0) {
            return "I don't have a portfolio snapshot yet. Open Multicoin → Portfolio and "
                    + "refresh; the total excludes LDOGE.";
        }
        String meta = multicoin.portfolioMeta();
        return "Your last tracked portfolio snapshot was " + formatUsd(multicoin.portfolioTotal())
                + " at " + clockTime(at) + ".\n\n"
                + (meta.length() == 0 ? "The total excludes LDOGE." : meta + ".")
                + "\n\nLDOGE is separate in the main wallet. Open Multicoin → Portfolio for live "
                + "numbers. Not financial advice.";
    }

    private String priceAnswer(String lower) {
        MulticoinStore multicoin = new MulticoinStore(this);
        String json = multicoin.marketJson();
        if (json == null || json.length() == 0) {
            return "I can't see live prices. Open Multicoin → Markets and tap Refresh markets; "
                    + "once a snapshot is cached I can read it back without guessing.";
        }
        List<MarketCoin> coins = MulticoinApi.parseMarkets(json);
        MarketCoin coin = findCoin(coins, lower);
        if (coin == null) {
            return "I can't see a live quote for that here. Open Multicoin → Markets and tap "
                    + "Refresh markets, then ask me about a listed ticker such as BTC or DOGE.";
        }
        long at = multicoin.marketAt();
        String symbol = coin.symbol == null || coin.symbol.length() == 0
                ? coin.id : coin.symbol;
        if (symbol == null || symbol.length() == 0) {
            symbol = "That coin";
        }
        return symbol.toUpperCase(Locale.US) + " was " + formatUsd(coin.price)
                + " in the last cached snapshot at " + clockTime(at) + ", "
                + signedPercent(coin.change24h) + " over 24h. Open Multicoin → Markets for live "
                + "prices. Not financial advice.";
    }

    private MarketCoin findCoin(List<MarketCoin> coins, String lower) {
        if (coins == null) {
            return null;
        }
        String words = " " + lower.replaceAll("[^a-z0-9]+", " ") + " ";
        for (MarketCoin coin : coins) {
            if (coin == null || Double.isNaN(coin.price) || Double.isInfinite(coin.price)) {
                continue;
            }
            String symbol = coin.symbol == null ? "" : coin.symbol.toLowerCase(Locale.US);
            if (symbol.length() > 0 && words.contains(" " + symbol + " ")) {
                return coin;
            }
        }
        for (MarketCoin coin : coins) {
            if (coin == null || Double.isNaN(coin.price) || Double.isInfinite(coin.price)) {
                continue;
            }
            String id = coin.id == null ? "" : coin.id.toLowerCase(Locale.US);
            String name = coin.name == null ? "" : coin.name.toLowerCase(Locale.US);
            if ((id.length() > 0 && words.contains(" " + id + " "))
                    || (name.length() > 0 && words.contains(" " + name + " "))) {
                return coin;
            }
        }
        return null;
    }

    private String formatUsd(double value) {
        double abs = Math.abs(value);
        if (abs >= 1d) {
            return String.format(Locale.US, "$%,.2f", value);
        }
        if (abs >= 0.01d) {
            return String.format(Locale.US, "$%.4f", value);
        }
        return String.format(Locale.US, "$%.6f", value);
    }

    private String signedPercent(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "change unavailable";
        }
        return String.format(Locale.US, "%+.2f%%", value);
    }

    private String clockTime(long time) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time));
    }

    /** Shows a fixed answer without starting the model. */
    private void showLocalAnswer(String text, String topic) {
        deepSeekTutor = true;
        deepSeekAsked = true;
        deepSeekStopped = false;
        deepSeekTutorTurns = 0;
        deepSeekCard = DogeeLore.cardFor(topic);
        deepSeekScrollAt = 0;
        stopListening();
        if (deepSeek != null) {
            deepSeek.resetContext();
        }
        hideTutorChoices();
        if (tvDeepSeekOutput != null) {
            tvDeepSeekOutput.setText(text);
            tvDeepSeekOutput.setVisibility(View.VISIBLE);
        }
        if (shiba != null) {
            shiba.setSpeaking(false);
            shiba.setSpeech(shortLine(text));
        }
        lastDeepSeekAnswer = text;
        lastDogeeLine = shortLine(text);
        updateDogeeHome();
        setDeepSeekStatus("From Dogee's local notes · ask a follow-up", false);
        maybeSpeak(text);
        scrollDeepSeekToBottom();
    }

    /** A key or seed can still be echoed by a small model, so ask before sending it. */
    private void confirmSecretInput(final String input) {
        new AlertDialog.Builder(this)
                .setTitle("That looks private")
                .setMessage("This looks like a private key, seed phrase or full address. Dogee "
                        + "runs on this phone, but a generated answer may repeat it. Remove it "
                        + "before asking?")
                .setPositiveButton("Edit", null)
                .setNegativeButton("Send anyway", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        runDeepSeekNow(input);
                    }
                })
                .show();
    }

    private void runDeepSeek() {
        if (deepSeekBusy) {
            return;
        }
        String input = etDeepSeekPrompt.getText().toString();
        if (input.trim().length() == 0) {
            setDeepSeekStatus("Enter a request or paste code first.", true);
            return;
        }
        if (DogeeGuard.looksLikeSecret(input)) {
            confirmSecretInput(input);
            return;
        }
        runDeepSeekNow(input);
    }

    private void runDeepSeekNow(String input) {
        if (deepSeekBusy) {
            return;
        }
        deepSeekLastInput = input;
        // Fixed facts belong to Ask mode and tutor chat; Explain/Fix/Tests/Review are code
        // tools and must receive the typed code untouched.
        if (deepSeekMode == 0 || deepSeekTutor) {
            String local = localAnswer(input);
            if (local != null) {
                showLocalAnswer(local, DogeeLore.route(input));
                return;
            }
        }
        if (deepSeekTutor) {
            String topic = DogeeLore.route(input);
            if (!"general".equals(topic)) {
                deepSeekCard = DogeeLore.cardFor(topic);
            }
        }
        deepSeekAsked = DogeeSpeech.looksLikeQuestion(input);
        DeepSeekEngine engine = deepSeek;
        boolean newChat = engine == null || engine.turnCount() == 0;
        startDeepSeek(deepSeekPromptFor(input), deepSeekMode == DEEPSEEK_COMPLETE, newChat, "");
    }

    private void continueDeepSeek() {
        if (deepSeekBusy) {
            return;
        }
        DeepSeekEngine engine = deepSeek;
        if (engine == null || engine.turnCount() == 0) {
            setDeepSeekStatus("Generate an answer first, then continue it.", true);
            return;
        }
        CharSequence shown = tvDeepSeekOutput.getText();
        String existing = shown == null || "(no output)".contentEquals(shown) ? "" : shown.toString();
        startDeepSeek("Continue exactly where the previous answer stopped. Do not repeat code"
                + " that is already written.", false, false, existing);
    }

    private void startDeepSeek(final String prompt, final boolean fim, final boolean reset,
                               final String existing) {
        final DeepSeekEngine engine = deepSeek;
        if (engine == null) {
            setDeepSeekStatus("The model is not available in this build.", true);
            return;
        }
        // A tutor chat keeps at most six turns in the KV cache. The compact card, not the
        // transcript, carries the lesson state after that, so a phone never grows a huge context.
        final boolean trimTutor = deepSeekTutor && deepSeekTutorTurns >= 6;
        if (trimTutor) {
            deepSeekTutorTurns = 0;
        }
        final boolean contextReset = reset || trimTutor;
        final String effectivePrompt = trimTutor
                ? "The earlier lesson turns were trimmed to keep the lesson focused. Continue "
                + "from the facts card and the learner's latest message.\n\n" + prompt
                : prompt;
        String prior = existing;
        if (trimTutor && (prior == null || prior.length() == 0)) {
            CharSequence shown = tvDeepSeekOutput.getText();
            prior = shown == null || "(no output)".contentEquals(shown) ? "" : shown.toString();
        }
        final String startText = prior;
        if (engine.isGenerating()) {
            // A run started before a rotation is still finishing on the shared engine.
            btnDeepSeekStop.setVisibility(View.VISIBLE);
            btnDeepSeekStop.setEnabled(true);
            setDeepSeekStatus("The model is still writing the previous answer. Tap Stop to end it.",
                    true);
            return;
        }

        final int maxTokens = deepSeekLong ? DEEPSEEK_TOKENS_LONG : DEEPSEEK_TOKENS;
        deepSeekBusy = true;
        deepSeekCancel = false;
        deepSeekStopped = false;
        if (dogeeVoice != null) {
            dogeeVoice.stop();
        }
        deepSeekScrollAt = 0;
        btnDeepSeekRun.setEnabled(false);
        etDeepSeekPrompt.setEnabled(false);
        btnDeepSeekNewChat.setEnabled(false);
        btnDeepSeekContinue.setEnabled(false);
        btnDeepSeekStop.setEnabled(true);
        btnDeepSeekStop.setVisibility(View.VISIBLE);
        if (reset) {
            tvDeepSeekOutput.setText("");
        }
        tvDeepSeekOutput.setVisibility(View.VISIBLE);
        setDeepSeekStatus("Preparing the model…", false);
        stopListening();
        hideTutorChoices();
        if (shiba != null) {
            shiba.setSpeaking(true);
            shiba.setSpeech(DogeePersona.thinking(dogeeStyle));
        }

        io.execute(new Runnable() {
            public void run() {
                final StringBuilder text = new StringBuilder(startText);
                final long[] painted = {0L};
                try {
                    final File model = ensureDeepSeekModel();
                    if (deepSeekCancel) {
                        finishDeepSeekLater(startText, false);
                        return;
                    }
                    if (!engine.isLoaded()) {
                        postDeepSeekStatus("Loading the 834 MB model…", false);
                    }
                    engine.load(model.getAbsolutePath(),
                            Math.min(4, Runtime.getRuntime().availableProcessors()));
                    if (deepSeekCancel) {
                        finishDeepSeekLater(startText, false);
                        return;
                    }
                    postDeepSeekStatus(trimTutor
                            ? "Continuing with a trimmed lesson context…"
                            : reset ? "Generating… tap Stop to end it early."
                            : "Continuing… tap Stop to end it early.", false);
                    final DeepSeekEngine.TokenSink sink = new DeepSeekEngine.TokenSink() {
                        public boolean onToken(String piece) {
                            if (deepSeekCancel) {
                                return false;
                            }
                            text.append(piece);
                            long now = SystemClock.uptimeMillis();
                            if (now - painted[0] < 120) {
                                return true;
                            }
                            painted[0] = now;
                            final String snapshot = text.toString();
                            ui.post(new Runnable() {
                                public void run() {
                                    showDeepSeekText(snapshot);
                                }
                            });
                            return true;
                        }
                    };
                    final boolean complete = fim
                            ? engine.fim(effectivePrompt, maxTokens, contextReset, sink)
                            : engine.generate(effectivePrompt, maxTokens, contextReset, sink);
                    final String result = text.toString();
                    ui.post(new Runnable() {
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                finishDeepSeek(result, complete);
                            }
                        }
                    });
                } catch (final Throwable e) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                finishDeepSeekError(e);
                            }
                        }
                    });
                }
            }
        });
    }

    /** Ends the run on the UI thread after a stop that arrived before generation started. */
    private void finishDeepSeekLater(final String text, final boolean complete) {
        ui.post(new Runnable() {
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    finishDeepSeek(text, complete);
                }
            }
        });
    }

    private void showDeepSeekText(String text) {
        if (isFinishing() || isDestroyed() || tvDeepSeekOutput == null) {
            return;
        }
        tvDeepSeekOutput.setVisibility(View.VISIBLE);
        tvDeepSeekOutput.setText(text);
        if (shiba != null) {
            shiba.setSpeech(text);
        }
        scrollDeepSeekToBottom();
    }

    private void scrollDeepSeekToBottom() {
        View page = findViewById(R.id.pageDeepSeek);
        if (!(page instanceof ScrollView)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - deepSeekScrollAt < 250) {
            return;
        }
        deepSeekScrollAt = now;
        ((ScrollView) page).fullScroll(View.FOCUS_DOWN);
    }

    private void finishDeepSeek(String text, boolean complete) {
        text = DogeeGuard.correct(text, deepSeekLastInput, dogeeName);
        if (deepSeekTutor) {
            deepSeekTutorTurns++;
        }
        deepSeekBusy = false;
        deepSeekCancel = false;
        DeepSeekEngine engine = deepSeek;
        int turns = engine == null ? 0 : engine.turnCount();
        btnDeepSeekRun.setEnabled(true);
        etDeepSeekPrompt.setEnabled(true);
        btnDeepSeekNewChat.setEnabled(true);
        btnDeepSeekContinue.setEnabled(true);
        btnDeepSeekStop.setVisibility(View.GONE);
        tvDeepSeekOutput.setText(text.length() == 0 ? "(no output)" : text);
        tvDeepSeekOutput.setVisibility(View.VISIBLE);
        setDeepSeekStatus((complete ? "Done" : "Stopped") + " · turn " + turns
                + " · context kept, so Continue builds on it.", false);
        if (shiba != null) {
            shiba.setSpeaking(false);
            shiba.setSpeech(text.length() == 0 ? getString(R.string.shiba_greeting) : text);
        }
        lastDeepSeekAnswer = text;
        lastDogeeLine = text.length() == 0
                ? DogeePersona.greeting(dogeeStyle, dogeeName) : shortLine(text);
        updateDogeeHome();
        if (deepSeekTutor) {
            showTutorChoices();
        } else {
            hideTutorChoices();
        }
        maybeSpeak(text);
        deepSeekScrollAt = 0;
        scrollDeepSeekToBottom();
    }

    private void finishDeepSeekError(Throwable error) {
        deepSeekBusy = false;
        deepSeekCancel = false;
        btnDeepSeekRun.setEnabled(true);
        etDeepSeekPrompt.setEnabled(true);
        btnDeepSeekNewChat.setEnabled(true);
        btnDeepSeekContinue.setEnabled(true);
        btnDeepSeekStop.setVisibility(View.GONE);
        // A failed run can leave half an instruction in the context; start the next one clean.
        if (deepSeek != null && !deepSeek.isGenerating()) {
            deepSeek.resetContext();
        }
        String text = error.getMessage();
        if (text == null || text.length() == 0) {
            text = error.getClass().getSimpleName();
        }
        if (shiba != null) {
            shiba.setSpeaking(false);
            shiba.setSpeech(text);
        }
        if (voiceOn && dogeeVoice != null) {
            dogeeVoice.speak(DogeeSpeech.speakable(text));
        }
        hideTutorChoices();
        setDeepSeekStatus(text, true);
    }

    private void postDeepSeekStatus(final String text, final boolean error) {
        ui.post(new Runnable() {
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    setDeepSeekStatus(text, error);
                }
            }
        });
    }

    private void setDeepSeekStatus(String text, boolean error) {
        if (tvDeepSeekStatus == null) {
            return;
        }
        tvDeepSeekStatus.setText(text);
        tvDeepSeekStatus.setTextColor(getResources().getColor(error ? R.color.danger : R.color.muted));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // The engine is shared by every instance of this activity. Releasing here never frees it
        // out from under a generation: a run still in flight keeps it alive until it returns.
        DeepSeekEngine.release(deepSeek);
        deepSeek = null;
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (dogeeVoice != null) {
            dogeeVoice.release();
            dogeeVoice = null;
        }
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            Api33.unregister(this, backCallback);
            backCallback = null;
        }
        if (glowAnim != null) {
            glowAnim.cancel();
            glowAnim = null;
        }
        io.shutdownNow();
    }
}
