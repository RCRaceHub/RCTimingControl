package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.practice.dto.PublicPracticeDto;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.practice.PracticeStatus;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.practice.dto.PracticeSessionDto;
import dev.monkeypatch.rctiming.practice.dto.PracticeTimingRowDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicPracticeServiceTest {

    private ExperimentalSettingsService experiments;
    private PracticeSessionService sessions;
    private PracticeTimingService timing;
    private PublicPracticeService service;

    @BeforeEach
    void setUp() {
        experiments = mock(ExperimentalSettingsService.class);
        sessions = mock(PracticeSessionService.class);
        timing = mock(PracticeTimingService.class);
        service = new PublicPracticeService(experiments, sessions, timing);
        when(experiments.isOn("publicPractice")).thenReturn(true);
    }

    private static PracticeSessionDto session(long id, PracticeStatus status) {
        return new PracticeSessionDto(id, "Session " + id, null, null, status, 5, 180, null, null, false, null);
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
}
