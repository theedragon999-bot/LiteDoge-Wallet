package info.litedoge.wallet.blackjack;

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

import info.litedoge.wallet.table.TablePrefs;
import info.litedoge.wallet.table.TableSession;
import info.litedoge.wallet.ui.LdogeArena;

/**
 * The blackjack table, drawn with Canvas primitives: dealer at the top, three shibe seats across
 * the middle, your hand large at the bottom and one row of actions. The view owns the bots and
 * their pacing; the activity only hears when the match is over.
 */
public final class BlackjackView extends View implements TableSession {

    public interface Listener {
        void onHandSettled(Blackjack bj);

        void onMatchOver(Blackjack bj);
    }

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int DANGER = 0xFFFF6B5E;
    private static final int OK = 0xFF5FD68A;
    private static final int CARD = 0xFFF6F1E2;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF shadow = new RectF();

    private Blackjack game;
    private final BlackjackAI[] bots = new BlackjackAI[Blackjack.SEATS];
    private final Listener listener;
    private final boolean tournament;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final RectF[] buttons = new RectF[3];
    private final String[] buttonLabels = {"Hit", "Stand", "Double"};
    private int lastHandNotified;
    private boolean matchNotified;
    private String lastAnnounced;

    private final Runnable botTurn = new Runnable() {
        public void run() {
            if (game.handOver || game.turn < 1 || game.turn > 3) {
                return;
            }
            game.act(game.turn, bots[game.turn].decide(game, game.turn));
            afterAction();
        }
    };

    private final Runnable dealerTurn = new Runnable() {
        public void run() {
            if (game.handOver || game.turn != Blackjack.DEALER) {
                return;
            }
            game.playDealer();
            afterAction();
        }
    };

    private final Runnable nextHand = new Runnable() {
        public void run() {
            if (game.matchOver) {
                return;
            }
            game.nextHand();
            if (game.matchOver) {
                if (!matchNotified) {
                    matchNotified = true;
                    listener.onMatchOver(game);
                }
                invalidate();
                return;
            }
            lastHandNotified = 0;
            afterAction();
        }
    };

