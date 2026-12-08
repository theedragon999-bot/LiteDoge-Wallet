package info.litedoge.wallet.chess;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Chess on twelve 64-bit bitboards: one {@code long} per piece type per colour, so every
 * position is twelve machine words of 64 bits. The square index is a1=0, h1=7, a8=56, h8=63.
 *
 * <p>Full rules: pawn double pushes, en passant, promotion, castling (with transit checks),
 * check, checkmate, stalemate, fifty-move rule, threefold repetition and the dead-position
 * draws (bare kings, king and minor, same-colour bishops). Moves are packed into an int:
 * {@code from | to << 6 | promotion << 12}, promotion being 0 for none or 1..4 for
 * knight/bishop/rook/queen.
 */
public final class Chess {

    public static final int WHITE = 0;
    public static final int BLACK = 1;

    public static final int PAWN = 0;
    public static final int KNIGHT = 1;
    public static final int BISHOP = 2;
    public static final int ROOK = 3;
    public static final int QUEEN = 4;
    public static final int KING = 5;

    /** Result codes returned by {@link #result()}. */
    public static final int ONGOING = 0;
    public static final int WHITE_WIN = 1;
    public static final int BLACK_WIN = 2;
    public static final int DRAW = 3;

    public static final int CASTLE_WK = 1;
    public static final int CASTLE_WQ = 2;
    public static final int CASTLE_BK = 4;
    public static final int CASTLE_BQ = 8;

    public static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    private static final long FILE_A = 0x0101010101010101L;
    private static final long FILE_H = 0x8080808080808080L;
    private static final long RANK_2 = 0x000000000000FF00L;
    private static final long RANK_7 = 0x00FF000000000000L;

    private static final long[] KNIGHT_ATTACKS = new long[64];
    private static final long[] KING_ATTACKS = new long[64];
    private static final long[][] PAWN_ATTACKS = new long[2][64];
    private static final int[] CASTLE_MASK = new int[64];
    private static final long[][] ZOBRIST = new long[16][64];
    private static final long[] ZOBRIST_CASTLE = new long[16];
    private static final long[] ZOBRIST_EP = new long[64];
    private static final long ZOBRIST_SIDE;

