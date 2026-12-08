package info.litedoge.wallet.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import info.litedoge.wallet.R;

/**
 * Draws the images that leave the app when the user shares. Every card is 1080x1350 (4:5), which
 * Instagram, Facebook, X, WhatsApp, Telegram, Discord and the rest of the share sheet accept
 * without cropping, and is rendered at full resolution so a post stays sharp.
 *
 * <p>Nothing here reads a private key: cards carry only the public address or a transaction id.
 */
public final class ShareCard {

    public static final int WIDTH = 1080;
    public static final int HEIGHT = 1350;

    private static final int BG = 0xFF07060A;
    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_LIGHT = 0xFFFFE79A;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final String DISCORD = "discord.gg/TRrX4fGsp7";

    private static final Typeface DISPLAY = Typeface.create("sans-serif-black", Typeface.BOLD);
    private static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MONO = Typeface.MONOSPACE;

    private ShareCard() {
    }

    /** "My address" card: a large QR over the address in readable monospace. */
    public static Bitmap address(Context context, String address, String title, String subtitle) {
        if (address == null) {
            address = "";
        }
        if (title == null) {
            title = "LiteDoge";
        }
        Bitmap bitmap = newCard(context, subtitle, pill(title));
        Canvas canvas = new Canvas(bitmap);

        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        panel.setColor(0x33000000);
        canvas.drawRoundRect(new RectF(104, 270, 992, 1014), 42, 42, panel);
        panel.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(new RectF(96, 262, 984, 1006), 42, 42, panel);

        Bitmap qr = qr(address, 600);
        if (qr != null) {
            canvas.drawBitmap(qr, null, new RectF(240, 314, 840, 914), new Paint(Paint.FILTER_BITMAP_FLAG));
        }

        Paint label = text(0xFF78652F, 27, SANS);
        label.setTextAlign(Paint.Align.CENTER);
        label.setLetterSpacing(0.18f);
        label.setFakeBoldText(true);
        canvas.drawText("SCAN TO SEND", WIDTH / 2f, 978, label);

        Paint kicker = text(GOLD_DARK, 23, SANS);
        kicker.setTextAlign(Paint.Align.CENTER);
        kicker.setLetterSpacing(0.16f);
        kicker.setFakeBoldText(true);
        canvas.drawText("MY " + title.toUpperCase(Locale.US) + " ADDRESS", WIDTH / 2f, 1070, kicker);

        Paint value = text(TEXT, 34, MONO);
        value.setTextAlign(Paint.Align.CENTER);
        shrink(value, address, 872, 34, 22);
        canvas.drawText(address, WIDTH / 2f, 1124, value);
        return bitmap;
    }

    /** Receipt for a broadcast payment: amount, recipient, fee and the transaction id. */
    public static Bitmap receipt(Context context, String symbol, String amount, String fee,
                                 String to, String txid) {
        if (symbol == null) {
            symbol = "";
        }
        if (amount == null) {
            amount = "";
        }
        if (fee == null) {
            fee = "";
        }
        if (to == null) {
            to = "";
        }
        if (txid == null) {
            txid = "";
        }
        Bitmap bitmap = newCard(context, symbol + " payment receipt", "PAYMENT SENT");
        Canvas canvas = new Canvas(bitmap);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f);
        ring.setColor(0x66F7C948);
        canvas.drawCircle(WIDTH / 2f, 324, 82, ring);

        Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        disc.setColor(GOLD);
        canvas.drawCircle(WIDTH / 2f, 324, 64, disc);

        Paint check = new Paint(Paint.ANTI_ALIAS_FLAG);
        check.setStyle(Paint.Style.STROKE);
        check.setStrokeWidth(13);
        check.setStrokeCap(Paint.Cap.ROUND);
        check.setStrokeJoin(Paint.Join.ROUND);
        check.setColor(INK);
        Path tick = new Path();
        tick.moveTo(506, 325);
        tick.lineTo(532, 351);
        tick.lineTo(577, 298);
        canvas.drawPath(tick, check);

        Paint kicker = text(GOLD_DARK, 27, SANS);
        kicker.setTextAlign(Paint.Align.CENTER);
        kicker.setLetterSpacing(0.18f);
        kicker.setFakeBoldText(true);
        canvas.drawText("SENT", WIDTH / 2f, 458, kicker);

