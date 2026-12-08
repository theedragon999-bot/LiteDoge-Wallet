package info.litedoge.wallet.hearts;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.io.Serializable;
import java.util.List;

import info.litedoge.wallet.table.TableFeedback;
import info.litedoge.wallet.table.TablePrefs;
import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The hearts table: four seats, a trick in the middle, your thirteen cards fanned along the
 * bottom. Passing, plays and the bots' pacing all live here; the activity only hears when a
 * match is over.
 */
public final class HeartsView extends View implements TableSession {

    public interface Listener {
        void onMatchOver(Hearts h);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int DANGER = 0xFFFF6B5E;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private Hearts game;
    private final HeartsAI[] bots;
    private final Listener listener;
    private final boolean tournament;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final boolean[] picked = new boolean[13];
    private int pickCount;
    private boolean notified;
    private long trickAt;
    private float passX0, passY0, passX1, passY1;
    private String lastAnnounced = "";

    private final Runnable botTurn = new Runnable() {
        public void run() {
            if (game.phase != Hearts.PLAY || game.turn == 0) {
                return;
            }
            int seat = game.turn;
            List<Integer> legal = game.legal(seat);
            if (legal.isEmpty()) {
                return;
            }
            int card = bots[seat].play(game, seat);
            if (card >= 0) {
                playCard(seat, card);
            }
        }
    };

    private final Runnable nextDeal = new Runnable() {
        public void run() {
            if (game.phase != Hearts.HAND_OVER) {
                return;
            }
            game.nextHand();
            afterDeal();
        }
    };

