package dev.monkeypatch.rctiming.decoderprotocol.timing;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OpenStintParserTest {

    private final OpenStintParser parser = new OpenStintParser();

    // Examples from the OpenStint protocol page
    @Test
    void parsesAnOpenStintPassing() {
        var m = (OpenStintMessage.Passing) parser.parse("P 1618706341 OPN 1615544 3.50 64 89113 24.3").orElseThrow();
        assertThat(m.timestampMs()).isEqualTo(1618706341L);
        assertThat(m.transponderType()).isEqualTo("OPN");
        assertThat(m.transponderId()).isEqualTo("1615544");
        assertThat(m.rssiDb()).isEqualTo(3.50);
        assertThat(m.hitCount()).isEqualTo(64);
        assertThat(m.passDurationUs()).isEqualTo(89113L);
        assertThat(m.merDb()).isEqualTo(24.3);
    }

    @Test
    void parsesALegacyPassing() {
        var m = (OpenStintMessage.Passing) parser.parse("P 1658197240 AMB 3616557 3.88 21 92423 18.9").orElseThrow();
        assertThat(m.transponderType()).isEqualTo("AMB");
        assertThat(m.transponderId()).isEqualTo("3616557");
    }

    @Test
    void parsesAStatusMessage() {
        var m = (OpenStintMessage.Status) parser.parse("S 1792040804 -41.2333267 5.08 77 52 2.95").orElseThrow();
        assertThat(m.timestampMs()).isEqualTo(1792040804L);
        assertThat(m.noiseDbfs()).isEqualTo(-41.2333267);
        assertThat(m.framesReceived()).isEqualTo(77);
        assertThat(m.framesProcessed()).isEqualTo(52);
        assertThat(m.jitterP95Ms()).isEqualTo(2.95);
    }

    @Test
    void parsesATimeSync() {
        var m = (OpenStintMessage.TimeSync) parser.parse("T 1618721816 OPN 1615544 905370").orElseThrow();
        assertThat(m.transponderId()).isEqualTo("1615544");
        assertThat(m.transponderTimecode()).isEqualTo(905370L);
    }

    @Test
    void parsesLearningEvents() {
        assertThat(parser.parse("L 1792039754 START -8.3")).containsInstanceOf(OpenStintMessage.Learning.class);
        assertThat(parser.parse("L 1792041851 DONE 1001 12")).containsInstanceOf(OpenStintMessage.Learning.class);
        assertThat(parser.parse("L 1792055890 INTERRUPTED")).containsInstanceOf(OpenStintMessage.Learning.class);
        assertThat(parser.parse("L 1792082200 RESET")).containsInstanceOf(OpenStintMessage.Learning.class);
    }

    @Test
    void keepsAnIdOfZeroAndAWideId() {
        var zero = (OpenStintMessage.Passing) parser.parse("P 5 OPN 0 3.5 10 0 8.0").orElseThrow();
        assertThat(zero.transponderId()).isEqualTo("0");
        var wide = (OpenStintMessage.Passing) parser.parse("P 5 OPN 123456789012 3.5 10 0 8.0").orElseThrow();
        assertThat(wide.transponderId()).isEqualTo("123456789012");
    }

    @Test
    void ignoresFieldsAddedLater() {
        assertThat(parser.parse("P 1 OPN 7 3.5 10 100 8.0 extra 1.5")).isPresent();
        assertThat(parser.parse("S 1 -41.0 5.0 0 0 3.0 more")).isPresent();
    }

    @Test
    void toleratesTrailingNewlineAndRepeatedSpaces() {
        assertThat(parser.parse("P  1 OPN 7 3.5 10 100 8.0\n")).isPresent();
    }

    private static final String[] BAD = {
            "", "   ", "P", "P 1 OPN 7 3.5 10 100", "P abc OPN 7 3.5 10 100 8.0", "P 1 XYZ 7 3.5 10 100 8.0",
            "P 1 OPN -7 3.5 10 100 8.0", "P -1 OPN 7 3.5 10 100 8.0", "P 1 OPN 7 NaN 10 100 8.0",
            "P 1 OPN 7 3.5f 10 100 8.0", "P 1 OPN 7 1e3 10 100 8.0", "P 1 OPN 7 3.5 -10 100 8.0",
            "P 1 OPN 7 3.5 99999999999999999999 100 8.0", "P 1 OPN +7 3.5 10 100 8.0",
            "P 1 OPN 7 Infinity 10 100 8.0", "P 99999999999999 OPN 7 3.5 10 100 8.0", "S 1 -41.0 5.0 0 0", "S 1 Infinity 5.0 0 0 1.0", "T 1 OPN 7",
            "T 1 XYZ 7 5", "L 1 BOGUS", "L 1"};

    @Test
    void skipsAndCountsMalformedMessages() {
        for (String bad : BAD) {
            assertThat(parser.parse(bad)).as(bad).isEmpty();
        }
        assertThat(parser.skippedCount()).isEqualTo(BAD.length);
        assertThat(parser.unknownCount()).isZero();
    }

    @Test
    void anUnknownTypeIsCountedApartFromJunk() {
        assertThat(parser.parse("X 1 2 3")).isEmpty();
        assertThat(parser.skippedCount()).isZero();
        assertThat(parser.unknownCount()).isEqualTo(1);
    }

    @Test
    void readsNegativeRssiAndHitCountsAboveIntRange() {
        var m = (OpenStintMessage.Passing) parser.parse("P 1 OPN 7 -3.0 4294967295 100 -8.5").orElseThrow();
        assertThat(m.rssiDb()).isEqualTo(-3.0);
        assertThat(m.hitCount()).isEqualTo(4294967295L);
        assertThat(m.merDb()).isEqualTo(-8.5);
    }

    @Test
    void dropsLeadingZerosFromAnId() {
        var m = (OpenStintMessage.Passing) parser.parse("P 1 OPN 007 3.5 10 100 8.0").orElseThrow();
        assertThat(m.transponderId()).isEqualTo("7");
    }

    @Test
    void rejectsAnOversizedFrame() {
        assertThat(parser.parse("P 1 OPN 7 3.5 10 100 8.0 " + "x".repeat(300))).isEmpty();
        assertThat(parser.skippedCount()).isEqualTo(1);
    }

    @Test
    void nullIsSkipped() {
        assertThat(parser.parse(null)).isEqualTo(Optional.empty());
        assertThat(parser.skippedCount()).isEqualTo(1);
    }
}
