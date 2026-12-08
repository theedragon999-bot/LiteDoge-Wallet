package info.litedoge.wallet.core;

import java.math.BigInteger;
import java.util.Arrays;

/**
 * Base58Check as used by LiteDoge: payload with a 4-byte double-SHA256 checksum,
 * encoded with the Bitcoin alphabet.
 */
public final class Base58 {

    public static final int ADDRESS_VERSION = 90;   // 0x5A  -> mainnet P2PKH, "d..." addresses
    public static final int SCRIPT_VERSION = 8;     // 0x08  -> P2SH
    public static final int WIF_VERSION = 171;      // 0xAB  -> private keys

    private static final String ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final char[] ALPHABET_CHARS = ALPHABET.toCharArray();
    private static final int[] INDEXES = new int[128];

    static {
        Arrays.fill(INDEXES, -1);
        for (int i = 0; i < ALPHABET_CHARS.length; i++) {
            INDEXES[ALPHABET_CHARS[i]] = i;
        }
    }

    private Base58() {
    }

    public static String encode(byte[] input) {
        if (input.length == 0) {
            return "";
        }
        int zeros = 0;
        while (zeros < input.length && input[zeros] == 0) {
            zeros++;
        }
        byte[] in = Arrays.copyOf(input, input.length);
        char[] encoded = new char[in.length * 2];
        int outputStart = encoded.length;
        for (int inputStart = zeros; inputStart < in.length; ) {
            encoded[--outputStart] = ALPHABET_CHARS[divmod(in, inputStart, 256, 58)];
            if (in[inputStart] == 0) {
                inputStart++;
            }
        }
        while (outputStart < encoded.length && encoded[outputStart] == ALPHABET_CHARS[0]) {
            outputStart++;
        }
        while (--zeros >= 0) {
            encoded[--outputStart] = ALPHABET_CHARS[0];
        }
        return new String(encoded, outputStart, encoded.length - outputStart);
    }

    private static int divmod(byte[] number, int firstDigit, int base, int divisor) {
        int remainder = 0;
        for (int i = firstDigit; i < number.length; i++) {
            int digit = number[i] & 0xFF;
            int temp = remainder * base + digit;
            number[i] = (byte) (temp / divisor);
            remainder = temp % divisor;
        }
        return remainder;
    }

    public static byte[] decode(String input) {
        if (input.length() == 0) {
            return new byte[0];
        }
        byte[] input58 = new byte[input.length()];
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            int digit = c < 128 ? INDEXES[c] : -1;
            if (digit < 0) {
                throw new IllegalArgumentException("Invalid base58 character '" + c + "'");
            }
            input58[i] = (byte) digit;
        }
        int zeros = 0;
        while (zeros < input58.length && input58[zeros] == 0) {
            zeros++;
        }
        byte[] decoded = new byte[input.length()];
        int outputStart = decoded.length;
        for (int inputStart = zeros; inputStart < input58.length; ) {
            decoded[--outputStart] = (byte) divmod(input58, inputStart, 58, 256);
            if (input58[inputStart] == 0) {
                inputStart++;
            }
        }
        while (outputStart < decoded.length && decoded[outputStart] == 0) {
            outputStart++;
        }
        byte[] result = Arrays.copyOfRange(decoded, outputStart - zeros, decoded.length);
        return result;
    }

    public static String encodeChecked(int version, byte[] payload) {
        byte[] body = Hashes.concat(new byte[]{(byte) version}, payload);
        byte[] checksum = Arrays.copyOf(Hashes.sha256d(body), 4);
        return encode(Hashes.concat(body, checksum));
    }

    /** Returns {version, payload} or throws if the checksum is wrong. */
    public static byte[] decodeChecked(String input) {
        byte[] decoded = decode(input);
        if (decoded.length < 5) {
            throw new IllegalArgumentException("Base58Check payload too short");
        }
        byte[] body = Arrays.copyOf(decoded, decoded.length - 4);
        byte[] checksum = Arrays.copyOfRange(decoded, decoded.length - 4, decoded.length);
        byte[] expected = Arrays.copyOf(Hashes.sha256d(body), 4);
        if (!Hashes.constantTimeEquals(checksum, expected)) {
            throw new IllegalArgumentException("Bad Base58Check checksum");
        }
        return body;
    }

    public static byte[] decodeToBigIntegerBytes(String input) {
        return new BigInteger(1, decode(input)).toByteArray();
    }
}
