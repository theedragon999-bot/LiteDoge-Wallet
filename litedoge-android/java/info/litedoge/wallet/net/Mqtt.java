package info.litedoge.wallet.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A very small MQTT 3.1.1 client: connect, subscribe, publish, ping.
 *
 * <p>The arcade needs a meeting point that exists everywhere, and a public MQTT broker is that
 * meeting point without anyone running a server for this app. Only QoS 0 is used, so there is no
 * message bookkeeping to get wrong; a lost message is re-sent by the layer above (lobby adverts
 * repeat, board snapshots are republished, moves are only ever confirmed when the other side's
 * board accepts them).
 *
 * <p>Everything runs on one background thread. Callers may {@link #publish} from any thread.
 */
public final class Mqtt {

    public interface Listener {
        void onConnected();

        void onMessage(String topic, String payload);

        /** Called once when the connection ends, with a short reason for the screen. */
        void onStopped(String reason);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int CONNECT_TIMEOUT = 12000;
    private static final int KEEPALIVE_SECONDS = 45;
    private static final int PING_EVERY = 20000;
    /** A relay message bigger than this is not ours; drop it instead of buffering it. */
    private static final int MAX_PAYLOAD = 120000;
    private static final int MAX_REMAINING = 1 << 20;

    private final String clientId;
    private final Listener listener;
    private final Object writeLock = new Object();
    private final List<String> topics = new ArrayList<String>();

    private volatile boolean stopped;
    private volatile boolean connected;
    private volatile Socket socket;
    private InputStream in;
    private OutputStream out;
    private Thread reader;
    private Thread pinger;

    public Mqtt(String clientId, Listener listener) {
        this.clientId = clientId == null || clientId.length() == 0 ? newClientId() : clientId;
        this.listener = listener;
    }

    /** "ldg-" plus ten hex characters: unique enough for a public broker's clean-session map. */
    public static String newClientId() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder("ldg-");
        for (int i = 0; i < 5; i++) {
            sb.append(String.format(Locale.US, "%02x", random.nextInt(256)));
        }
        return sb.toString();
    }

    public boolean isConnected() {
        return connected && !stopped;
    }

    public String clientId() {
        return clientId;
    }

    /** Opens the connection and subscribes to everything asked for so far. */
    public void start(final String host, final int port, final boolean tls) {
        stopped = false;
        reader = new Thread(new Runnable() {
            public void run() {
                runConnection(host, port, tls);
            }
        }, "litedoge-mqtt");
        reader.setDaemon(true);
        reader.start();
    }

    /** Subscribes now, or on connect if the socket is not up yet. */
    public void subscribe(String topic) {
        if (topic == null || topic.length() == 0) {
            return;
        }
        synchronized (topics) {
            if (!topics.contains(topic)) {
                topics.add(topic);
            }
        }
        if (isConnected()) {
            try {
                synchronized (writeLock) {
                    writeSubscribe(topic);
                }
            } catch (IOException ignored) {
                // the reader will notice the dead socket and stop the connection
            }
        }
    }

    public void publish(String topic, String payload, boolean retain) {
        if (topic == null || payload == null || payload.length() > MAX_PAYLOAD) {
            return;
        }
        if (!isConnected()) {
            return;
        }
        try {
            synchronized (writeLock) {
                writePublish(topic, payload, retain);
            }
        } catch (IOException ignored) {
            // the reader will notice the dead socket and stop the connection
        }
    }

    public void stop() {
        stopped = true;
        connected = false;
        closeQuietly(socket);
        socket = null;
    }

    // ------------------------------------------------------------ connection

    private void runConnection(String host, int port, boolean tls) {
        String reason = "closed";
        try {
            Socket raw = new Socket();
            raw.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
            raw.setSoTimeout(CONNECT_TIMEOUT);
            raw.setTcpNoDelay(true);
            Socket live = raw;
            if (tls) {
                SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket ssl = (SSLSocket) factory.createSocket(raw, host, port, true);
                SSLParameters parameters = ssl.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(parameters);
                ssl.setSoTimeout(CONNECT_TIMEOUT);
                ssl.startHandshake();
                live = ssl;
            }
            socket = live;
            in = new BufferedInputStream(live.getInputStream(), 8192);
            out = live.getOutputStream();

            synchronized (writeLock) {
                writeConnect();
            }
            int code = readConnAck();
            if (code != 0) {
                throw new IOException("relay refused the session (code " + code + ")");
            }
            synchronized (topics) {
                for (int i = 0; i < topics.size(); i++) {
                    writeSubscribe(topics.get(i));
                }
            }
            connected = true;
            live.setSoTimeout(0);
            startPinger();
            listener.onConnected();
            pump();
        } catch (IOException e) {
            reason = describe(e);
        } catch (RuntimeException e) {
            reason = describe(e);
        } finally {
            connected = false;
            closeQuietly(socket);
            socket = null;
            if (!stopped) {
                listener.onStopped(reason);
            }
        }
    }

    private void startPinger() {
        pinger = new Thread(new Runnable() {
            public void run() {
                while (!stopped && connected) {
                    try {
                        Thread.sleep(PING_EVERY);
                    } catch (InterruptedException ignored) {
                        return;
                    }
                    if (stopped || !connected) {
                        return;
                    }
                    try {
                        synchronized (writeLock) {
                            out.write(new byte[]{(byte) 0xC0, 0x00});
                            out.flush();
                        }
                    } catch (IOException e) {
                        stop();
                    }
                }
            }
        }, "litedoge-mqtt-ping");
        pinger.setDaemon(true);
        pinger.start();
    }

    private void pump() throws IOException {
        while (!stopped) {
            int header = in.read();
            if (header < 0) {
                throw new IOException("relay closed the connection");
            }
            int remaining = readRemaining();
            byte[] body = new byte[remaining];
            readFully(body);
            int type = (header >> 4) & 0x0F;
            if (type == 3) {
                handlePublish(header, body);
            }
            // SUBACK (9), PUBACK (4) and PINGRESP (13) need no work at QoS 0.
        }
    }

    private void handlePublish(int header, byte[] body) {
        if (body.length < 2) {
            return;
        }
        int qos = (header >> 1) & 0x03;
        int length = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
        if (length <= 0 || length + 2 > body.length) {
            return;
        }
        String topic = new String(body, 2, length, UTF8);
        int pos = 2 + length;
        if (qos > 0) {
            pos += 2;   // packet identifier; we never ask for QoS 1, but do not mis-read it
        }
        if (pos > body.length) {
            return;
        }
        int payloadLength = body.length - pos;
        if (payloadLength <= 0 || payloadLength > MAX_PAYLOAD) {
            return;
        }
        listener.onMessage(topic, new String(body, pos, payloadLength, UTF8));
    }

    // ------------------------------------------------------------ packets

    private void writeConnect() throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeString(body, "MQTT");
        body.write(0x04);                 // protocol level 3.1.1
        body.write(0x02);                 // clean session
        body.write((KEEPALIVE_SECONDS >> 8) & 0xFF);
        body.write(KEEPALIVE_SECONDS & 0xFF);
        writeString(body, clientId);
        writeFrame(0x10, body.toByteArray());
    }

    private void writeSubscribe(String topic) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0x00);
        body.write(0x01);                 // packet identifier
        writeString(body, topic);
        body.write(0x00);                 // requested QoS 0
        writeFrame(0x82, body.toByteArray());
    }

    private void writePublish(String topic, String payload, boolean retain) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeString(body, topic);
        byte[] bytes = payload.getBytes(UTF8);
        body.write(bytes, 0, bytes.length);
        writeFrame(0x30 | (retain ? 0x01 : 0x00), body.toByteArray());
    }

    private int readConnAck() throws IOException {
        int header = in.read();
        if (header < 0) {
            throw new IOException("relay closed the connection");
        }
        if (((header >> 4) & 0x0F) != 2) {
            throw new IOException("relay did not answer with a session acknowledgement");
        }
        int remaining = readRemaining();
        byte[] body = new byte[remaining];
        readFully(body);
        if (body.length < 2) {
            throw new IOException("relay sent a short session acknowledgement");
        }
        return body[1] & 0xFF;
    }

    private void writeFrame(int first, byte[] body) throws IOException {
        byte[] length = remainingLength(body.length);
        out.write(first);
        out.write(length, 0, length.length);
        out.write(body, 0, body.length);
        out.flush();
    }

    private int readRemaining() throws IOException {
        int value = 0;
        int multiplier = 1;
        for (int i = 0; i < 4; i++) {
            int digit = in.read();
            if (digit < 0) {
                throw new IOException("relay closed the connection");
            }
            value += (digit & 0x7F) * multiplier;
            if ((digit & 0x80) == 0) {
                if (value > MAX_REMAINING) {
                    throw new IOException("relay sent an oversized message");
                }
                return value;
            }
            multiplier *= 128;
        }
        throw new IOException("relay sent a malformed length");
    }

    private void readFully(byte[] target) throws IOException {
        int read = 0;
        while (read < target.length) {
            int n = in.read(target, read, target.length - read);
            if (n < 0) {
                throw new IOException("relay closed the connection");
            }
            read += n;
        }
    }

    private static byte[] remainingLength(int length) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(4);
        int value = length;
        do {
            int digit = value % 128;
            value = value / 128;
            if (value > 0) {
                digit = digit | 0x80;
            }
            out.write(digit);
        } while (value > 0);
        return out.toByteArray();
    }

    private static void writeString(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(UTF8);
        out.write((bytes.length >> 8) & 0xFF);
        out.write(bytes.length & 0xFF);
        out.write(bytes, 0, bytes.length);
    }

    // ------------------------------------------------------------ plumbing

    private static String describe(Exception e) {
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            return e.getClass().getSimpleName();
        }
        return message;
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // the connection is already going away
        }
    }
}
