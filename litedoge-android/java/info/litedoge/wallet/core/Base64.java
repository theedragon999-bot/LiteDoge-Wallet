package info.litedoge.wallet.core;

import java.nio.charset.Charset;

/** Minimal Base64 (android.util.Base64 is not available in the JVM self-test). */
public final class Base64 {

    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private Base64() {
    }

    public static String encode(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length + 2) / 3 * 4);
        int i = 0;
        while (i + 2 < data.length) {
            int n = ((data[i] & 0xFF) << 16) | ((data[i + 1] & 0xFF) << 8) | (data[i + 2] & 0xFF);
            sb.append(ALPHABET[(n >>> 18) & 0x3F]);
            sb.append(ALPHABET[(n >>> 12) & 0x3F]);
            sb.append(ALPHABET[(n >>> 6) & 0x3F]);
            sb.append(ALPHABET[n & 0x3F]);
            i += 3;
        }
        int remaining = data.length - i;
        if (remaining == 1) {
            int n = (data[i] & 0xFF) << 16;
            sb.append(ALPHABET[(n >>> 18) & 0x3F]);
            sb.append(ALPHABET[(n >>> 12) & 0x3F]);
            sb.append("==");
        } else if (remaining == 2) {
            int n = ((data[i] & 0xFF) << 16) | ((data[i + 1] & 0xFF) << 8);
            sb.append(ALPHABET[(n >>> 18) & 0x3F]);
            sb.append(ALPHABET[(n >>> 12) & 0x3F]);
            sb.append(ALPHABET[(n >>> 6) & 0x3F]);
            sb.append('=');
        }
        return sb.toString();
    }

    public static String encode(String text) {
        return encode(text.getBytes(Charset.forName("UTF-8")));
    }
}
