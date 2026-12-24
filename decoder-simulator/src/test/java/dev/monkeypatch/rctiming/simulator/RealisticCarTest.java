package dev.monkeypatch.rctiming.simulator;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class RealisticCarTest {

    private static List<RealisticCar.Read> laps(long seed, int count) {
        RealisticCar car = new RealisticCar("1000001", 12_000, 0, new Random(seed));
        List<RealisticCar.Read> reads = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            reads.add(car.cross());
        }
        return reads;
    }

    @Test
    void sameSeedGivesTheSameLaps() {
        assertThat(laps(5, 50)).isEqualTo(laps(5, 50));
    }

    @Test
    void lapsHaveALongTailAndMostAreNearTheTypicalTime() {
        List<RealisticCar.Read> reads = laps(11, 2000);
        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < reads.size(); i++) {
            gaps.add(reads.get(i).timeMs() - reads.get(i - 1).timeMs());
        }
        long near = gaps.stream().filter(g -> g > 7_000 && g < 20_000).count();
        long longGaps = gaps.stream().filter(g -> g > 60_000).count();
        long quick = gaps.stream().filter(g -> g < 12_000 * 0.55).count();
        assertThat(near).isGreaterThan(gaps.size() * 8L / 10);
        // Real laps are tight on the fast side: a lap far shorter than the typical one does not come from the lap model
        assertThat(quick).isZero();
        assertThat(longGaps).isBetween(5L, 100L);
    }

    @Test
    void readsStayInTheDecoderRangesAndSomeAreWeak() {
        List<RealisticCar.Read> reads = laps(3, 2000);
        assertThat(reads).allSatisfy(r -> {
            assertThat(r.hits()).isBetween(2, 408);
            assertThat(r.strength()).isBetween(60, 214);
        });
    }

    @Test
    void aGhostReadComesTwoAndAHalfToFiveSecondsAfterTheRealOne() {
        RealisticCar car = new RealisticCar("1000001", 12_000, 0, new Random(1));
        RealisticCar.Read ghost = car.ghostAfter(100_000);
        assertThat(ghost.ghost()).isTrue();
        assertThat(ghost.timeMs()).isBetween(102_500.0, 105_000.0);
        assertThat(ghost.strength()).isLessThan(100);
    }

    @Test
    void passingLineHasTheDecoderFieldsInOrder() {
        String line = RealisticMode.passing(7, "1000001", new RealisticCar.Read(12_345, 90, 160, false), 0, new Random(1));
        String[] f = line.split("\t");
        assertThat(f).hasSize(9);
        assertThat(f[0]).isEqualTo("@");
        assertThat(f[3]).isEqualTo("1000001");
        assertThat(f[5]).isEqualTo("90");
        assertThat(f[6]).isEqualTo("160");
    }
}
