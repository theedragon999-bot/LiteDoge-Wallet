package info.litedoge.wallet.spades;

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

import info.litedoge.wallet.table.TablePrefs;
import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The spades table: partner at the top, the two opponents at the sides, your hand fanned at the
 * bottom. The view owns the bots and their timing; the activity only hears about the end of a
 * match so it can settle a tournament.
 */
public final class SpadesView extends View implements TableSession {

    public interface Listener {
        void onMatchOver(Spades g);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int CARD = 0xFFF6F1E2;
    private static final int RED = 0xFFD23B34;
    private static final int INK = 0xFF1A1A1A;
    private static final int DANGER = 0xFFFF6B5E;
    private static final int OK = 0xFF5FD68A;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private Spades game;
    private final SpadesAI[] bots = new SpadesAI[4];
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final boolean tournament;

    private boolean notified;
    private boolean showRules;
    private String lastAnnounced = "";

    private float w;
    private float h;
    private float tableTop;
    private float tableBottom;
    private float handTop;
    private float cardW;
    private float cardH;
    private float cardStep;

    private final Runnable botTick = new Runnable() {
        public void run() {
            stepBot();
        }
    };

    private final Runnable nextHand = new Runnable() {
        public void run() {
            if (game.phase == Spades.HAND_OVER) {
                game.startHand();
                invalidate();
                pump();
            }
        }
    };

    public SpadesView(Context context, boolean tournament, Listener listener) {
        super(context);
        this.tournament = tournament;
        this.listener = listener;
        this.game = new Spades(System.nanoTime());
        for (int i = 0; i < 4; i++) {
            bots[i] = new SpadesAI(System.nanoTime() + i * 7919L);
        }
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public Spades game() {
        return game;
    }

    // ------------------------------------------------------------------ flow

    public void start() {
        lastAnnounced = "";
        game.startHand();
        invalidate();
        pump();
    }

    public void restart() {
        ui.removeCallbacks(botTick);
        ui.removeCallbacks(nextHand);
        notified = false;
        lastAnnounced = "";
        game.restart();
        invalidate();
        pump();
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacks(botTick);
        ui.removeCallbacks(nextHand);
    }

    @Override
    public void resumeTable() {
        pump();
    }

    @Override
    public Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(Serializable state) {
        if (!(state instanceof Spades)) {
            return;
        }
        game = (Spades) state;
        notified = false;
        showRules = false;
        lastAnnounced = "";
        invalidate();
        pump();
    }

    @Override
    public String tableStatus() {
        if (game.phase == Spades.MATCH_OVER) {
            return "Match over";
        }
        if (game.phase == Spades.HAND_OVER) {
            return "Hand complete";
        }
        if (game.phase == Spades.BID) {
            return game.turn == 0 ? "Your bid" : game.names[game.turn] + " is bidding";
        }
        return game.turn == 0 ? "Your turn" : game.names[game.turn] + " is playing";
    }

    private void pump() {
        ui.removeCallbacks(botTick);
        ui.removeCallbacks(nextHand);
        announceState();
        if (game.phase == Spades.BID && game.turn != 0) {
            ui.postDelayed(botTick, TablePrefs.delay(getContext(), 650));
        } else if (game.phase == Spades.PLAY && game.turn != 0) {
            ui.postDelayed(botTick, TablePrefs.delay(getContext(), 720));
        } else if (game.phase == Spades.HAND_OVER) {
            ui.postDelayed(nextHand, TablePrefs.delay(getContext(), 2300));
        } else if (game.phase == Spades.MATCH_OVER && !notified) {
            notified = true;
            listener.onMatchOver(game);
        }
    }

    private void announceState() {
        String msg = "";
        if (game.phase == Spades.MATCH_OVER) {
            msg = "Match over.";
        } else if (game.phase == Spades.HAND_OVER) {
            msg = "Hand complete.";
        } else if (game.phase == Spades.BID && game.turn == 0) {
            msg = "Your bid.";
        } else if (game.phase == Spades.PLAY && game.turn == 0) {
            msg = "Your turn. Tap a legal card.";
        }
        String key = msg + "|" + game.phase + "|" + game.handsPlayed + "|"
                + game.cardsPlayed + "|" + game.trickSize + "|" + game.turn + "|"
                + game.bidsPlaced;
        if (msg.length() == 0 || key.equals(lastAnnounced)) {
            return;
        }
        lastAnnounced = key;
        announceForAccessibility(msg);
    }

    private void stepBot() {
        int seat = game.turn;
        if (game.phase == Spades.BID) {
            game.bid(seat, bots[seat].bid(game, seat));
        } else if (game.phase == Spades.PLAY) {
            int card = bots[seat].play(game, seat);
            if (card >= 0) {
                game.play(seat, card);
            }
        }
        invalidate();
        pump();
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) {
            return true;
        }
        float x = event.getX();
        float y = event.getY();
        if (showRules) {
            showRules = false;
            invalidate();
            return true;
        }
        if (x > w - w * 0.12f && y < h * 0.06f) {
            showRules = true;
            invalidate();
            return true;
        }
        if (game.phase == Spades.BID && game.turn == 0 && y > h * 0.67f) {
            int bid = hitBid(x, y);
            if (bid >= 0) {
                game.bid(0, bid);
                invalidate();
                pump();
            }
            return true;
        }
        if (game.phase == Spades.PLAY && game.turn == 0) {
            int card = hitCard(x, y);
            if (card >= 0) {
                if (game.play(0, card)) {
                    invalidate();
                    pump();
                } else {
                    game.message = "You must follow " + suitName(Spades.suit(game.played[game.trickLead])) + " if you can";
                    invalidate();
                }
            }
        }
        return true;
    }