    public BlackjackView(Context context, boolean tournament, Listener listener) {
        super(context);
        this.tournament = tournament;
        this.listener = listener;
        this.game = new Blackjack(System.nanoTime());
        for (int i = 1; i < Blackjack.SEATS; i++) {
            bots[i] = new BlackjackAI(System.nanoTime() + i * 7919L);
        }
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = new RectF();
        }
        text.setTypeface(Typeface.DEFAULT);
        mono.setTypeface(Typeface.MONOSPACE);
        mono.setFakeBoldText(true);
        setKeepScreenOn(true);
        setFocusable(true);
    }

    public Blackjack game() {
        return game;
    }

    @Override
    public void pauseTable() {
        ui.removeCallbacksAndMessages(null);
    }

    @Override
    public void resumeTable() {
        afterAction();
    }

    @Override
    public java.io.Serializable tableSnapshot() {
        return game;
    }

    @Override
    public void restoreTable(java.io.Serializable state) {
        if (!(state instanceof Blackjack)) {
            return;
        }
        ui.removeCallbacksAndMessages(null);
        game = (Blackjack) state;
        lastHandNotified = game.handOver ? game.hand : 0;
        matchNotified = game.matchOver;
        lastAnnounced = null;
        invalidate();
        afterAction();
    }

    @Override
    public String tableStatus() {
        if (game == null) {
            return "Table ready";
        }
        if (game.matchOver) {
            return "Match complete";
        }
        if (game.handOver) {
            return "Hand settled";
        }
        if (game.turn == 0) {
            return "Your move";
        }
        if (game.turn == Blackjack.DEALER) {
            return "Dealer is playing";
        }
        if (game.turn >= 1 && game.turn < Blackjack.SEATS) {
            return game.seats[game.turn].name + " is playing";
        }
        return "Table ready";
    }

    private void announceState() {
        String status;
        if (game.matchOver) {
            status = "Match complete";
        } else if (game.handOver) {
            Blackjack.Seat me = game.seats[0];
            if (me.result > 0) {
                status = "Hand won, plus " + me.result;
            } else if (me.result < 0) {
                status = "Hand lost, " + me.result;
            } else {
                status = "Push";
            }
        } else if (game.turn == 0) {
            status = "Your move";
        } else {
            lastAnnounced = null;
            return;
        }
        if (!status.equals(lastAnnounced)) {
            lastAnnounced = status;
            announceForAccessibility(status);
        }
    }

    public void start() {
        game.startMatch();
        lastHandNotified = 0;
        matchNotified = false;
        lastAnnounced = null;
        afterAction();
    }

    public void newMatch() {
        ui.removeCallbacksAndMessages(null);
        game.startMatch();
        lastHandNotified = 0;
        matchNotified = false;
        lastAnnounced = null;
        afterAction();
    }

    private void afterAction() {
        invalidate();
        announceState();
        if (game.handOver) {
            if (!game.matchOver && lastHandNotified != game.hand) {
                lastHandNotified = game.hand;
                listener.onHandSettled(game);
            }
            ui.removeCallbacks(nextHand);
            if (!game.matchOver) {
                ui.postDelayed(nextHand, TablePrefs.delay(getContext(), 2300));
            }
            return;
        }
        ui.removeCallbacks(botTurn);
        ui.removeCallbacks(dealerTurn);
        if (game.turn >= 1 && game.turn <= 3) {
            ui.postDelayed(botTurn, TablePrefs.delay(getContext(), 620));
        } else if (game.turn == Blackjack.DEALER) {
            ui.postDelayed(dealerTurn, TablePrefs.delay(getContext(), 760));
        }
    }

    // ------------------------------------------------------------------ draw

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        LdogeArena.background(canvas, w, h);

        drawHeader(canvas, w, h);

        LdogeArena.table(canvas, w * 0.03f, h * 0.135f, w * 0.97f, h * 0.705f);

        drawDealer(canvas, w, h);
        drawBots(canvas, w, h);
        drawPlayer(canvas, w, h);
        drawButtons(canvas, w, h);

        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        String note = tournament ? "Tournament \u00b7 8 hands \u00b7 blackjack pays 3:2"
                : "Blackjack pays 3:2 \u00b7 play chips only";
        canvas.drawText(note, (w - text.measureText(note)) / 2f, h * 0.872f, text);
        LdogeArena.brandFooter(canvas, w, h);
    }

    private void drawHeader(Canvas canvas, int w, int h) {
        text.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        text.setFakeBoldText(true);
        text.setColor(GOLD);
        text.setTextSize(w * 0.058f);
        float tx = LdogeArena.titleMark(canvas, getContext(), w * 0.05f, h * 0.075f,
                w * 0.058f);
        canvas.drawText("BLACKJACK", tx, h * 0.075f, text);
        text.setFakeBoldText(false);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(MUTED);
        text.setTextSize(w * 0.027f);
        canvas.drawText("Six decks · dealer stands on 17", tx, h * 0.106f, text);

        mono.setColor(GOLD_DARK);
        mono.setTextSize(w * 0.026f);
        String hand = "HAND " + Math.max(1, game.hand) + " / " + Blackjack.HANDS;
        canvas.drawText(hand, w * 0.95f - mono.measureText(hand), h * 0.075f, mono);
        String shoe = "SHOE " + game.shoeLeft();
        mono.setTextSize(w * 0.023f);
        canvas.drawText(shoe, w * 0.95f - mono.measureText(shoe), h * 0.106f, mono);
    }

    private void drawDealer(Canvas canvas, int w, int h) {
        text.setColor(MUTED);
        text.setTextSize(w * 0.024f);
        text.setLetterSpacing(0.14f);
        String label = "DEALER";
        canvas.drawText(label, (w - text.measureText(label)) / 2f, h * 0.162f, text);
        text.setLetterSpacing(0f);

        float cw = w * 0.112f;
        float ch = cw * 1.45f;
        List<Blackjack.Card> cards = game.dealer;
        float step = cw * 0.78f;
        float total = cw + Math.max(0, cards.size() - 1) * step;
        float x = (w - total) / 2f;
        float y = h * 0.173f;
        for (int i = 0; i < cards.size(); i++) {
            boolean hidden = i == 1 && game.holeHidden;
            drawCard(canvas, x + i * step, y, cw, ch, cards.get(i), hidden);
        }
        if (!cards.isEmpty()) {
            String value;
            boolean danger = false;
            if (game.holeHidden) {
                value = String.valueOf(cardValue(cards.get(0))) + " +";
            } else {
                int t = game.total(Blackjack.DEALER);
                value = t > 21 ? "BUST" : String.valueOf(t);
                danger = t > 21;
            }
            drawPill(canvas, x + total + w * 0.03f, y + ch * 0.42f, value,
                    danger ? DANGER : game.handOver ? GOLD : TEXT, danger);
        }
    }

    private void drawBots(Canvas canvas, int w, int h) {
        float[] cx = {w * 0.215f, w * 0.5f, w * 0.785f};
        float cw = w * 0.070f;
        float ch = cw * 1.45f;
        float step = cw * 0.66f;
        for (int s = 1; s < Blackjack.SEATS; s++) {
            Blackjack.Seat seat = game.seats[s];
            float x = cx[s - 1];
            boolean turn = game.turn == s;
            text.setTypeface(Typeface.DEFAULT);
            text.setFakeBoldText(true);
            text.setColor(turn ? GOLD : TEXT);
            text.setTextSize(w * 0.031f);
            String name = seat.name;
            canvas.drawText(name, x - text.measureText(name) / 2f, h * 0.292f, text);
            text.setFakeBoldText(false);

            mono.setTextSize(w * 0.022f);
            mono.setColor(seat.chips <= 0 ? DANGER : MUTED);
            String chips = String.valueOf(seat.chips);
            canvas.drawText(chips, x - mono.measureText(chips) / 2f, h * 0.314f, mono);
            if (seat.inHand) {
                mono.setColor(GOLD_DARK);
                String bet = "bet " + seat.bet;
                canvas.drawText(bet, x - mono.measureText(bet) / 2f, h * 0.336f, mono);
            }

            float cards0 = x - (cw + Math.max(0, seat.cards.size() - 1) * step) / 2f;
            for (int i = 0; i < seat.cards.size(); i++) {
                drawCard(canvas, cards0 + i * step, h * 0.350f, cw, ch, seat.cards.get(i), false);
            }
            String sub;
            int colour = MUTED;
            if (game.handOver) {
                sub = seat.result > 0 ? "+" + seat.result
                        : seat.result < 0 ? String.valueOf(seat.result) : "push";
                if (seat.result > 0) {
                    colour = OK;
                } else if (seat.result < 0) {
                    colour = DANGER;
                } else if ("Push".equals(seat.verdict)) {
                    colour = GOLD;
                }
            } else if (seat.busted) {
                sub = "BUST";
                colour = DANGER;
            } else if (!seat.cards.isEmpty()) {
                sub = String.valueOf(game.total(s));
            } else {
                sub = "";
            }
            if (sub.length() > 0) {
                text.setColor(colour);
                text.setTextSize(w * 0.025f);
                text.setFakeBoldText(game.handOver);
                canvas.drawText(sub, x - text.measureText(sub) / 2f, h * 0.462f, text);
                text.setFakeBoldText(false);
            }
        }
    }

    private void drawPlayer(Canvas canvas, int w, int h) {
        Blackjack.Seat me = game.seats[0];
        boolean turn = game.turn == 0;
        text.setTypeface(Typeface.DEFAULT);
        text.setFakeBoldText(true);
        text.setColor(turn ? GOLD : TEXT);
        text.setTextSize(w * 0.032f);
        String label = "YOU";
        canvas.drawText(label, w * 0.5f - text.measureText(label) / 2f, h * 0.486f, text);
        text.setFakeBoldText(false);

        float cw = w * 0.150f;
        float ch = cw * 1.45f;
        float step = cw * (me.cards.size() > 3 ? 0.55f : 0.80f);
        float total = cw + Math.max(0, me.cards.size() - 1) * step;
        float x = (w - total) / 2f;
        float y = h * 0.502f;
        // Keep the chips line under the cards when the screen is shorter than the table was drawn for.
        float chipsY = Math.max(h * 0.652f, y + ch + w * 0.030f);

        mono.setTextSize(w * 0.027f);
        mono.setColor(TEXT);
        String chips = me.chips + " chips";
        canvas.drawText(chips, w * 0.5f - mono.measureText(chips) / 2f, chipsY, mono);
        if (me.inHand) {
            mono.setColor(GOLD);
            String bet = "bet " + me.bet + (me.doubled ? " · doubled" : "");
            canvas.drawText(bet, w * 0.5f + w * 0.145f, chipsY, mono);
        }
        for (int i = 0; i < me.cards.size(); i++) {
            drawCard(canvas, x + i * step, y, cw, ch, me.cards.get(i), false);
        }
        if (!me.cards.isEmpty()) {
            int t = game.total(0);
            String value = me.busted ? "BUST" : t + (game.soft(0) && t <= 21 ? " soft" : "");
            drawPill(canvas, x + total + w * 0.025f, y + ch * 0.40f, value,
                    me.busted ? DANGER : GOLD, me.busted);
        }

        String banner = "";
        int colour = MUTED;
        if (game.handOver && me.inHand) {
            if ("Blackjack".equals(me.verdict)) {
                banner = "BLACKJACK · +" + me.result;
                colour = GOLD;
            } else if (me.result > 0) {
                banner = "YOU WIN · +" + me.result;
                colour = OK;
            } else if (me.result < 0) {
                banner = me.busted ? "BUST" : "DEALER WINS · " + me.result;
                colour = DANGER;
            } else {
                banner = "PUSH · stake back";
                colour = GOLD;
            }
        } else if (!game.handOver) {
            banner = game.message;
        }
        if (banner.length() > 0) {
            text.setColor(colour);
            text.setTextSize(w * 0.028f);
            text.setFakeBoldText(game.handOver);
            canvas.drawText(banner, (w - text.measureText(banner)) / 2f, h * 0.683f, text);
            text.setFakeBoldText(false);
        }
    }

    private void drawButtons(Canvas canvas, int w, int h) {
        float y = h * 0.745f;
        float bh = h * 0.060f;
        float margin = w * 0.045f;
        if (game.matchOver) {
            text.setColor(MUTED);
            text.setTextSize(w * 0.028f);
            String line = "Match complete";
            canvas.drawText(line, (w - text.measureText(line)) / 2f, y + bh * 0.62f, text);
            return;
        }
        if (game.handOver) {
            rect.set(margin, y, w - margin, y + bh);
            paint.setColor(GOLD);
            canvas.drawRoundRect(rect, bh / 2f, bh / 2f, paint);
            text.setColor(0xFF1A1200);
            text.setTextSize(w * 0.030f);
            text.setFakeBoldText(true);
            String label = "Next hand ›";
            canvas.drawText(label, (w - text.measureText(label)) / 2f, y + bh * 0.64f, text);
            text.setFakeBoldText(false);
            return;
        }
        boolean mine = game.turn == 0;
        float gap = w * 0.02f;
        float bw = (w - margin * 2f - gap * 2f) / 3f;
        for (int i = 0; i < 3; i++) {
            buttons[i].set(margin + i * (bw + gap), y, margin + i * (bw + gap) + bw, y + bh);
            boolean enabled = mine && (i != 2 || game.canDouble(0));
            boolean primary = i == 1;
            paint.setColor(enabled ? (primary ? GOLD : 0x22FFFFFF) : 0x12FFFFFF);
            canvas.drawRoundRect(buttons[i], bh / 2f, bh / 2f, paint);
            if (enabled && !primary) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(w * 0.003f);
                paint.setColor(GOLD_DARK);
                canvas.drawRoundRect(buttons[i], bh / 2f, bh / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setColor(enabled ? (primary ? 0xFF1A1200 : TEXT) : 0x66A99C84);
            text.setTextSize(w * 0.030f);
            text.setFakeBoldText(primary && enabled);
            String label = buttonLabels[i];
            canvas.drawText(label, buttons[i].centerX() - text.measureText(label) / 2f,
                    buttons[i].centerY() + w * 0.011f, text);
            text.setFakeBoldText(false);
        }
    }

    private void drawPill(Canvas canvas, float x, float cy, String label, int colour,
                          boolean danger) {
        text.setTextSize(getWidth() * 0.024f);
        text.setFakeBoldText(true);
        float tw = text.measureText(label);
        float pad = getWidth() * 0.018f;
        rect.set(x, cy - getWidth() * 0.026f, x + tw + pad * 2f, cy + getWidth() * 0.026f);
        paint.setColor(danger ? 0x33FF6B5E : 0x22F7C948);
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, paint);
        text.setColor(colour);
        canvas.drawText(label, x + pad, cy + getWidth() * 0.009f, text);
        text.setFakeBoldText(false);
    }

    private int cardValue(Blackjack.Card c) {
        return c.rank == 1 ? 11 : Math.min(10, c.rank);
    }

    private void drawCard(Canvas canvas, float x, float y, float w, float h,
                          Blackjack.Card card, boolean hidden) {
        float radius = w * 0.12f;
        shadow.set(x + w * 0.02f, y + h * 0.02f, x + w * 0.02f + w, y + h * 0.02f + h);
        paint.setColor(0x44000000);
        canvas.drawRoundRect(shadow, radius, radius, paint);
        rect.set(x, y, x + w, y + h);
        if (hidden) {
            paint.setShader(new LinearGradient(x, y, x + w, y + h,
                    new int[]{0xFF3A2A10, 0xFF6B4C17, 0xFF3A2A10},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, w * 0.025f));
            paint.setColor(0x55FFE79A);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66FFE79A);
            canvas.drawCircle(x + w / 2f, y + h / 2f, w * 0.16f, paint);
            canvas.drawCircle(x + w * 0.36f, y + h * 0.34f, w * 0.09f, paint);
            canvas.drawCircle(x + w * 0.64f, y + h * 0.34f, w * 0.09f, paint);
            return;
        }
        paint.setColor(CARD);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, w * 0.012f));
        paint.setColor(0x33000000);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        int ink = card.red() ? 0xFFB3241C : 0xFF15120E;
        text.setColor(ink);
        text.setFakeBoldText(true);
        text.setTextSize(w * 0.30f);
        canvas.drawText(card.rankText(), x + w * 0.09f, y + h * 0.20f, text);
        text.setTextSize(w * 0.26f);
        canvas.drawText(card.suitGlyph(), x + w * 0.10f, y + h * 0.40f, text);
        text.setTextSize(w * 0.42f);
        String big = card.suitGlyph();
        canvas.drawText(big, x + w * 0.90f - text.measureText(big), y + h * 0.78f, text);
        text.setTextSize(w * 0.24f);
        String rank = card.rankText();
        canvas.drawText(rank, x + w * 0.90f - text.measureText(rank), y + h * 0.95f, text);
        text.setFakeBoldText(false);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (game.matchOver) {
            return true;
        }
        if (game.handOver) {
            ui.removeCallbacks(nextHand);
            nextHand.run();
            return true;
        }
        if (game.turn != 0) {
            return true;
        }
        for (int i = 0; i < 3; i++) {
            if (buttons[i].contains(event.getX(), event.getY())) {
                if (i == 2 && !game.canDouble(0)) {
                    return true;
                }
                game.act(0, i == 0 ? Blackjack.HIT : i == 1 ? Blackjack.STAND : Blackjack.DOUBLE);
                afterAction();
                return true;
            }
        }
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ui.removeCallbacksAndMessages(null);
    }
}
