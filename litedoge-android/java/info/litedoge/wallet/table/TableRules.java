package info.litedoge.wallet.table;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Short, accurate rules and controls for every arcade table, shown before play or from settings. */
public final class TableRules {

    private static final String[] KEYS = {
            "blackjack", "euchre", "hearts", "spades",
            "solitaire", "poker", "pool", "chess"
    };

    private TableRules() {
    }

    public static String[] keys() {
        return KEYS.clone();
    }

    public static String title(String key) {
        if ("blackjack".equals(key)) return "Shibe blackjack";
        if ("euchre".equals(key)) return "Shibe euchre";
        if ("hearts".equals(key)) return "Shibe hearts";
        if ("spades".equals(key)) return "Shibe spades";
        if ("solitaire".equals(key)) return "Klondike";
        if ("poker".equals(key)) return "Shibe hold'em";
        if ("pool".equals(key)) return "Eight-ball";
        if ("chess".equals(key)) return "64-bit chess";
        return "Table rules";
    }

    public static String body(String key) {
        String chips = "\n\nAll stakes and prizes are bones — play chips only. They are never LDOGE "
                + "and never touch the chain.";
        if ("blackjack".equals(key)) {
            return "You and three shibes play the dealer. Cards are dealt from a six-deck shoe; "
                    + "the dealer stands on 17. Blackjack pays 3:2.\n\n"
                    + "Hit takes another card, Stand keeps your total, Double doubles your bet and "
                    + "deals one card. You start each hand with a 50-chip bet and play eight hands."
                    + chips;
        }
        if ("euchre".equals(key)) {
            return "Four seats in two partnerships, using 24 cards (9 through ace). The dealer "
                    + "turns up a card; starting to the dealer's left, players may order up its "
                    + "suit as trump. If everyone passes, the same players may name any other suit.\n\n"
                    + "The dealer picks up the turned card and discards one. Follow suit if you can. "
                    + "The highest trump wins; the jack of trump (right bower) beats everything, and "
                    + "the other jack of the same colour (left bower) is also trump. Take three of "
                    + "five tricks to score. First partnership to 10 wins."
                    + chips;
        }
        if ("hearts".equals(key)) {
            return "Four players, thirteen cards each. Before each hand you pass three cards: left, "
                    + "right, across, then hold. The holder of the two of clubs leads the first trick; "
                    + "follow suit if you can.\n\n"
                    + "Every heart is one point and the queen of spades is thirteen. Hearts may not "
                    + "be led until broken, and you cannot discard a heart or the queen on the first "
                    + "trick. Taking all 26 points shoots the moon: everyone else gets 26. Lowest "
                    + "total after four hands wins."
                    + chips;
        }
        if ("spades".equals(key)) {
            return "Four players in partnerships, thirteen tricks a hand. Everyone bids once; zero "
                    + "is a nil bid. Spades are always trump and cannot be led until a spade has "
                    + "been played off-suit.\n\n"
                    + "Make your contract for 10 points per bid trick, plus one per overtrick (a bag). "
                    + "Every ten bags costs 100. A failed contract costs 10 per bid trick. A made nil "
                    + "is +100; a failed nil is -100. First partnership to the match target wins."
                    + chips;
        }
        if ("solitaire".equals(key)) {
            return "Klondike, draw one. Build the four foundations up from ace in suit, and the "
                    + "seven tableau columns down in alternating colours. Move a face-up run as a "
                    + "unit; an empty column accepts a king.\n\n"
                    + "Tap a card to select it, then tap the destination. Tap the stock to draw; when "
                    + "it is empty, tap the empty stock to redeal the waste. Undo reverses a move. "
                    + "The timer starts with the deal; score rewards foundations, runs and speed."
                    + chips;
        }
        if ("poker".equals(key)) {
            return "No-limit Texas hold'em against three shibes. Each seat gets two hole cards and "
                    + "shares five community cards. Betting runs pre-flop, flop, turn and river.\n\n"
                    + "Fold, check, call or raise when the action reaches you. All-in is available "
                    + "when your stack cannot cover the bet; side pots are settled correctly. The "
                    + "best five-card hand wins. Practice stacks are 1,000 chips."
                    + chips;
        }
        if ("pool".equals(key)) {
            return "Eight-ball against the corgi on a 2:1 table. Break, then the first legal pot "
                    + "assigns solids or stripes. Clear your group, then pot the 8 to win.\n\n"
                    + "Drag to aim and release to shoot; longer pull means more power. A foul gives "
                    + "ball in hand — drag the cue ball to a legal spot. Hitting the wrong group "
                    + "first, missing everything, or potting the 8 early loses the rack."
                    + chips;
        }
        if ("chess".equals(key)) {
            return "Local chess against the shibe, or an online table. Tap a piece to see its legal "
                    + "squares, then tap a destination. The status line names the side to move and "
                    + "the result.\n\n"
                    + "The game enforces legal moves, check, checkmate and stalemate. Online games "
                    + "use your LiteDoge identity; local games are free and need no network."
                    + chips;
        }
        return "Choose a table from the card room." + chips;
    }

    public static void show(Context context, String key) {
        if (context == null) {
            return;
        }
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = TableStyle.dp(context, 18);
        box.setPadding(pad, pad, pad, pad);

        TextView body = new TextView(context);
        body.setText(body(key));
        body.setTextColor(TableStyle.strongText(context));
        body.setTextSize(15 * TablePrefs.textScale(context));
        body.setLineSpacing(TableStyle.dp(context, 3), 1f);
        body.setTypeface(Typeface.DEFAULT);
        body.setVerticalScrollBarEnabled(true);

        int screen = context.getResources().getDisplayMetrics().heightPixels;
        int height = Math.min(TableStyle.dp(context, 360), (int) (screen * 0.55f));
        ScrollView scroll = new RulesScroll(context, height);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle(title(key))
                .setView(box)
                .setPositiveButton("Got it", null)
                .show();
    }

    /** Wraps short rules tightly but caps long ones so the dialog never runs off-screen. */
    private static final class RulesScroll extends ScrollView {
        private final int cap;

        RulesScroll(Context context, int cap) {
            super(context);
            this.cap = cap;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int mode = MeasureSpec.getMode(heightSpec);
            int available = mode == MeasureSpec.UNSPECIFIED ? cap
                    : Math.min(MeasureSpec.getSize(heightSpec), cap);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST));
        }
    }
}
