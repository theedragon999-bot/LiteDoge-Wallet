package info.litedoge.wallet.cards;

/** One playing card: rank 2..14 (ace high), suit 0 spade, 1 heart, 2 diamond, 3 club. */
public final class Card {

    public static final String RANKS = "23456789TJQKA";
    public static final String SUITS = "shdc";

    public final int rank;
    public final int suit;

    public Card(int rank, int suit) {
        this.rank = rank;
        this.suit = suit;
    }

    /** Compact two-letter form, e.g. "As" or "Th", for tests and saved hands. */
    public String code() {
        return "" + RANKS.charAt(rank - 2) + SUITS.charAt(suit);
    }

    public static Card parse(String code) {
        if (code == null || code.length() != 2) {
            throw new IllegalArgumentException("not a card: " + code);
        }
        int r = RANKS.indexOf(Character.toUpperCase(code.charAt(0))) + 2;
        int s = SUITS.indexOf(Character.toLowerCase(code.charAt(1)));
        if (r < 2 || s < 0) {
            throw new IllegalArgumentException("not a card: " + code);
        }
        return new Card(r, s);
    }

    public String rankText() {
        return rank == 10 ? "10" : String.valueOf(RANKS.charAt(rank - 2));
    }

    public String suitGlyph() {
        switch (suit) {
            case 0:
                return "\u2660";
            case 1:
                return "\u2665";
            case 2:
                return "\u2666";
            default:
                return "\u2663";
        }
    }

    public boolean red() {
        return suit == 1 || suit == 2;
    }

    @Override
    public String toString() {
        return rankText() + suitGlyph();
    }
}
