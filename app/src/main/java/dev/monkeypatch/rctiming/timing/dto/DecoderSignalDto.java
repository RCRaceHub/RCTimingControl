package dev.monkeypatch.rctiming.timing.dto;

import dev.monkeypatch.rctiming.decoderprotocol.timing.DecoderHealth;
import dev.monkeypatch.rctiming.decoderprotocol.timing.PassingSignal;

/**
 * What a decoder says about how well it hears, sent to officials on {@code /topic/system/decoder-signal}. Only a
 * decoder that reports it (OpenStint) sends anything; an RC-4 club only gets the cleared message. Each message carries one
 * reading: {@code health} about once a second, or {@code passing} for one crossing. Both null means the readings were
 * cleared (the decoder settings changed). It changes no time and is separate from {@link DecoderStatusDto}.
 */
public record DecoderSignalDto(Health health, Passing passing) {

    /** The decoder's own reading, see {@link DecoderHealth}. */
    public record Health(double noiseDbfs, double dcOffset, long framesReceived, long framesProcessed,
                         double jitterP95Ms) {
    }

    /** How well one passing was heard, see {@link PassingSignal}. */
    public record Passing(String transponderNumber, double rssiDb, double merDb, long hitCount,
                          long passDurationUs) {
    }

    /** A health reading as it goes to browsers. */
    public static DecoderSignalDto of(DecoderHealth h) {
        return new DecoderSignalDto(new Health(h.noiseDbfs(), h.dcOffset(), h.framesReceived(), h.framesProcessed(),
                h.jitterP95Ms()), null);
    }

    /** A passing's signal as it goes to browsers. */
    public static DecoderSignalDto of(PassingSignal s) {
        return new DecoderSignalDto(null, new Passing(s.transponderNumber(), s.rssiDb(), s.merDb(), s.hitCount(),
                s.passDurationUs()));
    }

    /** The message that tells screens to forget what they showed. */
    public static DecoderSignalDto cleared() {
        return new DecoderSignalDto(null, null);
    }
}
