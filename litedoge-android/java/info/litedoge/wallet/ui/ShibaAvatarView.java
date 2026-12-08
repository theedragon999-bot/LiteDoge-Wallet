package info.litedoge.wallet.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import info.litedoge.wallet.R;

/**
 * Dogee, the LiteDoge mascot, as the model's face.
 *
 * <p>The character is a rendered portrait of the logo's golden Shiba with its blue collar. Three
 * pre-rendered frames — idle, blinking and mid-word — share one framing, so the view can blink and
 * move the mouth while it talks without any 3D work at runtime. The real LiteDoge logo is drawn
 * over the collar tag by the view itself, which keeps the brand mark crisp at any size.
 */
public final class ShibaAvatarView extends View {

    private static final int GOLD = 0xFFF2C14E;
    private static final int GOLD_DARK = 0xFFB48728;
    private static final int CARD_STROKE = 0xFF3A2E18;
    private static final int SPEECH = 0xFFF7E9C8;
    private static final int BUBBLE = 0xE61B140B;

    /** Collar tag in the portrait, as a fraction of the image edge. */
    private static final float TAG_X = 0.504f;
    private static final float TAG_Y = 0.658f;
    private static final float TAG_R = 0.044f;

    private final Paint photoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint speechPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubble = new RectF();
    private final RectF photo = new RectF();
    private final RectF badge = new RectF();
    private final Path path = new Path();
    private final float density;

    private final Bitmap idleFrame;
    private final Bitmap blinkFrame;
    private final Bitmap talkFrame;
    private final Bitmap logo;

    private String speech = "";
    private boolean speaking;
    private boolean frameScheduled;

    private final Runnable nextFrame = new Runnable() {
        public void run() {
            frameScheduled = false;
            invalidate();
        }
    };

    public ShibaAvatarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        float textSize = 13f * getResources().getDisplayMetrics().scaledDensity;

        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        bubbleFill.setStyle(Paint.Style.FILL);
        bubbleFill.setColor(BUBBLE);
        bubbleBorder.setStyle(Paint.Style.STROKE);
        bubbleBorder.setStrokeWidth(1.4f * density);
        bubbleBorder.setColor(GOLD);

        speechPaint.setColor(SPEECH);
        speechPaint.setTextSize(textSize);