    private static final int[][] ORTHO = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
    private static final int[][] DIAG = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};

    static {
        for (int sq = 0; sq < 64; sq++) {
            int f = sq & 7;
            int r = sq >> 3;
            long knight = 0L;
            int[][] jumps = {{1, 2}, {2, 1}, {2, -1}, {1, -2},
                    {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
            for (int[] j : jumps) {
                int nf = f + j[0];
                int nr = r + j[1];
                if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                    knight |= 1L << (nr * 8 + nf);
                }
            }
            KNIGHT_ATTACKS[sq] = knight;

            long king = 0L;
            for (int df = -1; df <= 1; df++) {
                for (int dr = -1; dr <= 1; dr++) {
                    if (df == 0 && dr == 0) {
                        continue;
                    }
                    int nf = f + df;
                    int nr = r + dr;
                    if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                        king |= 1L << (nr * 8 + nf);
                    }
                }
            }
            KING_ATTACKS[sq] = king;

            long whitePawn = 0L;
            long blackPawn = 0L;
            if (r < 7) {
                if (f > 0) {
                    whitePawn |= 1L << (sq + 7);
                }
                if (f < 7) {
                    whitePawn |= 1L << (sq + 9);
                }
            }
            if (r > 0) {
                if (f > 0) {
                    blackPawn |= 1L << (sq - 9);
                }
                if (f < 7) {
                    blackPawn |= 1L << (sq - 7);
                }
            }
            PAWN_ATTACKS[WHITE][sq] = whitePawn;
            PAWN_ATTACKS[BLACK][sq] = blackPawn;

            CASTLE_MASK[sq] = 15;
        }
        CASTLE_MASK[4] = 15 & ~(CASTLE_WK | CASTLE_WQ);   // e1
        CASTLE_MASK[7] = 15 & ~CASTLE_WK;                // h1
        CASTLE_MASK[0] = 15 & ~CASTLE_WQ;                // a1
        CASTLE_MASK[60] = 15 & ~(CASTLE_BK | CASTLE_BQ); // e8
        CASTLE_MASK[63] = 15 & ~CASTLE_BK;               // h8
        CASTLE_MASK[56] = 15 & ~CASTLE_BQ;               // a8

        Random random = new Random(0x5A1D0DE1L);
        for (int pc = 0; pc < 16; pc++) {
            for (int sq = 0; sq < 64; sq++) {
                ZOBRIST[pc][sq] = random.nextLong();
            }
        }
        for (int i = 0; i < 16; i++) {
            ZOBRIST_CASTLE[i] = random.nextLong();
        }
        for (int i = 0; i < 64; i++) {
            ZOBRIST_EP[i] = random.nextLong();
        }
        ZOBRIST_SIDE = random.nextLong();
    }

    private final long[] bb = new long[12];
    private final int[] at = new int[64];
    private final List<Undo> history = new ArrayList<Undo>();
    private final List<Long> keys = new ArrayList<Long>();

    private int side;
    private int castling;
    private int ep = -1;
    private int halfmove;
    private int fullmove;

    public Chess() {
        reset();
    }

    // ------------------------------------------------------------ setup

    public void reset() {
        setFen(START_FEN);
    }

    public void setFen(String fen) {
        for (int i = 0; i < bb.length; i++) {
            bb[i] = 0L;
        }
        for (int i = 0; i < at.length; i++) {
            at[i] = 0;
        }
        history.clear();
        keys.clear();

        String[] parts = fen.trim().split("\\s+");
        if (parts.length == 0 || parts[0].length() == 0) {
            throw new IllegalArgumentException("empty FEN");
        }
        int rank = 7;
        int file = 0;
        for (int i = 0; i < parts[0].length(); i++) {
            char ch = parts[0].charAt(i);
            if (ch == '/') {
                rank--;
                file = 0;
            } else if (ch >= '1' && ch <= '8') {
                file += ch - '0';
            } else {
                int colour = Character.isUpperCase(ch) ? WHITE : BLACK;
                int type = "pnbrqk".indexOf(Character.toLowerCase(ch));
                if (type < 0 || rank < 0 || file > 7) {
                    throw new IllegalArgumentException("bad FEN: " + fen);
                }
                setAt(rank * 8 + file, code(colour, type));
                file++;
            }
        }

        side = parts.length > 1 && "b".equals(parts[1]) ? BLACK : WHITE;
        castling = 0;
        if (parts.length > 2) {
            String rights = parts[2];
            if (rights.indexOf('K') >= 0) {
                castling |= CASTLE_WK;
            }
            if (rights.indexOf('Q') >= 0) {
                castling |= CASTLE_WQ;
            }
            if (rights.indexOf('k') >= 0) {
                castling |= CASTLE_BK;
            }
            if (rights.indexOf('q') >= 0) {
                castling |= CASTLE_BQ;
            }
        }
        ep = -1;
        if (parts.length > 3 && parts[3].length() >= 2) {
            int f = parts[3].charAt(0) - 'a';
            int r = parts[3].charAt(1) - '1';
            if (f >= 0 && f < 8 && r >= 0 && r < 8) {
                ep = r * 8 + f;
            }
        }
        halfmove = parts.length > 4 ? parseInt(parts[4], 0) : 0;
        fullmove = parts.length > 5 ? parseInt(parts[5], 1) : 1;
        keys.add(key());
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------ squares and pieces

    public static int code(int colour, int type) {
        return (colour << 3) | (type + 1);
    }

    public static int typeOf(int pieceCode) {
        return (pieceCode & 7) - 1;
    }

    public static int colourOf(int pieceCode) {
        return pieceCode >> 3;
    }

    public int pieceAt(int square) {
        return at[square];
    }

    public int sideToMove() {
        return side;
    }

    public int castlingRights() {
        return castling;
    }

    public int enPassantSquare() {
        return ep;
    }

    public int ply() {
        return history.size();
    }

    public int lastMove() {
        return history.isEmpty() ? 0 : history.get(history.size() - 1).move;
    }

    public long bitboard(int colour, int type) {
        return bb[colour * 6 + type];
    }

    private long colourBits(int colour) {
        return bb[colour * 6] | bb[colour * 6 + 1] | bb[colour * 6 + 2]
                | bb[colour * 6 + 3] | bb[colour * 6 + 4] | bb[colour * 6 + 5];
    }

    private long occupancy() {
        return colourBits(WHITE) | colourBits(BLACK);
    }

    private void setAt(int square, int pieceCode) {
        int previous = at[square];
        if (previous != 0) {
            bb[colourOf(previous) * 6 + typeOf(previous)] &= ~(1L << square);
        }
        at[square] = pieceCode;
        if (pieceCode != 0) {
            bb[colourOf(pieceCode) * 6 + typeOf(pieceCode)] |= 1L << square;
        }
    }

    // ------------------------------------------------------------ moves as ints

    public static int move(int from, int to) {
        return from | (to << 6);
    }

    public static int move(int from, int to, int promotion) {
        return from | (to << 6) | (promotion << 12);
    }

    public static int moveFrom(int move) {
        return move & 63;
    }

    public static int moveTo(int move) {
        return (move >>> 6) & 63;
    }

    public static int movePromotion(int move) {
        return (move >>> 12) & 7;
    }

    /** Long algebraic notation, as shared with the opponent: e2e4, e7e8q. */
    public static String uci(int move) {
        StringBuilder sb = new StringBuilder(5);
        int from = moveFrom(move);
        int to = moveTo(move);
        sb.append((char) ('a' + (from & 7))).append((char) ('1' + (from >> 3)));
        sb.append((char) ('a' + (to & 7))).append((char) ('1' + (to >> 3)));
        int promotion = movePromotion(move);
        if (promotion > 0) {
            sb.append("nbrq".charAt(promotion - 1));
        }
        return sb.toString();
    }

    public static int parseUci(String text) {
        if (text == null) {
            return -1;
        }
        String s = text.trim().toLowerCase();
        if (s.length() != 4 && s.length() != 5) {
            return -1;
        }
        int fromFile = s.charAt(0) - 'a';
        int fromRank = s.charAt(1) - '1';
        int toFile = s.charAt(2) - 'a';
        int toRank = s.charAt(3) - '1';
        if (fromFile < 0 || fromFile > 7 || toFile < 0 || toFile > 7
                || fromRank < 0 || fromRank > 7 || toRank < 0 || toRank > 7) {
            return -1;
        }
        int promotion = 0;
        if (s.length() == 5) {
            int index = "nbrq".indexOf(s.charAt(4));
            if (index < 0) {
                return -1;
            }
            promotion = index + 1;
        }
        return move(fromRank * 8 + fromFile, toRank * 8 + toFile, promotion);
    }

    // ------------------------------------------------------------ generation

    public List<Integer> legalMoves() {
        List<Integer> pseudo = new ArrayList<Integer>(40);
        generate(pseudo);
        List<Integer> legal = new ArrayList<Integer>(pseudo.size());
        for (int i = 0; i < pseudo.size(); i++) {
            int move = pseudo.get(i);
            if (make(move)) {
                unmake();
                legal.add(move);
            }
        }
        return legal;
    }

    public List<Integer> legalFrom(int from) {
        List<Integer> all = legalMoves();
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < all.size(); i++) {
            if (moveFrom(all.get(i)) == from) {
                out.add(all.get(i));
            }
        }
        return out;
    }

    private void generate(List<Integer> out) {
        long occ = occupancy();
        long own = colourBits(side);
        long enemy = colourBits(side ^ 1);
        long empty = ~occ;
        boolean white = side == WHITE;

        long pawns = bb[side * 6 + PAWN];
        for (int from = 0; from < 64; from++) {
            if ((pawns & (1L << from)) == 0) {
                continue;
            }
            long captures = PAWN_ATTACKS[side][from] & enemy;
            while (captures != 0) {
                int to = Long.numberOfTrailingZeros(captures);
                captures &= captures - 1;
                addPawnMove(out, from, to);
            }
            if (ep >= 0 && (PAWN_ATTACKS[side][from] & (1L << ep)) != 0) {
                out.add(move(from, ep));
            }
            int up = white ? 8 : -8;
            int one = from + up;
            if (one >= 0 && one < 64 && (empty & (1L << one)) != 0) {
                addPawnMove(out, from, one);
                int startRank = white ? 1 : 6;
                int two = one + up;
                if ((from >> 3) == startRank && two >= 0 && two < 64
                        && (empty & (1L << two)) != 0) {
                    out.add(move(from, two));
                }
            }
        }

        long knights = bb[side * 6 + KNIGHT];
        for (int from = 0; from < 64; from++) {
            if ((knights & (1L << from)) != 0) {
                addTargets(out, from, KNIGHT_ATTACKS[from] & ~own);
            }
        }

        long bishops = bb[side * 6 + BISHOP] | bb[side * 6 + QUEEN];
        for (int from = 0; from < 64; from++) {
            if ((bishops & (1L << from)) != 0) {
                addTargets(out, from, rayAttacks(from, occ, DIAG) & ~own);
            }
        }

        long rooks = bb[side * 6 + ROOK] | bb[side * 6 + QUEEN];
        for (int from = 0; from < 64; from++) {
            if ((rooks & (1L << from)) != 0) {
                addTargets(out, from, rayAttacks(from, occ, ORTHO) & ~own);
            }
        }

        long kings = bb[side * 6 + KING];
        if (kings != 0L) {
            int from = Long.numberOfTrailingZeros(kings);
            addTargets(out, from, KING_ATTACKS[from] & ~own);
            addCastles(out, occ, from);
        }
    }

    private void addTargets(List<Integer> out, int from, long targets) {
        while (targets != 0L) {
            int to = Long.numberOfTrailingZeros(targets);
            targets &= targets - 1;
            out.add(move(from, to));
        }
    }

    private void addPawnMove(List<Integer> out, int from, int to) {
        int lastRank = side == WHITE ? 7 : 0;
        if ((to >> 3) == lastRank) {
            for (int promotion = 1; promotion <= 4; promotion++) {
                out.add(move(from, to, promotion));
            }
        } else {
            out.add(move(from, to));
        }
    }

    private void addCastles(List<Integer> out, long occ, int kingSquare) {
        int home = side == WHITE ? 4 : 60;
        if (kingSquare != home) {
            return;
        }
        int kingRights = side == WHITE ? (CASTLE_WK | CASTLE_WQ) : (CASTLE_BK | CASTLE_BQ);
        if ((castling & kingRights) == 0) {
            return;
        }
        int rookRight = side == WHITE ? CASTLE_WK : CASTLE_BK;
        int queenRight = side == WHITE ? CASTLE_WQ : CASTLE_BQ;
        int rookKing = side == WHITE ? 7 : 63;
        int rookQueen = side == WHITE ? 0 : 56;
        if ((castling & rookRight) != 0
                && (occ & ((1L << (home + 1)) | (1L << (home + 2)))) == 0
                && at[rookKing] != 0 && colourOf(at[rookKing]) == side
                && typeOf(at[rookKing]) == ROOK
                && !isAttacked(home, side ^ 1)
                && !isAttacked(home + 1, side ^ 1)) {
            out.add(move(home, home + 2));
        }
        if ((castling & queenRight) != 0
                && (occ & ((1L << (home - 1)) | (1L << (home - 2)) | (1L << (home - 3)))) == 0
                && at[rookQueen] != 0 && colourOf(at[rookQueen]) == side
                && typeOf(at[rookQueen]) == ROOK
                && !isAttacked(home, side ^ 1)
                && !isAttacked(home - 1, side ^ 1)) {
            out.add(move(home, home - 2));
        }
    }

    private static long rayAttacks(int square, long occ, int[][] directions) {
        long result = 0L;
        int f = square & 7;
        int r = square >> 3;
        for (int[] d : directions) {
            int file = f + d[0];
            int rank = r + d[1];
            while (file >= 0 && file < 8 && rank >= 0 && rank < 8) {
                int sq = rank * 8 + file;
                long bit = 1L << sq;
                result |= bit;
                if ((occ & bit) != 0L) {
                    break;
                }
                file += d[0];
                rank += d[1];
            }
        }
        return result;
    }

    // ------------------------------------------------------------ attacks and checks

    public boolean inCheck() {
        return inCheck(side);
    }

    public boolean inCheck(int colour) {
        long king = bb[colour * 6 + KING];
        if (king == 0L) {
            return false;
        }
        return isAttacked(Long.numberOfTrailingZeros(king), colour ^ 1);
    }

    public boolean isAttacked(int square, int byColour) {
        long pawns = bb[byColour * 6 + PAWN];
        if ((PAWN_ATTACKS[byColour ^ 1][square] & pawns) != 0L) {
            return true;
        }
        if ((KNIGHT_ATTACKS[square] & bb[byColour * 6 + KNIGHT]) != 0L) {
            return true;
        }
        if ((KING_ATTACKS[square] & bb[byColour * 6 + KING]) != 0L) {
            return true;
        }
        long occ = occupancy();
        long diagonal = rayAttacks(square, occ, DIAG)
                & (bb[byColour * 6 + BISHOP] | bb[byColour * 6 + QUEEN]);
        if (diagonal != 0L) {
            return true;
        }
        long straight = rayAttacks(square, occ, ORTHO)
                & (bb[byColour * 6 + ROOK] | bb[byColour * 6 + QUEEN]);
        return straight != 0L;
    }

    // ------------------------------------------------------------ make / unmake

    public boolean make(int move) {
        int from = moveFrom(move);
        int to = moveTo(move);
        int promotion = movePromotion(move);
        int piece = at[from];
        if (piece == 0 || colourOf(piece) != side) {
            return false;
        }
        int type = typeOf(piece);
        int lastRank = side == WHITE ? 7 : 0;
        boolean onLastRank = (to >> 3) == lastRank;
        if (type == PAWN && onLastRank) {
            if (promotion < 1 || promotion > 4) {
                return false;
            }
        } else if (promotion != 0) {
            return false;
        }

        Undo undo = new Undo(this, move);
        history.add(undo);

        int captured = at[to];
        if (type == PAWN && ep >= 0 && to == ep && captured == 0 && (from & 7) != (to & 7)) {
            int capturedSquare = to + (side == WHITE ? -8 : 8);
            setAt(capturedSquare, 0);
            captured = 1;
        }

        setAt(from, 0);
        // Promotion codes run n,b,r,q = 1..4, which is exactly the KNIGHT..QUEEN type order.
        setAt(to, promotion > 0 ? code(side, promotion) : piece);

        if (type == KING) {
            int delta = (to & 7) - (from & 7);
            if (delta == 2) {
                int rookFrom = side == WHITE ? 7 : 63;
                setAt(rookFrom, 0);
                setAt(from + 1, code(side, ROOK));
            } else if (delta == -2) {
                int rookFrom = side == WHITE ? 0 : 56;
                setAt(rookFrom, 0);
                setAt(from - 1, code(side, ROOK));
            }
        }

        castling &= CASTLE_MASK[from] & CASTLE_MASK[to];

        ep = (type == PAWN && Math.abs((to >> 3) - (from >> 3)) == 2)
                ? (from + to) / 2 : -1;

        if (type == PAWN || captured != 0) {
            halfmove = 0;
        } else {
            halfmove++;
        }
        if (side == BLACK) {
            fullmove++;
        }
        side ^= 1;
        keys.add(key());

        if (inCheck(side ^ 1)) {
            unmake();
            return false;
        }
        return true;
    }

    public void unmake() {
        if (history.isEmpty()) {
            return;
        }
        Undo undo = history.remove(history.size() - 1);
        undo.restore(this);
        if (!keys.isEmpty()) {
            keys.remove(keys.size() - 1);
        }
    }

    private static final class Undo {
        final long[] bb = new long[12];
        final int[] at = new int[64];
        int side;
        int castling;
        int ep;
        int halfmove;
        int fullmove;
        int move;

        Undo(Chess chess, int move) {
            System.arraycopy(chess.bb, 0, bb, 0, 12);
            System.arraycopy(chess.at, 0, at, 0, 64);
            side = chess.side;
            castling = chess.castling;
            ep = chess.ep;
            halfmove = chess.halfmove;
            fullmove = chess.fullmove;
            this.move = move;
        }

        void restore(Chess chess) {
            System.arraycopy(bb, 0, chess.bb, 0, 12);
            System.arraycopy(at, 0, chess.at, 0, 64);
            chess.side = side;
            chess.castling = castling;
            chess.ep = ep;
            chess.halfmove = halfmove;
            chess.fullmove = fullmove;
        }
    }

    // ------------------------------------------------------------ repetition and results

    private long key() {
        long hash = 0L;
        for (int sq = 0; sq < 64; sq++) {
            int piece = at[sq];
            if (piece != 0) {
                hash ^= ZOBRIST[piece][sq];
            }
        }
        if (side == BLACK) {
            hash ^= ZOBRIST_SIDE;
        }
        hash ^= ZOBRIST_CASTLE[castling & 15];
        if (ep >= 0) {
            hash ^= ZOBRIST_EP[ep];
        }
        return hash;
    }

    public int repetitionCount() {
        if (keys.isEmpty()) {
            return 1;
        }
        long current = keys.get(keys.size() - 1);
        int count = 0;
        for (int i = 0; i < keys.size(); i++) {
            if (keys.get(i) == current) {
                count++;
            }
        }
        return count;
    }

    public int result() {
        List<Integer> moves = legalMoves();
        if (moves.isEmpty()) {
            return inCheck() ? (side == WHITE ? BLACK_WIN : WHITE_WIN) : DRAW;
        }
        if (halfmove >= 100) {
            return DRAW;
        }
        if (repetitionCount() >= 3) {
            return DRAW;
        }
        if (deadPosition()) {
            return DRAW;
        }
        return ONGOING;
    }

    private boolean deadPosition() {
        int whitePawns = Long.bitCount(bb[WHITE * 6 + PAWN]);
        int blackPawns = Long.bitCount(bb[BLACK * 6 + PAWN]);
        int whiteMajors = Long.bitCount(bb[WHITE * 6 + ROOK]) + Long.bitCount(bb[WHITE * 6 + QUEEN]);
        int blackMajors = Long.bitCount(bb[BLACK * 6 + ROOK]) + Long.bitCount(bb[BLACK * 6 + QUEEN]);
        if (whitePawns + blackPawns + whiteMajors + blackMajors > 0) {
            return false;
        }
        int whiteMinors = Long.bitCount(bb[WHITE * 6 + KNIGHT]) + Long.bitCount(bb[WHITE * 6 + BISHOP]);
        int blackMinors = Long.bitCount(bb[BLACK * 6 + KNIGHT]) + Long.bitCount(bb[BLACK * 6 + BISHOP]);
        if (whiteMinors == 0 && blackMinors == 0) {
            return true;
        }
        if (whiteMinors + blackMinors == 1) {
            return true;
        }
        if (whiteMinors == 1 && blackMinors == 1) {
            long whiteBishop = bb[WHITE * 6 + BISHOP];
            long blackBishop = bb[BLACK * 6 + BISHOP];
            if (Long.bitCount(whiteBishop) == 1 && Long.bitCount(blackBishop) == 1) {
                int a = Long.numberOfTrailingZeros(whiteBishop);
                int b = Long.numberOfTrailingZeros(blackBishop);
                boolean aLight = ((a >> 3) + (a & 7)) % 2 == 0;
                boolean bLight = ((b >> 3) + (b & 7)) % 2 == 0;
                return aLight == bLight;
            }
        }
        return false;
    }

    /**
     * How the game ended, as the short token a dual-signed result carries: mate, stalemate,
     * fifty, repetition, dead, or "" while the game is still going.
     */
    public String ending() {
        int result = result();
        if (result == ONGOING) {
            return "";
        }
        if (result != DRAW) {
            return "mate";
        }
        if (!legalMoves().isEmpty()) {
            if (halfmove >= 100) {
                return "fifty";
            }
            if (repetitionCount() >= 3) {
                return "repetition";
            }
            if (deadPosition()) {
                return "dead";
            }
        }
        return "stalemate";
    }

    public String resultText() {
        int result = result();
        if (result == WHITE_WIN) {
            return inCheck() ? "Checkmate — Shibe Tribe wins" : "Shibe Tribe wins";
        }
        if (result == BLACK_WIN) {
            return inCheck() ? "Checkmate — Grump Tribe wins" : "Grump Tribe wins";
        }
        if (result == DRAW) {
            if (!legalMoves().isEmpty()) {
                if (halfmove >= 100) {
                    return "Draw — fifty moves without a pawn move or capture";
                }
                if (repetitionCount() >= 3) {
                    return "Draw — threefold repetition";
                }
                if (deadPosition()) {
                    return "Draw — no side can still force mate";
                }
            }
            return "Draw — stalemate";
        }
        return "";
    }

    public Chess copy() {
        Chess copy = new Chess();
        System.arraycopy(bb, 0, copy.bb, 0, 12);
        System.arraycopy(at, 0, copy.at, 0, 64);
        copy.side = side;
        copy.castling = castling;
        copy.ep = ep;
        copy.halfmove = halfmove;
        copy.fullmove = fullmove;
        copy.keys.clear();
        copy.keys.add(copy.key());
        return copy;
    }

    /** Node count used by the self-test to prove the move generator is complete. */
    public long perft(int depth) {
        List<Integer> moves = legalMoves();
        if (depth <= 1) {
            return moves.size();
        }
        long nodes = 0;
        for (int i = 0; i < moves.size(); i++) {
            if (make(moves.get(i))) {
                nodes += perft(depth - 1);
                unmake();
            }
        }
        return nodes;
    }
}
