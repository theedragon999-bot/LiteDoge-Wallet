package info.litedoge.wallet.chess;

import java.util.List;

/**
 * The practice opponent: a small alpha-beta negamax player used by the CORGI AI mode.
 * It plays the Grump tribe here, but it is named after the Corgi who belongs to the Shibe
 * tribe, which is the joke the arcade runs on.
 */
public final class CorgiAI {

    private static final int[] VALUE = {100, 320, 330, 500, 900, 0};
    private static final int MATE = 90000;

    private CorgiAI() {
    }

    /** Picks the best legal move for the side to move, or 0 if the game is over. */
    public static int chooseMove(Chess game, int depth) {
        List<Integer> moves = game.legalMoves();
        int bestMove = 0;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < moves.size(); i++) {
            int move = moves.get(i);
            if (!game.make(move)) {
                continue;
            }
            int score = -search(game, depth - 1, -MATE * 2, MATE * 2);
            game.unmake();
            if (score > bestScore) {
                bestScore = score;
                bestMove = move;
            }
        }
        return bestMove;
    }

    private static int search(Chess game, int depth, int alpha, int beta) {
        if (depth <= 0) {
            return evaluate(game);
        }
        List<Integer> moves = game.legalMoves();
        if (moves.isEmpty()) {
            if (game.inCheck()) {
                return -(MATE - (depth * 100));
            }
            return 0;
        }
        int best = Integer.MIN_VALUE;
        int count = moves.size();
        for (int i = 0; i < count; i++) {
            int move = moves.get(i);
            if (!game.make(move)) {
                continue;
            }
            int score = -search(game, depth - 1, -beta, -alpha);
            game.unmake();
            if (score > best) {
                best = score;
            }
            if (score > alpha) {
                alpha = score;
            }
            if (alpha >= beta) {
                break;
            }
        }
        return best;
    }

    private static int evaluate(Chess game) {
        int score = 0;
        for (int colour = 0; colour <= 1; colour++) {
            int sign = colour == Chess.WHITE ? 1 : -1;
            for (int type = 0; type <= 5; type++) {
                long bits = game.bitboard(colour, type);
                while (bits != 0L) {
                    int square = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    score += sign * (VALUE[type] + positional(type, square, colour));
                }
            }
        }
        if (game.inCheck()) {
            score += game.sideToMove() == Chess.WHITE ? -25 : 25;
        }
        return game.sideToMove() == Chess.WHITE ? score : -score;
    }

    private static int positional(int type, int square, int colour) {
        int file = square & 7;
        int rank = colour == Chess.WHITE ? square >> 3 : 7 - (square >> 3);
        int centre = 3 - Math.abs(3 - file);
        int advance = rank - 1;
        switch (type) {
            case Chess.PAWN:
                return advance * 8 + centre * 4;
            case Chess.KNIGHT:
                return centre * 10 + Math.min(3, rank) * 3;
            case Chess.BISHOP:
                return centre * 6 + Math.min(4, rank) * 2;
            case Chess.ROOK:
                return (rank == 6 ? 25 : rank * 3) + centre;
            case Chess.QUEEN:
                return centre * 2;
            case Chess.KING:
                return rank < 2 ? -centre * 6 : centre * 4;
            default:
                return 0;
        }
    }
}