    public HeartsView(Context context, boolean tournament, Listener listener) {
        super(context);
        this.tournament = tournament;
        this.listener = listener;
        this.game = new Hearts(System.nanoTime());
        this.bots = new HeartsAI[4];
        for (int i = 1; i < 4; i++) {
            bots[i] = new HeartsAI(System.nanoTime() + i * 7919L, 0.05f + i * 0.02f);
        }
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public Hearts game() {
        return game;
    }

    public void start() {
        lastAnnounced = "";
        game.newMatch();
        afterDeal();
    }

    public void restart() {
        ui.removeCallbacks(botTurn);
        ui.removeCallbacks(nextDeal);
        notified = false;
        lastAnnounced = "";
        game.newMatch();
        afterDeal();
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacks(botTurn);
        ui.removeCallbacks(nextDeal);
    }

    @Override
    public void resumeTable() {
        schedule();
    }

    @Override
    public Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(Serializable state) {
        if (!(state instanceof Hearts)) {
            return;
        }
        game = (Hearts) state;
        for (int i = 0; i < picked.length; i++) {
            picked[i] = false;
        }
        pickCount = 0;
        trickAt = 0;
        notified = false;
        lastAnnounced = "";
        invalidate();
        schedule();
    }

    @Override
    public String tableStatus() {
        if (game.phase == Hearts.MATCH_OVER) {
            return "Match over · " + game.names[game.winner()] + " wins";
        }
        if (game.phase == Hearts.HAND_OVER) {
            return "Hand complete";
        }
        if (game.phase == Hearts.PASS) {
            if (game.passed[0]) {
                return "Cards passed · waiting for the other seats";
            }
            if (pickCount >= 3) {
                return "Ready to pass three cards";
            }
            return "Choose " + (3 - pickCount) + " cards to pass";
        }
        if (game.turn == 0) {
            return "Your turn";
        }
        return game.names[game.turn] + " is playing";
    }

    private void afterDeal() {
        for (int i = 0; i < 13; i++) {
            picked[i] = false;
        }
        pickCount = 0;
        trickAt = 0;
        botsPass();
        invalidate();
        schedule();
    }

    /** Bots choose their three cards at once; the exchange waits for the human. */
    private void botsPass() {
        if (game.phase != Hearts.PASS) {
            return;
        }
        for (int seat = 1; seat < 4; seat++) {
            if (!game.passed[seat]) {
                game.choosePass(seat, bots[seat].pass(game, seat));
            }
        }
    }

    private void schedule() {
        ui.removeCallbacks(botTurn);
        ui.removeCallbacks(nextDeal);
        announceState();
        if (game.phase == Hearts.MATCH_OVER) {
            if (!notified && listener != null) {
                notified = true;
                listener.onMatchOver(game);
            }
            return;
        }
        if (game.phase == Hearts.HAND_OVER) {
            ui.postDelayed(nextDeal, TablePrefs.delay(getContext(), 2600L));
            return;
        }
        if (game.phase == Hearts.PLAY && game.turn != 0) {
            ui.postDelayed(botTurn,
                    TablePrefs.delay(getContext(), 680L + (game.turn * 113L) % 260L));
        }
    }

    private void announceState() {
        String msg = "";
        if (game.phase == Hearts.MATCH_OVER) {
            msg = "Match over. " + game.names[game.winner()] + " wins.";
        } else if (game.phase == Hearts.HAND_OVER) {
            msg = "Hand complete.";
        } else if (game.phase == Hearts.PASS) {
            if (game.passed[0]) {
                msg = "Cards passed. Waiting for the other seats.";
            } else if (pickCount >= 3) {
                msg = "Ready to pass three cards.";
            } else {
                msg = "Choose " + (3 - pickCount) + " cards to pass.";
            }
        } else if (game.phase == Hearts.PLAY && game.turn == 0) {
            msg = "Your turn. Tap a legal card.";
        }
        String key = msg + "|" + game.phase + "|" + game.handNumber + "|"
                + game.trickSize + "|" + pickCount + "|" + game.passed[0] + "|" + game.turn;
        if (msg.length() == 0 || key.equals(lastAnnounced)) {
            return;
        }
        lastAnnounced = key;
        announceForAccessibility(msg);
    }

    private void playCard(int seat, int card) {
        int before = game.trickSize;
        if (!game.play(seat, card)) {
            return;
        }
        if (before == 3) {
            trickAt = System.currentTimeMillis();
        }
        if (seat == 0) {
            pickCount = 0;
        }
        invalidate();
        schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(botTurn);
        ui.removeCallbacks(nextDeal);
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
        drawScores(canvas, w, h);
        LdogeArena.table(canvas, w * 0.035f, h * 0.185f, w * 0.965f, h * 0.555f);
        drawSeats(canvas, w, h);
        drawTrick(canvas, w, h);
        drawStatus(canvas, w, h);
        drawHand(canvas, w, h);
        drawBottom(canvas, w, h);
        LdogeArena.brandFooter(canvas, w, h);
    }

    private void drawSeats(Canvas canvas, int w, int h) {
        seatName(canvas, w, 2, w / 2f, h * 0.220f);
        seatName(canvas, w, 1, w * 0.135f, h * 0.370f);
        seatName(canvas, w, 3, w * 0.865f, h * 0.370f);
        seatName(canvas, w, 0, w / 2f, h * 0.532f);
    }

    private void seatName(Canvas canvas, int w, int seat, float cx, float cy) {
        boolean turn = game.phase == Hearts.PLAY && game.turn == seat;
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(w * 0.024f);
        text.setColor(turn ? GOLD : seat == 0 ? TEXT : MUTED);
        String name = game.names[seat];
        canvas.drawText(name, cx - text.measureText(name) / 2f, cy, text);
        text.setTypeface(Typeface.DEFAULT);
    }

    private void drawHeader(Canvas canvas, int w, int h) {
        text.setColor(GOLD);
        text.setTextSize(w * 0.056f);
        text.setFakeBoldText(true);
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f, h * 0.062f,
                w * 0.056f);
        canvas.drawText("HEARTS", tx, h * 0.062f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.027f);
        String sub = tournament ? "Tournament table · four hands, lowest score wins"
                : "Four hands · lowest score wins · practice";
        canvas.drawText(sub, tx, h * 0.092f, text);

        mono.setTextSize(w * 0.028f);
        mono.setColor(GOLD);
        String hand = "HAND " + Math.min(Hearts.HANDS, game.handNumber + 1) + "/" + Hearts.HANDS;
        canvas.drawText(hand, w * 0.95f - mono.measureText(hand), h * 0.062f, mono);
        if (game.heartsBroken) {
            mono.setColor(DANGER);
            String broken = "♥ BROKEN";
            canvas.drawText(broken, w * 0.95f - mono.measureText(broken), h * 0.092f, mono);
        }
    }

