package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.battle.BattleCarDto;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class FeaturedDriverServiceTest {

    private static final long RACE = 3L;

    private final LiveTimingHub hub = mock(LiveTimingHub.class);
    private final MutableClock clock = new MutableClock();
    private FeaturedDriverService service;

    @BeforeEach
    void setUp() {
        service = new FeaturedDriverService(hub, clock);
    }

    private static BattleCarDto car(long entryId, int position) {
        return new BattleCarDto(entryId, position, "D", null);
    }

    private static BattleGroupDto group(BattleCarDto... cars) {
        return new BattleGroupDto(List.of(cars), List.of(), false);
    }

    private void battles(boolean lapCounted, boolean running, BattleGroupDto... groups) {
        service.onBattlesAdvanced(new BattlesAdvancedEvent(RACE, List.of(groups), lapCounted, running));
    }

    @Test
    void aBattleForTheTopPlacesFeaturesItsLeader() {
        battles(true, true, group(car(8, 1), car(9, 2)));

        verify(hub).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);
    }

    @Test
    void aBattleBelowTheTopPlacesIsIgnoredAndTheNextHigherOneIsUsed() {
        battles(true, true, group(car(20, 5), car(21, 6)), group(car(8, 3), car(9, 4)));

        verify(hub).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);
    }

    @Test
    void nothingIsFeaturedBeforeALapIsCountedOrWhenTheClockIsNotRunning() {
        battles(false, true, group(car(8, 1), car(9, 2)));
        battles(true, false, group(car(8, 1), car(9, 2)));

        verify(hub, never()).broadcastFeaturedDriver(anyLong(), anyLong(), anyString(), anyLong());
    }

    @Test
    void aBattleDoesNotReplaceAPickStillOnScreen() {
        service.feature(RACE, 5L);
        clock.advanceMs(FeaturedDriverService.HOLD_MS - 1);

        battles(true, true, group(car(8, 1), car(9, 2)));

        verify(hub).broadcastFeaturedDriver(RACE, 5L, "director", FeaturedDriverService.HOLD_MS);
        verify(hub, never()).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);
    }

    @Test
    void aBattleThatCarriesOnIsFeaturedOnceThePickHasGone() {
        service.feature(RACE, 5L);
        clock.advanceMs(FeaturedDriverService.HOLD_MS);

        battles(true, true, group(car(8, 1), car(9, 2)));

        verify(hub).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);
    }

    @Test
    void theSameCarIsNotBroughtUpAgainUntilTheCooldownEnds() {
        battles(true, true, group(car(8, 1), car(9, 2)));
        clock.advanceMs(FeaturedDriverService.HOLD_MS + 1000);
        battles(true, true, group(car(8, 1), car(9, 2)));
        verify(hub, times(1)).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);

        clock.advanceMs(FeaturedDriverService.COOLDOWN_SECONDS * 1000);
        battles(true, true, group(car(8, 1), car(9, 2)));

        verify(hub, times(2)).broadcastFeaturedDriver(RACE, 8L, "battle", FeaturedDriverService.HOLD_MS);
    }

    /** A clock the test moves forward. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-03T10:00:00Z");

        void advanceMs(long ms) {
            now = now.plusMillis(ms);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
