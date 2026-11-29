package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettings;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.query.racecontrol.RaceCandidateDto;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintDto;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintDto.Kind;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintQuery;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderUseDto;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransponderHintServiceTest {

    private static final String NUMBER = "1234567";

    @Mock TransponderHintQuery query;
    @Mock RaceRepository raceRepository;
    @Mock LapTimingService lapTimingService;
    @Mock LiveRaceState state;
    @Mock ClubProfileService clubProfileService;

    private TransponderHintService service;

    @BeforeEach
    void setUp() {
        service = new TransponderHintService(query, raceRepository, lapTimingService, clubProfileService);
        lenient().when(clubProfileService.liveTimingSettings()).thenReturn(LiveTimingSettings.defaults());
    }

    private void raceExists() {
        Race race = new Race();
        race.setStatus(RaceStatus.RUNNING);
        when(raceRepository.findById(7L)).thenReturn(Optional.of(race));
    }

    private void noLiveState() {
        when(lapTimingService.peek(7L)).thenReturn(Optional.empty());
    }

    private static RaceCandidateDto candidate(long entryId, long competitorId, String name, String car) {
        return new RaceCandidateDto(entryId, competitorId, name, car);
    }

    private static TransponderUseDto entryUse(long competitorId, String name, String cls, String event, String date) {
        return new TransponderUseDto(competitorId, name, cls, event, date, false);
    }

    @Test
    void aDriverWhoUsedTheNumberBeforeAndIsInTheRaceComesFirstWithTheirEntryToLink() {
        raceExists();
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of(
                candidate(1, 10, "Ann", "1"), candidate(2, 20, "Dave", "2"), candidate(3, 30, "Bob", "3"),
                candidate(4, 40, "Cy", "4")));
        when(query.usesOf(NUMBER)).thenReturn(List.of(
                entryUse(99, "Zed", "4WD", "Round 1", "2026-09-01"),
                entryUse(20, "Dave", "4WD Buggy", "Round 3", "2026-10-12")));

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).hasSize(2);
        assertThat(hints.get(0).driverName()).isEqualTo("Dave");
        assertThat(hints.get(0).entryId()).isEqualTo(2L);
        assertThat(hints.get(0).carNumber()).isEqualTo("2");
        assertThat(hints.get(0).kind()).isEqualTo(Kind.USED_BEFORE);
        assertThat(hints.get(0).detail()).isEqualTo("Used it before: 4WD Buggy, Round 3 (2026-10-12)");
        assertThat(hints.get(1).driverName()).isEqualTo("Zed");
        assertThat(hints.get(1).entryId()).isNull();
    }

    @Test
    void aDriverAlreadyBeingTimedIsNotOfferedToLink() {
        raceExists();
        when(lapTimingService.peek(7L)).thenReturn(Optional.of(state));
        when(state.timedEntryIds()).thenReturn(Set.of(2L));
        when(query.raceCandidates(7L)).thenReturn(List.of(
                candidate(1, 10, "Ann", "1"), candidate(2, 20, "Dave", "2"), candidate(3, 30, "Bob", "3"),
                candidate(4, 40, "Cy", "4"), candidate(5, 50, "Di", "5")));
        when(query.usesOf(NUMBER)).thenReturn(List.of(entryUse(20, "Dave", null, "Round 3", null)));

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).hasSize(1);
        assertThat(hints.get(0).entryId()).isNull();
        assertThat(hints.get(0).detail()).isEqualTo("Used it before: Round 3");
    }

    @Test
    void severalEarlierUsesByOneDriverGiveOneHintFromTheNewest() {
        raceExists();
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of());
        when(query.usesOf(NUMBER)).thenReturn(List.of(
                entryUse(20, "Dave", "2WD", "Round 5", "2026-11-01"),
                entryUse(20, "Dave", "4WD", "Round 3", "2026-10-12")));

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).hasSize(1);
        assertThat(hints.get(0).detail()).contains("Round 5");
    }

    @Test
    void aPracticeNamingIsSuggestedAsAPracticeHint() {
        raceExists();
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of(
                candidate(1, 10, "Ann", "1"), candidate(2, 20, "Dave", "2"),
                candidate(3, 30, "Bob", "3"), candidate(4, 40, "Cy", "4")));
        when(query.usesOf(NUMBER)).thenReturn(List.of(
                new TransponderUseDto(10, "Ann", null, "Saturday practice", null, true)));

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).hasSize(1);
        assertThat(hints.get(0).kind()).isEqualTo(Kind.PRACTICE);
        assertThat(hints.get(0).entryId()).isEqualTo(1L);
        assertThat(hints.get(0).detail()).isEqualTo("Named on this number in practice: Saturday practice");
    }

    @Test
    void whenOnlyAFewCarsHaveNotCrossedTheLineTheyAreSuggestedByElimination() {
        raceExists();
        when(lapTimingService.peek(7L)).thenReturn(Optional.of(state));
        when(state.timedEntryIds()).thenReturn(Set.of(1L, 3L));
        when(query.raceCandidates(7L)).thenReturn(List.of(
                candidate(1, 10, "Ann", "1"), candidate(2, 20, "Dave", "2"), candidate(3, 30, "Bob", "3")));
        when(query.usesOf(NUMBER)).thenReturn(List.of());

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).hasSize(1);
        assertThat(hints.get(0).kind()).isEqualTo(Kind.NOT_SEEN_YET);
        assertThat(hints.get(0).entryId()).isEqualTo(2L);
    }

    @Test
    void eliminationIsSilentWhileManyCarsAreStillToCross() {
        raceExists();
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of(
                candidate(1, 10, "Ann", "1"), candidate(2, 20, "Dave", "2"),
                candidate(3, 30, "Bob", "3"), candidate(4, 40, "Cy", "4")));
        when(query.usesOf(NUMBER)).thenReturn(List.of());

        assertThat(service.hintsFor(7L, NUMBER)).isEmpty();
    }

    @Test
    void aDriverAlreadyHintedFromHistoryIsNotRepeatedByElimination() {
        raceExists();
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of(candidate(2, 20, "Dave", "2")));
        when(query.usesOf(NUMBER)).thenReturn(List.of(entryUse(20, "Dave", null, "Round 3", null)));

        List<TransponderHintDto> hints = service.hintsFor(7L, NUMBER);

        assertThat(hints).extracting(TransponderHintDto::kind).containsExactly(Kind.USED_BEFORE);
    }

    @Test
    void eliminationIsSilentBeforeTheRaceStarts() {
        Race race = new Race();
        race.setStatus(RaceStatus.GRID);
        when(raceRepository.findById(7L)).thenReturn(Optional.of(race));
        noLiveState();
        when(query.raceCandidates(7L)).thenReturn(List.of(candidate(1, 10, "Ann", "1")));
        when(query.usesOf(NUMBER)).thenReturn(List.of());

        assertThat(service.hintsFor(7L, NUMBER)).isEmpty();
    }

    @Test
    void whenTheClubSwitchesHintsOffThereAreNoHintsAndNoLookup() {
        raceExists();
        LiveTimingSettings defaults = LiveTimingSettings.defaults();
        when(clubProfileService.liveTimingSettings()).thenReturn(new LiveTimingSettings(
                defaults.battleGapMs(), defaults.battleTrendMsPerLap(), defaults.battleFastMsPerLap(),
                defaults.battleHoldLaps(), defaults.closeGapMs(), defaults.lateMarginMs(),
                defaults.truncateToHundredths(), false, defaults.hiddenRowIcons()));

        assertThat(service.hintsFor(7L, NUMBER)).isEmpty();
        verifyNoInteractions(query, lapTimingService);
    }

    @Test
    void hintsAreOnUntilTheClubChangesTheSetting() {
        assertThat(LiveTimingSettings.defaults().transponderHints()).isTrue();
    }

    @Test
    void aRaceThatDoesNotExistIsNotFound() {
        when(raceRepository.findById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.hintsFor(7L, NUMBER)).isInstanceOf(EntityNotFoundException.class);
    }
}
