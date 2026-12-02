package dev.monkeypatch.rctiming.timing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the time-based live timing values right between passings (#966): a car goes late, loses its signal or changes
 * its predicted laps with nobody crossing the line. Once a second it asks {@link LapTimingService} to work the values
 * out again, and the table is sent only if one flipped, so a quiet race costs nothing on the network.
 */
@Component
public class LiveTimingTicker {

    private static final Logger log = LoggerFactory.getLogger(LiveTimingTicker.class);

    private final LapTimingService lapTimingService;

    public LiveTimingTicker(LapTimingService lapTimingService) {
        this.lapTimingService = lapTimingService;
    }

    /** Runs on the scheduler thread. A failure is logged and the next tick tries again. */
    @Scheduled(initialDelay = 5_000, fixedDelay = 1_000)
    public void tick() {
        try {
            lapTimingService.refreshDerived();
        } catch (RuntimeException e) {
            log.warn("Could not refresh the live timing values; will try again", e);
        }
    }
}