    private int hitBid(float x, float y) {
        for (int i = 0; i < 14; i++) {
            RectF r = bidRect(i);
            if (r.contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private int hitCard(float x, float y) {
        for (int i = game.hand[0].size() - 1; i >= 0; i--) {
            RectF r = cardRect(i);
            if (r.contains(x, y)) {
                return game.hand[0].get(i);
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ layout

    private float cardWidth() {
        return w * 0.085f;
    }

    private float cardHeight() {
        return cardWidth() * 1.45f;
    }

    private RectF cardRect(int index) {
        int n = game.hand[0].size();
        float cw = cardWidth();
        float step = n <= 1 ? 0 : Math.min(cw * 0.78f, (w * 0.90f - cw) / (n - 1));
        float total = cw + step * (n - 1);
        float x = (w - total) / 2f + index * step;
        return new RectF(x, handTop, x + cw, handTop + cardHeight());
    }

    private RectF bidRect(int value) {
        int row = value / 7;
        int col = value % 7;
        float gap = w * 0.012f;
        float cw = (w * 0.90f - gap * 6) / 7f;
        float ch = h * 0.058f;
        float x = w * 0.05f + col * (cw + gap);
        float y = h * 0.756f + row * (ch + h * 0.014f);
        return new RectF(x, y, x + cw, y + ch);
    }

    // ------------------------------------------------------------------ draw

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        w = getWidth();
        h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        tableTop = h * 0.180f;
        tableBottom = h * 0.700f;
        handTop = h * 0.780f;
        cardW = cardWidth();
        cardH = cardHeight();
        cardStep = 0;

        LdogeArena.background(canvas, w, h);

        drawHeader(canvas);
        drawScores(canvas);
        drawTable(canvas);
        drawSeats(canvas);
        drawTrick(canvas);
        if (game.phase == Spades.BID && game.turn == 0) {
            drawBidding(canvas);
        } else {
            drawHand(canvas);
            drawStatus(canvas);
        }
        LdogeArena.brandFooter(canvas, w, h);
        if (game.phase == Spades.HAND_OVER) {
            drawHandOver(canvas);
        }
        if (showRules) {
            drawRules(canvas);
        }
    }

    private void drawHeader(Canvas canvas) {
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.062f);
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f, h * 0.052f,
                w * 0.062f);
        canvas.drawText("SPADES", tx, h * 0.052f, text);

        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.026f);
        canvas.drawText("Partners · spades trump · first to four hands", tx, h * 0.080f,
                text);

        fill.setColor(0x1FF7C948);
        rect.set(w - w * 0.115f, h * 0.012f, w - w * 0.03f, h * 0.042f);
        canvas.drawRoundRect(rect, w * 0.02f, w * 0.02f, fill);
        text.setColor(GOLD);
        text.setTextSize(w * 0.030f);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        canvas.drawText("?", w - w * 0.087f, h * 0.035f, text);
    }

    private void drawScores(Canvas canvas) {
        float top = h * 0.100f;
        float bottom = h * 0.158f;
        teamBox(canvas, w * 0.05f, top, w * 0.475f, bottom, 0, "YOU + CHONK");
        teamBox(canvas, w * 0.525f, top, w * 0.95f, bottom, 1, "DOGE + HOWL");
    }

    private void teamBox(Canvas canvas, float l, float t, float r, float b, int team, String name) {
        boolean turnTeam = game.phase != Spades.MATCH_OVER && Spades.teamOf(game.turn) == team;
        fill.setColor(turnTeam ? 0x24F7C948 : 0x14FFFFFF);
        rect.set(l, t, r, b);
        canvas.drawRoundRect(rect, w * 0.025f, w * 0.025f, fill);
        if (turnTeam) {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(w * 0.003f);
            fill.setColor(0x88F7C948);
            canvas.drawRoundRect(rect, w * 0.025f, w * 0.025f, fill);
            fill.setStyle(Paint.Style.FILL);
        }
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(MUTED);
        text.setTextSize(w * 0.021f);
        canvas.drawText(name, l + w * 0.022f, t + w * 0.030f, text);

        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.046f);
        canvas.drawText(String.valueOf(game.score[team]), l + w * 0.022f, b - w * 0.018f, text);

        mono.setColor(game.bags[team] >= 7 ? DANGER : MUTED);
        mono.setTextSize(w * 0.021f);
        String bags = game.bags[team] + (game.bags[team] == 1 ? " bag" : " bags");
        canvas.drawText(bags, r - w * 0.022f - mono.measureText(bags), b - w * 0.020f, mono);
    }

    private void drawTable(Canvas canvas) {
        LdogeArena.table(canvas, w * 0.04f, tableTop, w * 0.96f, tableBottom);
    }

    private void drawSeats(Canvas canvas) {
        float midY = (tableTop + tableBottom) / 2f;
        seat(canvas, 2, w / 2f, tableTop + h * 0.035f);
        seat(canvas, 1, w * 0.125f, midY);
        seat(canvas, 3, w * 0.875f, midY);
        seat(canvas, 0, w / 2f, tableBottom - h * 0.075f);
    }

    private void seat(Canvas canvas, int s, float cx, float cy) {
        boolean active = game.phase == Spades.PLAY && game.turn == s;
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(w * 0.024f);
        text.setColor(active ? GOLD : s == 0 ? TEXT : MUTED);
        String name = game.names[s];
        canvas.drawText(name, cx - text.measureText(name) / 2f, cy, text);

        String bidText = game.hasBid[s] ? (game.bid[s] == 0 ? "NIL" : "bid " + game.bid[s]) : "bidding";
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(w * 0.020f);
        text.setColor(game.hasBid[s] && game.bid[s] == 0 ? GOLD : MUTED);
        canvas.drawText(bidText, cx - text.measureText(bidText) / 2f, cy + w * 0.030f, text);

        String won = game.tricks[s] + (game.tricks[s] == 1 ? " trick" : " tricks");
        mono.setTextSize(w * 0.019f);
        mono.setColor(game.tricks[s] > 0 ? OK : MUTED);
        canvas.drawText(won, cx - mono.measureText(won) / 2f, cy + w * 0.052f, mono);
    }

    private void drawTrick(Canvas canvas) {
        float cx = w / 2f;
        float cy = (tableTop + tableBottom) / 2f;
        drawPlay(canvas, 2, cx - w * 0.045f, cy - h * 0.078f);
        drawPlay(canvas, 1, cx - w * 0.145f, cy - h * 0.028f);
        drawPlay(canvas, 3, cx + w * 0.055f, cy - h * 0.028f);
        drawPlay(canvas, 0, cx - w * 0.045f, cy + h * 0.030f);
    }

    private void drawPlay(Canvas canvas, int seat, float x, float y) {
        int card = game.played[seat];
        if (card < 0) {
            return;
        }
        drawCard(canvas, x, y, w * 0.09f, w * 0.13f, card, true, false);
    }

    private void drawHand(Canvas canvas) {
        List<Integer> legal = game.phase == Spades.PLAY && game.turn == 0
                ? game.legalMoves(0) : null;
        for (int i = 0; i < game.hand[0].size(); i++) {
            RectF r = cardRect(i);
            boolean playable = legal != null && legal.contains(game.hand[0].get(i));
            drawCard(canvas, r.left, r.top, r.width(), r.height(), game.hand[0].get(i), true,
                    playable);
        }
        int n = game.hand[0].size();
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.022f);
        String label = n + (n == 1 ? " card" : " cards");
        canvas.drawText(label, (w - text.measureText(label)) / 2f, handTop - h * 0.012f, text);
    }

