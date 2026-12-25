package dev.monkeypatch.rctiming.domain.event;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Completing an event is refused while one of its races is still under way. */
class EventServiceCompleteTest {

    private static final long EVENT_ID = 7L;

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final RaceRepository raceRepository = mock(RaceRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final AuditService audit = mock(AuditService.class, Answers.RETURNS_DEEP_STUBS);
    private final EventService service = new EventService(eventRepository, raceRepository,
            new EventStateMachineService(), publisher, audit);
    private Event event;

    @BeforeEach
    void setUp() {
        event = new Event();
        event.setId(EVENT_ID);
        event.setStatus(EventStatus.IN_PROGRESS);
        event.setName("Test day");
        when(eventRepository.getOrThrow(EVENT_ID)).thenReturn(event);
        when(eventRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void completing_whileARaceIsOnTheGridRunningOrStopped_isRefusedAndNothingChanges() {
        when(raceRepository.existsInProgressAtEvent(EVENT_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.transition(Actor.official(1), EVENT_ID, EventStatus.COMPLETED))
                .isInstanceOf(IllegalStateTransitionException.class)
                .hasMessageContaining("Finish or abandon it");

        assertThat(event.getStatus()).isEqualTo(EventStatus.IN_PROGRESS);
        verify(eventRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void completing_withNoRaceUnderWay_completesTheEventAndPublishesIt() {
        when(raceRepository.existsInProgressAtEvent(EVENT_ID)).thenReturn(false);

        Event saved = service.transition(Actor.official(1), EVENT_ID, EventStatus.COMPLETED);

        assertThat(saved.getStatus()).isEqualTo(EventStatus.COMPLETED);
        verify(publisher).publishEvent(any(EventCompleted.class));
    }
}