        String total = amount + " " + symbol;
        Paint big = text(GOLD, 82, DISPLAY);
        big.setTextAlign(Paint.Align.CENTER);
        shrink(big, total, 872, 82, 40);
        canvas.drawText(total, WIDTH / 2f, 560, big);

        divider(canvas, 608);

        centeredLine(canvas, "TO", 668, GOLD_DARK, 22, 0.16f, true);
        Paint address = text(TEXT, 28, MONO);
        address.setTextAlign(Paint.Align.CENTER);
        shrink(address, to, 872, 28, 18);
        canvas.drawText(to, WIDTH / 2f, 714, address);

        centeredLine(canvas, "NETWORK FEE", 780, GOLD_DARK, 22, 0.16f, true);
        Paint feePaint = text(TEXT, 28, MONO);
        feePaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(fee + " " + symbol, WIDTH / 2f, 824, feePaint);

        centeredLine(canvas, "TRANSACTION ID", 890, GOLD_DARK, 22, 0.16f, true);
        Paint id = text(MUTED, 25, MONO);
        id.setTextAlign(Paint.Align.CENTER);
        int half = (txid.length() + 1) / 2;
        canvas.drawText(txid.substring(0, half), WIDTH / 2f, 932, id);
        if (half < txid.length()) {
            canvas.drawText(txid.substring(half), WIDTH / 2f, 966, id);
        }

