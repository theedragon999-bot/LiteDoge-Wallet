package info.litedoge.wallet.arcade;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import info.litedoge.wallet.net.Mqtt;

/**
 * A relay connection that tries more than one public broker.
 *
 * <p>Public MQTT brokers are free and unowned by this project, so any one of them can be down,
 * rate-limited or blocked by a network. This class dials the brokers in order until one answers,
 * then reports which one it is on. Only a broker that never came up is skipped: if a session had
 * been working and then dropped, that is a real disconnect and it is reported as one, because
 * silently hopping brokers there would hide a game being lost.
 *
 * <p>Topics registered with {@link #subscribe} are subscribed on every attempt, so a caller sets
 * them up once before {@link #start}.
 */
public final class RelayLink {

    public interface Handler {
        /** Dialling {@code label}, attempt {@code attempt} of {@code total}. */
        void onTrying(String label, int attempt, int total);

        /** Connected: {@link RelayLink#label()} names the broker. */
        void onUp(RelayLink link);

        void onMessage(String topic, String payload);

        /** A working connection ended. */
        void onDown(String reason);

        /** Every broker refused or timed out; {@code reason} is from the last one. */
        void onExhausted(String reason);
    }

    private final Handler handler;
    private final Hub.Broker[] brokers;
    private final List<String> topics = new ArrayList<String>();

    private volatile Mqtt mqtt;
    private volatile Hub.Broker live;
    private volatile boolean stopped;
    private volatile int attempt;

    public RelayLink(Handler handler, Hub.Broker[] brokers) {
        this.handler = handler;
        this.brokers = brokers == null || brokers.length == 0 ? Hub.PUBLIC_RELAYS : brokers;
    }

    /** Registers a topic now and on every later connection. */
    public void subscribe(String topic) {
        if (topic == null || topic.length() == 0) {
            return;
        }
        synchronized (topics) {
            if (!topics.contains(topic)) {
                topics.add(topic);
            }
        }
        Mqtt client = mqtt;
        if (client != null && client.isConnected()) {
            client.subscribe(topic);
        }
    }

    public void publish(String topic, String payload, boolean retain) {
        Mqtt client = mqtt;
        if (client != null && client.isConnected()) {
            client.publish(topic, payload, retain);
        }
    }

    public boolean isConnected() {
        Mqtt client = mqtt;
        return client != null && client.isConnected();
    }

    /** The broker currently carrying the session, or "" while still dialling. */
    public String label() {
        Hub.Broker broker = live;
        return broker == null ? "" : broker.label();
    }

    /** Which attempt is in flight, 1-based. */
    public int attempt() {
        return attempt;
    }

    public int brokers() {
        return brokers.length;
    }

    public void start() {
        Thread thread = new Thread(new Runnable() {
            public void run() {
                dial();
            }
        }, "litedoge-relay");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        stopped = true;
        Mqtt client = mqtt;
        mqtt = null;
        live = null;
        if (client != null) {
            client.stop();
        }
    }

    // ------------------------------------------------------------ dialling

    private void dial() {
        String last = "no answer";
        for (int i = 0; i < brokers.length; i++) {
            if (stopped) {
                return;
            }
            final Hub.Broker broker = brokers[i];
            final int number = i + 1;
            attempt = number;
            handler.onTrying(broker.label(), number, brokers.length);

            final CountDownLatch ended = new CountDownLatch(1);
            final String[] reason = new String[]{""};
            final boolean[] up = new boolean[]{false};
            Mqtt client = new Mqtt(Mqtt.newClientId(), new Mqtt.Listener() {
                public void onConnected() {
                    up[0] = true;
                    live = broker;
                    handler.onUp(RelayLink.this);
                }

                public void onMessage(String topic, String payload) {
                    handler.onMessage(topic, payload);
                }

                public void onStopped(String why) {
                    reason[0] = why == null || why.length() == 0 ? "relay closed" : why;
                    ended.countDown();
                }
            });
            mqtt = client;
            synchronized (topics) {
                for (int k = 0; k < topics.size(); k++) {
                    client.subscribe(topics.get(k));
                }
            }
            client.start(broker.host, broker.port, Hub.tls(broker.port));

            // Mqtt reports a dead connection by counting this latch down; a live session keeps us
            // here, which is exactly where this thread should be while the relay carries a game.
            while (!stopped && ended.getCount() > 0) {
                try {
                    ended.await(250, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    return;
                }
            }
            Mqtt done = mqtt;
            mqtt = null;
            live = null;
            if (done != null) {
                done.stop();
            }
            if (stopped) {
                return;
            }
            if (up[0]) {
                handler.onDown(reason[0]);
                return;
            }
            last = reason[0];
        }
        if (!stopped) {
            handler.onExhausted(last);
        }
    }
}
