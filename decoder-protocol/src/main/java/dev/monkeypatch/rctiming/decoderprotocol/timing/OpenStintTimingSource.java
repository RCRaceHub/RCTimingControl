package dev.monkeypatch.rctiming.decoderprotocol.timing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import dev.monkeypatch.rctiming.decoderprotocol.timing.AmbRc4TimingSource.ConnectionState;

/**
 * Reads an OpenStint decoder: a ZeroMQ SUB socket on the decoder's pub-sub port (5556 by default), one text message
 * per frame, see {@link OpenStintParser}.
 *
 * <p>ZeroMQ connects and reconnects by itself (1 to 8 s), so unlike the RC-4 source there is no backoff of ours; a
 * failed socket is rebuilt, after a growing pause. A socket that has heard nothing for {@value #SILENCE_MS} ms is also
 * replaced by a new one: JeroMQ can end up with a connection that is up but never delivers, and only a new socket
 * cures it (seen about 2 times in 150 under load, with the publisher fine and a second subscriber hearing it at
 * once). This relies on the decoder's status about once a second; passings sent while a socket was deaf are lost, as
 * the publisher keeps no backlog. The link is
 * <b>connected</b> while any message arrived in the last {@value #SILENCE_MS} ms (the decoder sends a status about
 * once a second even with no cars) and <b>reconnecting</b> after that; the callback hears only changes.
 *
 * <p>The decoder's clock restarts at zero when its process restarts, so a message more than {@value #RESTART_DROP_MS} ms
 * below the highest seen means a restart: the anchor is reset and the clock monitor told. A restart that happens while
 * RCTC is not connected, with the new clock already past the old one, cannot be seen. Unlike the RC-4 stream there are no
 * sequence numbers and the publisher keeps no backlog, so a passing missed while the link was down or RCTC was not
 * running cannot be detected.
 *
 * <p>Threading: one receive thread does the reading, parsing and both callbacks; {@link #stop()} may be called from
 * any thread, does not wait, and reports DISCONNECTED itself; after {@code stop()} the source cannot be started again, and a callback
 * that throws is logged without ending the loop. Anyone who answers on the port is trusted: ZeroMQ PUB/SUB has no
 * authentication, so frames over 1 KB are refused by the socket. Passing times are cut as set by {@link #setTimeTruncationMicros}.
 */
public class OpenStintTimingSource implements TimingSource {

    private static final Logger log = LoggerFactory.getLogger(OpenStintTimingSource.class);

    /** How long without any message before the link counts as lost; the decoder's status comes about every second. */
    static final long SILENCE_MS = 5_000;
    private static final int POLL_MS = 500;
    private static final int MAX_FRAME_BYTES = 1024;
    /** How far the decoder's clock must fall back to count as a restart, not a passing stamped before a status. */
    static final long RESTART_DROP_MS = 2_000;

    private final String host;
    private final int port;
    private final Consumer<EpochCorrectedPassing> onPassing;
    private final Consumer<ConnectionState> onStatus;
    private final LongSupplier millis;

    private final OpenStintParser parser = new OpenStintParser();
    private final EpochAnchor epochAnchor = new EpochAnchor();
    private final ClockMonitor clockMonitor = new ClockMonitor();
    /** How many sockets have been read from; a test reads it to see a silent one replaced. */
    private final AtomicInteger socketsOpened = new AtomicInteger();

    private volatile Consumer<DecoderHealth> healthListener = h -> { };
    private volatile Consumer<PassingSignal> signalListener = s -> { };
    private volatile boolean stopped;
    private volatile Thread thread;

    private ConnectionState state;
    /** Highest decoder clock seen this run; receive thread only. */
    private long highestDecoderMs = -1;

    /**
     * @param host      the machine running OpenStint
     * @param port      its ZeroMQ publisher port, 5556 by default
     * @param onPassing called on the receive thread for each passing
     * @param onStatus  called on connection state changes
     */
    public OpenStintTimingSource(String host, int port, Consumer<EpochCorrectedPassing> onPassing,
                                 Consumer<ConnectionState> onStatus) {
        this(host, port, onPassing, onStatus, () -> System.nanoTime() / 1_000_000L);
    }

