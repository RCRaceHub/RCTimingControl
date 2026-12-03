package dev.monkeypatch.rctiming.query.racecontrol;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RunOrderItemDtoTest {

    private static RunOrderItemDto item(long id, String status) {
        return new RunOrderItemDto(id, 1, (int) id, 1, "QUALIFIER", "Buggy", 1, null, status, (int) id, null, null,
                null);
    }

    @Test
    void firstPendingRaceIsNextWhenNothingIsOnTheGridOrTrack() {
        List<RunOrderItemDto> out = RunOrderItemDto.marked(
                List.of(item(1, "FINISHED"), item(2, "PENDING"), item(3, "PENDING")));
        assertThat(out).extracting(RunOrderItemDto::next).containsExactly(false, true, false);
        assertThat(out).extracting(RunOrderItemDto::current).containsOnly(false);
    }

    @Test
    void noRaceIsNextWhileOneIsOnTheGridRunningOrStopped() {
        for (String busy : List.of("GRID", "RUNNING", "STOPPED")) {
            List<RunOrderItemDto> out = RunOrderItemDto.marked(List.of(item(1, "FINISHED"), item(2, busy),
                    item(3, "PENDING")));
            assertThat(out).extracting(RunOrderItemDto::current).containsExactly(false, true, false);
            assertThat(out).extracting(RunOrderItemDto::next).containsOnly(false);
        }
    }

    @Test
    void emptyRunOrderStaysEmpty() {
        assertThat(RunOrderItemDto.marked(List.of())).isEmpty();
    }
}
