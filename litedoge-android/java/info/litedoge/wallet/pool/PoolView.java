package info.litedoge.wallet.pool;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.io.Serializable;

import info.litedoge.wallet.table.TablePrefs;
import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The table. The engine lives in {@link Pool}; this draws it, turns a drag into an aim and a
 * power, and lets the corgi take its shot. Everything is Canvas primitives, no assets.
 */
public final class PoolView extends View implements TableSession {

    public interface Listener {
        void onMatchOver(boolean humanWon);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int OK = 0xFF5FD68A;
    private static final int DANGER = 0xFFFF6B5E;
    private static final int FELT = 0xFF0F4F37;
    private static final int RAIL = 0xFF4A2E14;

    private static final int[] BALL = {
            0xFFF2EFE6,
            0xFFF2C230, 0xFF2E6FD8, 0xFFD23B34, 0xFF7B3FA0, 0xFFE07A26, 0xFF2F8F4E, 0xFF8A2B2B,
            0xFF161616,
            0xFFF2C230, 0xFF2E6FD8, 0xFFD23B34, 0xFF7B3FA0, 0xFFE07A26, 0xFF2F8F4E, 0xFF8A2B2B
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();

    private Pool pool = new Pool();
    private final PoolAI ai = new PoolAI(System.nanoTime());
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private boolean paused;

    private float ox;
    private float oy;
    private float scale = 1f;

    private boolean aiming;
    private float aimX;
    private float aimY;
    private float power;
    private boolean reported;
    private long lastTick;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (paused || !pool.shooting) {
                return;
            }
            long now = System.nanoTime();
            float dt = Math.min(0.05f, (now - lastTick) / 1000000000f);
            lastTick = now;
            pool.step(dt);
            invalidate();
            if (pool.shooting) {
                ui.post(this);
            } else {
                afterShot();
            }
        }
    };

    private final Runnable aiShot = new Runnable() {
        public void run() {
            if (pool.gameOver || pool.shooting || pool.turn != 1) {
                return;
            }
            float[] s = ai.shot(pool);
            pool.shoot(s[0], s[1], s[2]);
            startTicker();
            invalidate();
        }
    };

    public PoolView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public Pool pool() {
        return pool;
    }

    /** Casual: a fresh rack, same table. */
    public void restart() {
        ui.removeCallbacks(aiShot);
        ui.removeCallbacks(tick);
        pool.rack();
        reported = false;
        aiming = false;
        invalidate();
        announceForAccessibility("New rack. Your break.");
    }

    private void startTicker() {
        if (paused || !pool.shooting) {
            return;
        }
        lastTick = System.nanoTime();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    private void afterShot() {
        invalidate();
        if (pool.gameOver) {
            if (!reported && listener != null) {
                reported = true;
                announceForAccessibility(pool.winner == 0 ? "Rack won." : "Rack lost.");
                listener.onMatchOver(pool.winner == 0);
            }
            return;
        }
        if (paused) {
            return;
        }
        if (pool.turn == 1) {
            ui.removeCallbacks(aiShot);
            ui.postDelayed(aiShot, TablePrefs.delay(getContext(), 950L));
        } else {
            announceForAccessibility("Your shot.");
        }
    }

    @Override
    public void pauseTable() {
        paused = true;
        aiming = false;
        ui.removeCallbacks(aiShot);
        ui.removeCallbacks(tick);
        invalidate();
    }

    @Override
    public void resumeTable() {
        paused = false;
        if (pool.gameOver) {
            invalidate();
            return;
        }
        if (pool.shooting) {
            startTicker();
        } else if (pool.turn == 1) {
            ui.removeCallbacks(aiShot);
            ui.postDelayed(aiShot, TablePrefs.delay(getContext(), 950L));
        } else {
            announceForAccessibility("Your shot.");
        }
        invalidate();
    }

    @Override
    public Serializable tableSnapshot() {
        return pool;
    }

    @Override
    public void restoreTable(Serializable state) {
        if (!(state instanceof Pool)) {
            return;
        }
        paused = false;
        pool = (Pool) state;
        reported = pool.gameOver;
        aiming = false;
        lastTick = System.nanoTime();
        resumeTable();
        announceForAccessibility("Pool restored. " + tableStatus());
    }

    @Override
    public String tableStatus() {
        if (pool.gameOver) {
            return pool.winner == 0 ? "Rack won" : "Rack lost";
        }
        if (pool.turn == 0) {
            return pool.message.length() > 0 ? pool.message : "Your shot";
        }
        return "Corgi's shot";
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(tick);
        ui.removeCallbacks(aiShot);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        LdogeArena.background(canvas, w, h);

        drawHeader(canvas, w, h);

        float pad = w * 0.035f;
        float areaH = h * 0.56f;
        scale = Math.min((w - pad * 2f) / Pool.W, areaH / Pool.H);
        float tw = Pool.W * scale;
        float th = Pool.H * scale;
        ox = (w - tw) / 2f;
        oy = h * 0.215f;

        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);
        drawTable(canvas);
        LdogeArena.watermark(canvas, Pool.W / 2f, Pool.H / 2f, Pool.H * 0.70f, 44);
        drawBalls(canvas);
        drawAim(canvas);
        canvas.restore();

        drawPanel(canvas, w, h, oy + th);
        LdogeArena.brandFooter(canvas, w, h);
        if (pool.gameOver) {
            drawOverlay(canvas, w, h);
        }
    }