    private void drawCard(Canvas canvas, float x, float y, float cw, float ch, int card,
                          boolean faceUp, boolean lit) {
        fill.setColor(0x33000000);
        rect.set(x + 2, y + 3, x + cw + 2, y + ch + 3);
        canvas.drawRoundRect(rect, cw * 0.13f, cw * 0.13f, fill);
        if (!faceUp) {
            fill.setColor(0xFF143C2B);
            rect.set(x, y, x + cw, y + ch);
            canvas.drawRoundRect(rect, cw * 0.13f, cw * 0.13f, fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(cw * 0.03f);
            fill.setColor(0x66F7C948);
            rect.set(x + cw * 0.08f, y + ch * 0.06f, x + cw * 0.92f, y + ch * 0.94f);
            canvas.drawRoundRect(rect, cw * 0.10f, cw * 0.10f, fill);
            fill.setStyle(Paint.Style.FILL);
            return;
        }
        fill.setColor(CARD);
        rect.set(x, y, x + cw, y + ch);
        canvas.drawRoundRect(rect, cw * 0.13f, cw * 0.13f, fill);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(cw * 0.012f);
        fill.setColor(lit ? GOLD : 0x33000000);
        rect.set(x + 1, y + 1, x + cw - 1, y + ch - 1);
        canvas.drawRoundRect(rect, cw * 0.13f, cw * 0.13f, fill);
        fill.setStyle(Paint.Style.FILL);

        int colour = Spades.isRed(card) ? RED : INK;
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(colour);
        text.setTextSize(cw * 0.36f);
        canvas.drawText(Spades.rankText(card), x + cw * 0.10f, y + ch * 0.30f, text);
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(cw * 0.38f);
        canvas.drawText(Spades.suitGlyph(card), x + cw * 0.09f, y + ch * 0.56f, text);
        text.setTextSize(cw * 0.52f);
        canvas.drawText(Spades.suitGlyph(card), x + cw * 0.50f, y + ch * 0.90f, text);
    }

    private void drawBidding(Canvas canvas) {
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(GOLD);
        text.setTextSize(w * 0.030f);
        String title = "YOUR BID";
        canvas.drawText(title, (w - text.measureText(title)) / 2f, h * 0.732f, text);

        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.022f);
        String hint = "Nil is a promise to take no tricks · worth ±100";
        canvas.drawText(hint, (w - text.measureText(hint)) / 2f, h * 0.925f, text);

        for (int i = 0; i < 14; i++) {
            RectF r = bidRect(i);
            fill.setColor(0x18F7C948);
            canvas.drawRoundRect(r, r.height() * 0.28f, r.height() * 0.28f, fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(w * 0.0022f);
            fill.setColor(0x66F7C948);
            canvas.drawRoundRect(r, r.height() * 0.28f, r.height() * 0.28f, fill);
            fill.setStyle(Paint.Style.FILL);
            text.setTypeface(i == 0 ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-black", Typeface.NORMAL));
            text.setColor(i == 0 ? GOLD : TEXT);
            text.setTextSize(i == 0 ? r.height() * 0.34f : r.height() * 0.44f);
            String label = i == 0 ? "NIL" : String.valueOf(i);
            canvas.drawText(label, r.centerX() - text.measureText(label) / 2f,
                    r.centerY() + text.getTextSize() * 0.36f, text);
            text.setTypeface(Typeface.DEFAULT);
        }
    }

    private void drawStatus(Canvas canvas) {
        String message;
        if (game.phase == Spades.MATCH_OVER) {
            message = "Match over";
        } else if (game.phase == Spades.HAND_OVER) {
            message = "Hand " + game.handsPlayed + " scored";
        } else if (game.phase == Spades.BID && game.turn != 0) {
            message = game.names[game.turn] + " is bidding…";
        } else if (game.phase == Spades.PLAY && game.turn != 0) {
            message = game.names[game.turn] + " is playing…";
        } else if (game.message.length() > 0) {
            message = game.message;
        } else if (game.phase == Spades.PLAY && game.turn == 0) {
            message = game.trickSize == 0 ? "Your lead" : "Your play";
        } else {
            message = "Spades " + (game.spadesBroken ? "broken" : "not broken yet");
        }
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(w * 0.026f);
        text.setColor(game.message.toLowerCase().contains("must") ? DANGER : MUTED);
        canvas.drawText(message, (w - text.measureText(message)) / 2f, h * 0.893f, text);

        mono.setTextSize(w * 0.020f);
        mono.setColor(game.spadesBroken ? GOLD_DARK : MUTED);
        String broken = game.spadesBroken ? "SPADES BROKEN" : "SPADES UNBROKEN";
        canvas.drawText(broken, (w - mono.measureText(broken)) / 2f, h * 0.925f, mono);
    }

    private void drawHandOver(Canvas canvas) {
        float top = h * 0.30f;
        float bottom = h * 0.58f;
        rect.set(w * 0.10f, top, w * 0.90f, bottom);
        fill.setColor(0xF20A1A12);
        canvas.drawRoundRect(rect, w * 0.04f, w * 0.04f, fill);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(w * 0.003f);
        fill.setColor(0x88F7C948);
        canvas.drawRoundRect(rect, w * 0.04f, w * 0.04f, fill);
        fill.setStyle(Paint.Style.FILL);

        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.040f);
        String title = "HAND " + game.handsPlayed;
        canvas.drawText(title, (w - text.measureText(title)) / 2f, top + h * 0.052f, text);

        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(w * 0.030f);
        text.setColor(TEXT);
        String you = "Your team " + signed(game.lastHand[0]) + " · " + game.score[0];
        canvas.drawText(you, (w - text.measureText(you)) / 2f, top + h * 0.098f, text);

        text.setColor(MUTED);
        text.setTextSize(w * 0.027f);
        String them = "They " + signed(game.lastHand[1]) + " · " + game.score[1];
        canvas.drawText(them, (w - text.measureText(them)) / 2f, top + h * 0.128f, text);

        text.setColor(GOLD_DARK);
        text.setTextSize(w * 0.024f);
        String next = "Dealing the next hand…";
        canvas.drawText(next, (w - text.measureText(next)) / 2f, bottom - h * 0.022f, text);
    }

    private void drawRules(Canvas canvas) {
        rect.set(w * 0.06f, h * 0.18f, w * 0.94f, h * 0.78f);
        fill.setColor(0xFA0A1A12);
        canvas.drawRoundRect(rect, w * 0.04f, w * 0.04f, fill);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(w * 0.003f);
        fill.setColor(0x88F7C948);
        canvas.drawRoundRect(rect, w * 0.04f, w * 0.04f, fill);
        fill.setStyle(Paint.Style.FILL);

        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setColor(GOLD);
        text.setTextSize(w * 0.040f);
        canvas.drawText("HOW SPADES WORKS", w * 0.10f, h * 0.235f, text);

        text.setTypeface(Typeface.DEFAULT);
        text.setColor(TEXT);
        text.setTextSize(w * 0.026f);
        String[] lines = {
                "Spades are trump and can't be led until someone",
                "plays one off-suit. Follow suit when you can.",
                "",
                "Make your team's bid: 10 a trick plus 1 for each",
                "overtrick (a bag). Ten bags cost 100.",
                "",
                "A nil bid pays 100 if you take no tricks,",
                "and costs 100 if you take one.",
                "",
                "Four hands. The higher score takes the match.",
        };
        float y = h * 0.285f;
        for (String line : lines) {
            canvas.drawText(line, w * 0.10f, y, text);
            y += w * 0.044f;
        }

        text.setColor(GOLD_DARK);
        text.setTextSize(w * 0.024f);
        String close = "Tap anywhere to close";
        canvas.drawText(close, (w - text.measureText(close)) / 2f, h * 0.745f, text);
    }

    private static String signed(int v) {
        return v >= 0 ? "+" + v : String.valueOf(v);
    }

    private static String suitName(int suit) {
        switch (suit) {
            case Spades.CLUBS:
                return "clubs";
            case Spades.DIAMONDS:
                return "diamonds";
            case Spades.HEARTS:
                return "hearts";
            default:
                return "spades";
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ui.removeCallbacks(botTick);
        ui.removeCallbacks(nextHand);
    }
}
