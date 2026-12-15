package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRestartedEvent;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.racecontrol.RaceControlService;
import dev.monkeypatch.rctiming.query.racecontrol.GridCallSlotDto;
import dev.monkeypatch.rctiming.query.racecontrol.PreRaceReadinessDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderQuery;
import dev.monkeypatch.rctiming.timing.CarFinishedEvent;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.RaceClockService;
import dev.monkeypatch.rctiming.timing.RaceClockStartedEvent;
import dev.monkeypatch.rctiming.timing.RaceTimeUpEvent;
import dev.monkeypatch.rctiming.timing.dto.AudioMessage;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.TaskScheduler;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnnouncerCueServiceTest {

    private static final long RACE = 7L;

    private final LiveTimingHub hub = mock(LiveTimingHub.class);
    private final RaceControlService raceControl = mock(RaceControlService.class);
    private final RaceRepository raceRepository = mock(RaceRepository.class);
    private final RaceClockService clockService = mock(RaceClockService.class);
    private final ClubProfileService profile = mock(ClubProfileService.class);
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private AnnouncerCueService service;

    @BeforeEach
    void setUp() {
        when(profile.audioSettings()).thenReturn(ClubAudioSettings.defaults());
        service = new AnnouncerCueService(profile, hub, raceControl, raceRepository, clockService,
                mock(RunOrderQuery.class), scheduler, clock, publisher);
        when(clockService.planOf(RACE)).thenReturn(Optional.of(RaceClockService.RacePlan.NONE));
    }

    private PreRaceReadinessDto readiness(String startType, int interval, GridCallSlotDto... slots) {
        return new PreRaceReadinessDto(RACE, 1L, "Heat 1", true, List.of(slots), List.of(), false, startType,
                interval, List.of());
    }

    private static GridCallSlotDto slot(long entryId, String car, String name) {
        return new GridCallSlotDto(1, entryId, name, name, car, "2WD", null);
    }

    private void scheduling() {
        doReturn(mock(ScheduledFuture.class)).when(scheduler).schedule(any(Runnable.class), any(Instant.class));
    }

    private static Race newRace() {
        return new Race();
    }

    private List<AnnouncerCue> cues(int times) {
        ArgumentCaptor<AudioMessage> captor = ArgumentCaptor.forClass(AudioMessage.class);
        verify(hub, org.mockito.Mockito.times(times)).broadcastAudioCue(eq(RACE), captor.capture());
        return captor.getAllValues().stream().map(AnnouncerCue.class::cast).toList();
    }

    @Test
    void gridCallNamesTheRaceAndTheNumberOfDrivers() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann"), slot(2, "2", "Bo")));

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.GRID));

        AnnouncerCue cue = cues(1).get(0);
        assertThat(cue.kind()).isEqualTo("gridCall");
        assertThat(cue.text()).isEqualTo("Heat 1. 2 drivers to the grid.");
        assertThat(cue.route()).isEqualTo("raceCalls");
    }

    @Test
    void aStartSoundsTheHornThenSaysGoAfterIt() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        List<AnnouncerCue> sent = cues(2);
        assertThat(sent.get(0).horn()).isEqualTo("start");
        assertThat(sent.get(1).kind()).isEqualTo("go");
        assertThat(sent.get(1).afterHorn()).isEqualTo("start");
    }

    @Test
    void aStaggerStartCallsTheFirstDriverAtOnceAndSchedulesTheRest() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(
                readiness("STAGGER", 2, slot(1, "1", "Ann"), slot(2, "2", "Bo")));
        scheduling();

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        List<AnnouncerCue> sent = cues(2);
        assertThat(sent.get(1).kind()).isEqualTo("staggerCall");
        assertThat(sent.get(1).text()).isEqualTo("Car 1, Ann.");
        ArgumentCaptor<Instant> at = ArgumentCaptor.forClass(Instant.class);
        verify(scheduler).schedule(any(Runnable.class), at.capture());
        assertThat(at.getValue()).isEqualTo(clock.instant().plusSeconds(2));
    }

    @Test
    void aTimedRaceSchedulesItsCountdownFromTheClockAndAResumeSchedulesItAgain() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));
        scheduling();

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        // 120, 60 and 30 seconds before the end, and "time" at zero (600 and 300 are already past)
        verify(scheduler, org.mockito.Mockito.times(4)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void aTimedRaceSoundsOneHornWhenTheTimeIsUpAndNoneAtTheFinish() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));
        when(raceRepository.findById(RACE)).thenReturn(Optional.of(newRace()));
        scheduling();
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, org.mockito.Mockito.atLeastOnce()).schedule(work.capture(), any(Instant.class));
        // The last cue scheduled is the one at the end of the time
        work.getAllValues().get(work.getAllValues().size() - 1).run();

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.FINISHED));

        ArgumentCaptor<AudioMessage> captor = ArgumentCaptor.forClass(AudioMessage.class);
        verify(hub, org.mockito.Mockito.atLeastOnce()).broadcastAudioCue(eq(RACE), captor.capture());
        List<AnnouncerCue> sent = captor.getAllValues().stream().map(AnnouncerCue.class::cast).toList();
        assertThat(sent).extracting(AnnouncerCue::kind).containsSubsequence("startHorn", "go");
        assertThat(sent).filteredOn(c -> "finishHorn".equals(c.kind())).hasSize(1);
        assertThat(sent).filteredOn(c -> "raceFinished".equals(c.kind())).singleElement()
                .satisfies(c -> assertThat(c.afterHorn()).isNull());
    }

    /** Sets up a 5 minute timed race on a running clock and returns what the scheduler was given, in order. */
    private ArgumentCaptor<Runnable> startTimedRace(ClubAudioSettings settings, boolean clockRunning) {
        when(profile.audioSettings()).thenReturn(settings);
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, clockRunning));
        scheduling();
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));
        return ArgumentCaptor.forClass(Runnable.class);
    }

    private static ClubAudioSettings noHornNoCountdown() {
        ClubAudioSettings quiet = org.mockito.Mockito.spy(ClubAudioSettings.defaults());
        doReturn(false).when(quiet).finishHorn();
        doReturn(false).when(quiet).announceCountdown();
        doReturn(false).when(quiet).finalBeeps();
        return quiet;
    }

    @Test
    void timeUpIsPublishedForATimedRaceWithTheFinishHornAndCountdownOff() {
        ArgumentCaptor<Runnable> work = startTimedRace(noHornNoCountdown(), true);
        verify(scheduler, org.mockito.Mockito.atLeastOnce()).schedule(work.capture(), any(Instant.class));

        work.getAllValues().get(work.getAllValues().size() - 1).run();

        verify(publisher).publishEvent(new RaceTimeUpEvent(RACE));
    }

    @Test
    void timeUpIsNotPublishedOnceTheRaceHasFinished() {
        ArgumentCaptor<Runnable> work = startTimedRace(noHornNoCountdown(), true);
        verify(scheduler, org.mockito.Mockito.atLeastOnce()).schedule(work.capture(), any(Instant.class));
        when(raceRepository.findById(RACE)).thenReturn(Optional.of(newRace()));
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.FINISHED));

        work.getAllValues().get(work.getAllValues().size() - 1).run();

        verify(publisher, never()).publishEvent(any(RaceTimeUpEvent.class));
    }

    @Test
    void aRollingStartWaitingForItsFirstCarSetsNoTimerUntilTheClockStarts() {
        startTimedRace(noHornNoCountdown(), false);
        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));

        service.onClockStarted(new RaceClockStartedEvent(RACE));
        ArgumentCaptor<Runnable> handOff = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(handOff.capture(), any(Instant.class));
        handOff.getValue().run();

        ArgumentCaptor<Instant> at = ArgumentCaptor.forClass(Instant.class);
        verify(scheduler, org.mockito.Mockito.times(2)).schedule(any(Runnable.class), at.capture());
        assertThat(at.getAllValues().get(1)).isEqualTo(clock.instant().plusSeconds(300));
    }

    @Test
    void aFirstCarCrossingJustBeforeTheStartIsHandledSetsOnlyOneSetOfTimers() {
        ScheduledFuture<?> first = mock(ScheduledFuture.class);
        doReturn(first).when(scheduler).schedule(any(Runnable.class), any(Instant.class));
        ClubAudioSettings quiet = noHornNoCountdown();
        when(profile.audioSettings()).thenReturn(quiet);
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        service.onClockStarted(new RaceClockStartedEvent(RACE));
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, org.mockito.Mockito.atLeast(2)).schedule(work.capture(), any(Instant.class));
        work.getAllValues().get(work.getAllValues().size() - 1).run();

        // The start's timer was replaced, not left beside the new one
        verify(first).cancel(false);
    }

    @Test
    void aFirstCarCrossingAfterAStopSetsNoTimer() {
        startTimedRace(noHornNoCountdown(), true);
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.STOPPED));
        org.mockito.Mockito.clearInvocations(scheduler);

        service.onClockStarted(new RaceClockStartedEvent(RACE));
        ArgumentCaptor<Runnable> handOff = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(handOff.capture(), any(Instant.class));
        handOff.getValue().run();

        verify(scheduler, org.mockito.Mockito.times(1)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void aFirstCarCrossingAfterARestartSetsNoTimer() {
        startTimedRace(noHornNoCountdown(), true);
        service.onRaceRestarted(new RaceRestartedEvent(RACE));
        org.mockito.Mockito.clearInvocations(scheduler);

        service.onClockStarted(new RaceClockStartedEvent(RACE));
        ArgumentCaptor<Runnable> handOff = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(handOff.capture(), any(Instant.class));
        handOff.getValue().run();

        verify(scheduler, org.mockito.Mockito.times(1)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void aRestartCancelsTheWaitingTimerSoNoTimeUpFires() {
        ScheduledFuture<?> waiting = mock(ScheduledFuture.class);
        doReturn(waiting).when(scheduler).schedule(any(Runnable.class), any(Instant.class));
        ClubAudioSettings quiet = noHornNoCountdown();
        when(profile.audioSettings()).thenReturn(quiet);
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        service.onRaceRestarted(new RaceRestartedEvent(RACE));

        verify(waiting).cancel(false);
    }

    @Test
    void aTimedRaceFinishedByHandBeforeItsTimeStillSoundsTheHornAtTheFinish() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(1, "1", "Ann")));
        when(clockService.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clockService.clockOf(anyLong(), eq(RaceStatus.RUNNING), any()))
                .thenReturn(new RaceClockDto(RACE, "RUNNING", 0, 300_000L, 300_000L, true));
        when(raceRepository.findById(RACE)).thenReturn(Optional.of(newRace()));
        scheduling();
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.FINISHED));

        ArgumentCaptor<AudioMessage> captor = ArgumentCaptor.forClass(AudioMessage.class);
        verify(hub, org.mockito.Mockito.atLeastOnce()).broadcastAudioCue(eq(RACE), captor.capture());
        List<AnnouncerCue> sent = captor.getAllValues().stream().map(AnnouncerCue.class::cast).toList();
        assertThat(sent).filteredOn(c -> "finishHorn".equals(c.kind())).hasSize(1);
        assertThat(sent).filteredOn(c -> "raceFinished".equals(c.kind())).singleElement()
                .satisfies(c -> assertThat(c.afterHorn()).isEqualTo("finish"));
    }

    @Test
    void aStopSaysSoAndAFinishAfterItSoundsTheHornThenTheLine() {
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.STOPPED));
        when(raceRepository.findById(RACE)).thenReturn(Optional.of(newRace()));
        scheduling();

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.FINISHED));

        List<AnnouncerCue> sent = cues(3);
        assertThat(sent).extracting(AnnouncerCue::kind).containsExactly("stop", "finishHorn", "raceFinished");
        assertThat(sent.get(2).afterHorn()).isEqualTo("finish");
    }

    @Test
    void anAbandonedRaceGetsTheAbandonLineAndNoHorn() {
        Race race = newRace();
        race.setAbandonedAt(clock.instant());
        when(raceRepository.findById(RACE)).thenReturn(Optional.of(race));
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1));
        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.RUNNING));

        service.onRaceStatusChanged(new RaceStatusChangedEvent(this, RACE, RaceStatus.FINISHED));

        verify(hub, never()).broadcastAudioCue(eq(RACE), org.mockito.ArgumentMatchers.argThat(
                c -> c instanceof AnnouncerCue a && "finishHorn".equals(a.kind())));
    }

    @Test
    void aCarTakingTheFlagIsCalledByNumberAndName() {
        when(raceControl.preRaceReadiness(RACE)).thenReturn(readiness("GRID", 1, slot(5, "12", "Cy")));

        service.onCarFinished(new CarFinishedEvent(RACE, 5L));

        AnnouncerCue cue = cues(1).get(0);
        assertThat(cue.text()).isEqualTo("Car 12, Cy.");
        assertThat(cue.clipKey()).isEqualTo("car-finish-5");
    }
}
