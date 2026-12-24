package dev.monkeypatch.rctiming.simulator;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RctcHeatSourceTest {

    private static Map<?, ?> event(int id, String status) {
        return Map.of("id", (double) id, "status", status);
    }

    @Test
    void completedEventsAreSkippedAndTheHotEventComesFirst() {
        List<Map<?, ?>> events = List.of(event(1, "COMPLETED"), event(2, "IN_PROGRESS"), event(3, "OPEN"),
                event(4, "COMPLETED"), event(5, "PUBLISHED"));
        assertThat(RctcHeatSource.eventsToSearch(events, -1, 0, 6)).containsExactly(2L, 5L, 3L);
        assertThat(RctcHeatSource.eventsToSearch(events, 3, 0, 6)).containsExactly(3L, 2L, 5L);
    }

    @Test
    void anOlderEventWithALiveRaceIsReachedWithinAFewPolls() {
        List<Map<?, ?>> events = new ArrayList<>();
        for (int id = 1; id <= 30; id++) {
            events.add(event(id, "PUBLISHED"));
        }
        Set<Long> seen = new HashSet<>();
        int polls = 0;
        int cursor = 0;
        while (!seen.contains(1L) && polls < 20) {
            List<Long> chosen = RctcHeatSource.eventsToSearch(events, -1, cursor, 6);
            assertThat(chosen).hasSizeLessThanOrEqualTo(6);
            seen.addAll(chosen);
            cursor += 6;
            polls++;
        }
        assertThat(seen).contains(1L);
        assertThat(polls).isLessThanOrEqualTo(10);
    }

    @Test
    void everyOpenEventIsReachedWhateverTheirNumber() {
        for (int count = 7; count <= 40; count++) {
            List<Map<?, ?>> events = new ArrayList<>();
            for (int id = 1; id <= count; id++) {
                events.add(event(id, "PUBLISHED"));
            }
            Set<Long> seen = new HashSet<>();
            int cursor = 0;
            for (int poll = 0; poll < 40; poll++) {
                seen.addAll(RctcHeatSource.eventsToSearch(events, -1, cursor, 6));
                cursor += 6 - 6 / 2;
            }
            assertThat(seen).as("%d events", count).hasSize(count);
        }
    }

    @Test
    void draftsAreSkipped() {
        List<Map<?, ?>> events = List.of(event(1, "DRAFT"), event(2, "OPEN"));
        assertThat(RctcHeatSource.eventsToSearch(events, -1, 0, 6)).containsExactly(2L);
    }

    @Test
    void fewEventsAreAllSearchedEveryPoll() {
        List<Map<?, ?>> events = List.of(event(1, "OPEN"), event(2, "OPEN"));
        assertThat(RctcHeatSource.eventsToSearch(events, -1, 17, 6)).containsExactly(2L, 1L);
    }
}
