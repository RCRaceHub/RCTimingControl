package dev.monkeypatch.rctiming.domain.result;

import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto.ResultRow;
import dev.monkeypatch.rctiming.query.boards.FinalsBoardDto;
import dev.monkeypatch.rctiming.query.boards.PodiumBoardDto;
import dev.monkeypatch.rctiming.query.racecontrol.FinalLegsDto;
import dev.monkeypatch.rctiming.query.racecontrol.FinalsRoundsDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class PodiumBoardServiceTest {

    private static ResultRow row(int pos, long competitor, String name) {
        return new ResultRow(pos, competitor, competitor, name, String.valueOf(pos), 20, 300_000L, 14_000L, null,
                null, null, false);
    }

    private static FinalsBoardDto.Final done(String letter, ResultRow... rows) {
        return new FinalsBoardDto.Final(letter, RaceStatus.FINISHED, false, List.of(rows), null, null);
    }

    private static FinalsBoardDto.Final pending(String letter) {
        return new FinalsBoardDto.Final(letter, RaceStatus.PENDING, false, List.of(), null, null);
    }

    @Test
    void thePodiumIsTheFirstThreeOfTheAFinalAndCategoryLeadersLookThroughEveryFinal() {
        var cls = new FinalsBoardDto.ClassFinals(1L, "1/10 Buggy", 2, 2, List.of(
                done("A", row(1, 1, "Ann"), row(2, 2, "Bob"), row(3, 3, "Cy"), row(4, 4, "Di")),
                done("B", row(1, 5, "Ed"), row(2, 6, "Flo"))), null);
        Map<Long, List<String>> tags = Map.of(
                3L, List.of("Vet"), 4L, List.of("Junior", "Vet"), 5L, List.of("junior"), 6L, List.of("Junior"));

        PodiumBoardDto.ClassPodium out = PodiumBoardService.build(List.of(cls), tags).get(0);

        assertThat(out.complete()).isTrue();
        assertThat(out.podium()).extracting(PodiumBoardDto.Place::driverName).containsExactly("Ann", "Bob", "Cy");
        assertThat(out.categoryLeaders()).extracting(PodiumBoardDto.CategoryLeader::category,
                        PodiumBoardDto.CategoryLeader::driverName, PodiumBoardDto.CategoryLeader::overallPosition)
                .containsExactly(tuple("Junior", "Di", 4),
                        tuple("Vet", "Cy", 3));
    }

    /** Finals run in rounds are placed from the combined result, and a driver who never started takes no place. */
    @Test
    void aClassRunInRoundsOfFinalsTakesItsPodiumFromTheCombinedResult() {
        var rounds = new FinalsRoundsDto(1L, "Stock", 2, 0, List.of(1, 2), true, List.of(
                combined(1, "Bob", 20), combined(2, "Ann", 20), combined(3, "Cy", 0)));
        var cls = new FinalsBoardDto.ClassFinals(1L, "Stock", 2, 2,
                List.of(done("A", row(1, 1, "Ann"), row(2, 2, "Bob"))), rounds);

        PodiumBoardDto.ClassPodium out = PodiumBoardService.build(List.of(cls), Map.of()).get(0);

        assertThat(out.podium()).extracting(PodiumBoardDto.Place::driverName).containsExactly("Bob", "Ann");
    }

    private static FinalLegsDto.Row combined(int position, String name, int laps) {
        return new FinalLegsDto.Row(position, position, (long) position, name, null, position, laps, 300_000L,
                List.of(position, position), List.of(true, true));
    }

    @Test
    void aClassWhoseAFinalIsStillToRunIsLeftOutEvenIfALowerFinalHasFinished() {
        var notStarted = new FinalsBoardDto.ClassFinals(1L, "Stock", 0, 1, List.of(pending("A")), null);
        var bOnly = new FinalsBoardDto.ClassFinals(2L, "Modified", 1, 2,
                List.of(pending("A"), done("B", row(1, 9, "Gus"))), null);

        // The B winner is not placed against an A final still to run
        assertThat(PodiumBoardService.build(List.of(notStarted, bOnly), Map.of(9L, List.of("Vet")))).isEmpty();
    }

    @Test
    void aClassWithALowerFinalStillToRunIsNotComplete() {
        var cls = new FinalsBoardDto.ClassFinals(1L, "Stock", 1, 2,
                List.of(done("A", row(1, 1, "Ann")), pending("B")), null);

        PodiumBoardDto.ClassPodium out = PodiumBoardService.build(List.of(cls), Map.of()).get(0);

        assertThat(out.complete()).isFalse();
        assertThat(out.podium()).extracting(PodiumBoardDto.Place::driverName).containsExactly("Ann");
    }

    @Test
    void anAbandonedAFinalIsFlaggedAndADnfNeverTakesAPodiumPlaceOrLeadsACategory() {
        var abandoned = new FinalsBoardDto.ClassFinals(1L, "Stock", 2, 2, List.of(
                new FinalsBoardDto.Final("A", RaceStatus.FINISHED, true, List.of(), null, null),
                done("B", row(1, 5, "Ed"))), null);
        var withDnf = new FinalsBoardDto.ClassFinals(2L, "Modified", 1, 1, List.of(done("A",
                row(1, 1, "Ann"),
                new ResultRow(2, 2, 2L, "Bob", "2", 3, 300_000L, 14_000L, null, null, null, true),
                row(3, 3, "Cy"))), null);

        List<PodiumBoardDto.ClassPodium> out = PodiumBoardService.build(List.of(abandoned, withDnf),
                Map.of(2L, List.of("Junior"), 3L, List.of("Junior")));

        assertThat(out.get(0).aFinalAbandoned()).isTrue();
        assertThat(out.get(0).podium()).isEmpty();
        assertThat(out.get(1).podium()).extracting(PodiumBoardDto.Place::driverName).containsExactly("Ann", "Cy");
        assertThat(out.get(1).categoryLeaders()).extracting(PodiumBoardDto.CategoryLeader::driverName)
                .containsExactly("Cy");
    }

    @Test
    void aCarThatDidNotStartNeverTakesAPodiumPlace() {
        var cls = new FinalsBoardDto.ClassFinals(1L, "Stock", 1, 1, List.of(done("A",
                row(1, 1, "Ann"),
                new ResultRow(2, 2, 2L, "Bob", "2", 0, 0L, null, null, null, null, false).withDns(true))), null);

        PodiumBoardDto.ClassPodium out = PodiumBoardService.build(List.of(cls), Map.of()).get(0);

        assertThat(out.podium()).extracting(PodiumBoardDto.Place::driverName).containsExactly("Ann");
    }
}
