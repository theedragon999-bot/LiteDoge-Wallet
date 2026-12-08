package info.litedoge.pay.core;

import android.net.Uri;

/**
 * Builds the payment request encoded in the invoice QR.
 *
 * <p>A raw address is not enough: the customer would have to retype the amount and could pay the
 * wrong invoice. The URI carries the amount and an optional merchant note, using the same
 * BIP21-style shape the wallet's scanner understands.
 */
public final class PaymentUri {

    private PaymentUri() {
    }

    public static String forInvoice(String address, long sats, String note) {
        StringBuilder uri = new StringBuilder("litedoge:").append(address);
        uri.append("?amount=").append(Amounts.format(sats));
        if (note != null && note.trim().length() > 0) {
            uri.append("&message=").append(Uri.encode(note.trim()));
        }
        return uri.toString();
    }
}
