package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The per-round random draw (#1156): percentage, once only, do-not-starts left out. */
class ScrutineeringPickServiceTest {

    private final ScrutineeringPickRepository picks = mock(ScrutineeringPickRepository.class);
    private final ScrutineeringChecklistService checklists = mock(ScrutineeringChecklistService.class);
    private final RaceRepository races = mock(RaceRepository.class);
    private final RaceEntryRepository raceEntries = mock(RaceEntryRepository.class);
    private final RandomGenerator alwaysFirst = new FixedRandom();
    private ScrutineeringPickService service;

    @BeforeEach
    void setUp() {
        service = new ScrutineeringPickService(picks, checklists, races, raceEntries,
                mock(AuditService.class),
                mock(dev.monkeypatch.rctiming.domain.race.RoundRepository.class),
                mock(dev.monkeypatch.rctiming.domain.event.EventRepository.class),
                mock(dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService.class), alwaysFirst);
        Race heat1 = race(1L);
        Race heat2 = race(2L);
        when(races.findByRoundIdOrderBySequenceInRound(9L)).thenReturn(List.of(heat1, heat2));
        List<RaceEntry> first = entries(1L, 10, 0, false);
        first.add(entry(99L, true));
        when(raceEntries.findByRaceIdOrderByGridPosition(1L)).thenReturn(first);
        when(raceEntries.findByRaceIdOrderByGridPosition(2L)).thenReturn(entries(2L, 10, 100, false));
        ScrutineeringItem random = new ScrutineeringItem();
        random.setId(50L);
        random.setApplies(ScrutineeringApplies.RANDOM);
        random.setRandomPercent(10);
        ScrutineeringItem everyone = new ScrutineeringItem();
        everyone.setId(51L);
        when(checklists.forEventClass(5L)).thenReturn(List.of(random, everyone));
    }

    @Test
    void oneInTenOfTheWholeRoundIsPickedAcrossItsHeatsAndNeverADriverWhoWillNotStart() {
        service.ensureDrawn(9L);

        ArgumentCaptor<ScrutineeringPick> saved = ArgumentCaptor.forClass(ScrutineeringPick.class);
        verify(picks, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(ScrutineeringPick::getItemId).containsOnly(50L);
        assertThat(saved.getAllValues()).extracting(ScrutineeringPick::getEntryId)
                .doesNotContain(99L).hasSize(2);
        verify(picks).markDrawn(9L, 50L);
    }

    @Test
    void aRoundAlreadyDrawnIsLeftAlone() {
        when(picks.isDrawn(9L, 50L)).thenReturn(true);

        service.ensureDrawn(9L);

        verify(picks, never()).save(any());
        verify(picks, never()).markDrawn(eq(9L), any());
    }

    private static Race race(long id) {
        Race race = new Race();
        race.setId(id);
        race.setEventClassId(5L);
        return race;
    }

    private static List<RaceEntry> entries(long raceId, int count, long firstEntryId, boolean dns) {
        List<RaceEntry> list = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(entry(firstEntryId + i + 1, dns));
        }
        return list;
    }

    private static RaceEntry entry(long entryId, boolean dns) {
        RaceEntry re = new RaceEntry();
        re.setEntryId(entryId);
        re.setDns(dns);
        return re;
    }

    /** A generator that always answers 0, so the first driver left in the pool is the one picked. */
    private static final class FixedRandom implements RandomGenerator {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public int nextInt(int bound) {
            return 0;
        }
    }
}
