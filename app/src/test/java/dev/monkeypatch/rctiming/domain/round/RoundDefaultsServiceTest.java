package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.StartType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The round generator's starting numbers come from the classes' formats, and a class with no format is no problem. */
class RoundDefaultsServiceTest {

    private final EventClassRepository eventClasses = mock(EventClassRepository.class);
    private final RaceFormatService formats = mock(RaceFormatService.class);
    private final RoundDefaultsService service =
            new RoundDefaultsService(mock(EventRepository.class), eventClasses, formats);

    private static EventClass classWith(long id, PointsFinalsConfig snapshot) {
        EventClass ec = new EventClass();
        ec.setId(id);
        ec.setConfigSnapshot(snapshot);
        return ec;
    }

    private static PointsFinalsConfig points(int heats, int finals) {
        return new PointsFinalsConfig(heats, finals, 5, 5, StartType.GRID, StartType.GRID, QualifyingType.FTQ, 0, 5);
    }

    @Test
    void takesTheMostQualifyingHeatsAndEachClassesFinals() {
        EventClass a = classWith(1, points(4, 3));
        EventClass b = classWith(2, points(6, 1));
        when(eventClasses.findByEventId(9L)).thenReturn(List.of(a, b));
        when(formats.getEffectiveConfig(any())).thenAnswer(i -> ((EventClass) i.getArgument(0)).getConfigSnapshot());
        when(formats.staggerIntervalSeconds(any())).thenReturn(5);

        var defaults = service.forEvent(9L);

        assertThat(defaults.qualifyingRounds()).isEqualTo(6);
        assertThat(defaults.classes()).extracting(RoundDefaultsService.ClassDefaults::finalsCount)
                .containsExactly(3, 1);
    }

    @Test
    void heatSizeFollowsTheLargestHeatTheClassesFormatsAllow() {
        EventClass a = classWith(1, points(4, 3));
        when(eventClasses.findByEventId(9L)).thenReturn(List.of(a));
        when(formats.getEffectiveConfig(any())).thenAnswer(i -> ((EventClass) i.getArgument(0)).getConfigSnapshot());
        when(formats.staggerIntervalSeconds(any())).thenReturn(5);

        var defaults = service.forEvent(9L);

        assertThat(defaults.maxCarsPerHeat()).isEqualTo(a.getConfigSnapshot().maxCarsPerHeat());
        assertThat(defaults.sources().maxCarsPerHeat()).contains("format");
    }

    @Test
    void aClassWithNoFormatTakesTheStandardNumbers() {
        when(eventClasses.findByEventId(9L)).thenReturn(List.of(classWith(1, null)));
        when(formats.staggerIntervalSeconds(any())).thenReturn(1);

        var defaults = service.forEvent(9L);

        assertThat(defaults.qualifyingRounds()).isEqualTo(RoundDefaultsService.DEFAULT_QUALIFYING_ROUNDS);
        assertThat(defaults.classes().get(0).finalsCount()).isEqualTo(RoundDefaultsService.DEFAULT_FINALS);
    }
}
