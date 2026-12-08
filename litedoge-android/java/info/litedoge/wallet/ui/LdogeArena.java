package info.litedoge.wallet.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import info.litedoge.wallet.R;

/**
 * The LiteDoge table-room look shared by every canvas-drawn game: the wallet's warm black
 * background, a brass-railed emerald table, a quiet coin-ring watermark and one brand line at
 * the foot of the screen. Keeping it here is what makes the table games read as one app.
 */
public final class LdogeArena {

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int GOLD_LIGHT = 0xFFFFE79A;

    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF rect = new RectF();
    private static Bitmap coin;

    private LdogeArena() {
    }

    /** The wallet's warm black, with the gold glow the rest of the app has above the fold. */
    public static void background(Canvas canvas, float w, float h) {
        fill.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A0806, 0xFF1A1006, 0xFF07060A},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, fill);
        fill.setShader(new RadialGradient(w * 0.5f, h * 0.015f, w * 1.15f,
                new int[]{0x30C08A17, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
    }

    /**
     * An espresso rail around deep emerald felt, a gold pinstripe and the coin ring sitting
     * faintly under the cards. The same shape is used by every card table and by the poker room.
     */
    public static void table(Canvas canvas, float l, float t, float r, float b) {
        float rad = Math.min(r - l, b - t) * 0.11f;
        rect.set(l, t, r, b);
        fill.setShader(new LinearGradient(0, t, 0, b,
                new int[]{0xFF523A1A, 0xFF33220F, 0xFF1C1207},
                new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, rad, rad, fill);
        fill.setShader(null);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(1.6f);
        fill.setColor(0x66FFE79A);
        canvas.drawRoundRect(rect, rad, rad, fill);
        fill.setStyle(Paint.Style.FILL);

        float inset = Math.max(7f, (r - l) * 0.013f);
        float innerRad = Math.max(4f, rad - inset * 0.5f);
        rect.set(l + inset, t + inset, r - inset, b - inset);
        fill.setShader(new LinearGradient(0, t, 0, b,
                new int[]{0xFF10503A, 0xFF0B3A2A, 0xFF072A1E},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, innerRad, innerRad, fill);
        fill.setShader(new RadialGradient((l + r) / 2f, t + (b - t) * 0.24f,
                (r - l) * 0.62f, new int[]{0x22FFE79A, 0x00000000},
                null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, innerRad, innerRad, fill);
        fill.setShader(null);

        watermark(canvas, (l + r) / 2f, (t + b) / 2f,
                Math.min(r - l, b - t) * 0.60f, 40);

        rect.set(l + inset * 2.1f, t + inset * 2.1f, r - inset * 2.1f, b - inset * 2.1f);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(1.2f);
        fill.setColor(0x2EF7C948);
        canvas.drawRoundRect(rect, Math.max(4f, innerRad - inset), Math.max(4f, innerRad - inset),
                fill);
        fill.setStyle(Paint.Style.FILL);
    }

    /**
     * An embossed coin ring in the felt: two hairlines, eight rivets and a small Ð. It carries
     * the brand without fighting the cards for attention the way a pasted logo would.
     */
    public static void watermark(Canvas canvas, float cx, float cy, float size, int alpha) {
        float r = size / 2f;
        int a = Math.max(0, Math.min(255, alpha));
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(Math.max(1.2f, size * 0.0035f));
        fill.setColor(GOLD);
        fill.setAlpha(a);
        canvas.drawCircle(cx, cy, r, fill);
        fill.setStrokeWidth(Math.max(1f, size * 0.0018f));
        fill.setColor(GOLD_DARK);
        fill.setAlpha(Math.round(a * 0.62f));
        canvas.drawCircle(cx, cy, r * 0.90f, fill);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(GOLD_LIGHT);
        fill.setAlpha(Math.round(a * 0.85f));
        float dot = Math.max(1.2f, size * 0.005f);
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4.0;
            canvas.drawCircle(cx + (float) Math.cos(angle) * r,
                    cy + (float) Math.sin(angle) * r, dot, fill);
        }
        label.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        label.setFakeBoldText(false);
        label.setTextSize(size * 0.10f);
        label.setTextAlign(Paint.Align.CENTER);
        label.setLetterSpacing(0f);
        label.setColor(GOLD);
        label.setAlpha(Math.round(a * 0.75f));
        canvas.drawText("Ð", cx, cy + size * 0.035f, label);
        label.setTextAlign(Paint.Align.LEFT);
        label.setAlpha(255);
        fill.setAlpha(255);
    }

    /** Draw the app's shibe coin mark at a chosen alpha. */
    private static void coinMark(Canvas canvas, Context context, float cx, float cy, float size,
                                 int alpha) {
        Bitmap art = coin(context);
        if (art == null) {
            return;
        }
        float half = size / 2f;
        rect.set(cx - half, cy - half, cx + half, cy + half);
        fill.setAlpha(Math.max(0, Math.min(255, alpha)));
        canvas.drawBitmap(art, null, rect, fill);
        fill.setAlpha(255);
    }

    /**
     * Puts the coin before a screen title and returns the x the title should start at, so every
     * table carries the same masthead as the wallet and the card room.
     */
    public static float titleMark(Canvas canvas, Context context, float x, float baseline,
                                  float titleSize) {
        float d = titleSize * 0.84f;
        coinMark(canvas, context, x + d / 2f, baseline - titleSize * 0.40f, d, 242);
        return x + d + titleSize * 0.28f;
    }

    /** One quiet brand line at the foot of every table. */
    public static void brandFooter(Canvas canvas, float w, float h) {
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setFakeBoldText(false);
        label.setTextSize(w * 0.0175f);
        label.setLetterSpacing(0.22f);
        label.setTextAlign(Paint.Align.CENTER);
        label.setColor(0x88C08A17);
        canvas.drawText("LITEDOGE \u00b7 SHIBE ARCADE", w / 2f, h * 0.972f, label);
        label.setTextAlign(Paint.Align.LEFT);
        label.setLetterSpacing(0f);
    }

    private static synchronized Bitmap coin(Context context) {
        if (coin == null && context != null) {
            try {
                coin = BitmapFactory.decodeResource(context.getResources(), R.mipmap.ic_launcher);
            } catch (RuntimeException ignored) {
                coin = null;
            }
        }
        return coin;
    }
}
