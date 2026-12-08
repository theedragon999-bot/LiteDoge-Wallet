package info.litedoge.wallet;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import info.litedoge.wallet.arcade.Purse;
import info.litedoge.wallet.arcade.Referral;
import info.litedoge.wallet.table.TableRules;
import info.litedoge.wallet.table.TableSettingsActivity;

/**
 * The card room: the five card tables that are not the hold'em room, plus the invite code and the
 * friend-code bonus. Cards are built in code so the purse and the invite state stay live.
 */
public class CardRoomActivity extends Activity {

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;

    private TextView purse;
    private LinearLayout inviteBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.bg_gradient);
        scroll.setFillViewport(true);
        final LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(18), dp(14), dp(28));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        scroll.requestApplyInsets();
        setContentView(scroll);

        TextView back = new TextView(this);
        back.setText("‹  Arcade");
        back.setTextColor(MUTED);
        back.setTextSize(14);
        back.setPadding(0, 0, 0, dp(6));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        column.addView(back);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.mipmap.ic_launcher);
        mark.setContentDescription(getString(R.string.app_name));
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        markLp.rightMargin = dp(10);
        head.addView(mark, markLp);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("The card room");
        title.setTextColor(GOLD);
        title.setTextSize(26);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        titles.addView(title);
        TextView sub = new TextView(this);
        sub.setText("Blackjack, euchre, hearts, spades and Klondike — solo or against the shibes.");
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout purseBox = new LinearLayout(this);
        purseBox.setOrientation(LinearLayout.VERTICAL);
        purseBox.setGravity(Gravity.RIGHT);
        TextView pl = new TextView(this);
        pl.setText("PURSE");
        pl.setTextColor(GOLD_DARK);
        pl.setTextSize(10);
        pl.setLetterSpacing(0.14f);
        purseBox.addView(pl);
        purse = new TextView(this);
        purse.setTextColor(GOLD);
        purse.setTextSize(15);
        purse.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        purseBox.addView(purse);
        head.addView(purseBox);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = dp(4);
        column.addView(head, headLp);

        addGame(column, "BLACKJACK", "Shibe blackjack",
                "You and three shibes against the dealer. Hit, stand or double; blackjack pays 3:2.",
                "Deal me in", "blackjack", BlackjackActivity.class);
        addGame(column, "PARTNERS · TRUMP", "Shibe euchre",
                "Order up the trump, follow suit, mind the bowers. You and your partner against the pair.",
                "Take a seat", "euchre", EuchreActivity.class);
        addGame(column, "PASS AND DUCK", "Shibe hearts",
                "Pass three cards, dodge the queen of spades, or take every heart and shoot the moon.",
                "Join the table", "hearts", HeartsActivity.class);
        addGame(column, "PARTNERS · BIDS", "Shibe spades",
                "Bid your tricks, cover your partner, keep the bags down. Nil is there if you are brave.",
                "Bid a hand", "spades", SpadesActivity.class);
        addGame(column, "SOLO", "Klondike",
                "The old patience game, one card at a time. Undo, timer and score are all on the table.",
                "Deal a deck", "solitaire", SolitaireActivity.class);

        column.addView(sectionLabel("TABLE SETTINGS"));
        LinearLayout prefs = card();
        prefs.addView(body("Set the pace, turn haptics or quiet tones on, scale the rules and menus, "
                + "or read any table's rules before you sit down."));
        prefs.addView(gold("Open table settings", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(CardRoomActivity.this, TableSettingsActivity.class));
            }
        }));
        column.addView(prefs);

        column.addView(sectionLabel("TOURNAMENTS"));
        LinearLayout tourney = card();
        String tourneyText = "Every table here has a buy-in and a freeroll, paid from the same bones "
                + "purse as the hold'em and pool events. Entries and prizes are play chips — never "
                + "LDOGE, no chain transaction.";
        if (Purse.balance(this) < 100) {
            tourneyText += "\n\nYou have " + Purse.format(Purse.balance(this))
                    + " — freerolls are always free.";
        }
        tourney.addView(body(tourneyText));
        tourney.addView(gold("Open tournaments", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(CardRoomActivity.this, TournamentsActivity.class));
            }
        }));
        column.addView(tourney);

        column.addView(sectionLabel("INVITE A FRIEND"));
        inviteBox = card();
        column.addView(inviteBox);
        buildInviteCard();
        column.addView(referralCard());
    }

    @Override
    protected void onResume() {
        super.onResume();
        purse.setText(Purse.format(Purse.balance(this)));
        String by = Referral.invitedBy(this);
        if (inviteBox != null) {
            inviteBox.removeAllViews();
            buildInviteCard();
        }
        if (by.length() > 0) {
            Toast.makeText(this, "Invited by " + by, Toast.LENGTH_SHORT).show();
        }
    }

    private void buildInviteCard() {
        inviteBox.addView(body("Your invite code is checked on this phone: a friend who types it "
                + "into their card room starts with " + Referral.BONUS + " extra bones."));
        TextView code = new TextView(this);
        code.setText(Referral.code(this));
        code.setTextColor(GOLD);
        code.setTextSize(26);
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setLetterSpacing(0.08f);
        code.setPadding(0, dp(8), 0, dp(6));
        inviteBox.addView(code);
        String by = Referral.invitedBy(this);
        if (by.length() > 0) {
            TextView joined = new TextView(this);
            joined.setText("You joined with " + by);
            joined.setTextColor(MUTED);
            joined.setTextSize(12);
            inviteBox.addView(joined);
        }
        inviteBox.addView(gold("Share invite", new View.OnClickListener() {
            public void onClick(View v) {
                share();
            }
        }));
    }

    private View referralCard() {
        LinearLayout box = card();
        box.addView(label("HAVE A FRIEND'S CODE?"));
        box.addView(body("One code per phone. The bonus lands on the phone that redeems it."));
        final EditText input = new EditText(this);
        input.setHint("SHIBE-XXXX");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setTextColor(TEXT);
        input.setHintTextColor(0x66A99C84);
        input.setTextSize(16);
        input.setTypeface(Typeface.MONOSPACE);
        box.addView(input);
        box.addView(gold("Claim " + Referral.BONUS + " bones", new View.OnClickListener() {
            public void onClick(View v) {
                int got = Referral.redeem(CardRoomActivity.this, input.getText().toString());
                if (got > 0) {
                    Toast.makeText(CardRoomActivity.this,
                            "+" + got + " bones · purse " + Purse.format(Purse.balance(CardRoomActivity.this)),
                            Toast.LENGTH_LONG).show();
                    input.setText("");
                    purse.setText(Purse.format(Purse.balance(CardRoomActivity.this)));
                } else {
                    Toast.makeText(CardRoomActivity.this,
                            "That code can't be used here — check it, or you may have joined already",
                            Toast.LENGTH_LONG).show();
                }
            }
        }));
        return box;
    }

    private void share() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "The LiteDoge card room");
        send.putExtra(Intent.EXTRA_TEXT, "I'm playing the LiteDoge arcade — hold'em, blackjack, "
                + "euchre, hearts, spades, Klondike and pool, with buy-in and freeroll tournaments "
                + "in play chips.\n\nOpen the arcade card room and enter my invite code "
                + Referral.code(this) + " for " + Referral.BONUS + " starter bones.");
        startActivity(Intent.createChooser(send, "Share the card room"));
    }

    private void addGame(LinearLayout column, String tag, String name, String blurb,
                         String button, final String rulesKey, final Class<?> activity) {
        column.addView(sectionLabel(tag));
        LinearLayout box = card();
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(TEXT);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(4));
        box.addView(t);
        box.addView(body(blurb));
        box.addView(gold(button, new View.OnClickListener() {
            public void onClick(View v) {
                Intent open = new Intent(CardRoomActivity.this, activity);
                open.putExtra("onboarding", true);
                startActivity(open);
            }
        }));
        TextView how = new TextView(this);
        how.setText("How to play");
        how.setTextColor(GOLD);
        how.setTextSize(13);
        how.setGravity(Gravity.CENTER);
        how.setPadding(0, dp(10), 0, dp(2));
        how.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TableRules.show(CardRoomActivity.this, rulesKey);
            }
        });
        box.addView(how);
        column.addView(box);
    }

    // ------------------------------------------------------------------ view helpers

    private TextView sectionLabel(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(GOLD_DARK);
        t.setTextSize(10);
        t.setAllCaps(true);
        t.setLetterSpacing(0.18f);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.card_bg);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        return c;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(GOLD_DARK);
        t.setTextSize(11);
        t.setAllCaps(true);
        t.setLetterSpacing(0.18f);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(MUTED);
        t.setTextSize(12);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private Button gold(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(INK);
        b.setBackgroundResource(R.drawable.btn_gold);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
