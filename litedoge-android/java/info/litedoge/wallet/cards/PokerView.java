package info.litedoge.wallet.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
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
 * The shibe hold'em table: four seats, a community board and one row of actions, drawn with
 * Canvas primitives. The view owns the hand, the bots and their timing; the activity only hears
 * about finished hands so it can settle a tournament.
 */
public final class PokerView extends View implements TableSession {

    public interface Listener {
        /** Called once after every hand, with the table as it stands. */
        void onHandDone(Holdem h);

        /** Called when the table has a single player left with chips. */
        void onGameOver(Holdem h);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int OK = 0xFF5FD68A;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final String[] buttonLabels = new String[4];
    private int buttonCount;
    private int nextBlind;

    private Holdem game;
    private final PokerAI[] bots;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final String[] names;
    private final int[] startStacks;
    private final int startBlind;
    private final boolean tournament;

    private boolean notified;
    private boolean gameOverNotified;
    private long handStartedAt;

    private final Runnable nextHand = new Runnable() {
        public void run() {
            if (!game.gameOver) {
                newHand();
            }
        }
    };

    private final Runnable botTurn = new Runnable() {
        public void run() {
            stepBot();
        }
    };

    public PokerView(Context context, String[] names, int[] stacks, int bigBlind,
                     boolean tournament, Listener listener) {
        super(context);
        this.names = names;
        this.startStacks = stacks.clone();
        this.startBlind = Math.max(2, bigBlind);
        this.tournament = tournament;
        this.listener = listener;
        this.game = new Holdem(names, stacks, this.startBlind, System.nanoTime());
        this.bots = new PokerAI[names.length];
        for (int i = 1; i < names.length; i++) {
            bots[i] = new PokerAI(System.nanoTime() + i * 977L, 0.3f + (i % 3) * 0.18f);
        }
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public Holdem game() {
        return game;
    }

    // ------------------------------------------------------------------ hands

    public void start() {
        handStartedAt = System.currentTimeMillis();
        game.startHand();
        afterAction();
        invalidate();
    }

    private void newHand() {
        ui.removeCallbacks(nextHand);
        ui.removeCallbacks(botTurn);
        notified = false;
        handStartedAt = System.currentTimeMillis();
        if (nextBlind > 0) {
            game.setBigBlind(nextBlind);
        }
        game.startHand();
        afterAction();
        invalidate();
    }

    /** Set by the tournament screen before the next deal, as the level rises. */
    public void setNextBlind(int bigBlind) {
        nextBlind = bigBlind;
    }

    /** Casual table: fresh stacks and a fresh deck. */
    public void newTable() {
        if (tournament) {
            return;
        }
        ui.removeCallbacks(nextHand);
        ui.removeCallbacks(botTurn);
        game = new Holdem(names, startStacks, startBlind, System.nanoTime());
        notified = false;
        gameOverNotified = false;
        start();
    }

    private void afterAction() {
        invalidate();
        if (game.handOver) {
            if (!notified) {
                notified = true;
                announceForAccessibility(game.lastWinner == 0
                        ? "Hand settled. You win the pot of " + game.lastPot + "."
                        : "Hand settled. " + (game.lastWinner > 0
                        ? game.seats[game.lastWinner].name + " wins the pot." : "No winner."));
                if (listener != null) {
                    listener.onHandDone(game);
                }
            }
            if (game.gameOver) {
                if (!gameOverNotified && listener != null) {
                    gameOverNotified = true;
                    listener.onGameOver(game);
                }
                return;
            }
            ui.removeCallbacks(nextHand);
            ui.postDelayed(nextHand, TablePrefs.delay(getContext(), 2800L));
            return;
        }
        if (game.actor > 0) {
            ui.removeCallbacks(botTurn);
            ui.postDelayed(botTurn, TablePrefs.delay(getContext(),
                    620L + (game.actor * 97L) % 300L));
        } else if (game.actor == 0) {
            announceForAccessibility("Your action. Pot " + game.potTotal() + ".");
        }
    }

    private void stepBot() {
        int seat = game.actor;
        if (game.handOver || seat <= 0 || seat >= bots.length) {
            return;
        }
        int[] move = bots[seat].decide(game);
        game.act(move[0], move[1]);
        afterAction();
    }

    public void humanAct(int kind, int raiseTo) {
        if (game.handOver || game.actor != 0) {
            return;
        }
        game.act(kind, raiseTo);
        afterAction();
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacks(nextHand);
        ui.removeCallbacks(botTurn);
    }

    @Override
    public void resumeTable() {
        if (game != null) {
            afterAction();
        }
    }

    @Override
    public Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(Serializable state) {
        if (!(state instanceof Holdem)) {
            return;
        }
        ui.removeCallbacks(nextHand);
        ui.removeCallbacks(botTurn);
        game = (Holdem) state;
        // A restored settled hand is announced and advanced, not settled a second time.
        notified = game.handOver;
        gameOverNotified = game.gameOver;
        handStartedAt = System.currentTimeMillis();
        afterAction();
        invalidate();
        announceForAccessibility("Poker restored. " + tableStatus());
    }

    @Override
    public String tableStatus() {
        if (game.gameOver) {
            return game.seats[0].out ? "Out of chips" : "Table won";
        }
        if (game.handOver) {
            return "Hand settled";
        }
        if (game.actor == 0) {
            return "Your action";
        }
        return game.actor > 0 ? game.seats[game.actor].name + " to act" : "Waiting";
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(nextHand);
        ui.removeCallbacks(botTurn);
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

        float top = h * 0.055f;
        drawHeader(canvas, w, top);

        float tableTop = h * 0.155f;
        float tableBottom = h * 0.555f;
        drawFelt(canvas, w, tableTop, tableBottom);
        drawPot(canvas, w, h, tableTop, tableBottom);
        drawBoard(canvas, w, h);
        drawSeats(canvas, w, h);
        drawHuman(canvas, w, h);
        drawControls(canvas, w, h);
        drawFooter(canvas, w, h);
        LdogeArena.brandFooter(canvas, w, h);
    }

    private void drawHeader(Canvas canvas, int w, float top) {
        text.setColor(GOLD);
        text.setTextSize(w * 0.058f);
        text.setFakeBoldText(true);
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f,
                top + w * 0.05f, w * 0.058f);
        canvas.drawText("SHIBE HOLD'EM", tx, top + w * 0.05f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.028f);
        String sub = tournament
                ? "Tournament sit-and-go · rising blinds"
                : "Practice table · chips have no value";
        canvas.drawText(sub, tx, top + w * 0.088f, text);
        mono.setColor(GOLD);
        mono.setTextSize(w * 0.030f);
        canvas.drawText("BLINDS " + (game.bigBlind / 2) + "/" + game.bigBlind,
                w * 0.95f - mono.measureText("BLINDS " + (game.bigBlind / 2) + "/" + game.bigBlind),
                top + w * 0.05f, mono);
    }

