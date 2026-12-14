package dev.monkeypatch.rctiming.timing.dto;

import dev.monkeypatch.rctiming.infrastructure.audio.AnnouncerCue;
import dev.monkeypatch.rctiming.infrastructure.audio.RunningOrderAnnouncementService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the JSON of the payloads that used to be built as maps. Outside tools and the browsers (the announcer's audio
 * among them) read these field names, so a rename or a dropped field is a breaking change and fails here. Field order
 * is not part of the contract, so the JSON is compared as a tree.
 */
class StompPayloadJsonTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    private void assertJson(Object payload, String expected) {
        assertThat(mapper.readTree(mapper.writeValueAsString(payload))).isEqualTo(mapper.readTree(expected));
    }

    @Test
    void unknownTransponderKeepsItsFields() {
        assertJson(new UnknownTransponderDto(7, "123456", 3, 1700000000000L),
                "{\"raceId\":7,\"transponderNumber\":\"123456\",\"passings\":3,\"seenAtMs\":1700000000000}");
    }

    @Test
    void warmUpKeepsItsFields() {
        assertJson(new WarmUpDto(7, List.of(1L, 2L)), "{\"raceId\":7,\"seenEntryIds\":[1,2]}");
    }

    @Test
    void bumpUpAlertKeepsItsFields() {
        assertJson(new BumpUpAlertDto(7, List.of(4L)), "{\"finishedRaceId\":7,\"promotedEntryIds\":[4]}");
    }

    @Test
    void theAnnouncersCuesKeepTheirFields() {
        assertJson(new AnnouncerCue("cue", "id-1", 5L, "grid", "Drivers to the grid", "clip", "raceCalls", "start", null),
                "{\"type\":\"cue\",\"id\":\"id-1\",\"at\":5,\"kind\":\"grid\",\"text\":\"Drivers to the grid\","
                        + "\"clipKey\":\"clip\",\"route\":\"raceCalls\",\"horn\":\"start\",\"afterHorn\":null}");
        assertJson(new RunningOrderAnnouncementService.RunningOrderAnnouncement("running-order", List.of("A", "B")),
                "{\"type\":\"running-order\",\"positions\":[\"A\",\"B\"]}");
    }

    @Test
    void theAudioCuesKeepTheirTypeAndFields() {
        assertJson(StartCountdownCue.of(10), "{\"type\":\"start-countdown\",\"seconds\":10}");
        assertJson(AutoRunTextCue.held("Wait."), "{\"type\":\"auto-run-held\",\"text\":\"Wait.\"}");
        assertJson(AutoRunTextCue.nextRaceWarning("Final in 1 minute."),
                "{\"type\":\"next-race-warning\",\"text\":\"Final in 1 minute.\"}");
    }
}
