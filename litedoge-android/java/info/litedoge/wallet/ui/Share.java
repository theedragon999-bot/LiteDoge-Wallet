package info.litedoge.wallet.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Puts a LiteDoge share card into Android's share sheet.
 *
 * <p>The sheet is the only reliable route to "every social app": it lists whatever the user has
 * installed (Instagram, X, Facebook, WhatsApp, Telegram, Discord, Reddit, SMS, email, …) without
 * this app knowing any of their package names. The image is shared through a read-only content
 * provider with a one-shot grant; the accompanying text carries the address or transaction id
 * for apps that only take text.
 */
public final class Share {

    private static final String CACHE_DIR = "share";

    private Share() {
    }

    public static void address(Activity activity, String address, String title,
                               String subtitle, String text) {
        share(activity, ShareCard.address(activity, address, title, subtitle),
                "litedoge-address.png", "Share " + title + " address", text);
    }

    public static void receipt(Activity activity, String symbol, String amount, String fee,
                               String to, String txid, String text) {
        share(activity, ShareCard.receipt(activity, symbol, amount, fee, to, txid),
                "litedoge-receipt.png", "Share receipt", text);
    }

    public static void invite(Activity activity, String text) {
        share(activity, ShareCard.invite(activity), "litedoge-invite.png",
                "Invite friends", text);
    }

    /** Text-only share, used when an image cannot be attached and by the arcade screens. */
    public static void text(Activity activity, String chooserTitle, String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, subject);
        send.putExtra(Intent.EXTRA_TEXT, text);
        try {
            activity.startActivity(Intent.createChooser(send, chooserTitle));
        } catch (ActivityNotFoundException e) {
            copy(activity, text, "Nothing can share on this phone — text copied instead.");
        }
    }

    private static void share(Activity activity, Bitmap bitmap, String fileName,
                              String chooserTitle, String text) {
        if (bitmap == null) {
            text(activity, chooserTitle, "LiteDoge", text);
            return;
        }
        try {
            File directory = new File(activity.getCacheDir(), CACHE_DIR);
            if (!directory.exists() && !directory.mkdirs()) {
                throw new IllegalStateException("Cannot prepare the share folder.");
            }
            File file = new File(directory, fileName);
            FileOutputStream out = new FileOutputStream(file);
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IllegalStateException("Cannot encode the share card.");
                }
            } finally {
                out.close();
            }

            Uri uri = ShareImageProvider.uriFor(fileName);
            Intent send = new Intent(Intent.ACTION_SEND);
            // image/* is the one type every image-capable app claims; naming image/png makes
            // some chat apps hide themselves from the sheet.
            send.setType("image/*");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, "LiteDoge");
            send.putExtra(Intent.EXTRA_TEXT, text);
            send.setClipData(ClipData.newRawUri("LiteDoge", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(send, chooserTitle));
        } catch (Throwable t) {
            // Old phones, a locked-down profile or a full cache: the text still gets out.
            text(activity, chooserTitle, "LiteDoge", text);
        }
    }

    private static void copy(Activity activity, String text, String message) {
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(
                Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("LiteDoge", text));
        }
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