    private void drawHeader(Canvas canvas, int w, int h) {
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setFakeBoldText(true);
        text.setColor(GOLD);
        text.setTextSize(w * 0.058f);
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f, h * 0.075f,
                w * 0.058f);
        canvas.drawText("8-BALL POOL", tx, h * 0.075f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.028f);
        canvas.drawText("You vs the Corgi · sink your group, then the 8",
                tx, h * 0.105f, text);

        // Proportional type at full opacity for the group labels: thin, semi-transparent
        // monospace at this size collapses into a hairline once the screenshot is scaled down.
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setFakeBoldText(false);
        text.setTextSize(w * 0.030f);
        text.setColor(pool.turn == 0 ? GOLD : MUTED);
        String you = "YOU · " + (pool.group[0] == Pool.OPEN ? "open table"
                : pool.group[0] == Pool.SOLIDS ? "solids" : "stripes");
        canvas.drawText(you, w * 0.05f, h * 0.148f, text);
        String corgi = "CORGI · " + (pool.group[1] == Pool.OPEN ? "open table"
                : pool.group[1] == Pool.SOLIDS ? "solids" : "stripes");
        text.setColor(pool.turn == 1 ? GOLD : MUTED);
        canvas.drawText(corgi, w * 0.95f - text.measureText(corgi), h * 0.148f, text);

