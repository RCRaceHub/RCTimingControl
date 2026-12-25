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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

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
        EpochCorrectedPassing p = passings.poll(20, TimeUnit.SECONDS);
        assertThat(p).as("a passing within 20 s").isNotNull();
        return p;
    }

    private void awaitState(ConnectionState wanted) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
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

    private void settle() throws InterruptedException {
        pumping.set(false);
        pump.join();
        // Frames the pump already sent may still be on their way to the receive thread
        TimeUnit.MILLISECONDS.sleep(300);
    }

    @Test
    void aClockThatGoesBackFarAnchorsAgain() throws Exception {
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        publisher.send("P 900000 OPN 7 3.5 10 100 8.0");
        long before = next().rtcTimeMicros();
        TimeUnit.MILLISECONDS.sleep(20);
        publisher.send("P 3000 OPN 7 3.5 10 100 8.0");
        long after = next().rtcTimeMicros();
        // Anchored to the server clock again, not 897 s before the first passing
        assertThat(after).isGreaterThan(before);
    }

    @Test
    void aStatusStampedAfterAPassingIsNotARestart() throws Exception {
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        publisher.send("P 10000 OPN 7 3.5 10 100 8.0");
        publisher.send("S 10900 -41.0 5.0 0 0 2.0");
        publisher.send("P 10500 OPN 8 3.5 10 100 8.0");
        publisher.send("P 22000 OPN 7 3.5 10 100 8.0");
        long first = next().rtcTimeMicros();
        next();
        long third = next().rtcTimeMicros();
        assertThat(third - first).isEqualTo(12_000_000L);
    }

    @Test
    void healthAndSignalReadingsGoToTheirListeners() throws Exception {
        BlockingQueue<DecoderHealth> health = new LinkedBlockingQueue<>();
        BlockingQueue<PassingSignal> signals = new LinkedBlockingQueue<>();
        source.setHealthListener(health::add);
        source.setPassingSignalListener(signals::add);
        source.start();
        pumped = "S 1000 -41.0 5.08 77 52 2.95";
        startPump();
        DecoderHealth h = health.poll(5, TimeUnit.SECONDS);
        assertThat(h).isNotNull();
        assertThat(h.noiseDbfs()).isEqualTo(-41.0);
        assertThat(h.framesProcessed()).isEqualTo(52);
        assertThat(h.jitterP95Ms()).isEqualTo(2.95);
        settle();
        publisher.send("P 2000 OPN 7 -3.5 64 89113 12.4");
        PassingSignal s = signals.poll(5, TimeUnit.SECONDS);
        assertThat(s).isNotNull();
        assertThat(s.transponderNumber()).isEqualTo("7");
        assertThat(s.rssiDb()).isEqualTo(-3.5);
        assertThat(s.merDb()).isEqualTo(12.4);
        assertThat(s.passDurationUs()).isEqualTo(89113L);
    }

    @Test
    void aFailingSignalListenerNeverCostsAPassing() throws Exception {
        source.setPassingSignalListener(s -> {
            throw new IllegalStateException("display feed down");
        });
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        publisher.send("P 1000 OPN 7 3.5 10 100 8.0");
        assertThat(next().transponderNumber()).isEqualTo("7");
    }

    @Test
    void junkMessagesAreIgnoredAndDoNotShowTheDecoderAsThere() throws Exception {
        source.start();
        pumped = "garbage that is not a message";
        startPump();
        TimeUnit.MILLISECONDS.sleep(1_000);
        assertThat(passings).isEmpty();
        assertThat(states).doesNotContain(ConnectionState.CONNECTED);
    }

    @Test
    void anOversizedFrameIsRefused() throws Exception {
        source.start();
        pumped = "P 5000 OPN 7 3.5 10 100 8.0 " + "x".repeat(4000);
        startPump();
        TimeUnit.MILLISECONDS.sleep(1_000);
        assertThat(passings).isEmpty();
        assertThat(states).doesNotContain(ConnectionState.CONNECTED);
    }

    @Test
    void aThrowingCallbackDoesNotEndTheLoop() throws Exception {
        source.stop();
        AtomicInteger calls = new AtomicInteger();
        source = new OpenStintTimingSource("127.0.0.1", port, p -> {
            if (calls.incrementAndGet() == 1) throw new IllegalStateException("boom");
            passings.add(p);
        }, states::add);
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        publisher.send("P 1000 OPN 7 3.5 10 100 8.0");
        publisher.send("P 2000 OPN 7 3.5 10 100 8.0");
        assertThat(next().transponderNumber()).isEqualTo("7");
    }

    @Test
    void silenceReportsReconnecting() throws Exception {
        AtomicLong now = new AtomicLong(1_000_000);
        source.stop();
        states.clear();
        source = new OpenStintTimingSource("127.0.0.1", port, passings::add, states::add, now::get);
        source.start();
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        now.addAndGet(OpenStintTimingSource.SILENCE_MS + 1_000);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (states.get(states.size() - 1) != ConnectionState.RECONNECTING && System.nanoTime() < end) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertThat(states.get(states.size() - 1)).isEqualTo(ConnectionState.RECONNECTING);
    }

    @Test
    void aSocketThatHearsNothingIsReplacedAndTheNewOneStillReadsPassings() throws Exception {
        AtomicLong now = new AtomicLong(1_000_000);
        source.stop();
        states.clear();
        OpenStintTimingSource quiet = new OpenStintTimingSource("127.0.0.1", port, passings::add, states::add, now::get);
        source = quiet;
        quiet.start();
        // Nothing is sent, so the first socket hears nothing; time passes on the injected clock once it is open
        long opened = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (quiet.socketsOpened() < 1 && System.nanoTime() < opened) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        TimeUnit.MILLISECONDS.sleep(100);
        now.addAndGet(OpenStintTimingSource.SILENCE_MS + 1_000);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (quiet.socketsOpened() < 2 && System.nanoTime() < end) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        assertThat(quiet.socketsOpened()).isGreaterThanOrEqualTo(2);
        startPump();
        awaitState(ConnectionState.CONNECTED);
        settle();
        publisher.send("P 1000 OPN 7 3.5 10 100 8.0");
        assertThat(next().transponderNumber()).isEqualTo("7");
    }

    @Test
    void stopBeforeStartIsHarmless() {
        source.stop();
        source.stop();
        assertThat(states).containsExactly(ConnectionState.DISCONNECTED);
    }
}
