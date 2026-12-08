package info.litedoge.wallet.solitaire;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.io.Serializable;

import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The Klondike table. Tap a card to pick it up, tap a pile to drop it; double-tap to send it
 * home. Everything is Canvas art in the arcade's palette, sized for a portrait phone.
 */
public final class SolitaireView extends View implements TableSession {

    public interface Listener {
        void onSolved(int seconds, int moves, int score);

        void onLeave();
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int CARD = 0xFFF6F1E2;
    private static final int INK = 0xFF1E2A24;
    private static final int RED = 0xFFB3352B;
    private static final int BACK_DARK = 0xFF0E4A35;
    private static final int BACK_LIGHT = 0xFF1C7A58;


    private Klondike game;
    private final Listener listener;
    private final boolean tournament;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    private float w;
    private float h;
    private float margin;
    private float gap;
    private float cw;
    private float ch;
    private float topY;
    private float tableauY;
    private float bottomY;

    private final RectF undoRect = new RectF();
    private final RectF newRect = new RectF();

    private int selPile = -1;
    private int selIndex = -1;
    private long lastTap;
    private int lastPile = -1;
    private int lastIndex = -1;

    private long startedAt;
    private boolean announced;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        public void run() {
            invalidate();
            if (!game.won()) {
                ui.postDelayed(this, 1000);
            }
        }
    };

