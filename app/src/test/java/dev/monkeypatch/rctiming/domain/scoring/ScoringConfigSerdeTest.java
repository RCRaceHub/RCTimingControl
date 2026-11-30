package dev.monkeypatch.rctiming.domain.scoring;

import dev.monkeypatch.rctiming.TestJson;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ScoringConfigSerdeTest {

    private final ObjectMapper jsonMapper = TestJson.mapper();

    @Test
    void aRaceSystemSavedBeforeTheWinnerSwitchesReadsBothAsFalse() throws JacksonException {
        String old = "{\"type\":\"BRCA\",\"bestHeatsCount\":2,\"splitTiedPlaces\":true,\"maxRaceWindowSeconds\":390,"
                + "\"finalLegs\":3,\"legsCounted\":2,\"carsPerFinal\":10,\"fillTopFirst\":true}";

        RaceScoringConfig config = (RaceScoringConfig) jsonMapper.readValue(old, ScoringConfig.class);

        assertThat(config.winnerScoresZeroInQualifying()).isFalse();
        assertThat(config.winnerScoresZeroInLegs()).isFalse();
        assertThat(config.brcaQualifying()).isTrue();
    }

    @Test
    void aRoarSystemRoundTripsAndScoresLikeBrcaForTheTieBreak() throws JacksonException {
        RaceScoringConfig roar = new RaceScoringConfig.Roar(2, false, 0, 3, 2, 10, true, true, true);
        roar.validate();

        ScoringConfig back = jsonMapper.readValue(jsonMapper.writeValueAsString(roar), ScoringConfig.class);

        assertThat(back).isEqualTo(roar);
        assertThat(((RaceScoringConfig) back).brcaQualifying()).isTrue();
        assertThat(jsonMapper.writeValueAsString(roar)).contains("\"type\":\"ROAR\"");
    }

    @Test
    void anEfraSystemRoundTripsWithItsOwnTypeAndTheSitOutSwitch() throws JacksonException {
        RaceScoringConfig efra = new RaceScoringConfig.Efra(3, false, 0, 3, 2, 10, true, true, false, true);
        efra.validate();

        ScoringConfig back = jsonMapper.readValue(jsonMapper.writeValueAsString(efra), ScoringConfig.class);

        assertThat(back).isEqualTo(efra);
        assertThat(((RaceScoringConfig) back).doubleWinnerSitsOut()).isTrue();
        assertThat(jsonMapper.writeValueAsString(efra)).contains("\"type\":\"EFRA\"");
    }

    @Test
    void aPointsFinalsFormatSavedBeforeTheSwitchesReadsThemAsFalse() throws JacksonException {
        String old = "{\"type\":\"POINTS_FINALS\",\"qualifyingHeats\":3,\"finalsCount\":2,\"finalDurationMinutes\":5,"
                + "\"heatDurationMinutes\":5,\"qualifyingStartType\":\"GRID\",\"finalsStartType\":\"GRID\","
                + "\"qualifyingType\":\"ROUND_BY_ROUND\",\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":5,"
                + "\"finalLegs\":3,\"legsCounted\":2}";

        PointsFinalsConfig config = (PointsFinalsConfig) jsonMapper.readValue(old, RaceFormatConfig.class);

        assertThat(config.winnerScoresZeroInQualifying()).isFalse();
        assertThat(config.winnerScoresZeroInLegs()).isFalse();
        assertThat(config.finalLegs()).isEqualTo(3);
    }
}