    private void drawScores(Canvas canvas, int w, int h) {
        float top = h * 0.108f;
        float bottom = h * 0.176f;
        rect.set(w * 0.035f, top, w * 0.965f, bottom);
        paint.setColor(0x1AFFFFFF);
        canvas.drawRoundRect(rect, w * 0.03f, w * 0.03f, paint);

        float colW = (w * 0.93f) / 4f;
        for (int i = 0; i < 4; i++) {
            float cx = w * 0.035f + colW * i + colW / 2f;
            boolean turn = game.phase == Hearts.PLAY && game.turn == i;
            boolean leader = game.score[i] == lowestScore();
            text.setTextSize(w * 0.024f);
            text.setColor(turn ? GOLD : MUTED);
            canvas.drawText(game.names[i], cx - text.measureText(game.names[i]) / 2f,
                    top + h * 0.024f, text);
            mono.setTextSize(w * 0.034f);
            mono.setColor(turn || leader ? GOLD : TEXT);
            String total = String.valueOf(game.score[i]);
            canvas.drawText(total, cx - mono.measureText(total) / 2f, top + h * 0.042f, mono);
            text.setColor(0x99A99C84);
            text.setTextSize(w * 0.020f);
            String now = game.taken[i] > 0 ? "+" + game.taken[i] : "—";
            canvas.drawText(now, cx - text.measureText(now) / 2f, bottom - h * 0.006f, text);
            if (i < 3) {
                paint.setColor(0x14FFFFFF);
                canvas.drawRect(w * 0.035f + colW * (i + 1), top + h * 0.008f,
                        w * 0.035f + colW * (i + 1) + 1f, bottom - h * 0.008f, paint);
            }
        }
    }

    private int lowestScore() {
        int low = game.score[0];
        for (int i = 1; i < 4; i++) {
            low = Math.min(low, game.score[i]);
        }
        return low;
    }

    private void drawTrick(Canvas canvas, int w, int h) {
        float cw = w * 0.098f;
        float ch = cw * 1.4f;
        float cx = w / 2f;
        float cy = h * 0.370f;
        int[] shown = game.trickSize > 0 ? game.played
                : (System.currentTimeMillis() - trickAt < 1200 ? game.lastTrick : null);
        if (shown == null) {
            return;
        }
        float[][] at = {
                {cx, cy + h * 0.045f},
                {cx - w * 0.115f, cy},
                {cx, cy - h * 0.042f},
                {cx + w * 0.115f, cy}
        };
        for (int i = 0; i < 4; i++) {
            int c = shown[i];
            if (c < 0) {
                continue;
            }
            drawCard(canvas, at[i][0] - cw / 2f, at[i][1] - ch / 2f, cw, ch, c, false, false);
            if (game.trickSize == 0 && i == game.lastTrickWinner) {
                rect.set(at[i][0] - cw / 2f - 3, at[i][1] - ch / 2f - 3,
                        at[i][0] + cw / 2f + 3, at[i][1] + ch / 2f + 3);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.005f);
                paint.setColor(GOLD);
                canvas.drawRoundRect(rect, cw * 0.15f, cw * 0.15f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private void drawStatus(Canvas canvas, int w, int h) {
        String line;
        int color = TEXT;
        if (game.phase == Hearts.PASS) {
            line = "Pass 3 cards " + game.passName() + " · " + pickCount + "/3";
            color = GOLD;
        } else if (game.phase == Hearts.HAND_OVER) {
            line = "Hand done — dealing again";
            color = MUTED;
        } else if (game.phase == Hearts.MATCH_OVER) {
            line = "Match over · " + game.names[game.winner()] + " wins";
            color = GOLD;
        } else if (game.turn == 0) {
            line = game.legal(0).isEmpty() ? "Your turn" : "Your turn · play a card";
            color = GOLD;
        } else {
            line = game.names[game.turn] + " is thinking…";
            color = MUTED;
        }
        text.setColor(color);
        text.setTextSize(w * 0.030f);
        text.setFakeBoldText(game.phase == Hearts.PASS || game.turn == 0);
        canvas.drawText(line, (w - text.measureText(line)) / 2f, h * 0.590f, text);
        text.setFakeBoldText(false);

        text.setColor(MUTED);
        text.setTextSize(w * 0.023f);
        String msg = game.message;
        if (msg.length() > 52) {
            msg = msg.substring(0, 51) + "…";
        }
        canvas.drawText(msg, (w - text.measureText(msg)) / 2f, h * 0.617f, text);
    }

    private float handTop = 0;

    private void drawHand(Canvas canvas, int w, int h) {
        handTop = h * 0.665f;
        float cw = w * 0.105f;
        float ch = cw * 1.4f;
        float step = (w * 0.94f - cw) / 12f;
        float x0 = w * 0.03f;
        boolean myTurn = game.phase == Hearts.PLAY && game.turn == 0;
        List<Integer> legal = myTurn ? game.legal(0) : null;

        for (int i = 0; i < 13; i++) {
            if (i >= game.hand[0].size()) {
                break;
            }
            int c = game.hand[0].get(i);
            boolean sel = game.phase == Hearts.PASS && picked[i];
            boolean playable = legal != null && legal.contains(c);
            float y = handTop - (sel ? h * 0.032f : 0);
            drawCard(canvas, x0 + step * i, y, cw, ch, c, sel, playable);
        }
    }

    private void drawBottom(Canvas canvas, int w, int h) {
        if (game.phase == Hearts.PASS) {
            float y = h * 0.800f;
            float bh = h * 0.058f;
            passX0 = w * 0.04f;
            passY0 = y;
            passX1 = w * 0.96f;
            passY1 = y + bh;
            boolean ready = pickCount == 3;
            paint.setColor(ready ? GOLD : 0x22FFFFFF);
            rect.set(passX0, passY0, passX1, passY1);
            canvas.drawRoundRect(rect, bh / 2f, bh / 2f, paint);
            if (!ready) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.003f);
                paint.setColor(GOLD_DARK);
                canvas.drawRoundRect(rect, bh / 2f, bh / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setColor(ready ? 0xFF1A1200 : MUTED);
            text.setTextSize(w * 0.030f);
            text.setFakeBoldText(ready);
            String label = ready ? "Pass " + game.passName() + " ›"
                    : "Pick " + (3 - pickCount) + " more";
            canvas.drawText(label, (w - text.measureText(label)) / 2f, y + bh * 0.63f, text);
            text.setFakeBoldText(false);
            return;
        }
        passX1 = 0;
        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        String hint = game.phase == Hearts.HAND_OVER
                ? "Next hand in a moment"
                : game.phase == Hearts.MATCH_OVER ? "Lowest score wins the table"
                : game.turn == 0 ? "Tap a card to play it" : "The table is playing";
        canvas.drawText(hint, (w - text.measureText(hint)) / 2f, h * 0.925f, text);
    }

    // ------------------------------------------------------------------ cards

    private void drawCard(Canvas canvas, float x, float y, float w, float h, int card,
                          boolean selected, boolean playable) {
        float radius = w * 0.13f;
        rect.set(x, y, x + w, y + h);
        paint.setColor(0xFFF6F1E2);
        canvas.drawRoundRect(rect, radius, radius, paint);
        if (selected) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(3f, w * 0.05f));
            paint.setColor(GOLD);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.014f));
        paint.setColor(playable ? 0x66F7C948 : 0x33000000);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        int ink = Hearts.red(card) ? 0xFFB3241C : 0xFF15120E;
        text.setColor(ink);
        text.setFakeBoldText(true);
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(w * 0.40f);
        String rank = Hearts.rankText(card);
        canvas.drawText(rank, x + w * 0.10f, y + h * 0.30f, text);
        text.setTextSize(w * 0.36f);
        canvas.drawText(Hearts.suitGlyph(card), x + w * 0.11f, y + h * 0.57f, text);
        text.setTextSize(w * 0.52f);
        String big = Hearts.suitGlyph(card);
        canvas.drawText(big, x + w * 0.90f - text.measureText(big), y + h * 0.93f, text);
        text.setFakeBoldText(false);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return true;
        }
        float x = event.getX();
        float y = event.getY();

