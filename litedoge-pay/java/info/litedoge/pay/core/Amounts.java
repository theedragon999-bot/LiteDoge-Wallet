package info.litedoge.pay.core;

import java.math.BigInteger;

/** Exact LDOGE amounts, copied in spirit from the wallet's Tx.parseAmount/formatAmount. */
public final class Amounts {

    public static final long COIN = 100000000L;

    private Amounts() {
    }

    public static String format(long satoshi) {
        boolean negative = satoshi < 0;
        long abs = Math.abs(satoshi);
        long whole = abs / COIN;
        long frac = abs % COIN;
        String s = whole + "." + pad(frac, 8);
        // Drop trailing zeros so a receipt reads "10" rather than "10.00000000".
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        s = s.substring(0, end);
        return negative ? "-" + s : s;
    }

    /** Parses "12.5" into satoshis without floating point rounding. */
    public static long parse(String text) {
        String s = text == null ? "" : text.trim();
        if (s.length() == 0) {
            throw new NumberFormatException("Enter an amount");
        }
        if (s.startsWith("+")) {
            s = s.substring(1);
        }
        boolean negative = s.startsWith("-");
        if (negative) {
            s = s.substring(1);
        }
        int dot = s.indexOf('.');
        String wholePart = dot < 0 ? s : s.substring(0, dot);
        String fracPart = dot < 0 ? "" : s.substring(dot + 1);
        if (fracPart.length() > 8) {
            throw new NumberFormatException("At most 8 decimal places");
        }
        while (fracPart.length() < 8) {
            fracPart = fracPart + "0";
        }
        if (wholePart.length() == 0) {
            wholePart = "0";
        }
        if (!wholePart.matches("[0-9]+") || !fracPart.matches("[0-9]+")) {
            throw new NumberFormatException("Not a number");
        }
        BigInteger value = new BigInteger(wholePart + fracPart);
        if (value.bitLength() > 63) {
            throw new NumberFormatException("Amount out of range");
        }
        long result = value.longValue();
        return negative ? -result : result;
    }

    private static String pad(long value, int digits) {
        String s = Long.toString(value);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < digits; i++) {
            sb.append('0');
        }
        sb.append(s);
        return sb.toString();
    }
}
