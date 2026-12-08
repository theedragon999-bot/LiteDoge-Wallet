package info.litedoge.wallet.euchre;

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

import java.util.List;

import info.litedoge.wallet.table.TableFeedback;
import info.litedoge.wallet.table.TablePrefs;
import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The euchre table: four seats, your five cards, the turned-up card and one row of bidding or
 * play buttons. Canvas only; the view owns the match and the bots, the activity only hears about
 * the end of it.
 */
public final class EuchreView extends View implements TableSession {

    public interface Listener {
        void onMatchOver(boolean humanWon);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int DANGER = 0xFFFF6B5E;
    private static final int OK = 0xFF5FD68A;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF[] handRects = new RectF[6];
    private final RectF[] buttonRects = new RectF[6];
    private final String[] buttonLabels = new String[6];
    private final int[] buttonAction = new int[6];
    private int buttonCount;

    private static final int ACT_ORDER = 0;
    private static final int ACT_PASS = 1;
    private static final int ACT_ALONE = 2;
    private static final int ACT_SUIT = 3;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final EuchreAI[] bots = new EuchreAI[4];
    private final Listener listener;
    private final boolean tournament;

    private Euchre game;
    private boolean aloneWanted;
    private boolean overNotified;
    private String lastAnnounced;
    private int handCards;
    private float handX;
    private float handY;
    private float handW;
    private float handH;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (game == null || game.gameOver) {
                return;
            }
            if (game.phase == Euchre.DISCARD) {
                if (game.dealer != 0) {
                    bots[game.dealer].act(game);
                }
            } else if (game.turn != 0) {
                bots[game.turn].act(game);
            }
            invalidate();
            schedule();
        }
    };

    private final Runnable nextHand = new Runnable() {
        public void run() {
            if (game != null && !game.gameOver) {
                game.nextHand();
                invalidate();
                schedule();
            }
        }
    };

    public EuchreView(Context context, boolean tournament, Listener listener) {
        super(context);
        this.tournament = tournament;
        this.listener = listener;
        for (int i = 1; i < bots.length; i++) {
            bots[i] = new EuchreAI(System.nanoTime() + i * 7919L, 0.10 + i * 0.025);
        }
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
        startMatch();
    }

    public Euchre game() {
        return game;
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacks(tick);
        ui.removeCallbacks(nextHand);
    }

    @Override
    public void resumeTable() {
        schedule();
    }

    @Override
    public java.io.Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(java.io.Serializable state) {
        if (!(state instanceof Euchre)) {
            return;
        }
        ui.removeCallbacks(tick);
        ui.removeCallbacks(nextHand);
        game = (Euchre) state;
        overNotified = false;
        aloneWanted = false;
        lastAnnounced = null;
        invalidate();
        schedule();
    }

    @Override
    public String tableStatus() {
        if (game == null) {
            return "Table ready";
        }
        if (game.gameOver) {
            return "Match complete";
        }
        if (game.phase == Euchre.HAND_OVER) {
            return "Hand settled";
        }
        if (game.phase == Euchre.DISCARD && game.dealer == 0) {
            return "Your discard";
        }
        if ((game.phase == Euchre.BID1 || game.phase == Euchre.BID2) && game.turn == 0) {
            return "Your bid";
        }
        if (game.phase == Euchre.PLAY && game.turn == 0) {
            return "Your turn";
        }
        return game.name(game.phase == Euchre.DISCARD ? game.dealer : game.turn)
                + " is playing";
    }

    private void announceState() {
        String status;
        if (game.gameOver) {
            status = game.winnerTeam == 0 ? "Match won" : "Match lost";
        } else if (game.phase == Euchre.HAND_OVER) {
            if (game.lastTeam == 0) {
                status = "Hand won, plus " + game.lastPoints;
            } else if (game.lastTeam == 1) {
                status = "Hand lost, them plus " + game.lastPoints;
            } else {
                status = "Hand settled";
            }
        } else if (game.phase == Euchre.DISCARD && game.dealer == 0) {
            status = "Your discard";
        } else if ((game.phase == Euchre.BID1 || game.phase == Euchre.BID2)
                && game.turn == 0) {
            status = "Your bid";
        } else if (game.phase == Euchre.PLAY && game.turn == 0) {
            status = "Your turn";
        } else {
            lastAnnounced = null;
            return;
        }
        if (!status.equals(lastAnnounced)) {
            lastAnnounced = status;
            announceForAccessibility(status);
        }
    }

    public void startMatch() {
        ui.removeCallbacks(tick);
        ui.removeCallbacks(nextHand);
        game = new Euchre(System.nanoTime());
        overNotified = false;
        aloneWanted = false;
        lastAnnounced = null;
        invalidate();
        schedule();
    }

    private void schedule() {
        ui.removeCallbacks(tick);
        ui.removeCallbacks(nextHand);
        if (game == null) {
            return;
        }
        announceState();
        if (game.gameOver) {
            if (!overNotified) {
                overNotified = true;
                if (listener != null) {
                    listener.onMatchOver(game.winnerTeam == 0);
                }
            }
            return;
        }
        if (game.phase == Euchre.HAND_OVER) {
            ui.postDelayed(nextHand, TablePrefs.delay(getContext(), 2600L));
            return;
        }
        if (game.phase == Euchre.DISCARD && game.dealer != 0) {
            ui.postDelayed(tick, TablePrefs.delay(getContext(), 850L));
            return;
        }
        boolean bidding = game.phase == Euchre.BID1 || game.phase == Euchre.BID2;
        if ((bidding || game.phase == Euchre.PLAY) && game.turn != 0) {
            ui.postDelayed(tick, TablePrefs.delay(getContext(), 700L + (game.turn * 90L)));
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(tick);
        ui.removeCallbacks(nextHand);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || game == null) {
            return;
        }
        LdogeArena.background(canvas, w, h);

        drawHeader(canvas, w, h);
        drawFelt(canvas, w, h);
        drawSeats(canvas, w, h);
        drawTrick(canvas, w, h);
        drawHand(canvas, w, h);
        drawPanel(canvas, w, h);
        LdogeArena.brandFooter(canvas, w, h);
    }

    private void drawHeader(Canvas canvas, int w, int h) {
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setFakeBoldText(true);
        text.setColor(GOLD);
        text.setTextSize(w * 0.058f);
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f, h * 0.060f,
                w * 0.058f);
        canvas.drawText("EUCHRE", tx, h * 0.060f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.027f);
        canvas.drawText(tournament ? "Tournament table \u00b7 first to 10"
                : "Practice \u00b7 partnerships \u00b7 first to 10", tx, h * 0.084f, text);

        mono.setColor(GOLD);
        mono.setTextSize(w * 0.030f);
        String score = "US " + game.score[0] + " \u00b7 THEM " + game.score[1];
        canvas.drawText(score, w * 0.95f - mono.measureText(score), h * 0.060f, mono);
        mono.setColor(MUTED);
        mono.setTextSize(w * 0.024f);
        String hand = "hand " + game.handNumber;
        canvas.drawText(hand, w * 0.95f - mono.measureText(hand), h * 0.084f, mono);
    }

    private void drawFelt(Canvas canvas, int w, int h) {
        float left = w * 0.035f;
        float right = w * 0.965f;
        float top = h * 0.115f;
        float bottom = h * 0.545f;
        LdogeArena.table(canvas, left, top, right, bottom);

        // trump badge and the turned-up card
        mono.setTextSize(w * 0.023f);
        mono.setColor(GOLD);
        canvas.drawText("TRUMP", w * 0.075f, top + w * 0.055f, mono);
        if (game.trump >= 0) {
            text.setColor(game.trump == Euchre.DIAMONDS || game.trump == Euchre.HEARTS
                    ? 0xFFFF7A6B : TEXT);
            text.setTextSize(w * 0.040f);
            canvas.drawText(Euchre.SUIT_NAMES[game.trump],
                    w * 0.075f, top + w * 0.098f, text);
        } else {
            text.setColor(MUTED);
            text.setTextSize(w * 0.030f);
            canvas.drawText("not called yet", w * 0.075f, top + w * 0.096f, text);
        }
        if (game.phase == Euchre.BID1 || game.phase == Euchre.BID2) {
            float cw = w * 0.075f;
            float ch = cw * 1.42f;
            float cx = w * 0.775f;
            float cy = top + w * 0.030f;
            drawCard(canvas, cx, cy, cw, ch, game.upCard, false);
            text.setColor(MUTED);
            text.setTextSize(w * 0.020f);
            String up = "TURNED UP";
            canvas.drawText(up, cx + cw / 2f - text.measureText(up) / 2f,
                    cy + ch + w * 0.030f, text);
        }
    }

    private void drawSeats(Canvas canvas, int w, int h) {
        // partner across the table
        drawSeatLabel(canvas, w, h, 2, w / 2f, h * 0.152f);
        float cw = w * 0.050f;
        float ch = cw * 1.42f;
        float gap = w * 0.006f;
        float total = 5 * cw + 4 * gap;
        float x = w / 2f - total / 2f;
        // On short screens the second label line would reach the card row; drop the cards just enough.
        mono.setTextSize(w * 0.021f);
        float cardsTop = Math.max(h * 0.190f - ch / 2f, h * 0.152f + w * 0.028f
                + mono.getFontMetrics().descent + w * 0.010f);
        if (game.sitOut(2)) {
            sittingOut(canvas, w, w / 2f, h * 0.190f);
        } else {
            for (int i = 0; i < game.handCount[2]; i++) {
                drawBack(canvas, x + i * (cw + gap), cardsTop, cw, ch);
            }
        }
        // left and right
        drawSeatLabel(canvas, w, h, 1, w * 0.10f, h * 0.235f);
        drawSeatLabel(canvas, w, h, 3, w * 0.90f, h * 0.235f);
        for (int side = 1; side <= 3; side += 2) {
            float sx = side == 1 ? w * 0.10f : w * 0.90f;
            if (game.sitOut(side)) {
                sittingOut(canvas, w, sx, h * 0.300f);
                continue;
            }
            float y = h * 0.275f;
            for (int i = 0; i < Math.min(5, game.handCount[side]); i++) {
                drawBack(canvas, sx - cw / 2f, y + i * ch * 0.28f, cw, ch * 0.72f);
            }
        }
        text.setColor(game.turn == 0 && !game.handOver ? GOLD : TEXT);
        text.setTextSize(w * 0.028f);
        String you = game.sitOut(0) ? "You \u00b7 sitting out" : "You";
        canvas.drawText(you, w / 2f - text.measureText(you) / 2f, h * 0.527f, text);
        if (game.dealer == 0) {
            chip(canvas, w, h, w / 2f + w * 0.070f, h * 0.519f);
        } else if (game.dealer == 1) {
            chip(canvas, w, h, w * 0.17f, h * 0.225f);
        } else if (game.dealer == 2) {
            chip(canvas, w, h, w * 0.60f, h * 0.158f);
        } else {
            chip(canvas, w, h, w * 0.80f, h * 0.225f);
        }
    }

    private void drawSeatLabel(Canvas canvas, int w, int h, int seat, float cx, float cy) {
        boolean turnOn = game.turn == seat && game.phase != Euchre.HAND_OVER
                && game.phase != Euchre.GAME_OVER;
        if (turnOn) {
            paint.setColor(0x2EF7C948);
            canvas.drawCircle(cx, cy, w * 0.085f, paint);
        }
        text.setColor(turnOn ? GOLD : TEXT);
        text.setTextSize(w * 0.028f);
        String name = seat == 0 ? "You" : game.name(seat);
        canvas.drawText(name, cx - text.measureText(name) / 2f, cy, text);
        mono.setColor(MUTED);
        mono.setTextSize(w * 0.021f);
        String partner = seat == 2 ? "your partner" : seat == 0 ? "you" : "them";
        canvas.drawText(partner, cx - mono.measureText(partner) / 2f, cy + w * 0.028f, mono);
    }

    private void sittingOut(Canvas canvas, int w, float cx, float y) {
        text.setColor(MUTED);
        text.setTextSize(w * 0.021f);
        String s = "sitting out";
        canvas.drawText(s, cx - text.measureText(s) / 2f, y, text);
    }

    private void chip(Canvas canvas, int w, int h, float x, float y) {
        paint.setColor(0xFFF7C948);
        canvas.drawCircle(x, y, w * 0.020f, paint);
        text.setColor(0xFF1A1200);
        text.setTextSize(w * 0.024f);
        text.setFakeBoldText(true);
        canvas.drawText("D", x - text.measureText("D") / 2f, y + w * 0.008f, text);
        text.setFakeBoldText(false);
    }

    private void drawTrick(Canvas canvas, int w, int h) {
        float cw = w * 0.088f;
        float ch = cw * 1.42f;
        for (int i = 0; i < game.trickCount; i++) {
            int seat = game.trickSeat[i];
            float cx;
            float cy;
            if (seat == 0) {
                cx = w * 0.5f - cw / 2f;
                cy = h * 0.415f;
            } else if (seat == 2) {
                cx = w * 0.5f - cw / 2f;
                cy = h * 0.245f;
            } else if (seat == 1) {
                cx = w * 0.325f;
                cy = h * 0.330f;
            } else {
                cx = w * 0.675f - cw;
                cy = h * 0.330f;
            }
            drawCard(canvas, cx, cy, cw, ch, game.trick[i], false);
        }
        if (game.phase == Euchre.HAND_OVER) {
            text.setFakeBoldText(true);
            text.setTextSize(w * 0.036f);
            text.setColor(game.lastTeam == 0 ? OK : DANGER);
            String line = game.lastTeam == 0 ? "Your side +" + game.lastPoints
                    : "Euchred \u00b7 them +" + game.lastPoints;
            canvas.drawText(line, w / 2f - text.measureText(line) / 2f, h * 0.520f, text);
            text.setFakeBoldText(false);
        }
    }

    private void drawHand(Canvas canvas, int w, int h) {
        handCards = game.handCount[0];
        if (handCards <= 0) {
            return;
        }
        float gap = w * 0.012f;
        handW = Math.min(w * 0.150f, (w * 0.92f - gap * 5f) / 6f);
        handH = handW * 1.42f;
        float total = handCards * handW + (handCards - 1) * gap;
        handX = (w - total) / 2f;
        handY = h * 0.565f;
        List<Integer> legal = game.legalMoves(0);
        boolean discarding = game.phase == Euchre.DISCARD && game.dealer == 0;
        boolean playing = game.phase == Euchre.PLAY && game.turn == 0;
        for (int i = 0; i < handCards; i++) {
            if (handRects[i] == null) {
                handRects[i] = new RectF();
            }
            float x = handX + i * (handW + gap);
            handRects[i].set(x, handY, x + handW, handY + handH);
            boolean usable = discarding || (playing && legal.contains(i));
            if (playing && !usable) {
                paint.setAlpha(80);
            }
            drawCard(canvas, x, handY + (usable ? 0 : w * 0.008f), handW, handH,
                    game.hands[0][i], false);
            paint.setAlpha(255);
            if (usable) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.004f);
                paint.setColor(GOLD);
                canvas.drawRoundRect(handRects[i], handW * 0.13f, handW * 0.13f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private void drawPanel(Canvas canvas, int w, int h) {
        float left = w * 0.035f;
        float right = w * 0.965f;
        float top = h * 0.705f;
        boolean myBid = (game.phase == Euchre.BID1 || game.phase == Euchre.BID2)
                && game.turn == 0;
        // The bid rows are sized from width, so a short screen needs a taller panel to hold them.
        float bottom = myBid ? Math.max(h * 0.895f, top + w * 0.350f) : h * 0.760f;
        rect.set(left, top, right, bottom);
        paint.setColor(0xFF0D1310);
        canvas.drawRoundRect(rect, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w * 0.0025f);
        paint.setColor(0x33F7C948);
        canvas.drawRoundRect(rect, w * 0.035f, w * 0.035f, paint);
        paint.setStyle(Paint.Style.FILL);

        buttonCount = 0;
        float cx = w / 2f;
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.028f);
        float y = top + w * 0.050f;
        String line;
        if (game.phase == Euchre.HAND_OVER) {
            line = "Next hand\u2026";
        } else if (game.phase == Euchre.GAME_OVER) {
            line = (game.winnerTeam == 0 ? "Match won" : "Match lost") + " \u00b7 "
                    + game.score[0] + "\u2013" + game.score[1];
        } else if (game.phase == Euchre.DISCARD && game.dealer == 0) {
            line = "You picked it up \u2014 tap a card to discard";
        } else if ((game.phase == Euchre.BID1 || game.phase == Euchre.BID2) && game.turn == 0) {
            line = game.phase == Euchre.BID1
                    ? "Order up " + Euchre.SUIT_NAMES[game.upCard.suit] + "?"
                    : "Name trump \u2014 " + Euchre.SUIT_NAMES[game.upCard.suit] + " is turned down";
        } else if (game.phase == Euchre.PLAY && game.turn == 0) {
            line = "Your play";
        } else {
            line = game.name(game.phase == Euchre.DISCARD ? game.dealer : game.turn)
                    + " is thinking\u2026";
        }
        text.setColor(game.phase == Euchre.HAND_OVER ? GOLD : TEXT);
        canvas.drawText(line, cx - text.measureText(line) / 2f, y, text);

        mono.setColor(game.phase == Euchre.PLAY && game.turn == 0 ? GOLD : MUTED);
        mono.setTextSize(w * 0.030f);
        String turn = game.phase == Euchre.PLAY || game.phase == Euchre.BID1
                || game.phase == Euchre.BID2 ? (game.turn == 0 ? "YOUR TURN" : "") : "";
        if (turn.length() > 0) {
            canvas.drawText(turn, cx - mono.measureText(turn) / 2f, y + w * 0.038f, mono);
        }

        if (myBid) {
            float by = top + w * 0.100f;
            float bh = w * 0.115f;
            if (game.phase == Euchre.BID1) {
                addButton(w, by, bh, left + w * 0.035f, left + w * 0.035f + w * 0.36f,
                        "Order up", ACT_ORDER);
                addButton(w, by, bh, right - w * 0.035f - w * 0.30f, right - w * 0.035f,
                        "Pass", ACT_PASS);
            } else {
                float gap = w * 0.018f;
                float bw = (w * 0.93f - gap * 3f - w * 0.07f) / 4f;
                float x = left + w * 0.035f;
                for (int s = 0; s < 4; s++) {
                    boolean up = s == game.upCard.suit;
                    addButton(w, by, bh, x, x + bw, Euchre.SUIT_GLYPHS[s], ACT_SUIT);
                    buttonSuit[buttonCount - 1] = s;
                    if (up) {
                        buttonDim[buttonCount - 1] = true;
                    }
                    x += bw + gap;
                }
                addButton(w, by + bh + w * 0.025f, bh * 0.8f,
                        right - w * 0.035f - w * 0.26f, right - w * 0.035f, "Pass", ACT_PASS);
            }
            addButton(w, by + bh + w * 0.025f, bh * 0.8f, left + w * 0.035f,
                    left + w * 0.035f + w * 0.26f, aloneWanted ? "Alone \u2713" : "Alone",
                    ACT_ALONE);
        }
        drawButtons(canvas, w);

        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        String help = game.phase == Euchre.PLAY
                ? "Follow suit if you can \u00b7 right bower is the highest trump"
                : "Bowers beat everything \u00b7 first partnership to 10";
        float helpY = myBid ? Math.max(h * 0.920f, bottom + w * 0.030f) : h * 0.800f;
        canvas.drawText(help, cx - text.measureText(help) / 2f, helpY, text);
        if (!myBid) {
            text.setColor(0x66A99C84);
            text.setTextSize(w * 0.022f);
            String teams = "You + Chonk vs Doge + Howl \u00b7 play chips only";
            canvas.drawText(teams, cx - text.measureText(teams) / 2f, helpY + w * 0.042f, text);
        }
    }

    private final int[] buttonSuit = new int[6];
    private final boolean[] buttonDim = new boolean[6];

    private void addButton(int w, float y, float bh, float x0, float x1, String label,
                           int action) {
        if (buttonRects[buttonCount] == null) {
            buttonRects[buttonCount] = new RectF();
        }
        buttonRects[buttonCount].set(x0, y, x1, y + bh);
        buttonLabels[buttonCount] = label;
        buttonAction[buttonCount] = action;
        buttonSuit[buttonCount] = -1;
        buttonDim[buttonCount] = false;
        buttonCount++;
    }

    private void drawButtons(Canvas canvas, int w) {
        for (int i = 0; i < buttonCount; i++) {
            RectF r = buttonRects[i];
            boolean playable = !buttonDim[i];
            paint.setColor(playable ? GOLD : 0x33F7C948);
            canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
            if (!playable) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.002f);
                paint.setColor(GOLD_DARK);
                canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setColor(playable ? 0xFF1A1200 : 0x88FFF7E6);
            text.setTextSize(w * (buttonAction[i] == ACT_SUIT ? 0.045f : 0.030f));
            text.setFakeBoldText(true);
            String label = buttonLabels[i];
            canvas.drawText(label, r.centerX() - text.measureText(label) / 2f,
                    r.centerY() + w * 0.011f, text);
            text.setFakeBoldText(false);
        }
    }

    private void drawBack(Canvas canvas, float x, float y, float w, float h) {
        rect.set(x, y, x + w, y + h);
        paint.setShader(new LinearGradient(x, y, x + w, y + h,
                new int[]{0xFF3A2A10, 0xFF6B4C17, 0xFF3A2A10}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, w * 0.14f, w * 0.14f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.03f));
        paint.setColor(0x55FFE79A);
        canvas.drawRoundRect(rect, w * 0.14f, w * 0.14f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawCard(Canvas canvas, float x, float y, float w, float h, Euchre.Card card,
                          boolean hidden) {
        if (hidden || card == null) {
            drawBack(canvas, x, y, w, h);
            return;
        }
        rect.set(x, y, x + w, y + h);
        float radius = w * 0.13f;
        paint.setColor(0xFFF6F1E2);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.012f));
        paint.setColor(0x33000000);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
        int ink = card.red() ? 0xFFB3241C : 0xFF15120E;
        text.setColor(ink);
        text.setFakeBoldText(true);
        text.setTextSize(w * 0.40f);
        canvas.drawText(card.rankText(), x + w * 0.09f, y + h * 0.30f, text);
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
        float x = event.getX();
        float y = event.getY();

        if (game.phase == Euchre.HAND_OVER) {
            ui.removeCallbacks(nextHand);
            game.nextHand();
            invalidate();
            schedule();
            return true;
        }
        for (int i = 0; i < buttonCount; i++) {
            if (buttonRects[i] != null && buttonRects[i].contains(x, y)) {
                tapButton(i);
                return true;
            }
        }
        if (game.phase == Euchre.DISCARD && game.dealer == 0) {
            for (int i = 0; i < handCards; i++) {
                if (handRects[i] != null && handRects[i].contains(x, y)) {
                    game.discard(0, i);
                    invalidate();
                    schedule();
                    return true;
                }
            }
        }
        if (game.phase == Euchre.PLAY && game.turn == 0) {
            List<Integer> legal = game.legalMoves(0);
            for (int i = 0; i < handCards; i++) {
                if (handRects[i] != null && handRects[i].contains(x, y)) {
                    if (legal.contains(i)) {
                        game.play(0, i);
                        invalidate();
                        schedule();
                    } else {
                        TableFeedback.reject(this);
                    }
                    return true;
                }
            }
        }
        return true;
    }

    private void tapButton(int i) {
        int action = buttonAction[i];
        if (action == ACT_ALONE) {
            aloneWanted = !aloneWanted;
            invalidate();
            return;
        }
        if (action == ACT_ORDER) {
            game.orderUp(0, aloneWanted);
        } else if (action == ACT_PASS) {
            game.passBid(0);
        } else if (action == ACT_SUIT) {
            int suit = buttonSuit[i];
            if (suit >= 0 && suit != game.upCard.suit) {
                game.callSuit(0, suit, aloneWanted);
            }
        }
        invalidate();
        schedule();
    }
}
