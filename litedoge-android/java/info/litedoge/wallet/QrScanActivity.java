package info.litedoge.wallet;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Camera QR scanner for the wallet. Returns the raw decoded text in {@link #EXTRA_RESULT}; the
 * caller decides whether it is a bare address, a LiteDoge payment request or another chain.
 *
 * <p>Uses the platform camera + ZXing core, so it works without Google Play services and without
 * adding AndroidX. The camera is optional in the manifest: a device without one can still receive
 * and send by typing or pasting an address.
 */
public final class QrScanActivity extends Activity {

    public static final String EXTRA_RESULT = "info.litedoge.wallet.QR_RESULT";

    private static final int REQ_CAMERA = 731;
    private static final int REQ_IMAGE = 732;

    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final AtomicBoolean decoding = new AtomicBoolean(false);
    private final MultiFormatReader reader = new MultiFormatReader();

    private SurfaceView surfaceView;
    private SurfaceHolder holder;
    private Camera camera;
    private boolean surfaceReady;
    private boolean cameraAllowed;
    private volatile boolean finished;
    private int previewWidth;
    private int previewHeight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF07060A);
        getWindow().setNavigationBarColor(0xFF07060A);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        surfaceView = new SurfaceView(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder = surfaceView.getHolder();
        holder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder h) {
                surfaceReady = true;
                if (cameraAllowed) {
                    openCamera();
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
                // The preview size is chosen in openCamera; a size change is not needed.
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder h) {
                surfaceReady = false;
                closeCamera();
            }
        });

        root.addView(new ScannerOverlay(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(buildTopCopy(), topParams());
        root.addView(buildBottomCopy(), bottomParams());

        setContentView(root);
        applyInsets(root);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        } else {
            cameraAllowed = true;
        }
    }

    private View buildTopCopy() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(22);
        box.setPadding(pad, dp(20), pad, dp(12));

        TextView kicker = new TextView(this);
        kicker.setText("SCAN TO PAY");
        kicker.setTextColor(0xFFC08A17);
        kicker.setTextSize(11);
        kicker.setLetterSpacing(0.18f);
        kicker.setShadowLayer(dp(5), 0, dp(1), 0xCC000000);
        box.addView(kicker);

        TextView title = new TextView(this);
        title.setText("Scan a LiteDoge QR");
        title.setTextColor(0xFFFFF7E6);
        title.setTextSize(28);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setShadowLayer(dp(6), 0, dp(2), 0xCC000000);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Point at the merchant invoice. The address and amount are filled in for you.");
        sub.setTextColor(0xFFA99C84);
        sub.setTextSize(13);
        sub.setLineSpacing(dp(3), 1f);
        sub.setShadowLayer(dp(5), 0, dp(1), 0xCC000000);
        box.addView(sub);
        return box;
    }

    private View buildBottomCopy() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(22);
        box.setPadding(pad, dp(10), pad, dp(22));

        TextView hint = new TextView(this);
        hint.setText("Nothing leaves the phone. The scanner only reads the QR.");
        hint.setTextColor(0xFFA99C84);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(dp(5), 0, dp(1), 0xCC000000);
        box.addView(hint);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(12);

        Button choose = actionButton("Choose image");
        Button cancel = actionButton("Cancel");
        choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickImage();
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams chooseLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chooseLp.rightMargin = dp(6);
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelLp.leftMargin = dp(6);
        actions.addView(choose, chooseLp);
        actions.addView(cancel, cancelLp);
        box.addView(actions, rowLp);
        return box;
    }

    private FrameLayout.LayoutParams topParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP;
        return lp;
    }

    private FrameLayout.LayoutParams bottomParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        return lp;
    }

    private Button actionButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(0xFFF7C948);
        button.setTextSize(14);
        button.setMinHeight(dp(50));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x14F7C948);
        background.setStroke(dp(1), 0x66F7C948);
        background.setCornerRadius(dp(16));
        button.setBackground(background);
        return button;
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No image picker available.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMAGE || resultCode != RESULT_OK || data == null) {
            Log.d("QrScan", "image picker returned code=" + resultCode);
            return;
        }
        final Uri uri = data.getData();
        if (uri == null) {
            Log.d("QrScan", "image picker returned no URI");
            return;
        }
        Log.d("QrScan", "image picked: " + uri);
        Toast.makeText(this, "Reading QR…", Toast.LENGTH_SHORT).show();
        submit(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = null;
                try {
                    bitmap = decodeInvoiceImage(uri);
                    if (bitmap == null) {
                        Log.d("QrScan", "image decode returned null bitmap");
                        showImageError("That image could not be opened.");
                        return;
                    }
                    int width = bitmap.getWidth();
                    int height = bitmap.getHeight();
                    Log.d("QrScan", "image decoded " + width + "x" + height);
                    int[] pixels = new int[width * height];
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
                    String text = decodeSource(new RGBLuminanceSource(width, height, pixels));
                    Log.d("QrScan", "image QR result: " + text);
                    if (text != null) {
                        onFound(text);
                    } else {
                        showImageError("No QR code found in that image.");
                    }
                } catch (Exception e) {
                    Log.e("QrScan", "image QR decode failed", e);
                    showImageError("That image could not be read.");
                } finally {
                    if (bitmap != null) {
                        bitmap.recycle();
                    }
                }
            }
        });
    }

    /**
     * Decodes an invoice image at a manageable size. A modern phone photo can be 12–48 MP; decoding
     * it at full resolution just to find a QR risks an OOM on a low-memory device.
     */
    private Bitmap decodeInvoiceImage(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            if (in != null) {
                in.close();
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 2400) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        in = getContentResolver().openInputStream(uri);
        try {
            return BitmapFactory.decodeStream(in, null, options);
        } finally {
            if (in != null) {
                in.close();
            }
        }
    }

    private void showImageError(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!finished) {
                    Toast.makeText(QrScanActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void applyInsets(final View root) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        root.requestApplyInsets();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_CAMERA) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            cameraAllowed = true;
            if (surfaceReady) {
                openCamera();
            }
        } else {
            Toast.makeText(this, "Camera permission was denied. You can still choose a QR image.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void openCamera() {
        if (camera != null || !surfaceReady || !cameraAllowed || finished) {
            return;
        }
        try {
            int cameraId = backCameraId();
            camera = Camera.open(cameraId);
            Camera.Parameters params = camera.getParameters();
            Camera.Size size = choosePreviewSize(params.getSupportedPreviewSizes());
            if (size != null) {
                params.setPreviewSize(size.width, size.height);
                previewWidth = size.width;
                previewHeight = size.height;
            }
            params.setPreviewFormat(android.graphics.ImageFormat.NV21);
            List<String> focusModes = params.getSupportedFocusModes();
            if (focusModes != null) {
                if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
            }
            camera.setParameters(params);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(holder);
            camera.setPreviewCallback(new Camera.PreviewCallback() {
                @Override
                public void onPreviewFrame(byte[] data, Camera source) {
                    if (data == null || foundOrBusy()) {
                        return;
                    }
                    final byte[] frame = data.clone();
                    final int width = previewWidth;
                    final int height = previewHeight;
                    submit(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                String text = decodeFrame(frame, width, height);
                                if (text != null) {
                                    onFound(text);
                                }
                            } finally {
                                decoding.set(false);
                            }
                        }
                    });
                }
            });
            camera.startPreview();
        } catch (Exception e) {
            closeCamera();
            Toast.makeText(this, "Camera unavailable. Choose a QR image or paste the address.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private boolean foundOrBusy() {
        return finished || !decoding.compareAndSet(false, true);
    }

    /** Queues decoder work without crashing if the activity is already shutting down. */
    private void submit(Runnable task) {
        try {
            decoder.execute(task);
        } catch (RuntimeException e) {
            decoding.set(false);
        }
    }

    private String decodeFrame(byte[] frame, int width, int height) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        try {
            return decodeSource(new PlanarYUVLuminanceSource(
                    frame, width, height, 0, 0, width, height, false));
        } catch (Exception ignored) {
            // A malformed frame is not fatal; the next preview frame can still decode.
            return null;
        }
    }

    private String decodeSource(LuminanceSource source) {
        // The sensor is usually landscape while the phone is portrait. Try the frame at every
        // quarter turn so a correctly displayed QR does not depend on sensor mount.
        for (int i = 0; i < 4; i++) {
            try {
                BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
                Result result = reader.decodeWithState(bitmap);
                if (result != null && result.getText() != null
                        && result.getText().length() > 0) {
                    return result.getText();
                }
            } catch (NotFoundException ignored) {
                // Try the next rotation.
            } catch (Exception ignored) {
                // A frame or image that cannot be decoded should not stop the scan.
            } finally {
                reader.reset();
            }
            source = source.rotateCounterClockwise();
        }
        return null;
    }

    private void onFound(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (finished) {
                    return;
                }
                finished = true;
                closeCamera();
                Intent result = new Intent();
                result.putExtra(EXTRA_RESULT, text);
                setResult(RESULT_OK, result);
                finish();
            }
        });
    }

    private static int backCameraId() {
        Camera.CameraInfo info = new Camera.CameraInfo();
        int count = Camera.getNumberOfCameras();
        for (int i = 0; i < count; i++) {
            Camera.getCameraInfo(i, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                return i;
            }
        }
        return 0;
    }

    private static Camera.Size choosePreviewSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) {
            return null;
        }
        Camera.Size best = null;
        for (Camera.Size size : sizes) {
            if (size.width <= 1280 && size.height <= 960) {
                if (best == null || (long) size.width * size.height
                        > (long) best.width * best.height) {
                    best = size;
                }
            }
        }
        return best == null ? sizes.get(0) : best;
    }

    private void closeCamera() {
        Camera old = camera;
        camera = null;
        if (old != null) {
            try {
                old.setPreviewCallback(null);
                old.stopPreview();
            } catch (Exception ignored) {
                // Camera may already be in a failed state.
            }
            try {
                old.release();
            } catch (Exception ignored) {
                // Nothing else to release.
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!cameraAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraAllowed = true;
        }
        if (cameraAllowed && surfaceReady && camera == null) {
            openCamera();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        closeCamera();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        finished = true;
        closeCamera();
        decoder.shutdownNow();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Dims everything except the scan square and draws gold corner brackets. */
    private final class ScannerOverlay extends View {

        private final Paint scrim = new Paint();
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bracket = new Paint(Paint.ANTI_ALIAS_FLAG);

        ScannerOverlay() {
            super(QrScanActivity.this);
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float size = Math.min(w * 0.74f, dp(300));
            float left = (w - size) / 2f;
            float top = h * 0.27f;
            float right = left + size;
            float bottom = top + size;

            scrim.setColor(0xB8000000);
            canvas.drawRect(0, 0, w, top, scrim);
            canvas.drawRect(0, bottom, w, h, scrim);
            canvas.drawRect(0, top, left, bottom, scrim);
            canvas.drawRect(right, top, w, bottom, scrim);

            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(dp(1.5f));
            border.setColor(0x88F7C948);
            RectF box = new RectF(left, top, right, bottom);
            canvas.drawRoundRect(box, dp(18), dp(18), border);

            bracket.setStyle(Paint.Style.STROKE);
            bracket.setStrokeWidth(dp(5));
            bracket.setStrokeCap(Paint.Cap.ROUND);
            bracket.setColor(0xFFF7C948);
            float arm = dp(30);
            // Top-left
            canvas.drawLine(left, top + dp(20), left, top + dp(4), bracket);
            canvas.drawLine(left, top + dp(4), left + dp(20), top, bracket);
            // Top-right
            canvas.drawLine(right - dp(20), top, right - dp(4), top, bracket);
            canvas.drawLine(right - dp(4), top, right, top + dp(20), bracket);
            // Bottom-left
            canvas.drawLine(left, bottom - dp(20), left, bottom - dp(4), bracket);
            canvas.drawLine(left, bottom - dp(4), left + dp(20), bottom, bracket);
            // Bottom-right
            canvas.drawLine(right - dp(20), bottom, right - dp(4), bottom, bracket);
            canvas.drawLine(right - dp(4), bottom, right, bottom - dp(20), bracket);

            border.setStrokeWidth(dp(1));
            border.setColor(0x66F7C948);
            canvas.drawLine(left + dp(20), (top + bottom) / 2f,
                    right - dp(20), (top + bottom) / 2f, border);
        }
    }
}