    /** As above with the clock used to judge silence, for tests. */
    OpenStintTimingSource(String host, int port, Consumer<EpochCorrectedPassing> onPassing,
                          Consumer<ConnectionState> onStatus, LongSupplier millis) {
        this.host = host;
        this.port = port;
        this.onPassing = onPassing;
        this.onStatus = onStatus;
        this.millis = millis;
    }

    /** {@inheritDoc} Called on the receive thread for each status message. */
    @Override
    public void setHealthListener(Consumer<DecoderHealth> listener) {
        healthListener = listener;
    }

    /** {@inheritDoc} Called on the receive thread for each passing, just before it is delivered. */
    @Override
    public void setPassingSignalListener(Consumer<PassingSignal> listener) {
        signalListener = listener;
    }

    /** Who hears when the decoder's clock status changes, see {@link ClockMonitor}. Called on the receive thread. */
    @Override
    public void setClockHealthListener(Consumer<ClockHealth> listener) {
        clockMonitor.setListener(listener);
    }

    /**
     * Sets how coarsely passing times are cut, see {@link EpochAnchor#setTruncationMicros(long)}. Safe from any
     * thread; takes effect from the next passing.
     *
     * @param micros 1000 for whole milliseconds (the default), 10000 for hundredths of a second
     */
    @Override
    public void setTimeTruncationMicros(long micros) {
        epochAnchor.setTruncationMicros(micros);
    }

