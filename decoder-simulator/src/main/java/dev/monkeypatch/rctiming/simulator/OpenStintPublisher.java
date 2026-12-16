package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;

import java.io.IOException;
import java.util.List;

/**
 * A fake OpenStint decoder: a ZeroMQ PUB socket sending the text messages of the OpenStint protocol to whoever is
 * subscribed. <strong>[SIMULATOR] DEV-ONLY.</strong>
 *
 * <p>Unlike the RC-4 server there is one run of the chosen mode for every subscriber together, as with the real
 * decoder, and anything sent while nobody is subscribed is lost. The clock in each message is milliseconds since this
 * publisher started, standing in for the decoder process, so it starts near zero. Runs the mode on one daemon thread.
 */
final class OpenStintPublisher implements SimulatedDecoder {

    private static final Logger log = LoggerFactory.getLogger(OpenStintPublisher.class);

    /** What a mode sends to: one message at a time, and the time the decoder "started". */
    interface Feed {
        /** Publishes one message. */
        void send(String message);

        /** Epoch milliseconds the decoder process "started"; message clocks count from here. */
        long startMs();
    }

    /** One run of a mode; ends when the thread is interrupted. */
    @FunctionalInterface
    interface Mode {
        void run(Feed feed);
    }

    private final int port;
    private final String name;
    private final Mode mode;
    private volatile ZContext context;
    private volatile Thread thread;

    private OpenStintPublisher(int port, String name, Mode mode) {
        this.port = port;
        this.name = name;
        this.mode = mode;
    }

    /** Synthetic passings for a list of transponders, as {@link GenerativeMode} does for RC-4. */
    static OpenStintPublisher generative(int port, List<String> transponders, long intervalMs, long jitterMs) {
        return new OpenStintPublisher(port, "GENERATIVE",
                feed -> OpenStintModes.generative(feed, transponders, intervalMs, jitterMs));
    }

    /** One loop of a shared {@link TrackSimulation}, as {@link TrackMode} does for RC-4. */
    static OpenStintPublisher trackLoop(int port, TrackSimulation track, int loop, long delayMs) {
        return new OpenStintPublisher(port, loop == 0 ? "TRACK finish loop" : "TRACK split " + loop,
                feed -> OpenStintModes.trackLoop(feed, track, loop, delayMs));
    }

    @Override
    public synchronized void start() throws IOException {
        if (thread != null) throw new IllegalStateException("already started");
        log.info("[SIMULATOR] DEV-ONLY — do not run on production hosts");
        log.info("[SIMULATOR] Starting OpenStint publisher on port {} ({})", port, name);
        context = new ZContext(1);
        ZMQ.Socket socket = context.createSocket(SocketType.PUB);
        try {
            socket.bind("tcp://*:" + port);
        } catch (RuntimeException e) {
            context.close();
            throw new IOException("Cannot bind port " + port + ": " + e.getMessage(), e);
        }
        long startMs = System.currentTimeMillis();
        Feed feed = new Feed() {
            @Override
            public void send(String message) {
                socket.send(message);
            }

            @Override
            public long startMs() {
                return startMs;
            }
        };
        thread = new Thread(() -> {
            try {
                mode.run(feed);
            } catch (RuntimeException e) {
                // Stopping interrupts a send in progress; that is how the run ends, not a fault
                if (!Thread.currentThread().isInterrupted()) log.warn("[SIMULATOR] OpenStint publisher failed: {}", e.getMessage());
            }
        }, "openstint-publisher-" + port);
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public synchronized void stop() {
        Thread t = thread;
        boolean ended = true;
        if (t != null) {
            t.interrupt();
            try {
                t.join(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ended = !t.isAlive();
        }
        // A ZeroMQ socket is not thread-safe, so the context is only closed once the sending thread is done
        if (context != null && ended) {
            context.close();
            context = null;
        } else if (!ended) {
            log.warn("[SIMULATOR] OpenStint publisher thread did not end; leaving its socket open");
        }
        log.info("[SIMULATOR] OpenStint publisher stopped (port {})", port);
    }
}
