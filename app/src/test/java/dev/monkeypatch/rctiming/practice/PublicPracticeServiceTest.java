package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.MutableClock;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.practice.PracticeStatus;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.practice.dto.PracticeSessionDto;
import dev.monkeypatch.rctiming.practice.dto.PracticeTimingRowDto;
import dev.monkeypatch.rctiming.practice.dto.PublicPracticeDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublicPracticeServiceTest {

    private ExperimentalSettingsService experiments;
    private PracticeSessionService sessions;
    private PracticeTimingService timing;
    private PublicPracticeService service;
    private MutableClock clock;

    @BeforeEach
    void setUp() {
        experiments = mock(ExperimentalSettingsService.class);
        sessions = mock(PracticeSessionService.class);
        timing = mock(PracticeTimingService.class);
        clock = new MutableClock(Instant.parse("2026-12-12T12:00:00Z"));
        service = new PublicPracticeService(experiments, sessions, timing, clock);
        when(experiments.isOn("publicPractice")).thenReturn(true);
    }

    private PracticeSessionDto session(long id, PracticeStatus status) {
        Instant stopped = status == PracticeStatus.STOPPED ? clock.instant().minus(Duration.ofHours(1)) : null;
        return new PracticeSessionDto(id, "Session " + id, null, null, status, 5, 180, null, stopped, false, null);
    }

    private static PracticeTimingRowDto row(int pos, String transponder, String name, boolean unknown) {
        return new PracticeTimingRowDto(pos, transponder, null, name, 3, 11000L, null, 12000L, 1, unknown);
    }

    @Test
    void currentIsNotFoundWhileTheExperimentIsOff() {
        when(experiments.isOn("publicPractice")).thenReturn(false);

        assertThatThrownBy(() -> service.current()).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void currentIsEmptyWhenNoSessionHasRun() {
        when(sessions.findRecent(20)).thenReturn(List.of(session(1, PracticeStatus.IDLE)));

        PublicPracticeDto dto = service.current();

        assertThat(dto.status()).isEqualTo("NONE");
        assertThat(dto.rows()).isEmpty();
    }

    @Test
    void currentPrefersTheRunningSessionOverNewerEndedOnes() {
        when(sessions.findRecent(20)).thenReturn(List.of(session(3, PracticeStatus.STOPPED),
                session(2, PracticeStatus.RUNNING)));
        when(timing.getSnapshot(2L)).thenReturn(List.of(row(1, "1001", "Alex Rowe", false)));

        PublicPracticeDto dto = service.current();

        assertThat(dto.status()).isEqualTo("RUNNING");
        assertThat(dto.sessionName()).isEqualTo("Session 2");
        assertThat(dto.rows()).extracting("name").containsExactly("Alex Rowe");
    }

    @Test
    void currentShowsTheLatestEndedSessionWhenNoneRunsAndLeavesOutUnnamedCars() {
        when(sessions.findRecent(20)).thenReturn(List.of(session(3, PracticeStatus.STOPPED)));
        when(timing.getSnapshot(3L)).thenReturn(List.of(row(1, "1001", "Alex Rowe", false),
                row(2, "1002", "1002", true), row(3, "1003", "  ", false)));

        PublicPracticeDto dto = service.current();

        assertThat(dto.status()).isEqualTo("STOPPED");
        assertThat(dto.rows()).hasSize(1);
        assertThat(dto.rows().get(0).toString()).doesNotContain("1001");
    }

    @Test
    void currentLeavesOutASessionThatEndedLongAgo() {
        PracticeSessionDto old = new PracticeSessionDto(4L, "Old", null, null, PracticeStatus.STOPPED, 5, 180, null,
                clock.instant().minus(Duration.ofHours(30)), false, null);
        when(sessions.findRecent(20)).thenReturn(List.of(old));

        assertThat(service.current().status()).isEqualTo("NONE");
    }

    @Test
    void currentSharesOneAnswerBetweenPhonesForTwoSeconds() {
        when(sessions.findRecent(20)).thenReturn(List.of(session(2, PracticeStatus.RUNNING)));
        when(timing.getSnapshot(2L)).thenReturn(List.of(row(1, "1001", "Alex Rowe", false)));

        service.current();
        service.current();
        verify(timing, times(1)).getSnapshot(2L);

        clock.advance(Duration.ofSeconds(3));
        service.current();
        verify(timing, times(2)).getSnapshot(2L);
    }
}