    /** {@inheritDoc} Starts the receive thread; non-blocking. */
    @Override
    public synchronized void start() {
        if (thread != null || stopped) return;
        log.info("OpenStintTimingSource starting, subscribing to {}:{}", host, port);
        Thread t = new Thread(this::run, "openstint-source");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    /**
     * {@inheritDoc} Asks the receive thread to finish and reports DISCONNECTED; does not wait for it, so it is safe
     * to call while holding a lock the receive thread's callbacks take. The thread closes its socket and ends within
     * about half a second. Idempotent.
     */
    @Override
    public void stop() {
        synchronized (this) {
            if (stopped) return;
            stopped = true;
        }
        log.info("OpenStintTimingSource stopped");
        onStatus.accept(ConnectionState.DISCONNECTED);
    }

    private void run() {
        long retryMs = 1_000;
        while (!stopped) {
            try (ZContext context = new ZContext(1)) {
                ZMQ.Socket socket = context.createSocket(SocketType.SUB);
                socket.setReceiveTimeOut(POLL_MS);
                socket.setLinger(0);
                // A real message is under 100 bytes; anything bigger is junk from an unauthenticated network port
                socket.setMaxMsgSize(MAX_FRAME_BYTES);
                socket.setIPv6(true);
                socket.setReconnectIVL(1_000);
                socket.setReconnectIVLMax(8_000);
                socket.subscribe(new byte[0]);
                socket.connect("tcp://" + (host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host)
                        + ":" + port);
                setState(ConnectionState.RECONNECTING);
                receive(socket);
                retryMs = 1_000;
            } catch (RuntimeException e) {
                // A bad address or a failed socket: say so and try again rather than leave the source dead
                log.error("OpenStint socket failed: {}", e.getMessage());
                setState(ConnectionState.RECONNECTING);
                sleepUnlessStopped(retryMs);
                retryMs = Math.min(retryMs * 2, 16_000);
            }
        }
    }

    /** Reads until stopped, or until the socket has been silent for {@value #SILENCE_MS} ms and should be replaced. */
    private void receive(ZMQ.Socket socket) {
        long lastHeard = -1;
        long opened = millis.getAsLong();
        socketsOpened.incrementAndGet();
        while (!stopped) {
            byte[] frame = socket.recv();
            // A null is the receive timeout (nothing arrived in 500 ms) or the socket closing as we stop; either way the
            // loop's checks below decide what happens next. Rebuilding the socket on it made a slow start look dead.
            long now = millis.getAsLong();
            if (frame != null) {
                Optional<OpenStintMessage> message = parser.parse(new String(frame, StandardCharsets.US_ASCII));
                // Only a message that parsed shows a decoder is there; junk on the port does not
                if (message.isPresent()) {
                    lastHeard = now;
                    setState(ConnectionState.CONNECTED);
                    try {
                        handle(message.get());
                    } catch (RuntimeException e) {
                        log.error("OpenStint message handler failed: {}", e.getMessage(), e);
                    }
                }
            }
            if (lastHeard < 0 || now - lastHeard > SILENCE_MS) {
                setState(ConnectionState.RECONNECTING);
            }
            // Silent since it opened or since the last message. A deaf connection looks just like a decoder that is
            // off, so a new socket is the only way to tell; it is cheap, and ZeroMQ would be retrying anyway.
            if (now - Math.max(lastHeard, opened) > SILENCE_MS) {
                log.debug("OpenStint socket heard nothing for {} ms, opening a new one", SILENCE_MS);
                return;
            }
        }
    }

    /** How many sockets this source has opened so far, for tests. */
    int socketsOpened() {
        return socketsOpened.get();
    }

    /** Sleeps in short slices so a stop is seen quickly. */
    private void sleepUnlessStopped(long ms) {
        long end = System.nanoTime() + ms * 1_000_000L;
        while (!stopped && System.nanoTime() < end) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stopped = true;
            }
        }
    }

    /** Only the receive thread touches {@code state}, so it needs no lock; a stopped source reports nothing more. */
    private void setState(ConnectionState next) {
        if (next != state && !stopped) {
            state = next;
            if (next == ConnectionState.CONNECTED) {
                // Whatever came in a burst while we were away is not a fault in the clock
                clockMonitor.reset();
            }
            onStatus.accept(next);
        }
    }

    private void handle(OpenStintMessage m) {
        // A passing is stamped with the moment of the crossing and a status with the moment it was sent, so they can
        // arrive a little out of order; only a drop of more than RESTART_DROP_MS means the decoder started again
        if (highestDecoderMs >= 0 && m.timestampMs() < highestDecoderMs - RESTART_DROP_MS) {
            log.warn("OpenStint decoder restarted (its clock went back) - anchoring again");
            epochAnchor.reset();
            clockMonitor.restarted();
            highestDecoderMs = -1;
        }
        highestDecoderMs = Math.max(highestDecoderMs, m.timestampMs());
        if (m instanceof OpenStintMessage.Status s) {
            optional(() -> healthListener.accept(new DecoderHealth(s.noiseDbfs(), s.dcOffset(), s.framesReceived(),
                    s.framesProcessed(), s.jitterP95Ms())));
        }
        if (m instanceof OpenStintMessage.Passing p) {
            long decoderMicros = p.timestampMs() * 1000L;
            clockMonitor.observeNow(decoderMicros);
            long rtcMicros = epochAnchor.toRtcTimeMicrosExact(decoderMicros);
            // No sequence numbers and no decoder id on this stream; signal strength is a separate reading
            onPassing.accept(new EpochCorrectedPassing(p.transponderId(), rtcMicros, 0, 0, 0,
                    (int) Math.min(p.hitCount(), Integer.MAX_VALUE)));
            // After the passing, so a display feed that fails can never cost a lap
            optional(() -> signalListener.accept(new PassingSignal(p.transponderId(), p.rssiDb(), p.merDb(),
                    p.hitCount(), p.passDurationUs())));
        }
    }

    /** Runs a reading's listener; one that fails is logged and ignored, as timing does not depend on it. */
    private static void optional(Runnable listener) {
        try {
            listener.run();
        } catch (RuntimeException e) {
            log.warn("OpenStint reading listener failed: {}", e.getMessage());
        }
    }
}
