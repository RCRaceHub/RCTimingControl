package dev.monkeypatch.rctiming.simulator;

import dev.monkeypatch.rctiming.decoderprotocol.timing.AmbRc4TimingSource.ConnectionState;
import dev.monkeypatch.rctiming.decoderprotocol.timing.EpochAnchor;
import dev.monkeypatch.rctiming.decoderprotocol.timing.EpochCorrectedPassing;
import dev.monkeypatch.rctiming.decoderprotocol.timing.OpenStintMessage;
import dev.monkeypatch.rctiming.decoderprotocol.timing.OpenStintParser;
import dev.monkeypatch.rctiming.decoderprotocol.timing.OpenStintTimingSource;
import dev.monkeypatch.rctiming.decoderprotocol.timing.Rc4TextParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** The fake OpenStint decoder against the real OpenStint source and parser. */
class OpenStintPublisherTest {

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    @Test
    @Timeout(60)
    void theSourceReadsPassingsFromTheGenerativePublisher() throws Exception {
        int port = freePort();
        OpenStintPublisher publisher = OpenStintPublisher.generative(port, List.of("11111", "22222"), 200, 0);
        BlockingQueue<EpochCorrectedPassing> passings = new LinkedBlockingQueue<>();
        BlockingQueue<ConnectionState> states = new LinkedBlockingQueue<>();
        OpenStintTimingSource source = new OpenStintTimingSource("127.0.0.1", port, passings::add, states::add);
        publisher.start();
        source.start();
        try {
            EpochCorrectedPassing first = passings.poll(25, TimeUnit.SECONDS);
            assertThat(first).isNotNull();
            assertThat(first.transponderNumber()).isIn("11111", "22222");
            assertThat(states).contains(ConnectionState.CONNECTED);
        } finally {
            source.stop();
            publisher.stop();
        }
    }

    @Test
    @Timeout(60)
    void aTrackLoopPublishesTheCrossingsOfItsCars() throws Exception {
        int port = freePort();
        TrackSimulation track = new TrackSimulation(List.of("101"), 400, 0, new double[0],
                System.currentTimeMillis(), 1L);
        OpenStintPublisher publisher = OpenStintPublisher.trackLoop(port, track, 0, 0);
        BlockingQueue<EpochCorrectedPassing> passings = new LinkedBlockingQueue<>();
        OpenStintTimingSource source = new OpenStintTimingSource("127.0.0.1", port, passings::add, s -> { });
        publisher.start();
        source.start();
        try {
            EpochCorrectedPassing a = passings.poll(25, TimeUnit.SECONDS);
            EpochCorrectedPassing b = passings.poll(25, TimeUnit.SECONDS);
            assertThat(a).isNotNull();
            assertThat(b).isNotNull();
            assertThat(a.transponderNumber()).isEqualTo("101");
            assertThat(b.rtcTimeMicros() - a.rtcTimeMicros()).isBetween(300_000L, 500_000L);
        } finally {
            source.stop();
            publisher.stop();
        }
    }

    @Test
    void stopIsIdempotentAndABusyPortFailsToStart() throws Exception {
        int port = freePort();
        OpenStintPublisher first = OpenStintPublisher.generative(port, List.of("1"), 1_000, 0);
        first.start();
        try {
            OpenStintPublisher second = OpenStintPublisher.generative(port, List.of("1"), 1_000, 0);
            org.assertj.core.api.Assertions.assertThatThrownBy(second::start).isInstanceOf(IOException.class);
            second.stop();
        } finally {
            first.stop();
            first.stop();
        }
    }

    @Test
    void theMessagesAreOnesTheParserReads() {
        var passing = new OpenStintParser().parse(OpenStintLines.passing(12_345, "7"));
        assertThat(passing).containsInstanceOf(OpenStintMessage.Passing.class);
        assertThat(new OpenStintParser().parse(OpenStintLines.status(1_000)))
                .containsInstanceOf(OpenStintMessage.Status.class);
    }

    /** One recorded race, sent as RC-4 text and as OpenStint text: both ways must give the same lap times. */
    @Test
    void theSameRaceGivesTheSameLapTimesOverRc4AndOpenStint() {
        double startMs = 1_000_000;
        TrackSimulation track = new TrackSimulation(List.of("101", "202"), 12_500, 2_500, new double[0], startMs, 7L);
        var crossings = track.crossings(0, startMs, startMs + 120_000);
        Rc4TextParser rc4 = new Rc4TextParser();
        OpenStintParser openStint = new OpenStintParser();
        EpochAnchor rc4Anchor = new EpochAnchor();
        EpochAnchor openStintAnchor = new EpochAnchor();
        List<Long> rc4Times = new ArrayList<>();
        List<Long> openStintTimes = new ArrayList<>();
        long seq = 0;
        for (var c : crossings) {
            // The RC-4 record as TrackMode writes it: seconds since connect to the millisecond
            String line = String.format(Locale.ROOT, "@\t20\t%d\t%s\t%.3f\t300\t130\t2\txDEAD", seq++,
                    c.transponder(), (c.timeMs() - startMs) / 1000.0);
            rc4Times.add(rc4Anchor.toRtcTimeMicrosExact(rc4.parse(line).orElseThrow().timeSinceStartMicros()));
            var p = (OpenStintMessage.Passing) openStint.parse(
                    OpenStintLines.passing(Math.round(c.timeMs() - startMs), c.transponder())).orElseThrow();
            openStintTimes.add(openStintAnchor.toRtcTimeMicrosExact(p.timestampMs() * 1000L));
        }
        assertThat(crossings).hasSizeGreaterThan(10);
        for (int i = 1; i < crossings.size(); i++) {
            long rc4Gap = rc4Times.get(i) - rc4Times.get(i - 1);
            long openStintGap = openStintTimes.get(i) - openStintTimes.get(i - 1);
            assertThat(openStintGap).as("gap %d", i).isCloseTo(rc4Gap, org.assertj.core.data.Offset.offset(1_000L));
        }
    }
}
