package dev.monkeypatch.rctiming.decoderprotocol.timing;

import java.util.function.Consumer;

/**
 * Timing data source interface (TIMING-05).
 *
 * <p>Implementations connect to a decoder (or simulator) and push parsed passings
 * to the registered callback. {@link AmbRc4TimingSource} (RC-4 text) and {@link OpenStintTimingSource} (OpenStint,
 * ZeroMQ) are the two so far;
 * another source would need no change to race control or timing logic.
 *
 * <p>Lifecycle: call {@link #start()} once; call {@link #stop()} to release resources.
 * Both methods are idempotent. Passings are delivered to the callback from the implementation's own I/O
 * thread, not the caller's, so the callback should hand work off rather than block.
 */
public interface TimingSource {
    /** Start consuming passings; non-blocking. */
    void start();

    /** Stop and release all resources. Idempotent. */
    void stop();

    /**
     * Sets how coarsely passing times are cut, see {@link EpochAnchor#setTruncationMicros(long)}. Both sources
     * support it; the default ignores it for a source that does not.
     *
     * @param micros 1000 for whole milliseconds, 10000 for hundredths of a second
     */
    default void setTimeTruncationMicros(long micros) {
    }

    /** Sets who hears the decoder's own health reading; only a decoder that sends one (OpenStint) calls it. */
    default void setHealthListener(Consumer<DecoderHealth> listener) {
    }

    /** Sets who hears how well each passing was heard; only a decoder that reports it (OpenStint) calls it. */
    default void setPassingSignalListener(Consumer<PassingSignal> listener) {
    }

    /** Sets who hears when the decoder's clock status changes, see {@link ClockMonitor}; default: nobody. */
    default void setClockHealthListener(Consumer<ClockHealth> listener) {
    }
}