    private void drawFelt(Canvas canvas, int w, float top, float bottom) {
        LdogeArena.table(canvas, w * 0.035f, top, w * 0.965f, bottom);
    }

    private void drawPot(Canvas canvas, int w, int h, float top, float bottom) {
        int pot = game.potTotal();
        mono.setColor(0xFFFFE79A);
        mono.setTextSize(w * 0.040f);
        String label = "POT " + pot;
        float potY = bottom - w * 0.150f;
        canvas.drawText(label, (w - mono.measureText(label)) / 2f, potY, mono);
        String st;
        if (game.street == Holdem.PREFLOP) {
            st = "PRE-FLOP";
        } else if (game.street < Holdem.SHOWDOWN) {
            st = game.street == Holdem.FLOP ? "FLOP"
                    : game.street == Holdem.TURN ? "TURN" : "RIVER";
        } else {
            st = "SHOWDOWN";
        }
        text.setColor(MUTED);
        text.setTextSize(w * 0.026f);
        canvas.drawText(st, (w - text.measureText(st)) / 2f, potY + w * 0.040f, text);
    }

    private void drawBoard(Canvas canvas, int w, int h) {
        float cw = w * 0.105f;
        float ch = cw * 1.4f;
        float gap = w * 0.012f;
        float total = 5 * cw + 4 * gap;
        float x = (w - total) / 2f;
        float y = h * 0.300f;
        for (int i = 0; i < 5; i++) {
            if (i < game.boardCount) {
                drawCard(canvas, x, y, cw, ch, game.board[i], false);
            } else {
                rect.set(x, y, x + cw, y + ch);
                paint.setColor(0x22FFFFFF);
                canvas.drawRoundRect(rect, cw * 0.12f, cw * 0.12f, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                paint.setColor(0x33F7C948);
                canvas.drawRoundRect(rect, cw * 0.12f, cw * 0.12f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            x += cw + gap;
        }
    }

    private void drawSeats(Canvas canvas, int w, int h) {
        int seats = game.seats.length;
        for (int i = 1; i < seats; i++) {
            float cx = w * (0.18f + 0.32f * (i - 1));
            float cy = h * 0.19f;
            drawSeat(canvas, w, h, i, cx, cy, true);
        }
    }

    private void drawSeat(Canvas canvas, int w, int h, int seat, float cx, float cy, boolean top) {
        Holdem.Seat s = game.seats[seat];
        float cw = w * 0.072f;
        float ch = cw * 1.4f;
        boolean turn = !game.handOver && game.actor == seat;
        boolean show = game.showdown && s.inHand();
        if (turn) {
            paint.setColor(0x33F7C948);
            canvas.drawCircle(cx, cy - h * 0.005f, w * 0.115f, paint);
        }
        float x = cx - cw - w * 0.006f;
        if (s.hole[0] != null) {
            drawCard(canvas, x, cy - ch / 2f, cw, ch, s.hole[0], !show);
            drawCard(canvas, x + cw + w * 0.012f, cy - ch / 2f, cw, ch, s.hole[1], !show);
        } else {
            for (int k = 0; k < 2; k++) {
                rect.set(x + k * (cw + w * 0.012f), cy - ch / 2f,
                        x + k * (cw + w * 0.012f) + cw, cy + ch / 2f);
                paint.setColor(0x1AFFFFFF);
                canvas.drawRoundRect(rect, cw * 0.12f, cw * 0.12f, paint);
            }
        }

        text.setTextSize(w * 0.030f);
        text.setColor(s.out ? 0x66A99C84 : turn ? GOLD : TEXT);
        String name = s.name + (s.out ? " · out" : "");
        canvas.drawText(name, cx - text.measureText(name) / 2f,
                cy + ch / 2f + w * 0.045f, text);
        mono.setTextSize(w * 0.026f);
        mono.setColor(s.out ? 0x55A99C84 : MUTED);
        String stack = s.out ? "" : String.valueOf(s.stack);
        canvas.drawText(stack, cx - mono.measureText(stack) / 2f,
                cy + ch / 2f + w * 0.074f, mono);
        String act = s.lastAction;
        if (s.bet > 0) {
            act = act.length() > 0 ? act + " · " + s.bet : String.valueOf(s.bet);
        }
        if (act.length() > 0 && !game.handOver) {
            text.setColor(turn ? 0xFFFFE79A : 0x99FFF7E6);
            text.setTextSize(w * 0.022f);
            canvas.drawText(act, cx - text.measureText(act) / 2f,
                    cy + ch / 2f + w * 0.100f, text);
        }
        if (show && game.boardCount >= 3) {
            text.setColor(OK);
            text.setTextSize(w * 0.022f);
            String hand = game.handName(seat);
            canvas.drawText(hand, cx - text.measureText(hand) / 2f,
                    cy + ch / 2f + w * 0.132f, text);
        }
    }

    private void drawHuman(Canvas canvas, int w, int h) {
        Holdem.Seat me = game.seats[0];
        float cw = w * 0.125f;
        float ch = cw * 1.4f;
        float y = h * 0.585f;
        boolean turn = !game.handOver && game.actor == 0;
        float x = w / 2f - cw - w * 0.014f;
        if (me.hole[0] != null) {
            drawCard(canvas, x, y, cw, ch, me.hole[0], false);
            drawCard(canvas, x + cw + w * 0.028f, y, cw, ch, me.hole[1], false);
        }
        if (turn) {
            paint.setColor(0x33F7C948);
            rect.set(x - w * 0.03f, y - w * 0.03f, x + (cw + w * 0.028f) * 2f + w * 0.005f,
                    y + ch + w * 0.03f);
            canvas.drawRoundRect(rect, w * 0.05f, w * 0.05f, paint);
        }
        text.setTextSize(w * 0.030f);
        text.setColor(turn ? GOLD : TEXT);
        String label = me.out ? "You · out" : "You · " + me.stack + " chips";
        canvas.drawText(label, (w - text.measureText(label)) / 2f, y + ch + w * 0.048f, text);
        if (me.bet > 0) {
            mono.setColor(GOLD);
            mono.setTextSize(w * 0.024f);
            String bet = "bet " + me.bet;
            canvas.drawText(bet, (w - mono.measureText(bet)) / 2f, y + ch + w * 0.076f, mono);
        }
        if (game.showdown && me.inHand() && game.boardCount >= 3) {
            text.setColor(OK);
            text.setTextSize(w * 0.026f);
            String hand = game.handName(0);
            canvas.drawText(hand, (w - text.measureText(hand)) / 2f,
                    y + ch + w * 0.104f, text);
        }
    }

    private void drawControls(Canvas canvas, int w, int h) {
        buttonCount = 0;
        float y = h * 0.765f;
        float bh = h * 0.058f;
        float margin = w * 0.04f;
        boolean turn = !game.handOver && game.actor == 0;
        if (game.gameOver) {
            addButton(w, y, bh, margin, w - margin, "New table", true);
            return;
        }
        if (game.handOver) {
            addButton(w, y, bh, margin, w - margin, "Next hand ›", true);
            return;
        }
        if (!turn) {
            text.setColor(MUTED);
            text.setTextSize(w * 0.032f);
            String who = game.actor > 0 ? game.seats[game.actor].name : "";
            String line = game.actor > 0 ? who + " is thinking…" : "Hand complete";
            canvas.drawText(line, (w - text.measureText(line)) / 2f, y + bh * 0.65f, text);
            return;
        }
        int call = game.toCall();
        float gap = w * 0.014f;
        float bw = (w - margin * 2 - gap * 3) / 4f;
        addButton(w, y, bh, margin, margin + bw, "Fold", false);
        addButton(w, y, bh, margin + bw + gap, margin + bw * 2 + gap,
                call > 0 ? "Call " + call : "Check", false);
        int raiseTo = game.minRaiseTo();
        addButton(w, y, bh, margin + (bw + gap) * 2, margin + bw * 3 + gap * 2,
                "Raise " + raiseTo, false);
        addButton(w, y, bh, margin + (bw + gap) * 3, w - margin, "All-in", false);
    }

    private final RectF[] buttonRects = new RectF[4];

    private void addButton(int w, float y, float bh, float x0, float x1, String label,
                           boolean primary) {
        if (buttonRects[buttonCount] == null) {
            buttonRects[buttonCount] = new RectF();
        }
        buttonRects[buttonCount].set(x0, y, x1, y + bh);
        buttonLabels[buttonCount] = label;
        buttonCount++;
    }

    private void drawFooter(Canvas canvas, int w, int h) {
        // Buttons are painted after the labels are known.
        for (int i = 0; i < buttonCount; i++) {
            RectF r = buttonRects[i];
            boolean primary = game.handOver || game.gameOver;
            paint.setColor(primary ? GOLD : 0x22FFFFFF);
            canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
            if (!primary) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.003f);
                paint.setColor(GOLD_DARK);
                canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setColor(primary ? 0xFF1A1200 : TEXT);
            text.setTextSize(w * 0.030f);
            text.setFakeBoldText(primary);
            String label = buttonLabels[i];
            canvas.drawText(label, r.centerX() - text.measureText(label) / 2f,
                    r.centerY() + w * 0.011f, text);
            text.setFakeBoldText(false);
        }

        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        String line = game.log.isEmpty() ? "" : game.log.get(game.log.size() - 1);
        if (line.length() > 60) {
            line = line.substring(0, 59) + "…";
        }
        canvas.drawText(line, (w - text.measureText(line)) / 2f, h * 0.930f, text);

        if (game.handOver && !game.gameOver) {
            int winner = game.lastWinner;
            String banner;
            if (winner >= 0 && game.showdown) {
                banner = "WINNER · " + game.seats[winner].name + " · " + game.handName(winner)
                        + " · " + game.lastPot;
            } else if (winner >= 0) {
                banner = game.seats[winner].name + " takes " + game.lastPot + " — everyone folded";
            } else {
                banner = "";
            }
            if (banner.length() > 0) {
                text.setColor(GOLD);
                text.setTextSize(w * 0.028f);
                text.setFakeBoldText(true);
                canvas.drawText(banner, (w - text.measureText(banner)) / 2f, h * 0.745f, text);
                text.setFakeBoldText(false);
            }
        }
    }

    // ------------------------------------------------------------------ pieces

    private void drawCard(Canvas canvas, float x, float y, float w, float h, Card card,
                          boolean hidden) {
        rect.set(x, y, x + w, y + h);
        float radius = w * 0.13f;
        if (hidden) {
            paint.setShader(new LinearGradient(x, y, x + w, y + h,
                    new int[]{0xFF3A2A10, 0xFF6B4C17, 0xFF3A2A10},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, w * 0.03f));
            paint.setColor(0x55FFE79A);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66FFE79A);
            canvas.drawCircle(x + w / 2f, y + h / 2f, w * 0.17f, paint);
            canvas.drawCircle(x + w * 0.34f, y + h * 0.36f, w * 0.10f, paint);
            canvas.drawCircle(x + w * 0.66f, y + h * 0.36f, w * 0.10f, paint);
            return;
        }
        if (card == null) {
            return;
        }
        paint.setColor(0xFFF6F1E2);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.012f));
        paint.setColor(0x33000000);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        int ink = card.red() ? 0xFFB3241C : 0xFF15120E;
        text.setColor(ink);
        text.setTextSize(w * 0.40f);
        text.setFakeBoldText(true);
        String rank = card.rankText();
        canvas.drawText(rank, x + w * 0.09f, y + h * 0.30f, text);
        text.setTextSize(w * 0.38f);
        canvas.drawText(card.suitGlyph(), x + w * 0.10f, y + h * 0.58f, text);
        text.setTextSize(w * 0.44f);
        String big = card.suitGlyph();
        canvas.drawText(big, x + w * 0.92f - text.measureText(big), y + h * 0.94f, text);
        text.setFakeBoldText(false);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (game.gameOver) {
            if (!tournament) {
                newTable();
            }
            return true;
        }
        if (game.handOver) {
            newHand();
            return true;
        }
        if (game.actor != 0) {
            return true;
        }
        for (int i = 0; i < buttonCount; i++) {
            if (buttonRects[i] != null && buttonRects[i].contains(event.getX(), event.getY())) {
                tapButton(i);
                return true;
            }
        }
        return true;
    }

    private void tapButton(int i) {
        int call = game.toCall();
        if (i == 0) {
            humanAct(Holdem.FOLD, 0);
        } else if (i == 1) {
            humanAct(call > 0 ? Holdem.CALL : Holdem.CHECK, 0);
        } else if (i == 2) {
            int to = game.currentBet + Math.max(game.minRaise,
                    (int) (game.potTotal() * 0.55f));
            to = Math.min(to, game.maxRaiseTo());
            humanAct(Holdem.RAISE, to);
        } else {
            humanAct(Holdem.RAISE, game.maxRaiseTo());
        }
    }
}
