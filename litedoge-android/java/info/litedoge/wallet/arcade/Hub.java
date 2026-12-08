package info.litedoge.wallet.arcade;

/**
 * Where the arcade meets the world.
 *
 * <p>The arcade has no server. Two phones on the same Wi-Fi meet with {@link BoardLink} or
 * {@link info.litedoge.wallet.chess.TableLink}; two phones on opposite sides of the planet meet
 * through a public MQTT broker, using the topics named here. The broker is only a post office:
 * every advert, move, result and board entry still carries its own signature, so a hostile or
 * nosy relay can drop or reorder messages but cannot forge them.
 *
 * <p>A public broker is best effort, so the app carries a short list of well-known ones and walks
 * down it when one will not answer ({@link RelayLink}). The screen says which one it landed on.
 * A broker the owner typed in is used on its own, because that is what they asked for.
 *
 * <p>This class is plain Java so the self-test can exercise the topic layout on a desktop JVM.
 */
public final class Hub {

    /** Versioned on purpose: an old app must not misread a new frame. */
    public static final String PREFIX = "litedoge/arcade/v2";

    /** Default relay host and port, kept for the settings dialog's placeholder. */
    public static final String DEFAULT_HOST = "broker.hivemq.com";
    public static final int DEFAULT_PORT = 8883;

    private static final String BOARD_PREFIX = PREFIX + "/board/";
    private static final String MATCH_PREFIX = PREFIX + "/match/";

    private Hub() {
    }

    /** One broker to dial: host plus the TLS port it listens on. */
    public static final class Broker {
        public final String host;
        public final int port;

        public Broker(String host, int port) {
            this.host = host;
            this.port = port;
        }

        public String label() {
            return host + ":" + port;
        }

        public boolean is(String otherHost, int otherPort) {
            return port == otherPort && host.equalsIgnoreCase(otherHost);
        }
    }

    /**
     * Public MQTT brokers that accept anonymous connections on 8883 with TLS. All of them are
     * community test relays: none is run by this project, and any of them may be busy or down,
     * which is exactly why there is more than one.
     */
    public static final Broker[] PUBLIC_RELAYS = {
            new Broker("broker.hivemq.com", 8883),
            new Broker("test.mosquitto.org", 8883),
            new Broker("broker.emqx.io", 8883),
            new Broker("mqtt.eclipseprojects.io", 8883),
    };

    /**
     * The brokers to try for a requested host and port.
     *
     * <p>A host that is one of {@link #PUBLIC_RELAYS} gets the whole list starting at that broker:
     * the owner picked a public relay, so falling back to its neighbours is what they want. Any
     * other host is somebody's own broker and is tried alone.
     */
    public static Broker[] plan(String host, int port) {
        String wanted = host == null ? "" : host.trim();
        for (int i = 0; i < PUBLIC_RELAYS.length; i++) {
            if (!PUBLIC_RELAYS[i].is(wanted, port)) {
                continue;
            }
            Broker[] rotated = new Broker[PUBLIC_RELAYS.length];
            for (int k = 0; k < rotated.length; k++) {
                rotated[k] = PUBLIC_RELAYS[(i + k) % PUBLIC_RELAYS.length];
            }
            return rotated;
        }
        return new Broker[]{new Broker(wanted.length() == 0 ? DEFAULT_HOST : wanted,
                port < 1 || port > 65535 ? DEFAULT_PORT : port)};
    }

    /** Looking-for-a-game adverts, one topic per game. */
    public static String lobby(String game) {
        return PREFIX + "/lobby/" + safe(game, "CHESS");
    }

    /** One match: the room code is the host's, and both sides watch this topic. */
    public static String pair(String room) {
        return PREFIX + "/pair/" + safe(room, "00000000");
    }

    /** One address's published board snapshot, kept by the broker so late joiners get it. */
    public static String board(String address) {
        return PREFIX + "/board/" + safe(address, "none");
    }

    /** Every board snapshot: {@code +} is MQTT's single-level wildcard. */
    public static final String BOARD_ALL = BOARD_PREFIX + "+";

    /**
     * The dual-signed record of one finished game, kept retained so a phone that syncs later can
     * still see it. Ratings are computed from these records and nothing else.
     */
    public static String match(String room) {
        return MATCH_PREFIX + safe(room, "none");
    }

    /** Every published match record. */
    public static final String MATCH_ALL = MATCH_PREFIX + "+";

    /** True when the topic is a board snapshot or a match record. */
    public static boolean isBoard(String topic) {
        return topic != null && topic.startsWith(BOARD_PREFIX);
    }

    public static boolean isMatch(String topic) {
        return topic != null && topic.startsWith(MATCH_PREFIX);
    }

    /** TLS on the usual ports; a private broker on a plain port is spoken to plainly. */
    public static boolean tls(int port) {
        return port == 8883 || port == 8884 || port == 8885 || port == 443;
    }

    private static String safe(String text, String fallback) {
        if (text == null) {
            return fallback;
        }
        String trimmed = text.trim();
        if (trimmed.length() == 0 || trimmed.length() > 64) {
            return fallback;
        }
        // Topic characters that would change the meaning of the topic itself.
        if (trimmed.indexOf('+') >= 0 || trimmed.indexOf('#') >= 0 || trimmed.indexOf('/') >= 0) {
            return fallback;
        }
        return trimmed;
    }
}
