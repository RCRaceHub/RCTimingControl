package dev.monkeypatch.rctiming.domain.race;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The one rule that orders a timed race (#1055): laps, then time, no time last, dead heats. */
class RaceOrderTest {

    private record Car(String name, int laps, long timeMs) {}

    private static List<String> order(Car... cars) {
        List<Car> sorted = new ArrayList<>(List.of(cars));
        sorted.sort(RaceOrder.comparator(Car::laps, Car::timeMs));
        return sorted.stream().map(Car::name).toList();
    }

    @Test
    void mostLapsWinsBeforeTimeIsLooked() {
        assertThat(order(new Car("fast", 9, 250_000), new Car("slow", 10, 300_000)))
                .containsExactly("slow", "fast");
    }

    @Test
    void onTheSameLapsTheShorterTimeWins() {
        assertThat(order(new Car("b", 10, 301_000), new Car("a", 10, 300_000))).containsExactly("a", "b");
    }

    @Test
    void aCarWithNoRecordedTimeGoesBehindEveryCarOnItsLapsButNotOnMoreLaps() {
        assertThat(order(new Car("none", 10, 0), new Car("timed", 10, 300_000), new Car("more", 11, 0)))
                .containsExactly("more", "timed", "none");
    }

    @Test
    void equalCarsKeepTheirEarlierOrder() {
        assertThat(order(new Car("first", 10, 300_000), new Car("second", 10, 300_000)))
                .containsExactly("first", "second");
    }

    @Test
    void deadHeatNeedsTheSameLapsAndTheSameRecordedTime() {
        assertThat(RaceOrder.deadHeat(10, 300_000, 10, 300_000)).isTrue();
        assertThat(RaceOrder.deadHeat(10, 300_000, 9, 300_000)).isFalse();
        assertThat(RaceOrder.deadHeat(10, 300_000, 10, 300_010)).isFalse();
        assertThat(RaceOrder.deadHeat(0, 0, 0, 0)).isFalse();
    }
}