    public SolitaireView(Context context, boolean tournament, Listener listener) {
        super(context);
        this.game = new Klondike(System.nanoTime());
        this.tournament = tournament;
        this.listener = listener;
        startedAt = System.currentTimeMillis();
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public void newDeal() {
        game.newDeal();
        startedAt = System.currentTimeMillis();
        announced = false;
        selPile = -1;
        selIndex = -1;
        invalidate();
        announceForAccessibility("New deal. Tap a card, then tap where it goes.");
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacks(tick);
    }

    @Override
    public void resumeTable() {
        ui.removeCallbacks(tick);
        if (!game.won()) {
            ui.post(tick);
        }
        invalidate();
    }

    @Override
    public Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(Serializable state) {
        if (!(state instanceof Klondike)) {
            return;
        }
        ui.removeCallbacks(tick);
        game = (Klondike) state;
        selPile = -1;
        selIndex = -1;
        lastTap = 0;
        lastPile = -1;
        lastIndex = -1;
        startedAt = System.currentTimeMillis();
        announced = false;
        resumeTable();
        announceForAccessibility("Solitaire restored. " + tableStatus());
    }

    @Override
    public String tableStatus() {
        if (game.won()) {
            return "Solved in " + clock(seconds()) + ". " + game.moves() + " moves.";
        }
        return "Klondike. " + game.moves() + " moves. Score " + game.score() + ".";
    }

    public int seconds() {
        return (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000L);
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onSizeChanged(int width, int height, int oldw, int oldh) {
        w = width;
        h = height;
        margin = w * 0.032f;
        gap = w * 0.014f;
        cw = (w - 2f * margin - 6f * gap) / 7f;
        ch = cw * 1.42f;
        topY = h * 0.150f;
        tableauY = topY + ch + h * 0.030f;
        bottomY = h - h * 0.014f;

        float chipH = h * 0.032f;
        float chipW = w * 0.155f;
        newRect.set(w - margin - chipW, h * 0.028f, w - margin, h * 0.028f + chipH);
        undoRect.set(newRect.left - gap - chipW, h * 0.028f,
                newRect.left - gap, h * 0.028f + chipH);
    }

    private float colX(int col) {
        return margin + col * (cw + gap);
    }

    private RectF slot(int col) {
        rect.set(colX(col), topY, colX(col) + cw, topY + ch);
        return rect;
    }

    // ------------------------------------------------------------------ draw

    @Override
    protected void onDraw(Canvas canvas) {
        LdogeArena.background(canvas, w, h);
        LdogeArena.table(canvas, w * 0.006f, h * 0.122f, w * 0.994f, h * 0.958f);

        drawHeader(canvas);
        drawSlots(canvas);
        drawTableau(canvas);
        if (game.won()) {
            drawWon(canvas);
        }
        LdogeArena.brandFooter(canvas, w, h);
    }

    private void drawHeader(Canvas canvas) {
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.055f);
        float tx = LdogeArena.titleMark(canvas, getContext(), margin, h * 0.062f,
                w * 0.055f);
        canvas.drawText("KLONDIKE", tx, h * 0.062f, text);

        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        canvas.drawText(tournament ? "Tournament deal · clear all four suits"
                : "Draw one · tap a card, then tap where it goes", tx, h * 0.080f, text);

        chip(canvas, undoRect, "UNDO", game.undoDepth() > 0);
        chip(canvas, newRect, tournament ? "LEAVE" : "NEW DEAL", true);

        String clock = clock(seconds());
        mono.setColor(MUTED);
        mono.setTextSize(w * 0.026f);
        canvas.drawText("TIME " + clock + "     MOVES " + game.moves()
                + "     SCORE " + game.score(), margin, h * 0.112f, mono);
    }

    private void chip(Canvas canvas, RectF r, String label, boolean enabled) {
        paint.setColor(0x1AF7C948);
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0022f);
        paint.setColor(enabled ? 0x88F7C948 : 0x33A99C84);
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setTextSize(w * 0.024f);
        text.setColor(enabled ? GOLD : 0x66A99C84);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, r.centerX(), r.centerY() + w * 0.009f, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    private void drawSlots(Canvas canvas) {
        drawEmpty(canvas, slot(0), null);
        if (game.stockSize() > 0) {
            float depth = Math.min(3, 1 + game.stockSize() / 12);
            for (int i = (int) depth - 1; i >= 0; i--) {
                drawBack(canvas, slot(0).left + i * 2f, slot(0).top - i * 2f);
            }
            text.setColor(TEXT);
            text.setTextSize(w * 0.024f);
            text.setTypeface(Typeface.DEFAULT);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(String.valueOf(game.stockSize()), slot(0).centerX(),
                    slot(0).bottom + w * 0.030f, text);
            text.setTextAlign(Paint.Align.LEFT);
        }

        drawEmpty(canvas, slot(1), "\u21BB");
        if (game.wasteSize() > 0) {
            drawCard(canvas, slot(1).left, slot(1).top, game.top(Klondike.WASTE), true, false);
        }

        for (int s = 0; s < 4; s++) {
            RectF r = slot(3 + s);
            drawEmpty(canvas, r, Klondike.suitName(s));
            if (game.foundationSize(s) > 0) {
                drawCard(canvas, r.left, r.top, game.top(Klondike.FOUNDATION + s), true, false);
            }
        }
    }

    private void drawTableau(Canvas canvas) {
        for (int p = 0; p < 7; p++) {
            RectF base = new RectF(colX(p), tableauY, colX(p) + cw, tableauY + ch);
            int n = game.count(Klondike.TABLEAU + p);
            if (n == 0) {
                drawEmpty(canvas, base, null);
                continue;
            }
            float down = ch * 0.17f;
            float up = ch * 0.30f;
            float need = 0;
            for (int i = 0; i + 1 < n; i++) {
                need += game.isFaceUp(Klondike.TABLEAU + p, i) ? up : down;
            }
            float room = bottomY - tableauY - ch;
            if (need > room && need > 0) {
                float k = room / need;
                down *= k;
                up *= k;
            }
            float y = tableauY;
            for (int i = 0; i < n; i++) {
                boolean selected = selPile == Klondike.TABLEAU + p && selIndex >= 0
                        && i >= selIndex;
                drawCard(canvas, colX(p), y, game.cardAt(Klondike.TABLEAU + p, i),
                        game.isFaceUp(Klondike.TABLEAU + p, i), selected);
                y += game.isFaceUp(Klondike.TABLEAU + p, i) ? up : down;
            }
        }
        if (selPile >= 0) {
            hintDrops(canvas);
        }
    }

    private void hintDrops(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.004f);
        paint.setColor(0xAA5FD68A);
        for (int s = 0; s < 4; s++) {
            if (game.canMove(selPile, selIndex, Klondike.FOUNDATION + s)) {
                RectF r = slot(3 + s);
                canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
            }
        }
        for (int p = 0; p < 7; p++) {
            int dest = Klondike.TABLEAU + p;
            if (!game.canMove(selPile, selIndex, dest)) {
                continue;
            }
            int n = game.count(dest);
            RectF r;
            if (n == 0) {
                r = new RectF(colX(p), tableauY, colX(p) + cw, tableauY + ch);
            } else {
                float y = cardY(p, n - 1);
                r = new RectF(colX(p), y, colX(p) + cw, y + ch);
            }
            canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private float cardY(int pile, int index) {
        int n = game.count(Klondike.TABLEAU + pile);
        float down = ch * 0.17f;
        float up = ch * 0.30f;
        float need = 0;
        for (int i = 0; i + 1 < n; i++) {
            need += game.isFaceUp(Klondike.TABLEAU + pile, i) ? up : down;
        }
        float room = bottomY - tableauY - ch;
        if (need > room && need > 0) {
            float k = room / need;
            down *= k;
            up *= k;
        }
        float y = tableauY;
        for (int i = 0; i < index; i++) {
            y += game.isFaceUp(Klondike.TABLEAU + pile, i) ? up : down;
        }
        return y;
    }

    private void drawEmpty(Canvas canvas, RectF r, String ghost) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0018f);
        paint.setColor(0x33F6F1E2);
        canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
        paint.setStyle(Paint.Style.FILL);
        if (ghost != null) {
            text.setColor(0x55F7C948);
            text.setTextSize(cw * 0.52f);
            text.setTypeface(Typeface.DEFAULT);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(ghost, r.centerX(), r.centerY() + cw * 0.17f, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
    }

    private void drawBack(Canvas canvas, float x, float y) {
        rect.set(x, y, x + cw, y + ch);
        paint.setColor(0x33000000);
        canvas.drawRoundRect(new RectF(rect.left + 2, rect.top + 3, rect.right + 2,
                rect.bottom + 3), cw * 0.09f, cw * 0.09f, paint);
        paint.setShader(new LinearGradient(x, y, x + cw, y + ch,
                new int[]{BACK_LIGHT, BACK_DARK}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, cw * 0.09f, cw * 0.09f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0020f);
        paint.setColor(0x88C08A17);
        canvas.drawRoundRect(rect, cw * 0.09f, cw * 0.09f, paint);
        paint.setStrokeWidth(w * 0.0016f);
        paint.setColor(0x55F7C948);
        RectF inner = new RectF(rect.left + cw * 0.08f, rect.top + cw * 0.08f,
                rect.right - cw * 0.08f, rect.bottom - cw * 0.08f);
        canvas.drawRoundRect(inner, cw * 0.06f, cw * 0.06f, paint);
        paint.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(rect.centerX(), rect.centerY() - cw * 0.16f);
        path.lineTo(rect.centerX() + cw * 0.13f, rect.centerY());
        path.lineTo(rect.centerX(), rect.centerY() + cw * 0.16f);
        path.lineTo(rect.centerX() - cw * 0.13f, rect.centerY());
        path.close();
        paint.setColor(0x66F7C948);
        canvas.drawPath(path, paint);
    }

    private void drawCard(Canvas canvas, float x, float y, int card, boolean faceUp,
                          boolean selected) {
        float lift = selected ? ch * 0.045f : 0;
        RectF r = new RectF(x, y - lift, x + cw, y - lift + ch);
        paint.setColor(0x44000000);
        canvas.drawRoundRect(new RectF(r.left + 2, r.top + 4, r.right + 2, r.bottom + 4),
                cw * 0.09f, cw * 0.09f, paint);
        if (!faceUp) {
            drawBack(canvas, x, y);
            return;
        }
        paint.setColor(CARD);
        canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(0x22000000);
        canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
        paint.setStyle(Paint.Style.FILL);

        int colour = Klondike.red(card) ? RED : INK;
        String rank = Klondike.rankName(card);
        String suit = Klondike.suitName(card);

        text.setColor(colour);
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        text.setTextSize(cw * 0.30f);
        canvas.drawText(rank, r.left + cw * 0.10f, r.top + ch * 0.215f, text);
        text.setTextSize(cw * 0.24f);
        canvas.drawText(suit, r.left + cw * 0.10f, r.top + ch * 0.345f, text);

        text.setTextSize(cw * 0.56f);
        text.setTypeface(Typeface.DEFAULT);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(suit, r.centerX(), r.centerY() + cw * 0.19f, text);
        text.setTextAlign(Paint.Align.LEFT);

        if (selected) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w * 0.005f);
            paint.setColor(GOLD);
            canvas.drawRoundRect(r, cw * 0.09f, cw * 0.09f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawWon(Canvas canvas) {
        paint.setColor(0xAA040A07);
        canvas.drawRect(0, 0, w, h, paint);
        float panelW = w * 0.80f;
        float panelH = h * 0.24f;
        RectF p = new RectF((w - panelW) / 2f, h * 0.40f, (w + panelW) / 2f, h * 0.40f + panelH);
        paint.setColor(0xFF0D1310);
        canvas.drawRoundRect(p, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0025f);
        paint.setColor(GOLD_DARK);
        canvas.drawRoundRect(p, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.FILL);

        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.060f);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("DEALT OUT", w / 2f, p.top + w * 0.095f, text);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(TEXT);
        text.setTextSize(w * 0.032f);
        canvas.drawText("All four suits home in " + clock(seconds()), w / 2f,
                p.top + w * 0.155f, text);
        mono.setColor(MUTED);
        mono.setTextSize(w * 0.027f);
        mono.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(game.moves() + " moves · " + game.score() + Klondike.timeBonus(seconds()) + " points", w / 2f,
                p.top + w * 0.195f, mono);
        mono.setTextAlign(Paint.Align.LEFT);
        text.setTextAlign(Paint.Align.LEFT);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (game.won()) {
            return true;
        }
        float x = event.getX();
        float y = event.getY();

        if (undoRect.contains(x, y)) {
            if (game.undo()) {
                clearSelection();
                invalidate();
            }
            return true;
        }
        if (newRect.contains(x, y)) {
            if (tournament) {
                listener.onLeave();
            } else {
                newDeal();
            }
            return true;
        }

        RectF stock = slot(0);
        if (stock.contains(x, y)) {
            if (game.draw()) {
                clearSelection();
                invalidate();
            }
            return true;
        }

        Hit hit = hitTest(x, y);
        if (hit == null) {
            clearSelection();
            invalidate();
            return true;
        }

        long now = System.currentTimeMillis();
        boolean doubleTap = hit.pile == lastPile && hit.index == lastIndex && now - lastTap < 320;
        lastTap = now;
        lastPile = hit.pile;
        lastIndex = hit.index;

        if (doubleTap) {
            if (game.autoMove(hit.pile, Math.max(0, hit.index))) {
                clearSelection();
                afterMove();
            }
            return true;
        }

        if (selPile >= 0 && game.move(selPile, selIndex, hit.pile)) {
            clearSelection();
            afterMove();
            return true;
        }

        if (hit.index >= 0 && selectable(hit.pile, hit.index)) {
            selPile = hit.pile;
            selIndex = hit.index;
        } else {
            clearSelection();
        }
        invalidate();
        return true;
    }

    private boolean selectable(int pile, int index) {
        if (pile == Klondike.WASTE) {
            return index == game.wasteSize() - 1;
        }
        if (pile >= Klondike.FOUNDATION && pile < Klondike.FOUNDATION + 4) {
            return index == game.count(pile) - 1;
        }
        return game.runValid(pile, index);
    }

    private void afterMove() {
        invalidate();
        if (game.won() && !announced) {
            announced = true;
            int seconds = seconds();
            announceForAccessibility("All four suits home in " + clock(seconds) + ".");
            listener.onSolved(seconds, game.moves(), game.score() + Klondike.timeBonus(seconds));
        }
    }

    private void clearSelection() {
        selPile = -1;
        selIndex = -1;
    }

    private static final class Hit {
        final int pile;
        final int index;

        Hit(int pile, int index) {
            this.pile = pile;
            this.index = index;
        }
    }

    private Hit hitTest(float x, float y) {
        for (int p = 6; p >= 0; p--) {
            int pile = Klondike.TABLEAU + p;
            int n = game.count(pile);
            if (n == 0) {
                if (new RectF(colX(p), tableauY, colX(p) + cw, tableauY + ch).contains(x, y)) {
                    return new Hit(pile, -1);
                }
                continue;
            }
            for (int i = n - 1; i >= 0; i--) {
                float top = cardY(p, i);
                if (new RectF(colX(p), top, colX(p) + cw, top + ch).contains(x, y)) {
                    return new Hit(pile, i);
                }
            }
        }
        if (game.wasteSize() > 0 && slot(1).contains(x, y)) {
            return new Hit(Klondike.WASTE, game.wasteSize() - 1);
        }
        for (int s = 0; s < 4; s++) {
            if (game.foundationSize(s) > 0 && slot(3 + s).contains(x, y)) {
                return new Hit(Klondike.FOUNDATION + s, game.foundationSize(s) - 1);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ clock

    private static String clock(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        return m + ":" + (s < 10 ? "0" : "") + s;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ui.post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
