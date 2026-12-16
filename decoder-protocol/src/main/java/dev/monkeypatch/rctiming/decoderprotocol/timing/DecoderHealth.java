package dev.monkeypatch.rctiming.decoderprotocol.timing;

/**
 * A decoder's own health reading, as an OpenStint decoder sends it about once a second ({@code S}). Shown to
 * officials only; it changes no time.
 *
 * @param noiseDbfs       average level with no transponder heard, dBFS
 * @param dcOffset        magnitude of the radio's DC offset; above about 10 means the gain is too high
 * @param framesReceived  transponder transmissions heard in the period
 * @param framesProcessed transmissions decoded in the period
 * @param jitterP95Ms     accuracy estimate: 95% of recent passings were at least this accurate, in ms
 */
public record DecoderHealth(double noiseDbfs, double dcOffset, long framesReceived, long framesProcessed,
                            double jitterP95Ms) {
}