        int mine = pool.remainingFor(0);
        int theirs = pool.remainingFor(1);
        text.setColor(MUTED);
        text.setTextSize(w * 0.026f);
        String left = mine > 90 ? "" : mine + " left";
        String left2 = theirs > 90 ? "" : theirs + " left";
        canvas.drawText(left, w * 0.05f, h * 0.176f, text);
        canvas.drawText(left2, w * 0.95f - text.measureText(left2), h * 0.176f, text);
    }

    private void drawTable(Canvas canvas) {
        rect.set(-Pool.RAIL, -Pool.RAIL, Pool.W + Pool.RAIL, Pool.H + Pool.RAIL);
        paint.setColor(RAIL);
        canvas.drawRoundRect(rect, 30f, 30f, paint);
        rect.set(-Pool.RAIL + 6f, -Pool.RAIL + 6f, Pool.W + Pool.RAIL - 6f,
                Pool.H + Pool.RAIL - 6f);
        paint.setColor(0xFF2E1C0C);
        canvas.drawRoundRect(rect, 26f, 26f, paint);
        paint.setColor(FELT);
        canvas.drawRect(0f, 0f, Pool.W, Pool.H, paint);
        paint.setColor(0x14000000);
        canvas.drawRect(0f, 0f, Pool.W, 10f, paint);
        canvas.drawRect(0f, Pool.H - 10f, Pool.W, Pool.H, paint);

        for (float[] p : Pool.pockets()) {
            paint.setColor(0xFF050505);
            canvas.drawCircle(p[0], p[1], Pool.POCKET, paint);
            paint.setColor(0xFF1E1E1E);
            canvas.drawCircle(p[0], p[1], Pool.POCKET * 0.75f, paint);
        }
        // Head and foot spots.
        paint.setColor(0x33FFFFFF);
        canvas.drawCircle(Pool.W * 0.25f, Pool.H * 0.5f, 3f, paint);
        canvas.drawCircle(Pool.W * 0.7f, Pool.H * 0.5f, 3f, paint);
    }

    private void drawBalls(Canvas canvas) {
        for (Pool.Ball b : pool.balls) {
            if (!b.onTable) {
                continue;
            }
            float r = Pool.R;
            paint.setColor(0x33000000);
            canvas.drawCircle(b.x + 2.5f, b.y + 3f, r, paint);
            if (b.cue()) {
                paint.setColor(0xFFF6F1E2);
                canvas.drawCircle(b.x, b.y, r, paint);
                paint.setColor(0x22000000);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.2f);
                canvas.drawCircle(b.x, b.y, r, paint);
                paint.setStyle(Paint.Style.FILL);
                continue;
            }
            if (b.striped()) {
                paint.setColor(0xFFF6F1E2);
                canvas.drawCircle(b.x, b.y, r, paint);
                clip.reset();
                clip.addCircle(b.x, b.y, r, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                paint.setColor(BALL[b.id]);
                canvas.drawRect(b.x - r, b.y - r * 0.55f, b.x + r, b.y + r * 0.55f, paint);
                canvas.restore();
            } else {
                paint.setColor(BALL[b.id]);
                canvas.drawCircle(b.x, b.y, r, paint);
            }
            paint.setColor(0xFFF6F1E2);
            canvas.drawCircle(b.x, b.y, r * 0.46f, paint);
            mono.setColor(0xFF111111);
            mono.setTextSize(r * 0.62f);
            String n = String.valueOf(b.id);
            canvas.drawText(n, b.x - mono.measureText(n) / 2f, b.y + r * 0.22f, mono);
        }
    }

    private void drawAim(Canvas canvas) {
        if (!aiming || pool.shooting || pool.turn != 0 || pool.gameOver || pool.ballInHand) {
            return;
        }
        Pool.Ball cue = pool.balls[0];
        if (!cue.onTable) {
            return;
        }
        float dx = aimX - cue.x;
        float dy = aimY - cue.y;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1f) {
            return;
        }
        float ux = dx / len;
        float uy = dy / len;

        paint.setColor(0xAAFFE79A);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f);
        paint.setPathEffect(new DashPathEffect(new float[]{12f, 9f}, 0f));
        float far = 1400f;
        canvas.drawLine(cue.x, cue.y, cue.x + ux * far, cue.y + uy * far, paint);
        paint.setPathEffect(null);

        // Ghost of the cue ball at the first contact.
        float best = far;
        for (Pool.Ball b : pool.balls) {
            if (b.cue() || !b.onTable) {
                continue;
            }
            float t = (b.x - cue.x) * ux + (b.y - cue.y) * uy;
            if (t < 0f || t > best) {
                continue;
            }
            float px = cue.x + ux * t;
            float py = cue.y + uy * t;
            if (Math.hypot(b.x - px, b.y - py) <= 2f * Pool.R) {
                best = t;
            }
        }
        if (best < far) {
            float gx = cue.x + ux * best;
            float gy = cue.y + uy * best;
            paint.setColor(0x66FFFFFF);
            canvas.drawCircle(gx, gy, Pool.R, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Cue stick behind the ball, pulled back with the power.
        float pull = 18f + power * 46f;
        float sx = cue.x - ux * pull;
        float sy = cue.y - uy * pull;
        float ex = cue.x - ux * (pull + 150f);
        float ey = cue.y - uy * (pull + 150f);
        paint.setColor(0xFF8A5A22);
        paint.setStrokeWidth(7f);
        canvas.drawLine(sx, sy, ex, ey, paint);
        paint.setColor(0xFFEADFC8);
        paint.setStrokeWidth(7f);
        canvas.drawLine(sx, sy, cue.x - ux * (pull - 7f), cue.y - uy * (pull - 7f), paint);
        paint.setStrokeWidth(1f);
    }

    /**
     * The panel under the table: what just happened, whose turn it is, both groups, the balls
     * already down, and the power meter while aiming. A 2:1 table leaves a lot of phone screen
     * below it, so this is where it goes instead of empty felt-coloured space.
     */
    private void drawPanel(Canvas canvas, int w, int h, float tableBottom) {
        float left = w * 0.05f;
        float right = w * 0.95f;
        float top = tableBottom + w * 0.035f;
        float bottom = h * 0.935f;
        if (bottom < top + w * 0.10f) {
            return;
        }
        text.setTypeface(Typeface.DEFAULT);
        rect.set(left, top, right, bottom);
        paint.setColor(0xFF0D1310);
        canvas.drawRoundRect(rect, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0025f);
        paint.setColor(0x33F7C948);
        canvas.drawRoundRect(rect, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.FILL);

        float cx = w / 2f;
        float y = top + w * 0.058f;
        String msg = pool.message.length() > 0 ? pool.message
                : pool.ballInHand && pool.turn == 0 ? "Ball in hand — tap to place the cue"
                : pool.turn == 0 ? "Tap the table to aim, release to shoot"
                : "The Corgi is lining one up…";
        boolean foul = msg.toLowerCase().contains("foul") || pool.ballInHand;
        text.setColor(foul && pool.turn == 0 ? DANGER : pool.turn == 0 ? TEXT : MUTED);
        text.setTextSize(w * 0.032f);
        if (text.measureText(msg) > w * 0.84f) {
            text.setTextSize(w * 0.027f);
        }
        canvas.drawText(msg, cx - text.measureText(msg) / 2f, y, text);

        y += w * 0.055f;
        mono.setColor(pool.turn == 0 ? GOLD : 0x99F7C948);
        mono.setTextSize(w * 0.030f);
        String turn = pool.turn == 0 ? "YOUR TURN" : "CORGI'S TURN";
        canvas.drawText(turn, cx - mono.measureText(turn) / 2f, y, mono);

        y += w * 0.052f;
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(w * 0.026f);
        text.setColor(pool.turn == 0 ? GOLD : MUTED);
        String you = "YOU · " + pool.groupName(0)
                + (pool.remainingFor(0) < 90 ? " · " + pool.remainingFor(0) + " left" : "");
        canvas.drawText(you, left + w * 0.05f, y, text);
        text.setColor(pool.turn == 1 ? GOLD : MUTED);
        String corgi = "CORGI · " + pool.groupName(1)
                + (pool.remainingFor(1) < 90 ? " · " + pool.remainingFor(1) + " left" : "");
        canvas.drawText(corgi, right - w * 0.05f - text.measureText(corgi), y, text);

        y += w * 0.055f;
        text.setColor(0x88A99C84);
        text.setTextSize(w * 0.022f);
        float bx = left + w * 0.05f;
        canvas.drawText("POTTED", bx, y, text);
        bx += text.measureText("POTTED") + w * 0.035f;
        float br = w * 0.019f;
        int down = 0;
        for (Pool.Ball b : pool.balls) {
            if (b.onTable || b.cue()) {
                continue;
            }
            down++;
            drawMiniBall(canvas, bx + br, y - br * 0.35f, br, b.id);
            bx += br * 2.5f;
        }
        if (down == 0) {
            text.setColor(0x55A99C84);
            canvas.drawText("none yet", bx, y, text);
        }

        float barY = y + w * 0.042f;
        if (aiming) {
            float barW = w * 0.72f;
            float barX = (w - barW) / 2f;
            rect.set(barX, barY, barX + barW, barY + w * 0.020f);
            paint.setColor(0x22FFFFFF);
            canvas.drawRoundRect(rect, 12f, 12f, paint);
            rect.set(barX, barY, barX + barW * power, barY + w * 0.020f);
            paint.setColor(power > 0.75f ? DANGER : power > 0.45f ? GOLD : OK);
            canvas.drawRoundRect(rect, 12f, 12f, paint);
            mono.setColor(MUTED);
            mono.setTextSize(w * 0.021f);
            String label = Math.round(power * 100) + "%";
            canvas.drawText(label, barX + barW + w * 0.018f, barY + w * 0.018f, mono);
        } else if (!pool.gameOver) {
            mono.setColor(0x66A99C84);
            mono.setTextSize(w * 0.022f);
            String shot = "SHOT " + pool.shots;
            canvas.drawText(shot, cx - mono.measureText(shot) / 2f, barY + w * 0.017f, mono);
        }

        // How the rack is scored, in the space a 2:1 table leaves on a tall phone.
        float hintY = bottom - w * 0.032f;
        float rulesY = top + w * 0.360f;
        text.setColor(0x88C08A17);
        text.setTextSize(w * 0.022f);
        String rulesTitle = "HOW THE RACK IS SCORED";
        canvas.drawText(rulesTitle, cx - text.measureText(rulesTitle) / 2f, rulesY, text);
        text.setColor(0x88A99C84);
        text.setTextSize(w * 0.023f);
        String[] rules = {
                "The first legal pot decides who takes solids and who takes stripes.",
                "A foul — no hit, wrong ball first, cue down, or nothing to a cushion —",
                "hands the cue back with ball in hand anywhere on the felt.",
                "Pot your group first and the 8 last; the 8 early or on a foul loses.",
        };
        for (int i = 0; i < rules.length; i++) {
            float ry = rulesY + w * 0.038f + i * w * 0.036f;
            canvas.drawText(rules[i], cx - text.measureText(rules[i]) / 2f, ry, text);
        }
        LdogeArena.watermark(canvas, cx, rulesY + w * 0.300f, w * 0.200f, 24);

        String hint;
        if (pool.ballInHand && pool.turn == 0) {
            hint = "Tap anywhere on the felt to put the cue ball down";
        } else if (pool.turn == 0) {
            hint = "Tap to aim · release to shoot";
        } else {
            hint = "The corgi shoots on its own";
        }
        text.setColor(0x66A99C84);
        text.setTextSize(w * 0.022f);
        canvas.drawText(hint, cx - text.measureText(hint) / 2f, hintY, text);
    }

    private void drawMiniBall(Canvas canvas, float cx, float cy, float r, int id) {
        paint.setColor(0x33000000);
        canvas.drawCircle(cx + 1.2f, cy + 1.5f, r, paint);
        if (id >= 9) {
            paint.setColor(0xFFF6F1E2);
            canvas.drawCircle(cx, cy, r, paint);
            clip.reset();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            paint.setColor(BALL[id]);
            canvas.drawRect(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.55f, paint);
            canvas.restore();
        } else {
            paint.setColor(BALL[id]);
            canvas.drawCircle(cx, cy, r, paint);
        }
        mono.setColor(0xFF111111);
        mono.setTextSize(r * 0.95f);
        String n = String.valueOf(id);
        canvas.drawText(n, cx - mono.measureText(n) / 2f, cy + r * 0.34f, mono);
    }

    private void drawOverlay(Canvas canvas, int w, int h) {
        paint.setColor(0xC0000000);
        canvas.drawRect(0, 0, w, h, paint);
        boolean won = pool.winner == 0;
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setFakeBoldText(true);
        text.setColor(won ? GOLD : DANGER);
        text.setTextSize(w * 0.10f);
        String title = won ? "RACK WON" : "RACK LOST";
        canvas.drawText(title, (w - text.measureText(title)) / 2f, h * 0.46f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(TEXT);
        text.setTextSize(w * 0.034f);
        String why = pool.message;
        canvas.drawText(why, (w - text.measureText(why)) / 2f, h * 0.51f, text);
        text.setColor(MUTED);
        text.setTextSize(w * 0.028f);
        String hint = "Result recorded";
        canvas.drawText(hint, (w - text.measureText(hint)) / 2f, h * 0.56f, text);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (pool.gameOver) {
            return true;
        }
        if (pool.shooting || pool.turn != 0) {
            return true;
        }
        float tx = (event.getX() - ox) / scale;
        float ty = (event.getY() - oy) / scale;
        boolean inside = tx >= -Pool.RAIL && tx <= Pool.W + Pool.RAIL
                && ty >= -Pool.RAIL && ty <= Pool.H + Pool.RAIL;

        if (pool.ballInHand) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && inside) {
                pool.placeCue(tx, ty);
                invalidate();
            }
            return true;
        }
        if (!inside) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                aiming = true;
                aimX = tx;
                aimY = ty;
                power = powerFor(tx, ty);
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
                if (aiming) {
                    aiming = false;
                    Pool.Ball cue = pool.balls[0];
                    float dx = aimX - cue.x;
                    float dy = aimY - cue.y;
                    if (Math.hypot(dx, dy) > 8f) {
                        pool.shoot(dx, dy, power);
                        startTicker();
                    }
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                aiming = false;
                invalidate();
                break;
            default:
                break;
        }
        return true;
    }

    private float powerFor(float tx, float ty) {
        Pool.Ball cue = pool.balls[0];
        float d = (float) Math.hypot(tx - cue.x, ty - cue.y);
        return Math.max(0.08f, Math.min(1f, (d - 40f) / 430f));
    }
}
