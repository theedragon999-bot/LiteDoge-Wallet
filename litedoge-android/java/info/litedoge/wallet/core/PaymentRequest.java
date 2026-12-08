package info.litedoge.wallet.core;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Locale;

/**
 * A LiteDoge payment request, in the BIP21 shape:
 *
 * <pre>litedoge:&lt;address&gt;?amount=1.25&amp;label=Shop&amp;message=Order%2012</pre>
 *
 * <p>The wallet's send screen accepts a raw address as well, so older receive cards and hand-typed
 * addresses keep working. A request may omit the amount; the customer then types it.
 */
public final class PaymentRequest {

    public static final String SCHEME = "litedoge";

    public final String address;
    public final long amountSats;
    public final String label;
    public final String message;

    private PaymentRequest(String address, long amountSats, String label, String message) {
        this.address = address;
        this.amountSats = amountSats;
        this.label = label;
        this.message = message;
    }

    public boolean hasAmount() {
        return amountSats > 0;
    }

    /**
     * Parses either a bare address or a {@code litedoge:} / {@code litedogecoin:} URI. Throws
     * {@link IllegalArgumentException} with a user-facing message when the result is not a valid
     * mainnet LiteDoge payment request.
     */
    public static PaymentRequest parse(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("No QR content");
        }
        String text = raw.trim();
        if (text.length() == 0) {
            throw new IllegalArgumentException("Empty QR code");
        }
        int fragment = text.indexOf('#');
        if (fragment >= 0) {
            text = text.substring(0, fragment);
        }
        int question = text.indexOf('?');
        String path = question < 0 ? text : text.substring(0, question);
        String query = question < 0 ? "" : text.substring(question + 1);

        int colon = path.indexOf(':');
        if (colon >= 0) {
            String scheme = path.substring(0, colon);
            if (!"litedoge".equalsIgnoreCase(scheme) && !"litedogecoin".equalsIgnoreCase(scheme)) {
                throw new IllegalArgumentException("Not a LiteDoge payment request");
            }
            path = path.substring(colon + 1);
            while (path.startsWith("//")) {
                path = path.substring(2);
            }
        }
        path = path.trim();
        if (!Tx.isValidAddress(path)) {
            throw new IllegalArgumentException(
                    "That QR does not contain a valid mainnet LiteDoge address");
        }

        long amount = -1;
        String label = null;
        String message = null;
        if (query.length() > 0) {
            String[] pairs = query.split("&");
            for (String pair : pairs) {
                if (pair.length() == 0) {
                    continue;
                }
                int equals = pair.indexOf('=');
                String key = equals < 0 ? pair : pair.substring(0, equals);
                String value = equals < 0 ? "" : pair.substring(equals + 1);
                key = key.toLowerCase(Locale.US);
                try {
                    key = URLDecoder.decode(key, "UTF-8");
                    value = URLDecoder.decode(value, "UTF-8");
                } catch (UnsupportedEncodingException e) {
                    throw new IllegalArgumentException("Unreadable QR parameters", e);
                }
                if ("amount".equals(key)) {
                    long parsed;
                    try {
                        parsed = Tx.parseAmount(value);
                    } catch (RuntimeException e) {
                        throw new IllegalArgumentException("The QR has an invalid amount");
                    }
                    if (parsed <= 0) {
                        throw new IllegalArgumentException("The QR amount must be greater than zero");
                    }
                    amount = parsed;
                } else if ("label".equals(key)) {
                    label = value;
                } else if ("message".equals(key)) {
                    message = value;
                }
            }
        }
        return new PaymentRequest(path, amount, label, message);
    }

    /** Formats a request; amountSats <= 0 omits the amount. */
    public static String format(String address, long amountSats, String label, String message) {
        if (!Tx.isValidAddress(address)) {
            throw new IllegalArgumentException("Not a LiteDoge address");
        }
        StringBuilder out = new StringBuilder(SCHEME).append(':').append(address);
        boolean first = true;
        if (amountSats > 0) {
            out.append("?amount=").append(amountText(amountSats));
            first = false;
        }
        if (label != null && label.length() > 0) {
            out.append(first ? "?" : "&").append("label=").append(encode(label));
            first = false;
        }
        if (message != null && message.length() > 0) {
            out.append(first ? "?" : "&").append("message=").append(encode(message));
        }
        return out.toString();
    }

    private static String amountText(long sats) {
        String text = Tx.formatAmount(sats);
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && text.charAt(end - 1) == '.') {
            end--;
        }
        return text.substring(0, end);
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
