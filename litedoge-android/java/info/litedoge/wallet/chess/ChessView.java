package info.litedoge.wallet.chess;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The board: eight by eight squares with the twelve characters of the two tribes, drawn in
 * code rather than shipped as sprites so every piece keeps its own silhouette at any size.
 *
 * <p>Shibe Tribe (gold): Doge the king, Corgi the queen, Chonk the rook, Howl the bishop,
 * Zoom the knight, Puppy the pawn. Grump Tribe (crimson): Grumper, Yowler, Brick, Hex,
 * Skitter, Grub. Each piece also wears its chess letter on the pedestal, so the board is
 * readable on a small screen even before the characters are learned.
 */
public final class ChessView extends View {

    public interface Listener {
        void onSquareTapped(int square);
    }

    private static final int LIGHT = 0xFFEDD3A0;
    private static final int LIGHT_EDGE = 0xFFC9A667;
    private static final int DARK = 0xFF7A4F27;
    private static final int DARK_EDGE = 0xFF523313;
    private static final int GOLD = 0xFFF7C948;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final List<Integer> targets = new ArrayList<Integer>();

    private Chess game;
    private boolean flipped;
    private int selected = -1;
    private int lastFrom = -1;
    private int lastTo = -1;
    private Listener listener;

    private float cell;
    private float originX;
    private float originY;

    public ChessView(Context context, AttributeSet attrs) {
        super(context, attrs);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        setFocusable(true);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setGame(Chess game) {
        this.game = game;
        this.selected = -1;
        this.lastFrom = -1;
        this.lastTo = -1;
        targets.clear();
        invalidate();
    }

    public void setFlipped(boolean flipped) {
        this.flipped = flipped;
        invalidate();
    }

    public int getSelected() {
        return selected;
    }

    public void select(int square) {
        selected = square;
        targets.clear();
        if (game != null && square >= 0) {
            List<Integer> moves = game.legalFrom(square);
            for (int i = 0; i < moves.size(); i++) {
                int to = Chess.moveTo(moves.get(i));
                if (!targets.contains(to)) {
                    targets.add(to);
                }
            }
        }
        invalidate();
    }

    public void clearSelection() {
        selected = -1;
        targets.clear();
        invalidate();
    }

    public void markMove(int from, int to) {
        lastFrom = from;
        lastTo = to;
        invalidate();
    }

    // ------------------------------------------------------------ geometry

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cell = Math.min(w, h) / 8f;
        originX = (w - cell * 8f) / 2f;
        originY = (h - cell * 8f) / 2f;
    }

    private int squareAt(float x, float y) {
        if (cell <= 0f) {
            return -1;
        }
        int column = (int) ((x - originX) / cell);
        int row = (int) ((y - originY) / cell);
        if (column < 0 || column > 7 || row < 0 || row > 7) {
            return -1;
        }
        return flipped ? row * 8 + (7 - column) : (7 - row) * 8 + column;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            int square = squareAt(event.getX(), event.getY());
            if (square >= 0 && listener != null) {
                listener.onSquareTapped(square);
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            performClick();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    // ------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (game == null || cell <= 0f) {
            return;
        }
        drawSquares(canvas);
        drawHighlights(canvas);
        drawCoordinates(canvas);
        drawPieces(canvas);
    }

    private void drawSquares(Canvas canvas) {
        for (int row = 0; row < 8; row++) {
            for (int column = 0; column < 8; column++) {
                int square = flipped ? row * 8 + (7 - column) : (7 - row) * 8 + column;
                boolean light = ((square >> 3) + (square & 7)) % 2 == 0;
                float left = originX + column * cell;
                float top = originY + row * cell;
                rect.set(left, top, left + cell, top + cell);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(light ? LIGHT : DARK);
                canvas.drawRect(rect, paint);
                paint.setColor(light ? LIGHT_EDGE : DARK_EDGE);
                canvas.drawRect(left, top, left + cell, top + cell * 0.045f, paint);
                paint.setColor(0x22000000);
                canvas.drawRect(left, top + cell * 0.955f, left + cell, top + cell, paint);
            }
        }
    }

