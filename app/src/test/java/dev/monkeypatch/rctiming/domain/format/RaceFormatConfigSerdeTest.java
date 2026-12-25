package dev.monkeypatch.rctiming.domain.format;

import dev.monkeypatch.rctiming.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.InvalidTypeIdException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RaceFormatConfigSerdeTest {

    private ObjectMapper jsonMapper;
    private ObjectMapper yamlMapper;

    @BeforeEach
    void setUp() {
        jsonMapper = TestJson.mapper();
        yamlMapper = TestJson.yamlMapper();
    }

    @Test
    void timedRaceConfig_roundTrips_throughJson() throws JacksonException {
        TimedRaceConfig original = new TimedRaceConfig(5, StartType.STAGGER, QualifyingType.FTQ, 2, 3);

        String json = jsonMapper.writeValueAsString(original);
        RaceFormatConfig deserialized = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(deserialized).isInstanceOf(TimedRaceConfig.class);
        assertThat(json).contains("\"type\":\"TIMED\"");
        TimedRaceConfig result = (TimedRaceConfig) deserialized;
        assertThat(result.durationMinutes()).isEqualTo(5);
        assertThat(result.startType()).isEqualTo(StartType.STAGGER);
        assertThat(result.qualifyingType()).isEqualTo(QualifyingType.FTQ);
    }

    @Test
    void consecutiveLaps_roundTripsClampsAndDefaultsToThreeWhenAbsent() throws JacksonException {
        RaceFormatConfig timed = new TimedRaceConfig(5, StartType.STAGGER, QualifyingType.CONSECUTIVE_LAPS, 2, 3, null,
                JumpStartRule.LOSE_EARLY_LAP, 5);
        RaceFormatConfig bump = new BumpUpConfig(3, 5, 0, 10, 2, StartType.STAGGER, StartType.GRID,
                QualifyingType.CONSECUTIVE_LAPS, 2, 5, 1, 0,
                new Pacing(6, null, null, false, false, false, null, 7));

        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(timed), RaceFormatConfig.class).consecutiveLaps())
                .isEqualTo(5);
        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(bump), RaceFormatConfig.class).consecutiveLaps())
                .isEqualTo(7);
        String old = "{\"type\":\"TIMED\",\"durationMinutes\":5,\"startType\":\"GRID\",\"qualifyingType\":\"CONSECUTIVE_LAPS\","
                + "\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":3}";
        assertThat(jsonMapper.readValue(old, RaceFormatConfig.class).consecutiveLaps()).isEqualTo(3);
        assertThat(new Pacing(6, null, null, false, false, false, null, 99).consecutiveLaps()).isEqualTo(20);
    }

    @Test
    void jumpStartRule_roundTripsOnEveryFormatKindAndDefaultsWhenAbsent() throws JacksonException {
        RaceFormatConfig timed = new TimedRaceConfig(5, StartType.STAGGER, QualifyingType.FTQ, 2, 3, null,
                JumpStartRule.COUNT_AND_PENALISE);
        RaceFormatConfig bump = new BumpUpConfig(3, 5, 0, 10, 2, StartType.STAGGER, StartType.GRID, QualifyingType.FTQ,
                2, 5, 1, 0, new Pacing(6, null, null, false, false, false, JumpStartRule.KEEP_SLOT_WINDOW));

        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(timed), RaceFormatConfig.class).jumpStartRule())
                .isEqualTo(JumpStartRule.COUNT_AND_PENALISE);
        assertThat(jsonMapper.readValue(jsonMapper.writeValueAsString(bump), RaceFormatConfig.class).jumpStartRule())
                .isEqualTo(JumpStartRule.KEEP_SLOT_WINDOW);

        String saved = "{\"type\":\"TIMED\",\"durationMinutes\":5,\"startType\":\"STAGGER\","
                + "\"qualifyingType\":\"FTQ\",\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":3}";
        assertThat(jsonMapper.readValue(saved, RaceFormatConfig.class).jumpStartRule())
                .isEqualTo(JumpStartRule.LOSE_EARLY_LAP);
    }

    @Test
    void shikabaneConfig_roundTrips_throughJson() throws JacksonException {
        ShikabaneConfig original = new ShikabaneConfig(5, StartType.GRID, 3, 3, 1, 0, 0, 0, 0, false);

        String json = jsonMapper.writeValueAsString(original);
        RaceFormatConfig deserialized = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(json).contains("\"type\":\"SHIKABANE\"");
        assertThat(deserialized).isEqualTo(original);
    }

    @Test
    void bumpUpConfig_roundTrips_throughJson() throws JacksonException {
        BumpUpConfig original = new BumpUpConfig(
                3, 5, 2, 8, 2,
                StartType.GRID, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5);

        String json = jsonMapper.writeValueAsString(original);
        RaceFormatConfig deserialized = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(deserialized).isInstanceOf(BumpUpConfig.class);
        assertThat(json).contains("\"type\":\"BUMP_UP\"");
        BumpUpConfig result = (BumpUpConfig) deserialized;
        assertThat(result.qualifyingHeats()).isEqualTo(3);
        assertThat(result.bumpSpots()).isEqualTo(2);
        assertThat(result.qualifyingType()).isEqualTo(QualifyingType.ROUND_BY_ROUND);
    }

    @Test
    void pointsFinalsConfig_roundTrips_throughJson() throws JacksonException {
        PointsFinalsConfig original = new PointsFinalsConfig(
                4, 3, 10, 5,
                StartType.ROLLING, StartType.GRID,
                QualifyingType.FASTEST_LAP, 2, 0);

        String json = jsonMapper.writeValueAsString(original);
        RaceFormatConfig deserialized = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(deserialized).isInstanceOf(PointsFinalsConfig.class);
        assertThat(json).contains("\"type\":\"POINTS_FINALS\"");
        PointsFinalsConfig result = (PointsFinalsConfig) deserialized;
        assertThat(result.finalsCount()).isEqualTo(3);
        assertThat(result.qualifyingType()).isEqualTo(QualifyingType.FASTEST_LAP);
    }

    @Test
    void pointsFinalsConfigSavedBeforeTheBrcaSettings_loadsWithTheOldBehaviour() throws JacksonException {
        String old = "{\"type\":\"POINTS_FINALS\",\"qualifyingHeats\":3,\"finalsCount\":2,"
                + "\"finalDurationMinutes\":5,\"heatDurationMinutes\":5,\"qualifyingStartType\":\"STAGGER\","
                + "\"finalsStartType\":\"GRID\",\"qualifyingType\":\"ROUND_BY_ROUND\","
                + "\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":5}";

        PointsFinalsConfig result = (PointsFinalsConfig) jsonMapper.readValue(old, RaceFormatConfig.class);

        assertThat(result.bestHeatsCount()).isZero();
        assertThat(result.splitTiedPlaces()).isFalse();
        assertThat(result.brcaQualifying()).isFalse();
        assertThat(result.maxRaceWindowSeconds()).isZero();
        assertThat(result.carsPerFinal()).isZero();
        assertThat(result.fillTopFirst()).isFalse();
        assertThat(result.finalLegs()).isZero();
        assertThat(result.legsCounted()).isZero();
    }

    @Test
    void aConfigSavedBeforeHeatSizeLoadsWithTheDefault() throws JacksonException {
        String json = """
                {"type":"BUMP_UP","qualifyingHeats":3,"heatDurationMinutes":5,"bestHeatsCount":2,"gridSize":10,
                 "bumpSpots":3,"qualifyingStartType":"STAGGER","finalsStartType":"GRID",
                 "qualifyingType":"ROUND_BY_ROUND","racePaddingMinutes":2,"staggerIntervalSeconds":5}""";

        RaceFormatConfig config = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(config.maxCarsPerHeat()).isEqualTo(RaceFormatConfig.DEFAULT_MAX_CARS_PER_HEAT);
    }

    @Test
    void maxCarsPerHeatRoundTripsThroughJson() throws JacksonException {
        BumpUpConfig config = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, 8);

        RaceFormatConfig read = jsonMapper.readValue(jsonMapper.writeValueAsString(config), RaceFormatConfig.class);

        assertThat(read.maxCarsPerHeat()).isEqualTo(8);
    }

    @Test
    void aConfigSavedBeforeTheGapLoadsWithTheDefault() throws JacksonException {
        String json = """
                {"type":"BUMP_UP","qualifyingHeats":3,"heatDurationMinutes":5,"bestHeatsCount":2,"gridSize":10,
                 "bumpSpots":3,"qualifyingStartType":"STAGGER","finalsStartType":"GRID",
                 "qualifyingType":"ROUND_BY_ROUND","racePaddingMinutes":2,"staggerIntervalSeconds":5}""";

        BumpUpConfig config = (BumpUpConfig) jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(config.qualifyingGapSeconds()).isEqualTo(RaceFormatConfig.DEFAULT_GAP_SECONDS);
    }

    @Test
    void gapSecondsRoundTripsThroughJsonAndZeroMeansNoPause() throws JacksonException {
        BumpUpConfig config = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, new Pacing(8, 300, 420));
        BumpUpConfig none = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, new Pacing(8, 0, 0));

        BumpUpConfig read = (BumpUpConfig) jsonMapper.readValue(jsonMapper.writeValueAsString(config),
                RaceFormatConfig.class);
        assertThat(read.qualifyingGapSeconds()).isEqualTo(300);
        assertThat(read.finalsGapSeconds()).isEqualTo(420);
        BumpUpConfig readNone = (BumpUpConfig) jsonMapper.readValue(jsonMapper.writeValueAsString(none),
                RaceFormatConfig.class);
        assertThat(readNone.qualifyingGapSeconds()).isZero();
        assertThat(readNone.finalsGapSeconds()).isZero();
    }

    @Test
    void pacingStaysFlatInTheJsonForEveryFormatThatCarriesIt() throws JacksonException {
        BumpUpConfig bump = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, new Pacing(8, 300, 420));
        PointsFinalsConfig points = new PointsFinalsConfig(3, 2, 5, 5, StartType.GRID, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 0, false, false, 0, 0, false, 0, 0, false, false, false, null,
                new Pacing(8, 300, 420));
        ShikabaneConfig shikabane = new ShikabaneConfig(5, StartType.GRID, 5, 1, 1, 0, 0, 0, 0, false, null,
                new Pacing(8, 300, 420));

        for (RaceFormatConfig config : new RaceFormatConfig[] {bump, points, shikabane}) {
            String json = jsonMapper.writeValueAsString(config);
            assertThat(json).contains("\"maxCarsPerHeat\":8", "\"qualifyingGapSeconds\":300",
                    "\"finalsGapSeconds\":420").doesNotContain("pacing");
            assertThat(jsonMapper.readValue(json, RaceFormatConfig.class)).isEqualTo(config);
        }
    }

    @Test
    void aGapOutsideTheRangeIsClamped() {
        BumpUpConfig config = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, new Pacing(8, 99999, null));

        assertThat(config.qualifyingGapSeconds()).isEqualTo(RaceFormatConfig.MAX_GAP_SECONDS);
        assertThat(config.finalsGapSeconds()).isEqualTo(RaceFormatConfig.DEFAULT_GAP_SECONDS);
    }

    @Test
    void timedRaceConfig_roundTrips_throughYaml() throws JacksonException {
        TimedRaceConfig original = new TimedRaceConfig(8, StartType.GRID, QualifyingType.CONSECUTIVE_LAPS, 3, 0);

        String yaml = yamlMapper.writeValueAsString(original);
        RaceFormatConfig deserialized = yamlMapper.readValue(yaml, RaceFormatConfig.class);

        assertThat(deserialized).isInstanceOf(TimedRaceConfig.class);
        TimedRaceConfig result = (TimedRaceConfig) deserialized;
        assertThat(result.durationMinutes()).isEqualTo(8);
        assertThat(result.startType()).isEqualTo(StartType.GRID);
        assertThat(result.qualifyingType()).isEqualTo(QualifyingType.CONSECUTIVE_LAPS);
    }

    @Test
    void unknownTypeDiscriminator_throwsInvalidTypeIdException() {
        String json = "{\"type\":\"UNKNOWN_FORMAT\",\"durationMinutes\":5}";

        assertThatThrownBy(() -> jsonMapper.readValue(json, RaceFormatConfig.class))
                .isInstanceOf(InvalidTypeIdException.class);
    }

    @Test
    void extraFields_areIgnored_duringDeserialization() throws JacksonException {
        String json = "{\"type\":\"TIMED\",\"durationMinutes\":5,\"startType\":\"STAGGER\"," +
                "\"qualifyingType\":\"FTQ\",\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":3," +
                "\"unknownFutureField\":\"someValue\"}";

        RaceFormatConfig deserialized = jsonMapper.readValue(json, RaceFormatConfig.class);

        assertThat(deserialized).isInstanceOf(TimedRaceConfig.class);
        assertThat(((TimedRaceConfig) deserialized).durationMinutes()).isEqualTo(5);
    }

    @Test
    void startTypeEnum_serializesAndDeserializes_correctly() throws JacksonException {
        for (StartType type : StartType.values()) {
            String json = jsonMapper.writeValueAsString(type);
            StartType deserialized = jsonMapper.readValue(json, StartType.class);
            assertThat(deserialized).isEqualTo(type);
        }
    }

    @Test
    void qualifyingTypeEnum_serializesAndDeserializes_correctly() throws JacksonException {
        for (QualifyingType type : QualifyingType.values()) {
            String json = jsonMapper.writeValueAsString(type);
            QualifyingType deserialized = jsonMapper.readValue(json, QualifyingType.class);
            assertThat(deserialized).isEqualTo(type);
        }
    }

    @Test
    void reedyPacingFlagsRoundTripAndAnOlderConfigReadsThemAsOff() throws JacksonException {
        PointsFinalsConfig reedy = (PointsFinalsConfig) jsonMapper.readValue(
                "{\"type\":\"POINTS_FINALS\",\"qualifyingHeats\":6,\"finalsCount\":1,\"finalDurationMinutes\":5,"
                        + "\"heatDurationMinutes\":5,\"qualifyingStartType\":\"GRID\",\"finalsStartType\":\"GRID\","
                        + "\"qualifyingType\":\"ROUND_BY_ROUND\",\"racePaddingMinutes\":2,\"staggerIntervalSeconds\":5,"
                        + "\"bestHeatsCount\":5,\"rotateHeats\":true,\"firstsTieBreak\":true,\"heatsOnly\":true}",
                RaceFormatConfig.class);
        assertThat(reedy.rotateHeats()).isTrue();
        assertThat(reedy.firstsTieBreak()).isTrue();
        assertThat(reedy.heatsOnly()).isTrue();

        PointsFinalsConfig again = (PointsFinalsConfig) jsonMapper.readValue(jsonMapper.writeValueAsString(reedy),
                RaceFormatConfig.class);
        assertThat(again.heatsOnly()).isTrue();

        PointsFinalsConfig plain = (PointsFinalsConfig) jsonMapper.readValue(
                jsonMapper.writeValueAsString(new PointsFinalsConfig(3, 3, 5, 5, StartType.STAGGER, StartType.GRID,
                        QualifyingType.ROUND_BY_ROUND, 2, 5)), RaceFormatConfig.class);
        assertThat(plain.rotateHeats()).isFalse();
        assertThat(plain.firstsTieBreak()).isFalse();
        assertThat(plain.heatsOnly()).isFalse();
    }
}
