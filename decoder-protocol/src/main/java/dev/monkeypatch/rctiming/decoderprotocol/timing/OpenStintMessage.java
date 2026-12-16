package dev.monkeypatch.rctiming.decoderprotocol.timing;

/**
 * One message from an OpenStint decoder's ZeroMQ stream, as {@link OpenStintParser} reads it.
 *
 * <p>Every message carries the decoder's own timestamp: milliseconds on a steady clock counting from the start of the
 * decoder process, not a Unix time, and back at zero when that process restarts. {@link EpochAnchor} turns it into
 * server time.
 */
public sealed interface OpenStintMessage {

    /** The decoder's own clock in milliseconds since its process started. */
    long timestampMs();

    /**
     * One crossing of the loop ({@code P}).
     *
     * @param timestampMs     the decoder's clock in ms since its process started
     * @param transponderType {@code OPN} (OpenStint) or {@code AMB} (legacy, RC3); the two ranges can overlap
     * @param transponderId   the id as the decoder sent it, kept as text so a single {@code 0} or a wider id works
     * @param rssiDb          signal strength in dB, about -3 at full scale (positive means clipping)
     * @param hitCount        transponder messages decoded during the passing
     * @param passDurationUs  time inside the loop in microseconds, {@code 0} when it could not be estimated
     * @param merDb           signal quality (modulation error ratio) in dB; below 3 is bad, above 9 is golden
     */
    record Passing(long timestampMs, String transponderType, String transponderId, double rssiDb, int hitCount,
                   long passDurationUs, double merDb) implements OpenStintMessage { }

    /**
     * The decoder's health reading ({@code S}), sent about once a second even with no passings.
     *
     * @param timestampMs     the decoder's clock in ms since its process started
     * @param noiseDbfs       average level with no transponder heard, dBFS
     * @param dcOffset        magnitude of the radio's DC offset; above about 10 means lower the gain
     * @param framesReceived  transponder transmissions heard in the period
     * @param framesProcessed transmissions decoded in the period
     * @param jitterP95Ms     accuracy estimate: 95% of recent passings were at least this accurate, in ms
     */
    record Status(long timestampMs, double noiseDbfs, double dcOffset, long framesReceived, long framesProcessed,
                  double jitterP95Ms) implements OpenStintMessage { }

    /**
     * A time sync from an OpenStint transponder ({@code T}), used to line decoders up for sector times.
     *
     * @param timestampMs         the decoder's clock in ms since its process started
     * @param transponderType     {@code OPN} or {@code AMB}
     * @param transponderId       the sending transponder's id, as text
     * @param transponderTimecode the transponder's own clock reading
     */
    record TimeSync(long timestampMs, String transponderType, String transponderId, long transponderTimecode)
            implements OpenStintMessage { }

    /**
     * An RC4 learning-mode event ({@code L}). RCTC does not act on it; it is parsed so it can be told apart from junk.
     *
     * @param timestampMs the decoder's clock in ms since its process started
     * @param event {@code START}, {@code INTERRUPTED}, {@code DONE} or {@code RESET}
     */
    record Learning(long timestampMs, String event) implements OpenStintMessage { }
}
