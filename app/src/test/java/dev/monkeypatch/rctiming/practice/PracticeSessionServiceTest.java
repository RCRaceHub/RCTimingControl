package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.practice.PracticeDriver;
import dev.monkeypatch.rctiming.domain.practice.PracticeDriverRepository;
import dev.monkeypatch.rctiming.domain.practice.PracticeSession;
import dev.monkeypatch.rctiming.domain.practice.PracticeSessionRepository;
import dev.monkeypatch.rctiming.domain.practice.PracticeStatus;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Answers;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PracticeSessionServiceTest {

    private final PracticeSessionRepository sessions = mock(PracticeSessionRepository.class);
    private final PracticeDriverRepository drivers = mock(PracticeDriverRepository.class);
    private final RaceRepository races = mock(RaceRepository.class);
    private final AuditService audit = mock(AuditService.class, Answers.RETURNS_DEEP_STUBS);
    private final EventRepository events = mock(EventRepository.class);
    private final PracticeSessionService service = new PracticeSessionService(sessions,
            events, mock(UserRepository.class), mock(PracticeTimingService.class), audit, races,
            drivers, mock(dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository.class),
            mock(dev.monkeypatch.rctiming.domain.dayplan.DayPlanRepository.class));

    private static PracticeSession session(long id) {
        PracticeSession s = mock(PracticeSession.class);
        when(s.getId()).thenReturn(id);
        return s;
    }

    private static PracticeDriver driver(long sessionId, String transponder, long competitorId) {
        PracticeDriver d = new PracticeDriver();
        d.setPracticeSessionId(sessionId);
        d.setTransponderNumber(transponder);
        d.setCompetitorId(competitorId);
        return d;
    }

    @Test
    void setEvent_savesTheEventAndAuditsIt() {
        PracticeSession s = new PracticeSession();
        s.setName("Morning");
        when(sessions.getOrThrow(5L)).thenReturn(s);
        when(sessions.save(any())).thenAnswer(i -> i.getArgument(0));
        when(events.findById(7L)).thenReturn(Optional.of(mock(dev.monkeypatch.rctiming.domain.event.Event.class)));

        service.setEvent(Actor.system("test"), 5L, 7L);

        assertThat(s.getEventId()).isEqualTo(7L);
        verify(audit).entry(any(), org.mockito.ArgumentMatchers.eq("PRACTICE_SESSION_EVENT_CHANGED"));
    }

    @Test
    void setEvent_unknownEvent_isNotFound() {
        when(sessions.getOrThrow(5L)).thenReturn(new PracticeSession());
        when(events.findById(99L)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.setEvent(Actor.system("test"), 5L, 99L))
                .isInstanceOf(dev.monkeypatch.rctiming.domain.EntityNotFoundException.class);
    }

    @Test
    void setEvent_sessionOfADaySpan_isRefused() {
        PracticeSession s = new PracticeSession();
        s.setDaySpanId(3L);
        when(sessions.getOrThrow(5L)).thenReturn(s);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.setEvent(Actor.system("test"), 5L, 7L))
                .isInstanceOf(dev.monkeypatch.rctiming.domain.StateConflictException.class);
    }

    @Test
    void start_keepsTheNewestNameGivenToEachTransponderInEarlierSessions() {
        PracticeSession first = session(1);
        PracticeSession second = session(2);
        PracticeSession current = session(3);
        when(current.getStatus()).thenReturn(PracticeStatus.IDLE);
        when(sessions.getOrThrow(3L)).thenReturn(current);
        when(sessions.save(any())).thenAnswer(i -> i.getArgument(0));
        when(races.findFirstByStatus(any())).thenReturn(Optional.empty());
        when(sessions.findStartedBetween(any(), any())).thenReturn(List.of(first, second, current));
        when(drivers.findByPracticeSessionId(1L)).thenReturn(List.of(driver(1, "111", 10), driver(1, "222", 20)));
        when(drivers.findByPracticeSessionId(2L)).thenReturn(List.of(driver(2, "111", 11)));

        service.start(Actor.system("test"), 3L);

        ArgumentCaptor<PracticeDriver> saved = ArgumentCaptor.forClass(PracticeDriver.class);
        verify(drivers, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(PracticeDriver::getPracticeSessionId).containsOnly(3L);
        assertThat(saved.getAllValues()).extracting(PracticeDriver::getTransponderNumber, PracticeDriver::getCompetitorId)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("111", 11L), org.assertj.core.groups.Tuple.tuple("222", 20L));
    }

    @Test
    void aSessionCanOnlyBeStartedFromAFreePracticeSpanOfItsOwnEvent() {
        var spans = mock(dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository.class);
        var plans = mock(dev.monkeypatch.rctiming.domain.dayplan.DayPlanRepository.class);
        var events = mock(EventRepository.class);
        var withSpans = new PracticeSessionService(sessions, events, mock(UserRepository.class),
                mock(PracticeTimingService.class), audit, races, drivers, spans, plans);
        var qualifying = new dev.monkeypatch.rctiming.domain.dayplan.DaySpan();
        qualifying.setSpanType(dev.monkeypatch.rctiming.domain.dayplan.SpanType.QUALIFYING);
        qualifying.setDayPlanId(5L);
        var event = new dev.monkeypatch.rctiming.domain.event.Event();
        when(events.findById(3L)).thenReturn(Optional.of(event));
        when(spans.findById(9L)).thenReturn(Optional.of(qualifying));
        var plan = new dev.monkeypatch.rctiming.domain.dayplan.DayPlan();
        plan.setEventId(3L);
        when(plans.findById(5L)).thenReturn(Optional.of(plan));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> withSpans.create(Actor.system("test"), "Free", 3L, null, null, 9L))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("free practice");
    }
}