        Paint note = text(MUTED, 25, SANS);
        note.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Signed on the phone. Confirms over the next blocks.", WIDTH / 2f, 1050, note);
        return bitmap;
    }

    /** Invite card: a short pitch plus a Discord QR that works from any social app. */
    public static Bitmap invite(Context context) {
        Bitmap bitmap = newCard(context, "LDOGE · BTC · DOGE · ARCADE", "SELF-CUSTODY");
        Canvas canvas = new Canvas(bitmap);

        Paint headline = text(GOLD_LIGHT, 84, DISPLAY);
        canvas.drawText("Your keys.", 96, 320, headline);
        canvas.drawText("Your LiteDoge.", 96, 408, headline);

        Paint sub = text(TEXT, 30, SANS);
        drawWrapped(canvas, "A self-custody LDOGE wallet with native BTC and DOGE, the Shibe "
                + "Arcade and chess you can play with anyone, anywhere.", 96, 480, 880, 42, sub);

        String[] bullets = {
                "Keys sealed in the Android keystore",
                "Real LiteDoge, signed on the phone",
                "Native BTC & DOGE, testnet first",
                "Shibe Arcade, card room and chess"
        };
        Paint dot = text(GOLD, 26, SANS);
        Paint bullet = text(TEXT, 29, SANS);
        int y = 612;
        for (String line : bullets) {
            canvas.drawText("●", 96, y, dot);
            canvas.drawText(line, 132, y, bullet);
            y += 52;
        }

        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        panel.setColor(0x33000000);
        canvas.drawRoundRect(new RectF(104, 832, 992, 1132), 38, 38, panel);
        panel.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(new RectF(96, 824, 984, 1124), 38, 38, panel);

        Bitmap qr = qr("https://" + DISCORD, 220);
        if (qr != null) {
            canvas.drawBitmap(qr, null, new RectF(430, 852, 650, 1072),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        Paint join = text(0xFF78652F, 23, SANS);
        join.setTextAlign(Paint.Align.CENTER);
        join.setLetterSpacing(0.16f);
        join.setFakeBoldText(true);
        canvas.drawText("SCAN TO JOIN THE SHIBES", WIDTH / 2f, 1100, join);
        return bitmap;
    }

    // ------------------------------------------------------------------ common card

    private static Bitmap newCard(Context context, String subtitle, String pill) {
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        background.setShader(new LinearGradient(0, 0, WIDTH, HEIGHT,
                new int[]{0xFF0B0803, BG, 0xFF1A1206},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, WIDTH, HEIGHT, background);

        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(930, 120, 760,
                new int[]{0x33F7C948, 0x00F7C948}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(930, 120, 760, glow);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2.5f);
        border.setColor(0x55F7C948);
        canvas.drawRoundRect(new RectF(22, 22, WIDTH - 22, HEIGHT - 22), 46, 46, border);

        Bitmap icon = BitmapFactory.decodeResource(context.getResources(), R.mipmap.ic_launcher);
        if (icon != null) {
            canvas.drawBitmap(icon, null, new RectF(96, 92, 210, 206),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
        }

        Paint wordmark = text(GOLD, 66, DISPLAY);
        wordmark.setLetterSpacing(0.01f);
        canvas.drawText("LiteDoge", 236, 172, wordmark);

        Paint sub = text(GOLD_DARK, 24, SANS);
        sub.setLetterSpacing(0.12f);
        sub.setFakeBoldText(true);
        canvas.drawText(subtitle.toUpperCase(Locale.US), 238, 210, sub);

        Paint badge = text(GOLD, 21, SANS);
        badge.setLetterSpacing(0.1f);
        badge.setFakeBoldText(true);
        float textWidth = badge.measureText(pill);
        float left = WIDTH - 96 - Math.max(174, textWidth + 52);
        Paint badgeBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        badgeBg.setStyle(Paint.Style.STROKE);
        badgeBg.setStrokeWidth(1.5f);
        badgeBg.setColor(0x88C08A17);
        canvas.drawRoundRect(new RectF(left, 116, WIDTH - 96, 174), 29, 29, badgeBg);
        badge.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(pill, (left + WIDTH - 96) / 2f, 158, badge);

        divider(canvas, 1186);
        Paint footer = text(GOLD_LIGHT, 26, SANS);
        footer.setFakeBoldText(true);
        canvas.drawText("LiteDoge Wallet", 96, 1246, footer);
        Paint link = text(MUTED, 24, MONO);
        link.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(DISCORD, WIDTH - 96, 1246, link);
        return bitmap;
    }

    private static String pill(String title) {
        if (title == null) {
            return "SELF-CUSTODY";
        }
        String upper = title.toUpperCase(Locale.US);
        if (upper.length() == 0) {
            return "SELF-CUSTODY";
        }
        return upper.length() > 16 ? upper.substring(0, 16) : upper;
    }

    private static void divider(Canvas canvas, float y) {
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x2EF7C948);
        line.setStrokeWidth(1.5f);
        canvas.drawLine(96, y, WIDTH - 96, y, line);
    }

    private static void centeredLine(Canvas canvas, String value, float y, int color,
                                     float size, float spacing, boolean bold) {
        Paint paint = text(color, size, SANS);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setLetterSpacing(spacing);
        paint.setFakeBoldText(bold);
        canvas.drawText(value, WIDTH / 2f, y, paint);
    }

    private static Paint text(int color, float size, Typeface typeface) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(typeface);
        return paint;
    }

    private static void shrink(Paint paint, String value, float maxWidth,
                               float start, float minimum) {
        float size = start;
        while (size > minimum && paint.measureText(value) > maxWidth) {
            size -= 1f;
            paint.setTextSize(size);
        }
    }

    private static void drawWrapped(Canvas canvas, String value, float x, float firstBaseline,
                                    float maxWidth, float lineHeight, Paint paint) {
        List<String> lines = wrap(paint, value, maxWidth);
        float y = firstBaseline;
        for (String line : lines) {
            canvas.drawText(line, x, y, paint);
            y += lineHeight;
        }
    }

    private static List<String> wrap(Paint paint, String value, float maxWidth) {
        List<String> lines = new ArrayList<String>();
        String[] paragraphs = value.split("\n");
        for (String paragraph : paragraphs) {
            String line = "";
            String[] words = paragraph.split(" ");
            for (String word : words) {
                String candidate = line.length() == 0 ? word : line + " " + word;
                if (paint.measureText(candidate) <= maxWidth) {
                    line = candidate;
                    continue;
                }
                if (line.length() > 0) {
                    lines.add(line);
                }
                while (paint.measureText(word) > maxWidth) {
                    int fit = paint.breakText(word, true, maxWidth, null);
                    if (fit <= 0) {
                        break;
                    }
                    lines.add(word.substring(0, fit));
                    word = word.substring(fit);
                }
                line = word;
            }
            if (line.length() > 0) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static Bitmap qr(String value, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<EncodeHintType, Object>(
                    EncodeHintType.class);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE,
                    size, size, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                int offset = y * width;
                for (int x = 0; x < width; x++) {
                    pixels[offset + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            return null;
        }
    }
}
