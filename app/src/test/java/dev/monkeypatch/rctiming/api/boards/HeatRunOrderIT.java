package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorService;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.domain.round.HeatRunOrderService;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Running a pending heat later in the run order (#838). Lives here to reuse {@link BoardFixtures}. */
class HeatRunOrderIT extends AbstractIntegrationTest {

    @Autowired HeatRunOrderService service;
    @Autowired RunOrderQuery runOrderQuery;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;
    @Autowired RoundRepository roundRepository;
    @Autowired RaceRepository raceRepository;
    @Autowired EntryRepository entryRepository;
    @Autowired RaceEntryRepository raceEntryRepository;
    @Autowired CompetitorService competitorService;

    private BoardFixtures fx;

    @BeforeEach
    void setUp() {
        fx = new BoardFixtures(eventRepository, racingClassRepository, eventClassRepository,
                roundRepository, raceRepository, entryRepository, raceEntryRepository, competitorService);
    }

    @AfterEach
    void tearDown() {
        fx.cleanUp();
    }

    private List<String> order() {
        return runOrderQuery.findForEvent(fx.event.getId()).stream()
                .map(i -> i.roundType().charAt(0) + "" + i.roundNumber() + "." + i.heatNumber()).toList();
    }

    @Test
    void aHeatCanRunAfterALaterHeatOfItsRound() {
        Round q1 = fx.round(RoundType.QUALIFIER, 1, 1);
        Race h1 = fx.race(q1, 1, RaceStatus.PENDING);
        Race h2 = fx.race(q1, 2, RaceStatus.PENDING);
        Race h3 = fx.race(q1, 3, RaceStatus.PENDING);

        service.moveLater(Actor.system("test"), h1.getId(), h3.getId(, false), false);

        assertThat(order()).containsExactly("Q1.2", "Q1.3", "Q1.1");
        assertThat(raceRepository.getOrThrow(h2.getId()).getRunRank()).isEqualTo(1);
    }

    @Test
    void aHeatCannotMoveEarlierOrToItself() {
        Round q1 = fx.round(RoundType.QUALIFIER, 1, 1);
        Race h1 = fx.race(q1, 1, RaceStatus.PENDING);
        Race h2 = fx.race(q1, 2, RaceStatus.PENDING);

        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), h2.getId(), h1.getId(, false)))
                .isInstanceOf(StateConflictException.class);
        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), h1.getId(), h1.getId(, false)))
                .isInstanceOf(StateConflictException.class);
    }

    @Test
    void aHeatThatHasBeenCalledOrFinishedCannotMoveOrBeMovedPast() {
        Round q1 = fx.round(RoundType.QUALIFIER, 1, 1);
        Race h1 = fx.race(q1, 1, RaceStatus.GRID);
        Race h2 = fx.race(q1, 2, RaceStatus.PENDING);
        Race h3 = fx.race(q1, 3, RaceStatus.PENDING);

        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), h1.getId(), h3.getId(, false)))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("restart");
        h3.setStatus(RaceStatus.FINISHED);
        fx.save(h3);
        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), h2.getId(), h3.getId(, false)))
                .isInstanceOf(StateConflictException.class);
    }

    @Test
    void aRunningHeatIsRestartedAndMovedWhenAskedAndLeftAloneWhenTheMoveIsRefused() {
        Round q1 = fx.round(RoundType.QUALIFIER, 1, 1);
        Race h1 = fx.race(q1, 1, RaceStatus.RUNNING);
        Race h2 = fx.race(q1, 2, RaceStatus.PENDING);
        Race q2h1 = fx.race(fx.round(RoundType.QUALIFIER, 2, 2), 1, RaceStatus.PENDING);

        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), h1.getId(), q2h1.getId(, false), true))
                .isInstanceOf(StateConflictException.class);
        assertThat(raceRepository.getOrThrow(h1.getId()).getStatus()).isEqualTo(RaceStatus.RUNNING);

        service.moveLater(Actor.system("test"), h1.getId(), h2.getId(, false), true);
        assertThat(raceRepository.getOrThrow(h1.getId()).getStatus()).isEqualTo(RaceStatus.PENDING);
        assertThat(order()).containsExactly("Q1.2", "Q1.1", "Q2.1");
    }

    @Test
    void aHeatCannotPassARaceOfItsClassFromALaterRound() {
        Race q1h1 = fx.race(fx.round(RoundType.QUALIFIER, 1, 1), 1, RaceStatus.PENDING);
        Race q2h1 = fx.race(fx.round(RoundType.QUALIFIER, 2, 2), 1, RaceStatus.PENDING);

        assertThatThrownBy(() -> service.moveLater(Actor.system("test"), q1h1.getId(), q2h1.getId(, false)))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("stay after");
        assertThat(order()).containsExactly("Q1.1", "Q2.1");
    }
}