    private void drawHighlights(Canvas canvas) {
        if (lastFrom >= 0) {
            paint.setColor(0x33FFE79A);
            fillSquare(canvas, lastFrom);
            fillSquare(canvas, lastTo);
        }
        int king = game.bitboard(game.sideToMove(), Chess.KING) == 0L
                ? -1 : Long.numberOfTrailingZeros(game.bitboard(game.sideToMove(), Chess.KING));
        if (king >= 0 && game.inCheck()) {
            paint.setColor(0x55FF6B5E);
            fillSquare(canvas, king);
        }
        if (selected >= 0) {
            paint.setColor(0x66F7C948);
            fillSquare(canvas, selected);
            strokeSquare(canvas, selected, GOLD, cell * 0.035f);
        }
        for (int i = 0; i < targets.size(); i++) {
            int square = targets.get(i);
            float[] centre = centreOf(square);
            if (game.pieceAt(square) != 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * 0.055f);
                paint.setColor(0xCCF7C948);
                canvas.drawCircle(centre[0], centre[1], cell * 0.36f, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setColor(0x99F7C948);
                canvas.drawCircle(centre[0], centre[1], cell * 0.12f, paint);
            }
        }
    }

    private void fillSquare(Canvas canvas, int square) {
        rect.set(originX + columnOf(square) * cell, originY + rowOf(square) * cell,
                originX + (columnOf(square) + 1) * cell, originY + (rowOf(square) + 1) * cell);
        canvas.drawRect(rect, paint);
    }

