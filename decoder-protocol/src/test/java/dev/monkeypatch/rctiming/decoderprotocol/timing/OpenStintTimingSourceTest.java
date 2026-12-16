package dev.monkeypatch.rctiming.decoderprotocol.timing;

import dev.monkeypatch.rctiming.decoderprotocol.timing.AmbRc4TimingSource.ConnectionState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the source against an in-process ZeroMQ publisher standing in for OpenStint. */
class OpenStintTimingSourceTest {

    private ZContext context;
    private ZMQ.Socket publisher;
    private int port;
    private OpenStintTimingSource source;
    private final BlockingQueue<EpochCorrectedPassing> passings = new LinkedBlockingQueue<>();
    private final List<ConnectionState> states = new CopyOnWriteArrayList<>();
    private Thread pump;
    private final AtomicBoolean pumping = new AtomicBoolean();
    private volatile String pumped = "S 1 -41.0 5.0 0 0 2.0";

    @BeforeEach
    void setUp() {
        context = new ZContext(1);
        publisher = context.createSocket(SocketType.PUB);
        port = publisher.bindToRandomPort("tcp://127.0.0.1");
        source = new OpenStintTimingSource("127.0.0.1", port, passings::add, states::add);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        pumping.set(false);
        if (pump != null) pump.join();
        source.stop();
        context.close();
    }

    /** ZeroMQ drops what is published before the subscriber has joined, so keep the status coming, as the real one does. */
    private void startPump() {
        pumping.set(true);
        pump = new Thread(() -> {
            while (pumping.get()) {
                publisher.send(pumped);
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        pump.start();
    }

    private EpochCorrectedPassing next() throws InterruptedException {
        EpochCorrectedPassing p = passings.poll(5, TimeUnit.SECONDS);
        assertThat(p).as("a passing within 5 s").isNotNull();
        return p;
    }

    private void awaitState(ConnectionState wanted) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!states.contains(wanted) && System.nanoTime() < end) TimeUnit.MILLISECONDS.sleep(20);
        assertThat(states).contains(wanted);
    }

    @Test
    void reportsConnectedOnceTheStatusArrivesAndDisconnectedOnStop() throws Exception {
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        assertThat(states.get(0)).isEqualTo(ConnectionState.RECONNECTING);
        pumping.set(false);
        pump.join();
        source.stop();
        assertThat(states).last().isEqualTo(ConnectionState.DISCONNECTED);
    }

    @Test
    void deliversAPassingWithItsTransponderNumberAndHits() throws Exception {
        source.start();
        pumped = "P 5000 OPN 1615544 3.5 64 89113 24.3";
        startPump();
        EpochCorrectedPassing p = next();
        assertThat(p.transponderNumber()).isEqualTo("1615544");
        assertThat(p.hitCount()).isEqualTo(64);
    }

    @Test
    void lapTimesAreTheDecodersOwnDifferences() throws Exception {
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        pumping.set(false);
        pump.join();
        publisher.send("P 10000 OPN 7 3.5 10 100 8.0");
        publisher.send("P 22345 OPN 7 3.5 10 100 8.0");
        long first = next().rtcTimeMicros();
        long second = next().rtcTimeMicros();
        assertThat(second - first).isEqualTo(12_345_000L);
    }

    @Test
    void aClockThatGoesBackAnchorsAgain() throws Exception {
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        pumping.set(false);
        pump.join();
        publisher.send("P 900000 OPN 7 3.5 10 100 8.0");
        long before = next().rtcTimeMicros();
        publisher.send("P 3000 OPN 7 3.5 10 100 8.0");
        long after = next().rtcTimeMicros();
        // Anchored to the server clock again, not 897 s earlier than the first passing
        assertThat(after).isGreaterThan(before);
    }

    @Test
    void junkMessagesAreIgnored() throws Exception {
        source.start();
        pumped = "garbage that is not a message";
        startPump();
        awaitState(ConnectionState.CONNECTED);
        assertThat(passings).isEmpty();
    }

    @Test
    void silenceReportsReconnecting() throws Exception {
        long[] now = {1_000_000};
        source.stop();
        source = new OpenStintTimingSource("127.0.0.1", port, passings::add, states::add, () -> now[0]);
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        pumping.set(false);
        pump.join();
        now[0] += OpenStintTimingSource.SILENCE_MS + 1_000;
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (states.get(states.size() - 1) != ConnectionState.RECONNECTING && System.nanoTime() < end) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertThat(states.get(states.size() - 1)).isEqualTo(ConnectionState.RECONNECTING);
    }

    @Test
    void stopBeforeStartIsHarmless() {
        source.stop();
        source.stop();
        assertThat(states).containsExactly(ConnectionState.DISCONNECTED);
    }
}
