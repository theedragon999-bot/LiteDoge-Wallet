package info.litedoge.wallet.core;

import java.math.BigInteger;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Minimal secp256k1 ECDSA for signing LiteDoge transactions.
 *
 * The original wallet uses OpenSSL's secp256k1 curve with deterministic-free nonces;
 * we use RFC 6979 deterministic nonces (same signature format, no RNG dependency) and
 * normalise s to the lower half of the curve order, which every LiteDoge node accepts.
 */
public final class Secp256k1 {

    public static final BigInteger P =
            new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16);
    public static final BigInteger N =
            new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16);
    public static final BigInteger HALF_N = N.shiftRight(1);
    private static final BigInteger SEVEN = BigInteger.valueOf(7);
    private static final BigInteger TWO = BigInteger.valueOf(2);
    private static final BigInteger THREE = BigInteger.valueOf(3);

    private static final BigInteger GX =
            new BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16);
    private static final BigInteger GY =
            new BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16);

    private static final Point G = new Point(GX, GY);
    private static final SecureRandom RANDOM = new SecureRandom();

    private Secp256k1() {
    }

    public static final class Point {
        public final BigInteger x;
        public final BigInteger y;
        public final boolean infinity;

        Point(BigInteger x, BigInteger y) {
            this.x = x;
            this.y = y;
            this.infinity = false;
        }

        Point() {
            this.x = BigInteger.ZERO;
            this.y = BigInteger.ZERO;
            this.infinity = true;
        }
    }

    public static Point add(Point a, Point b) {
        if (a.infinity) {
            return b;
        }
        if (b.infinity) {
            return a;
        }
        BigInteger lambda;
        if (a.x.equals(b.x)) {
            if (!a.y.equals(b.y) || a.y.signum() == 0) {
                return new Point();
            }
            lambda = THREE.multiply(a.x).multiply(a.x)
                    .multiply(TWO.multiply(a.y).modInverse(P)).mod(P);
        } else {
            lambda = b.y.subtract(a.y)
                    .multiply(b.x.subtract(a.x).modInverse(P)).mod(P);
        }
        BigInteger x3 = lambda.multiply(lambda).subtract(a.x).subtract(b.x).mod(P);
        BigInteger y3 = lambda.multiply(a.x.subtract(x3)).subtract(a.y).mod(P);
        return new Point(x3, y3);
    }

    public static Point multiply(Point p, BigInteger k) {
        Point result = new Point();
        Point addend = p;
        BigInteger n = k;
        while (n.signum() > 0) {
            if (n.testBit(0)) {
                result = add(result, addend);
            }
            addend = add(addend, addend);
            n = n.shiftRight(1);
        }
        return result;
    }

    public static Point multiplyG(BigInteger k) {
        return multiply(G, k.mod(N));
    }

    public static boolean isValidPrivateKey(BigInteger d) {
        return d != null && d.signum() > 0 && d.compareTo(N) < 0;
    }

    public static BigInteger newPrivateKey() {
        while (true) {
            byte[] buf = new byte[32];
            RANDOM.nextBytes(buf);
            BigInteger d = new BigInteger(1, buf);
            if (isValidPrivateKey(d)) {
                return d;
            }
        }
    }

    public static byte[] publicKeyCompressed(BigInteger d) {
        Point q = multiplyG(d);
        byte[] out = new byte[33];
        out[0] = (byte) (q.y.testBit(0) ? 0x03 : 0x02);
        copyFixed(q.x, out, 1, 32);
        return out;
    }

    public static byte[] publicKeyUncompressed(BigInteger d) {
        Point q = multiplyG(d);
        byte[] out = new byte[65];
        out[0] = 0x04;
        copyFixed(q.x, out, 1, 32);
        copyFixed(q.y, out, 33, 32);
        return out;
    }

    private static void copyFixed(BigInteger value, byte[] dest, int offset, int length) {
        byte[] raw = value.toByteArray();
        int start = Math.max(0, raw.length - length);
        int len = raw.length - start;
        System.arraycopy(raw, start, dest, offset + (length - len), len);
    }

    /** Signs a 32-byte hash. Returns the DER encoding (without the sighash type byte). */
    public static byte[] sign(byte[] hash32, BigInteger privateKey) {
        BigInteger z = new BigInteger(1, hash32);
        BigInteger k = rfc6979(privateKey, hash32);
        while (true) {
            Point rPoint = multiplyG(k);
            BigInteger r = rPoint.x.mod(N);
            if (r.signum() != 0) {
                BigInteger s = k.modInverse(N).multiply(z.add(r.multiply(privateKey))).mod(N);
                if (s.signum() != 0) {
                    if (s.compareTo(HALF_N) > 0) {
                        s = N.subtract(s);
                    }
                    return derEncode(r, s);
                }
            }
            k = k.add(BigInteger.ONE).mod(N);
        }
    }

    public static boolean verify(byte[] hash32, byte[] der, byte[] publicKey) {
        BigInteger[] rs = derDecode(der);
        if (rs == null) {
            return false;
        }
        Point q = decodePoint(publicKey);
        if (q == null) {
            return false;
        }
        BigInteger z = new BigInteger(1, hash32);
        BigInteger w = rs[1].modInverse(N);
        Point u1 = multiplyG(z.multiply(w).mod(N));
        Point u2 = multiply(q, rs[0].multiply(w).mod(N));
        Point sum = add(u1, u2);
        if (sum.infinity) {
            return false;
        }
        return sum.x.mod(N).equals(rs[0]);
    }

    public static Point decodePoint(byte[] pub) {
        if (pub.length == 65 && pub[0] == 0x04) {
            BigInteger x = new BigInteger(1, java.util.Arrays.copyOfRange(pub, 1, 33));
            BigInteger y = new BigInteger(1, java.util.Arrays.copyOfRange(pub, 33, 65));
            if (!y.multiply(y).mod(P).equals(x.pow(3).add(SEVEN).mod(P))) {
                return null;
            }
            return new Point(x, y);
        }
        if (pub.length == 33 && (pub[0] == 0x02 || pub[0] == 0x03)) {
            BigInteger x = new BigInteger(1, java.util.Arrays.copyOfRange(pub, 1, 33));
            BigInteger alpha = x.pow(3).add(SEVEN).mod(P);
            BigInteger beta = alpha.modPow(P.add(BigInteger.ONE).shiftRight(2), P);
            if (!beta.multiply(beta).mod(P).equals(alpha)) {
                return null;
            }
            boolean odd = pub[0] == 0x03;
            BigInteger y = beta.testBit(0) == odd ? beta : P.subtract(beta);
            return new Point(x, y);
        }
        return null;
    }

    private static byte[] derEncode(BigInteger r, BigInteger s) {
        byte[] rb = r.toByteArray();
        byte[] sb = s.toByteArray();
        byte[] out = new byte[6 + rb.length + sb.length];
        out[0] = 0x30;
        out[1] = (byte) (4 + rb.length + sb.length);
        out[2] = 0x02;
        out[3] = (byte) rb.length;
        System.arraycopy(rb, 0, out, 4, rb.length);
        out[4 + rb.length] = 0x02;
        out[5 + rb.length] = (byte) sb.length;
        System.arraycopy(sb, 0, out, 6 + rb.length, sb.length);
        return out;
    }

    private static BigInteger[] derDecode(byte[] der) {
        try {
            if (der.length < 8 || der[0] != 0x30) {
                return null;
            }
            int idx = 2;
            if (der[idx] != 0x02) {
                return null;
            }
            int rLen = der[idx + 1] & 0xFF;
            BigInteger r = new BigInteger(1, java.util.Arrays.copyOfRange(der, idx + 2, idx + 2 + rLen));
            idx = idx + 2 + rLen;
            if (der[idx] != 0x02) {
                return null;
            }
            int sLen = der[idx + 1] & 0xFF;
            BigInteger s = new BigInteger(1, java.util.Arrays.copyOfRange(der, idx + 2, idx + 2 + sLen));
            return new BigInteger[]{r, s};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** RFC 6979 section 3.2, HMAC-SHA256. */
    private static BigInteger rfc6979(BigInteger privateKey, byte[] hash32) {
        byte[] x = new byte[32];
        copyFixed(privateKey, x, 0, 32);
        byte[] h1 = new byte[32];
        byte[] zBytes = new BigInteger(1, hash32).mod(N).toByteArray();
        int start = Math.max(0, zBytes.length - 32);
        int len = zBytes.length - start;
        System.arraycopy(zBytes, start, h1, 32 - len, len);

        byte[] v = new byte[32];
        java.util.Arrays.fill(v, (byte) 0x01);
        byte[] k = new byte[32];

        k = hmac(k, concat(v, new byte[]{0x00}, x, h1));
        v = hmac(k, v);
        k = hmac(k, concat(v, new byte[]{0x01}, x, h1));
        v = hmac(k, v);
        while (true) {
            v = hmac(k, v);
            BigInteger candidate = new BigInteger(1, v);
            if (candidate.signum() > 0 && candidate.compareTo(N) < 0) {
                return candidate;
            }
            k = hmac(k, concat(v, new byte[]{0x00}));
            v = hmac(k, v);
        }
    }

    private static byte[] concat(byte[]... parts) {
        return Hashes.concat(parts);
    }

    private static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
