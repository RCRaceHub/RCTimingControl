package dev.monkeypatch.rctiming.decoderprotocol.timing;

/**
 * How well one passing was heard, from a decoder that reports it (OpenStint). Shown to officials only; it changes
 * no lap time.
 *
 * @param transponderNumber the transponder, as text
 * @param rssiDb            signal strength in dB, about -3 at full scale (positive means clipping)
 * @param merDb             signal quality in dB: below 3 is bad, 3 to 6 meh, 6 to 9 good, above 9 golden
 * @param hitCount          transponder messages decoded during the passing
 * @param passDurationUs    time inside the loop in microseconds, 0 when it could not be estimated
 */
public record PassingSignal(String transponderNumber, double rssiDb, double merDb, long hitCount,
                            long passDurationUs) {
}