    private void strokeSquare(Canvas canvas, int square, int colour, float width) {
        rect.set(originX + columnOf(square) * cell + width / 2,
                originY + rowOf(square) * cell + width / 2,
                originX + (columnOf(square) + 1) * cell - width / 2,
                originY + (rowOf(square) + 1) * cell - width / 2);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(colour);
        canvas.drawRect(rect, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private int columnOf(int square) {
        int file = square & 7;
        return flipped ? 7 - file : file;
    }

    private int rowOf(int square) {
        int rank = square >> 3;
        return flipped ? rank : 7 - rank;
    }

    private float[] centreOf(int square) {
        return new float[]{originX + (columnOf(square) + 0.5f) * cell,
                originY + (rowOf(square) + 0.5f) * cell};
    }

    private void drawCoordinates(Canvas canvas) {
        textPaint.setTextSize(cell * 0.16f);
        for (int column = 0; column < 8; column++) {
            int square = flipped ? 0 * 8 + (7 - column) : 0 * 8 + column;
            char file = (char) ('a' + (square & 7));
            float x = originX + (column + 0.5f) * cell;
            float y = originY + 8f * cell - cell * 0.10f;
            textPaint.setColor(((square >> 3) + (square & 7)) % 2 == 0 ? 0x88000000 : 0xAAFFF7E6);
            canvas.drawText(String.valueOf(file), x, y, textPaint);
        }
        for (int row = 0; row < 8; row++) {
            int square = flipped ? row * 8 : (7 - row) * 8;
            char rank = (char) ('1' + (square >> 3));
            float x = originX + cell * 0.12f;
            float y = originY + row * cell + cell * 0.20f;
            textPaint.setColor(((square >> 3) + (square & 7)) % 2 == 0 ? 0x88000000 : 0xAAFFF7E6);
            canvas.drawText(String.valueOf(rank), x, y, textPaint);
        }
    }

    private void drawPieces(Canvas canvas) {
        for (int square = 0; square < 64; square++) {
            int piece = game.pieceAt(square);
            if (piece == 0) {
                continue;
            }
            float[] centre = centreOf(square);
            boolean shibe = Chess.colourOf(piece) == Chess.WHITE;
            drawPiece(canvas, centre[0], centre[1], cell, Chess.typeOf(piece), shibe);
        }
    }

    // ------------------------------------------------------------ the characters

    private void drawPiece(Canvas canvas, float cx, float cy, float s, int type, boolean shibe) {
        int fur = shibe ? 0xFFE5B25A : 0xFFC05C4F;
        int furDark = shibe ? 0xFFA97823 : 0xFF762B24;
        int cream = shibe ? 0xFFFFE7B5 : 0xFFFFB6A6;
        int accent = shibe ? 0xFFF7C948 : 0xFFFF6B5E;
        int ink = 0xFF241505;

        fillEllipse(canvas, cx, cy + s * 0.40f, s * 0.30f, s * 0.07f, 0x44000000);

        float pw = s * 0.62f;
        fillRoundRect(canvas, cx - pw / 2f, cy + s * 0.22f, cx + pw / 2f, cy + s * 0.38f,
                s * 0.05f, shibe ? 0xFF3F2A0C : 0xFF390E0B);
        fillRoundRect(canvas, cx - pw / 2f + s * 0.03f, cy + s * 0.235f,
                cx + pw / 2f - s * 0.03f, cy + s * 0.275f, s * 0.02f, furDark);

        textPaint.setTextSize(s * 0.115f);
        textPaint.setColor(accent);
        canvas.drawText(letter(type), cx, cy + s * 0.335f, textPaint);

        switch (type) {
            case Chess.KING:
                drawKing(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
            case Chess.QUEEN:
                drawQueen(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
            case Chess.ROOK:
                drawRook(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
            case Chess.BISHOP:
                drawBishop(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
            case Chess.KNIGHT:
                drawKnight(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
            default:
                drawPawn(canvas, cx, cy, s, shibe, fur, furDark, cream, accent, ink);
                break;
        }

        // Rim light across the top of the head: the 64-bit plastic sheen.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(s * 0.012f);
        paint.setColor(0x55FFFFFF);
        canvas.drawArc(new RectF(cx - s * 0.22f, cy - s * 0.30f, cx + s * 0.22f, cy + s * 0.06f),
                200f, 60f, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static String letter(int type) {
        switch (type) {
            case Chess.KING:
                return "K";
            case Chess.QUEEN:
                return "Q";
            case Chess.ROOK:
                return "R";
            case Chess.BISHOP:
                return "B";
            case Chess.KNIGHT:
                return "N";
            default:
                return "P";
        }
    }

    private void drawKing(Canvas canvas, float cx, float cy, float s, boolean shibe,
                          int fur, int furDark, int cream, int accent, int ink) {
        triangle(canvas, cx - s * 0.20f, cy - s * 0.10f, cx - s * 0.30f, cy - s * 0.30f,
                cx - s * 0.06f, cy - s * 0.22f, furDark);
        triangle(canvas, cx + s * 0.20f, cy - s * 0.10f, cx + s * 0.30f, cy - s * 0.30f,
                cx + s * 0.06f, cy - s * 0.22f, furDark);
        fillEllipse(canvas, cx, cy - s * 0.04f, s * 0.25f, s * 0.23f, fur);
        fillEllipse(canvas, cx, cy + s * 0.05f, s * 0.15f, s * 0.11f, cream);

        // Crown.
        fillRoundRect(canvas, cx - s * 0.21f, cy - s * 0.28f, cx + s * 0.21f, cy - s * 0.19f,
                s * 0.03f, accent);
        triangle(canvas, cx - s * 0.21f, cy - s * 0.27f, cx - s * 0.16f, cy - s * 0.38f,
                cx - s * 0.10f, cy - s * 0.27f, accent);
        triangle(canvas, cx - s * 0.05f, cy - s * 0.27f, cx, cy - s * 0.41f,
                cx + s * 0.05f, cy - s * 0.27f, accent);
        triangle(canvas, cx + s * 0.10f, cy - s * 0.27f, cx + s * 0.16f, cy - s * 0.38f,
                cx + s * 0.21f, cy - s * 0.27f, accent);
        fillEllipse(canvas, cx, cy - s * 0.235f, s * 0.025f, s * 0.025f, shibe
                ? 0xFFFF6B5E : 0xFF241505);

        eyes(canvas, cx, cy - s * 0.07f, s, ink, shibe);
        nose(canvas, cx, cy + s * 0.005f, s, ink);
        mouth(canvas, cx, cy + s * 0.075f, s, ink, shibe ? 1f : -1f);
    }

    private void drawQueen(Canvas canvas, float cx, float cy, float s, boolean shibe,
                           int fur, int furDark, int cream, int accent, int ink) {
        // Tall corgi ears.
        triangle(canvas, cx - s * 0.20f, cy - s * 0.10f, cx - s * 0.27f, cy - s * 0.38f,
                cx - s * 0.04f, cy - s * 0.22f, fur);
        triangle(canvas, cx - s * 0.19f, cy - s * 0.13f, cx - s * 0.24f, cy - s * 0.33f,
                cx - s * 0.09f, cy - s * 0.21f, cream);
        triangle(canvas, cx + s * 0.20f, cy - s * 0.10f, cx + s * 0.27f, cy - s * 0.38f,
                cx + s * 0.04f, cy - s * 0.22f, fur);
        triangle(canvas, cx + s * 0.19f, cy - s * 0.13f, cx + s * 0.24f, cy - s * 0.33f,
                cx + s * 0.09f, cy - s * 0.21f, cream);

        fillEllipse(canvas, cx, cy - s * 0.03f, s * 0.24f, s * 0.21f, fur);
        fillEllipse(canvas, cx - s * 0.13f, cy - s * 0.02f, s * 0.08f, s * 0.14f, cream);
        fillEllipse(canvas, cx + s * 0.13f, cy - s * 0.02f, s * 0.08f, s * 0.14f, cream);
        fillEllipse(canvas, cx, cy + s * 0.07f, s * 0.16f, s * 0.10f, cream);

        // Tiara.
        fillRoundRect(canvas, cx - s * 0.16f, cy - s * 0.29f, cx + s * 0.16f, cy - s * 0.23f,
                s * 0.02f, accent);
        for (int i = -1; i <= 1; i++) {
            triangle(canvas, cx + i * s * 0.12f - s * 0.03f, cy - s * 0.28f,
                    cx + i * s * 0.12f, cy - s * 0.36f - (i == 0 ? s * 0.02f : 0f),
                    cx + i * s * 0.12f + s * 0.03f, cy - s * 0.28f, accent);
        }
        fillEllipse(canvas, cx, cy - s * 0.26f, s * 0.022f, s * 0.022f, 0xFF7AD7F0);

        eyes(canvas, cx - s * 0.02f, cy - s * 0.06f, s, ink, shibe);
        nose(canvas, cx, cy + s * 0.03f, s, ink);
        mouth(canvas, cx, cy + s * 0.10f, s, ink, 1f);
        fillEllipse(canvas, cx, cy + s * 0.135f, s * 0.03f, s * 0.02f, 0xFFFF8FA3);
    }

    private void drawRook(Canvas canvas, float cx, float cy, float s, boolean shibe,
                          int fur, int furDark, int cream, int accent, int ink) {
        // Battlement hat.
        fillRoundRect(canvas, cx - s * 0.24f, cy - s * 0.32f, cx + s * 0.24f, cy - s * 0.24f,
                s * 0.02f, furDark);
        for (int i = -1; i <= 1; i++) {
            fillRect(canvas, cx + i * s * 0.16f - s * 0.045f, cy - s * 0.38f,
                    cx + i * s * 0.16f + s * 0.045f, cy - s * 0.31f, furDark);
        }
        // Droopy ears.
        fillEllipse(canvas, cx - s * 0.26f, cy - s * 0.02f, s * 0.07f, s * 0.12f, furDark);
        fillEllipse(canvas, cx + s * 0.26f, cy - s * 0.02f, s * 0.07f, s * 0.12f, furDark);
        // Wide head.
        fillRoundRect(canvas, cx - s * 0.24f, cy - s * 0.22f, cx + s * 0.24f, cy + s * 0.13f,
                s * 0.09f, fur);
        // Jowls.
        fillEllipse(canvas, cx - s * 0.12f, cy + s * 0.06f, s * 0.11f, s * 0.09f, cream);
        fillEllipse(canvas, cx + s * 0.12f, cy + s * 0.06f, s * 0.11f, s * 0.09f, cream);
        // Underbite and the two famous teeth.
        fillRoundRect(canvas, cx - s * 0.11f, cy + s * 0.05f, cx + s * 0.11f, cy + s * 0.09f,
                s * 0.02f, ink);
        triangle(canvas, cx - s * 0.07f, cy + s * 0.09f, cx - s * 0.045f, cy + s * 0.16f,
                cx - s * 0.02f, cy + s * 0.09f, 0xFFFFF7E6);
        triangle(canvas, cx + s * 0.02f, cy + s * 0.09f, cx + s * 0.045f, cy + s * 0.16f,
                cx + s * 0.07f, cy + s * 0.09f, 0xFFFFF7E6);

        eyes(canvas, cx, cy - s * 0.09f, s, ink, shibe);
        fillEllipse(canvas, cx, cy + s * 0.02f, s * 0.045f, s * 0.035f, ink);
    }

    private void drawBishop(Canvas canvas, float cx, float cy, float s, boolean shibe,
                            int fur, int furDark, int cream, int accent, int ink) {
        // Mitre.
        triangle(canvas, cx - s * 0.19f, cy - s * 0.24f, cx, cy - s * 0.50f,
                cx + s * 0.19f, cy - s * 0.24f, accent);
        fillRoundRect(canvas, cx - s * 0.19f, cy - s * 0.27f, cx + s * 0.19f, cy - s * 0.22f,
                s * 0.015f, accent);
        fillRect(canvas, cx - s * 0.012f, cy - s * 0.42f, cx + s * 0.012f, cy - s * 0.30f,
                shibe ? 0xFF3F2A0C : 0xFF390E0B);
        fillRect(canvas, cx - s * 0.05f, cy - s * 0.375f, cx + s * 0.05f, cy - s * 0.351f,
                shibe ? 0xFF3F2A0C : 0xFF390E0B);

        // Pointy husky ears.
        triangle(canvas, cx - s * 0.20f, cy - s * 0.12f, cx - s * 0.24f, cy - s * 0.32f,
                cx - s * 0.06f, cy - s * 0.20f, furDark);
        triangle(canvas, cx + s * 0.20f, cy - s * 0.12f, cx + s * 0.24f, cy - s * 0.32f,
                cx + s * 0.06f, cy - s * 0.20f, furDark);

        fillEllipse(canvas, cx, cy - s * 0.03f, s * 0.22f, s * 0.20f, fur);
        // Mask across the eyes.
        fillRoundRect(canvas, cx - s * 0.21f, cy - s * 0.16f, cx + s * 0.21f, cy - s * 0.03f,
                s * 0.06f, furDark);
        fillEllipse(canvas, cx, cy + s * 0.07f, s * 0.14f, s * 0.10f, cream);

        eyes(canvas, cx, cy - s * 0.095f, s, 0xFFF4FEFF, shibe);
        fillEllipse(canvas, cx - s * 0.085f, cy - s * 0.095f, s * 0.025f, s * 0.028f, 0xFF2E76A8);
        fillEllipse(canvas, cx + s * 0.085f, cy - s * 0.095f, s * 0.025f, s * 0.028f, 0xFF2E76A8);
        nose(canvas, cx, cy + s * 0.035f, s, ink);
        mouth(canvas, cx, cy + s * 0.105f, s, ink, 1f);
    }

    private void drawKnight(Canvas canvas, float cx, float cy, float s, boolean shibe,
                            int fur, int furDark, int cream, int accent, int ink) {
        // Neck and mane.
        fillRoundRect(canvas, cx - s * 0.13f, cy - s * 0.10f, cx + s * 0.10f, cy + s * 0.22f,
                s * 0.09f, furDark);
        triangle(canvas, cx - s * 0.14f, cy - s * 0.02f, cx - s * 0.26f, cy - s * 0.18f,
                cx - s * 0.08f, cy - s * 0.14f, furDark);
        triangle(canvas, cx - s * 0.15f, cy + s * 0.08f, cx - s * 0.28f, cy - s * 0.02f,
                cx - s * 0.09f, cy - s * 0.02f, furDark);

        // Long greyhound head, turned in profile.
        canvas.save();
        canvas.rotate(-10f, cx, cy - s * 0.08f);
        fillEllipse(canvas, cx + s * 0.02f, cy - s * 0.10f, s * 0.24f, s * 0.17f, fur);
        fillRoundRect(canvas, cx + s * 0.10f, cy - s * 0.12f, cx + s * 0.38f, cy - s * 0.02f,
                s * 0.05f, fur);
        fillEllipse(canvas, cx + s * 0.35f, cy - s * 0.07f, s * 0.045f, s * 0.038f, ink);
        // Floppy ear.
        fillEllipse(canvas, cx - s * 0.15f, cy - s * 0.20f, s * 0.07f, s * 0.13f, furDark);
        canvas.restore();

        fillEllipse(canvas, cx + s * 0.06f, cy - s * 0.12f, s * 0.028f, s * 0.032f, ink);
        fillEllipse(canvas, cx + s * 0.052f, cy - s * 0.13f, s * 0.009f, s * 0.011f, 0xFFFFFFFF);
        // Collar.
        fillRoundRect(canvas, cx - s * 0.14f, cy + s * 0.12f, cx + s * 0.11f, cy + s * 0.18f,
                s * 0.02f, accent);
        if (!shibe) {
            // Angry grump brow over the visible eye.
            line(canvas, cx + s * 0.01f, cy - s * 0.17f, cx + s * 0.11f, cy - s * 0.14f,
                    ink, s * 0.018f);
        }
    }

    private void drawPawn(Canvas canvas, float cx, float cy, float s, boolean shibe,
                          int fur, int furDark, int cream, int accent, int ink) {
        // Floppy ears.
        fillEllipse(canvas, cx - s * 0.19f, cy - s * 0.02f, s * 0.07f, s * 0.13f, furDark);
        fillEllipse(canvas, cx + s * 0.19f, cy - s * 0.02f, s * 0.07f, s * 0.13f, furDark);
        fillEllipse(canvas, cx, cy - s * 0.05f, s * 0.19f, s * 0.18f, fur);
        fillEllipse(canvas, cx, cy + s * 0.055f, s * 0.12f, s * 0.08f, cream);

        // Big puppy eyes.
        fillEllipse(canvas, cx - s * 0.07f, cy - s * 0.075f, s * 0.045f, s * 0.052f, 0xFFFFFFFF);
        fillEllipse(canvas, cx + s * 0.07f, cy - s * 0.075f, s * 0.045f, s * 0.052f, 0xFFFFFFFF);
        fillEllipse(canvas, cx - s * 0.065f, cy - s * 0.07f, s * 0.026f, s * 0.03f, ink);
        fillEllipse(canvas, cx + s * 0.075f, cy - s * 0.07f, s * 0.026f, s * 0.03f, ink);
        fillEllipse(canvas, cx - s * 0.075f, cy - s * 0.08f, s * 0.009f, s * 0.011f, 0xFFFFFFFF);
        fillEllipse(canvas, cx + s * 0.065f, cy - s * 0.08f, s * 0.009f, s * 0.011f, 0xFFFFFFFF);

        nose(canvas, cx, cy + s * 0.025f, s, ink);
        if (shibe) {
            fillEllipse(canvas, cx, cy + s * 0.10f, s * 0.028f, s * 0.022f, 0xFFFF8FA3);
        } else {
            triangle(canvas, cx - s * 0.03f, cy + s * 0.07f, cx, cy + s * 0.13f,
                    cx + s * 0.03f, cy + s * 0.07f, 0xFFFFF7E6);
        }
        if (!shibe) {
            line(canvas, cx - s * 0.12f, cy - s * 0.14f, cx - s * 0.03f, cy - s * 0.10f,
                    ink, s * 0.018f);
            line(canvas, cx + s * 0.12f, cy - s * 0.14f, cx + s * 0.03f, cy - s * 0.10f,
                    ink, s * 0.018f);
        }
    }

    private void eyes(Canvas canvas, float cx, float cy, float s, int ink, boolean shibe) {
        fillEllipse(canvas, cx - s * 0.085f, cy, s * 0.038f, s * 0.045f, 0xFFFFFFFF);
        fillEllipse(canvas, cx + s * 0.085f, cy, s * 0.038f, s * 0.045f, 0xFFFFFFFF);
        fillEllipse(canvas, cx - s * 0.08f, cy + s * 0.004f, s * 0.022f, s * 0.026f, ink);
        fillEllipse(canvas, cx + s * 0.09f, cy + s * 0.004f, s * 0.022f, s * 0.026f, ink);
        fillEllipse(canvas, cx - s * 0.088f, cy - s * 0.006f, s * 0.008f, s * 0.009f,
                0xCCFFFFFF);
        fillEllipse(canvas, cx + s * 0.082f, cy - s * 0.006f, s * 0.008f, s * 0.009f,
                0xCCFFFFFF);
        if (!shibe) {
            line(canvas, cx - s * 0.13f, cy - s * 0.055f, cx - s * 0.04f, cy - s * 0.025f,
                    ink, s * 0.016f);
            line(canvas, cx + s * 0.13f, cy - s * 0.055f, cx + s * 0.04f, cy - s * 0.025f,
                    ink, s * 0.016f);
        }
    }

    private void nose(Canvas canvas, float cx, float cy, float s, int ink) {
        path.reset();
        path.moveTo(cx - s * 0.035f, cy);
        path.lineTo(cx + s * 0.035f, cy);
        path.lineTo(cx, cy + s * 0.032f);
        path.close();
        paint.setColor(ink);
        canvas.drawPath(path, paint);
    }

    private void mouth(Canvas canvas, float cx, float cy, float s, int ink, float mood) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(s * 0.016f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ink);
        float curve = s * 0.035f * mood;
        path.reset();
        path.moveTo(cx - s * 0.055f, cy);
        path.quadTo(cx, cy + curve, cx + s * 0.055f, cy);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    // ------------------------------------------------------------ small helpers

    private void line(Canvas canvas, float x1, float y1, float x2, float y2, int colour,
                      float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(width);
        paint.setColor(colour);
        canvas.drawLine(x1, y1, x2, y2, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void fillRect(Canvas canvas, float left, float top, float right, float bottom,
                          int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawRect(left, top, right, bottom, paint);
    }

    private void fillRoundRect(Canvas canvas, float left, float top, float right, float bottom,
                               float radius, int colour) {
        rect.set(left, top, right, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    private void fillEllipse(Canvas canvas, float cx, float cy, float rx, float ry, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), paint);
    }

    private void triangle(Canvas canvas, float x1, float y1, float x2, float y2,
                          float x3, float y3, int colour) {
        path.reset();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawPath(path, paint);
    }
}