        idleFrame = BitmapFactory.decodeResource(getResources(), R.drawable.dogee_idle);
        blinkFrame = BitmapFactory.decodeResource(getResources(), R.drawable.dogee_blink);
        talkFrame = BitmapFactory.decodeResource(getResources(), R.drawable.dogee_talk);
        logo = BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher);
    }

    /** Text for the bubble. While speaking, pass the answer as it streams. */
    public void setSpeech(String text) {
        String next = text == null ? "" : text;
        if (!next.equals(speech)) {
            speech = next;
            invalidate();
        }
    }

    /** Opens and closes the mouth and speeds up the blink while the model is writing. */
    public void setSpeaking(boolean value) {
        if (speaking != value) {
            speaking = value;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec)
                : Math.round(340 * density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float bubbleHeight = Math.min(getHeight() * 0.30f, 96 * density);
        drawBubble(canvas, bubbleHeight);

        float area = getHeight() - bubbleHeight;
        float size = Math.min(getWidth(), area);
        photo.set((getWidth() - size) / 2f, bubbleHeight + (area - size) / 2f,
                (getWidth() + size) / 2f, bubbleHeight + (area + size) / 2f);

        Bitmap frame = idleFrame;
        if (speaking) {
            frame = (now / 110) % 2 == 0 ? talkFrame : idleFrame;
        } else if (now % 4200 < 120) {
            frame = blinkFrame;
        }

        float breath = 1f + 0.006f * (float) Math.sin(now / 1500.0);
        float bob = 1.2f * density * (float) Math.sin(now / 900.0);
        canvas.save();
        canvas.translate(photo.centerX(), photo.bottom);
        canvas.scale(breath, breath);
        canvas.translate(-photo.centerX(), -photo.bottom + bob);

        path.reset();
        path.addRoundRect(photo, 18 * density, 18 * density, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(path);
        if (frame != null) {
            canvas.drawBitmap(frame, null, photo, photoPaint);
        } else {
            fill.setColor(0xFF1D1710);
            canvas.drawRect(photo, fill);
        }
        canvas.restore();

        stroke.setColor(CARD_STROKE);
        stroke.setStrokeWidth(1.5f);
        canvas.drawRoundRect(photo, 18 * density, 18 * density, stroke);

        drawBadge(canvas, size);
        canvas.restore();

        scheduleFrame();
    }

    /** The LiteDoge logo, pinned over the portrait's collar tag. */
    private void drawBadge(Canvas canvas, float size) {
        if (logo == null) {
            return;
        }
        float cx = photo.left + TAG_X * size;
        float cy = photo.top + TAG_Y * size;
        float radius = TAG_R * size;

        fill.setColor(0x66000000);
        canvas.drawCircle(cx, cy + 1.5f, radius + 1.2f, fill);
        fill.setColor(GOLD);
        canvas.drawCircle(cx, cy, radius, fill);

        canvas.save();
        path.reset();
        path.addCircle(cx, cy, radius * 0.86f, Path.Direction.CW);
        canvas.clipPath(path);
        badge.set(cx - radius * 0.86f, cy - radius * 0.86f,
                cx + radius * 0.86f, cy + radius * 0.86f);
        canvas.drawBitmap(logo, null, badge, photoPaint);
        canvas.restore();

        stroke.setColor(GOLD_DARK);
        stroke.setStrokeWidth(1.2f * density);
        canvas.drawCircle(cx, cy, radius * 0.86f, stroke);
    }

    private void scheduleFrame() {
        if (frameScheduled || !isShown()) {
            return;
        }
        frameScheduled = true;
        postDelayed(nextFrame, speaking ? 33 : 100);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(nextFrame);
        frameScheduled = false;
        super.onDetachedFromWindow();
    }

    private void drawBubble(Canvas canvas, float bubbleHeight) {
        float d = density;
        float left = 10 * d;
        float right = getWidth() - 10 * d;
        float top = 4 * d;
        float bottom = bubbleHeight - 14 * d;
        if (bottom <= top + 20 * d || right <= left + 40 * d) {
            return;
        }
        bubble.set(left, top, right, bottom);
        float radius = 14 * d;
        canvas.drawRoundRect(bubble, radius, radius, bubbleFill);
        canvas.drawRoundRect(bubble, radius, radius, bubbleBorder);

        float centre = getWidth() / 2f;
        path.reset();
        path.moveTo(centre - 9 * d, bottom - 1);
        path.lineTo(centre + 9 * d, bottom - 1);
        path.lineTo(centre, bottom + 11 * d);
        path.close();
        canvas.drawPath(path, bubbleFill);
        canvas.drawPath(path, bubbleBorder);

        String body = speech.trim();
        if (body.length() > 220) {
            body = "\u2026" + body.substring(body.length() - 220);
        }
        float pad = 9 * d;
        float maxWidth = bubble.width() - 2 * pad;
        float lineHeight = speechPaint.descent() - speechPaint.ascent();
        float y = top + pad - speechPaint.ascent();
        int index = 0;
        for (int line = 0; line < 3 && index < body.length(); line++) {
            int count = speechPaint.breakText(body, index, body.length(), true, maxWidth, null);
            if (count <= 0) {
                break;
            }
            String piece = body.substring(index, index + count);
            if (line == 2 && index + count < body.length()) {
                piece = TextUtils.ellipsize(piece, speechPaint, maxWidth,
                        TextUtils.TruncateAt.END).toString();
            }
            canvas.drawText(piece, left + pad, y, speechPaint);
            index += count;
            while (index < body.length() && body.charAt(index) == ' ') {
                index++;
            }
            y += lineHeight;
        }
    }
}
