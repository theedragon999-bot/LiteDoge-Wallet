package info.litedoge.wallet.core;

import java.net.InetAddress;
import java.util.Locale;

/**
 * Decides whether a node host is on the user's own network.
 *
 * <p>The RPC client sends rpcuser/rpcpassword in clear text over plain HTTP, so an endpoint is
 * only acceptable without TLS when it is loopback, link-local, a private IPv4 range, an IPv6
 * unique-local/loopback/link-local address, or a bare LAN name. Prefix matching is deliberately
 * not used: {@code 10.evil.com} and {@code 10.0.0.5.attacker.net} must never pass for 10/8.
 */
public final class RpcHosts {

    private RpcHosts() {
    }

    public static boolean isLocalHost(String host) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase(Locale.US);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        if (h.length() == 0) {
            return false;
        }
        if (h.equals("localhost")) {
            return true;
        }
        int[] v4 = parseIpv4(h);
        if (v4 != null) {
            return v4[0] == 127 || v4[0] == 10
                    || (v4[0] == 192 && v4[1] == 168)
                    || (v4[0] == 172 && v4[1] >= 16 && v4[1] <= 31)
                    || (v4[0] == 169 && v4[1] == 254);
        }
        if (h.indexOf(':') >= 0) {
            // IPv6 literal only: never hand a hostname to the resolver here.
            if (!h.matches("[0-9a-f:.%]+")) {
                return false;
            }
            try {
                InetAddress address = InetAddress.getByName(h);
                if (address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress()) {
                    return true;
                }
                byte[] raw = address.getAddress();
                // fc00::/7 unique local addresses are not covered by isSiteLocalAddress.
                return raw.length == 16 && (raw[0] & 0xFE) == 0xFC;
            } catch (Exception e) {
                return false;
            }
        }
        // A bare hostname such as "node" or "litedoged.local" is a LAN name, not the internet.
        // A dotted public name is never accepted, so "10.evil.com" cannot pretend to be 10/8.
        return h.indexOf('.') < 0 || h.endsWith(".local") || h.endsWith(".lan");
    }

    /** Strict dotted-quad parser; returns null unless the whole string is an IPv4 literal. */
    private static int[] parseIpv4(String text) {
        String[] parts = text.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.length() == 0 || part.length() > 3) {
                return null;
            }
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
            }
            int value = Integer.parseInt(part);
            if (value > 255) {
                return null;
            }
            octets[i] = value;
        }
        return octets;
    }
}