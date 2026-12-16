package dev.monkeypatch.rctiming.decoderprotocol.timing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;
import org.zeromq.ZMQException;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import dev.monkeypatch.rctiming.decoderprotocol.timing.AmbRc4TimingSource.ConnectionState;

/**
 * Reads an OpenStint decoder: a ZeroMQ SUB socket on the decoder's pub-sub port (5556 by default), one text message
 * per frame, see {@link OpenStintParser}.
 *
 * <p>ZeroMQ connects and reconnects by itself, so unlike the RC-4 source there is no backoff here. The link is
 * <b>connected</b> while any message arrived in the last {@value #SILENCE_MS} ms (the decoder sends a status about
 * once a second even with no cars) and <b>reconnecting</b> after that; the callback hears only changes.
 *
 * <p>The decoder's clock restarts at zero when its process restarts, so a message whose timestamp is lower than the
 * one before it means a restart: the anchor is reset and the clock monitor told. Unlike the RC-4 stream there are no
 * sequence numbers and the publisher keeps no backlog, so a passing missed while the link was down or RCTC was not
 * running cannot be detected.
 *
 * <p>Threading: one receive thread does the reading, parsing and both callbacks; {@link #stop()} may be called from
 * any thread and reports DISCONNECTED itself. Passing times are cut as set by {@link #setTimeTruncationMicros}.
 */
public class OpenStintTimingSource implements TimingSource {

    private static final Logger log = LoggerFactory.getLogger(OpenStintTimingSource.class);

    /** How long without any message before the link counts as lost; the decoder's status comes about every second. */
    static final long SILENCE_MS = 5_000;
    private static final int POLL_MS = 500;

    private final String host;
    private final int port;
    private final Consumer<EpochCorrectedPassing> onPassing;
    private final Consumer<ConnectionState> onStatus;
    private final LongSupplier millis;

    private final OpenStintParser parser = new OpenStintParser();
    private final EpochAnchor epochAnchor = new EpochAnchor();
    private final ClockMonitor clockMonitor = new ClockMonitor();

    private volatile boolean stopped;
    private volatile Thread thread;
    private ConnectionState state;
    private long lastDecoderMs = -1;

    /**
     * @param host      the machine running OpenStint
     * @param port      its ZeroMQ publisher port, 5556 by default
     * @param onPassing called on the receive thread for each passing
     * @param onStatus  called on connection state changes
     */
    public OpenStintTimingSource(String host, int port, Consumer<EpochCorrectedPassing> onPassing,
                                 Consumer<ConnectionState> onStatus) {
        this(host, port, onPassing, onStatus, System::currentTimeMillis);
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

    /** Who hears when the decoder's clock status changes, see {@link ClockMonitor}. Called on the receive thread. */
    public void setClockHealthListener(Consumer<ClockHealth> listener) {
        clockMonitor.setListener(listener);
    }

    /**
     * Sets how coarsely passing times are cut, see {@link EpochAnchor#setTruncationMicros(long)}. Safe from any
     * thread; takes effect from the next passing.
     *
     * @param micros 1000 for whole milliseconds (the default), 10000 for hundredths of a second
     */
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

    /** {@inheritDoc} Stops the receive thread and closes the socket; reports DISCONNECTED. Idempotent. */
    @Override
    public void stop() {
        Thread t;
        synchronized (this) {
            if (stopped) return;
            stopped = true;
            t = thread;
        }
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("OpenStintTimingSource stopped");
        onStatus.accept(ConnectionState.DISCONNECTED);
    }

    private void run() {
        try (ZContext context = new ZContext(1)) {
            ZMQ.Socket socket = context.createSocket(SocketType.SUB);
            socket.setReceiveTimeOut(POLL_MS);
            socket.setLinger(0);
            socket.subscribe(new byte[0]);
            socket.connect("tcp://" + host + ":" + port);
            setState(ConnectionState.RECONNECTING);
            long lastHeard = 0;
            while (!stopped) {
                byte[] frame;
                try {
                    frame = socket.recv();
                } catch (ZMQException e) {
                    if (!stopped) log.warn("OpenStint socket error: {}", e.getMessage());
                    break;
                }
                long now = millis.getAsLong();
                if (frame != null) {
                    lastHeard = now;
                    setState(ConnectionState.CONNECTED);
                    handle(new String(frame, StandardCharsets.US_ASCII));
                } else if (lastHeard == 0 || now - lastHeard > SILENCE_MS) {
                    setState(ConnectionState.RECONNECTING);
                }
            }
        } catch (RuntimeException e) {
            log.error("OpenStint receive thread failed: {}", e.getMessage(), e);
        }
    }

    private void setState(ConnectionState next) {
        if (next != state) {
            state = next;
            if (next == ConnectionState.CONNECTED) {
                // Whatever came in a burst while we were away is not a fault in the clock
                clockMonitor.reset();
            }
            onStatus.accept(next);
        }
    }

    private void handle(String text) {
        parser.parse(text).ifPresent(m -> {
            if (lastDecoderMs >= 0 && m.timestampMs() < lastDecoderMs) {
                log.warn("OpenStint decoder restarted (its clock went back) - anchoring again");
                epochAnchor.reset();
                clockMonitor.restarted();
            }
            lastDecoderMs = m.timestampMs();
            if (m instanceof OpenStintMessage.Passing p) {
                long decoderMicros = p.timestampMs() * 1000L;
                clockMonitor.observeNow(decoderMicros);
                long rtcMicros = epochAnchor.toRtcTimeMicrosExact(decoderMicros);
                // No sequence numbers and no decoder id on this stream; signal strength comes with the health
                // reading in a later change
                onPassing.accept(new EpochCorrectedPassing(p.transponderId(), rtcMicros, 0, 0, 0,
                        (int) Math.min(p.hitCount(), Integer.MAX_VALUE)));
            }
        });
    }
}