        if (game.phase == Hearts.PASS) {
            if (passX1 > passX0 && y >= passY0 && y <= passY1 && x >= passX0 && x <= passX1) {
                if (pickCount == 3) {
                    int[] cards = new int[3];
                    int n = 0;
                    for (int i = 0; i < 13 && n < 3; i++) {
                        if (picked[i]) {
                            cards[n++] = game.hand[0].get(i);
                        }
                    }
                    if (game.choosePass(0, cards)) {
                        afterDeal();
                    }
                }
                return true;
            }
            int idx = cardAt(x, y);
            if (idx >= 0) {
                if (picked[idx]) {
                    picked[idx] = false;
                    pickCount--;
                } else if (pickCount < 3) {
                    picked[idx] = true;
                    pickCount++;
                } else {
                    TableFeedback.reject(this);
                }
                invalidate();
                announceState();
            }
            return true;
        }

        if (game.phase == Hearts.PLAY && game.turn == 0) {
            int idx = cardAt(x, y);
            if (idx >= 0 && idx < game.hand[0].size()) {
                int card = game.hand[0].get(idx);
                if (game.legal(0).contains(card)) {
                    playCard(0, card);
                } else {
                    TableFeedback.reject(this);
                }
            }
        }
        return true;
    }

    private int cardAt(float x, float y) {
        int count = game.hand[0].size();
        float cw = getWidth() * 0.105f;
        float ch = cw * 1.4f;
        float step = (getWidth() * 0.94f - cw) / 12f;
        float x0 = getWidth() * 0.03f;
        for (int i = count - 1; i >= 0; i--) {
            float cx = x0 + step * i;
            float top = handTop - (game.phase == Hearts.PASS && picked[i]
                    ? getHeight() * 0.032f : 0);
            if (x >= cx && x <= cx + cw && y >= top && y <= top + ch) {
                return i;
            }
        }
        return -1;
    }
}
