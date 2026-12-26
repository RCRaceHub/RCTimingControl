package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.media.DriverMediaService;
import dev.monkeypatch.rctiming.domain.transponder.TransponderSlot;
import dev.monkeypatch.rctiming.domain.transponder.TransponderSwapService;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import dev.monkeypatch.rctiming.TestHttp;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RaceHub Entry Export v1 import (L7, #15), driven by the fixtures in {@code racehub/}.
 */
class RaceHubImportIT extends AbstractIntegrationTest {

    @Autowired TestAuth auth;
    @Autowired TestHttp restTemplate;
    @Autowired EntryRepository entryRepository;
    @Autowired CompetitorRepository competitorRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;
    @Autowired TransponderSwapService swapService;
    @Autowired DriverMediaService driverMedia;

    private String adminToken;
    private long adminUserId;
    private String run;
    private long eventId;
    private long buggyClassId;
    private long truckClassId;

    @BeforeEach
    void setUp() {
        run = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        adminToken = loginAs(Set.of(Role.ADMIN));

        eventId = jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, date('now', '+14 days'), 'OPEN') returning id""",
                Long.class, "RaceHub import " + run);
        buggyClassId = createEventClass("RH Buggy " + run);
        truckClassId = createEventClass("RH Truck " + run);
        linkClass("club-class-buggy-" + run, buggyClassId);
        linkClass("club-class-truck-" + run, truckClassId);
    }

    @Test
    void newImport_createsCompetitorsAndEntries() {
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-initial.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = resp.getBody();
        assertThat(body.get("applied").asBoolean()).isTrue();
        assertThat(body.get("racehubEventName").asString()).isEqualTo("Club Round 3");
        assertThat(body.get("revision").asLong()).isEqualTo(4);
        assertSummary(body, 2, 0, 0, 0, 0, 1);

        Entry ada = entry("a1");
        assertThat(ada.getEventId()).isEqualTo(eventId);
        assertThat(ada.getEventClassId()).isEqualTo(buggyClassId);
        assertThat(ada.getStatus()).isEqualTo(EntryStatus.CONFIRMED);
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("71" + run);
        assertThat(ada.getSecondaryTransponderNumber()).isEqualTo("72" + run);
        assertThat(ada.getExternalEntryVersion()).isEqualTo(1L);
        assertThat(ada.getRacehubArrival()).isEqualTo("NOT_ARRIVED");

        Competitor adaDriver = competitorRepository.findById(ada.getCompetitorId()).orElseThrow();
        assertThat(adaDriver.getExternalSource()).isEqualTo("RACEHUB");
        assertThat(adaDriver.getExternalId()).isEqualTo("drv-ada-" + run);
        assertThat(adaDriver.getDisplayName()).isEqualTo("Ada Lovelace");
        assertThat(adaDriver.getBrcaNumber()).isEqualTo("BR" + run);
        assertThat(adaDriver.getHomeClub()).isEqualTo("Analytical RC");

        // Class matched by rc_class_name, ignoring case
        Entry grace = entry("b2");
        assertThat(grace.getEventClassId()).isEqualTo(truckClassId);
        assertThat(grace.getRacehubArrival()).isEqualTo("ARRIVED");

        // Withdrawn and never imported: nothing to create
        assertThat(findEntry("c3")).isNull();

        // The event records when it was imported and from which revision (L8)
        var event = jdbc.queryForMap("select racehub_last_import_at, racehub_last_revision from events where id = ?", eventId);
        assertThat(((Number) event.get("racehub_last_revision")).longValue()).isEqualTo(4);
        assertThat(event.get("racehub_last_import_at")).isNotNull();
    }

    @Test
    void anEntryWithoutATransponderIsImportedWithAWarning() {
        // A booking may have no transponder yet; the import must apply it, not fail on the database (#1188)
        JsonNode preview = importFixture("entries-v1-no-transponder.json", true).getBody();
        assertThat(preview.get("blocked").asBoolean()).isFalse();
        assertThat(preview.get("warnings").toString()).contains("Grace Hopper (entry b2-" + run + ") has no transponder");

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-no-transponder.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("applied").asBoolean()).isTrue();
        assertSummary(resp.getBody(), 2, 0, 0, 0, 0, 0);
        Entry grace = entry("b2");
        assertThat(grace.getTransponderNumberSnapshot()).isNull();
        assertThat(grace.allTransponderNumbers()).isEmpty();
        assertThat(entry("a1").getTransponderNumberSnapshot()).isEqualTo("71" + run);
    }

    @Test
    void pictureLinksAreReportedAndCarColoursSaved_butNothingIsFetched() {
        JsonNode preview = importFixture("entries-v1-media.json", true).getBody();
        assertThat(preview.get("photoLinks")).isEmpty();
        // Entry 2 has an http address and a colour that is not #rrggbb: warned about, never blocking
        assertThat(preview.get("blocked").asBoolean()).isFalse();
        assertThat(preview.get("warnings").toString()).contains("entry b2-" + run).contains("headshot address");

        JsonNode body = importFixture("entries-v1-media.json", false).getBody();

        assertThat(body.get("applied").asBoolean()).isTrue();
        JsonNode links = body.get("photoLinks");
        assertThat(links.size()).isEqualTo(2);
        Entry ada = entry("a1");
        assertThat(links.get(0).get("kind").asString()).isEqualTo("HEADSHOT");
        assertThat(links.get(0).get("competitorId").asLong()).isEqualTo(ada.getCompetitorId());
        assertThat(links.get(0).get("url").asString()).isEqualTo("https://cdn.example.org/drivers/ada.png");
        assertThat(links.get(1).get("kind").asString()).isEqualTo("CAR_PHOTO");
        assertThat(links.get(1).get("entryId").asLong()).isEqualTo(ada.getId());
        assertThat(driverMedia.carColours(ada.getId())).containsExactly("#ff0000", "#ffffff");
        assertThat(driverMedia.carColours(entry("b2").getId())).isEmpty();
    }

    @Test
    void dryRun_returnsPreviewAndSavesNothing() {
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-initial.json", true);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("dryRun").asBoolean()).isTrue();
        assertThat(resp.getBody().get("applied").asBoolean()).isFalse();
        assertSummary(resp.getBody(), 2, 0, 0, 0, 0, 1);
        assertThat(findEntry("a1")).isNull();
        assertThat(competitorRepository.findByExternalSourceAndExternalId("RACEHUB", "drv-ada-" + run)).isEmpty();
        assertThat(jdbc.queryForObject("select racehub_last_revision from events where id = ?", Long.class, eventId))
                .isNull();
    }

    @Test
    void replay_isANoOp() {
        importFixture("entries-v1-initial.json", false);
        Instant updatedAt = entry("a1").getUpdatedAt();

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-initial.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertSummary(resp.getBody(), 0, 0, 0, 2, 0, 1);
        assertThat(entry("a1").getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(entryRepository.findByEventId(eventId)).hasSize(2);
    }

    @Test
    void higherVersion_updatesTheEntry() {
        importFixture("entries-v1-initial.json", false);
        long adaId = entry("a1").getId();

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-update.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertSummary(resp.getBody(), 0, 1, 1, 0, 0, 1);
        Entry ada = entry("a1");
        assertThat(ada.getId()).isEqualTo(adaId);
        assertThat(ada.getExternalEntryVersion()).isEqualTo(2L);
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("75" + run);
        assertThat(ada.getSecondaryTransponderNumber()).isNull();
        assertThat(ada.getRacehubArrival()).isEqualTo("ARRIVED");
        assertThat(competitorRepository.findById(ada.getCompetitorId()).orElseThrow().getHomeClub())
                .isEqualTo("Difference Engine RC");
    }

    @Test
    void reImport_leavesASpokenNameAlone() {
        importFixture("entries-v1-initial.json", false);
        Competitor ada = competitorRepository.findById(entry("a1").getCompetitorId()).orElseThrow();
        ada.setSpokenName("Ay-da Luv-lace");
        competitorRepository.save(ada);

        importFixture("entries-v1-update.json", false);

        Competitor after = competitorRepository.findById(ada.getId()).orElseThrow();
        assertThat(after.getHomeClub()).isEqualTo("Difference Engine RC");
        assertThat(after.getSpokenName()).isEqualTo("Ay-da Luv-lace");
    }

    @Test
    void reImport_keepsATransponderSwappedOnTheDay_andFlagsTheDifference() {
        importFixture("entries-v1-initial.json", false);
        Entry ada = entry("a1");
        swapService.swap(eventId, ada.getId(), TransponderSlot.PRIMARY, "99" + run, adminUserId);

        // The update file moves Ada to 75…, but the desk gave her 99… on the day
        JsonNode preview = importFixture("entries-v1-update.json", true).getBody();
        assertThat(preview.get("blocked").asBoolean()).isFalse();
        assertThat(preview.get("warnings").toString())
                .contains("Ada Lovelace keeps transponder 99" + run + " swapped on the day; the file has 75" + run);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-update.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("applied").asBoolean()).isTrue();
        ada = entry("a1");
        assertThat(ada.getExternalEntryVersion()).isEqualTo(2L);
        assertThat(ada.getRacehubArrival()).isEqualTo("ARRIVED");
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("99" + run);
        assertThat(ada.getImportedTransponderNumber()).isEqualTo("75" + run);
        // The secondary wasn't swapped, so the file still sets it
        assertThat(ada.getSecondaryTransponderNumber()).isNull();
        assertThat(ada.getImportedSecondaryTransponderNumber()).isNull();

        JsonNode listed = restTemplate.exchange("/api/v1/admin/entries/events/" + eventId + "/classes/" + buggyClassId,
                HttpMethod.GET, new HttpEntity<>(adminHeaders()), JsonNode.class).getBody();
        JsonNode adaRow = null;
        for (JsonNode row : listed) {
            if (row.get("id").asLong() == ada.getId()) adaRow = row;
        }
        assertThat(adaRow).isNotNull();
        assertThat(adaRow.get("importedTransponderNumber").asString()).isEqualTo("75" + run);

        // Swapping to the file's number settles the difference
        swapService.swap(eventId, ada.getId(), TransponderSlot.PRIMARY, "75" + run, adminUserId);
        assertThat(entry("a1").getImportedTransponderNumber()).isNull();
    }

    @Test
    void reImport_keepsASwappedSecondary_andTheFileStillSetsThePrimary() {
        importFixture("entries-v1-initial.json", false);
        long adaId = entry("a1").getId();
        swapService.swap(eventId, adaId, TransponderSlot.SECONDARY, "98" + run, adminUserId);

        // The update file moves Ada to 75… and gives her secondary 76…, but the desk gave her secondary 98…
        String update = fixture("entries-v1-update.json").replace(
                "\"primary_transponder\": \"75" + run + "\",\n      \"secondary_transponder\": null",
                "\"primary_transponder\": \"75" + run + "\",\n      \"secondary_transponder\": \"76" + run + "\"");
        assertThat(update).contains("\"76" + run + "\"");
        JsonNode body = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=false",
                HttpMethod.POST, new HttpEntity<>(update, adminHeaders()), JsonNode.class).getBody();

        assertThat(body.get("applied").asBoolean()).isTrue();
        assertThat(body.get("warnings").toString())
                .contains("Ada Lovelace keeps secondary transponder 98" + run + " swapped on the day; the file has 76"
                        + run);
        Entry ada = entry("a1");
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("75" + run);
        assertThat(ada.getImportedTransponderNumber()).isNull();
        assertThat(ada.getSecondaryTransponderNumber()).isEqualTo("98" + run);
        assertThat(ada.getImportedSecondaryTransponderNumber()).isEqualTo("76" + run);

        // Swapping the secondary to the file's number settles the difference
        swapService.swap(eventId, adaId, TransponderSlot.SECONDARY, "76" + run, adminUserId);
        assertThat(entry("a1").getImportedSecondaryTransponderNumber()).isNull();
    }

    @Test
    void reImport_withTheSwappedNumber_flagsNothing() {
        importFixture("entries-v1-initial.json", false);
        swapService.swap(eventId, entry("a1").getId(), TransponderSlot.PRIMARY, "75" + run, adminUserId);

        JsonNode body = importFixture("entries-v1-update.json", false).getBody();

        assertThat(body.get("warnings").toString()).doesNotContain("swapped on the day");
        Entry ada = entry("a1");
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("75" + run);
        assertThat(ada.getImportedTransponderNumber()).isNull();
    }

    @Test
    void lowerVersion_isIgnored() {
        importFixture("entries-v1-initial.json", false);
        importFixture("entries-v1-update.json", false);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-stale.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertSummary(resp.getBody(), 0, 0, 0, 0, 1, 0);
        Entry ada = entry("a1");
        assertThat(ada.getExternalEntryVersion()).isEqualTo(2L);
        assertThat(ada.getTransponderNumberSnapshot()).isEqualTo("75" + run);
        assertThat(competitorRepository.findById(ada.getCompetitorId()).orElseThrow().getDisplayName())
                .isEqualTo("Ada Lovelace");
    }

    @Test
    void withdrawal_marksWithdrawnAndKeepsRaceHistory() {
        importFixture("entries-v1-initial.json", false);
        long graceId = entry("b2").getId();
        // Grace has already raced: a race entry links her to a heat
        long roundId = jdbc.queryForObject("""
                insert into rounds (event_id, type, round_number, sequence_in_event)
                values (?, 'QUALIFIER', 1, 1) returning id""", Long.class, eventId);
        long raceId = jdbc.queryForObject("""
                insert into races (round_id, event_class_id, heat_number, sequence_in_round, start_type, status)
                values (?, ?, 1, 1, 'STAGGER', 'FINISHED') returning id""", Long.class, roundId, truckClassId);
        jdbc.update("insert into race_entries (race_id, entry_id, grid_position) values (?, ?, 1)", raceId, graceId);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-update.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Entry grace = entryRepository.findById(graceId).orElseThrow();
        assertThat(grace.getStatus()).isEqualTo(EntryStatus.WITHDRAWN);
        assertThat(grace.getWithdrawnAt()).isNotNull();
        assertThat(grace.getExternalEntryVersion()).isEqualTo(4L);
        assertThat(jdbc.queryForObject("select count(*) from race_entries where entry_id = ?", Integer.class, graceId))
                .isEqualTo(1);
    }

    @Test
    void aClassWithNoClubLink_blocksTheImportAndIsListed() {
        ResponseEntity<JsonNode> preview = importFixture("entries-v1-unmapped-class.json", true);
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preview.getBody().get("blocked").asBoolean()).isTrue();
        JsonNode unmapped = preview.getBody().get("unmappedClasses");
        assertThat(unmapped).hasSize(1);
        assertThat(unmapped.get(0).get("classKey").asString()).isEqualTo("club-class-electric-" + run);
        assertThat(unmapped.get(0).get("rcClassName").asString()).isEqualTo("RH Electric Touring " + run);
        assertThat(unmapped.get(0).get("entryCount").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> blocked = importFixture("entries-v1-unmapped-class.json", false);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(blocked.getBody().get("applied").asBoolean()).isFalse();
        assertThat(findEntry("u1")).isNull();
    }

    @Test
    void theMeetingsRaceFormat_isOfferedWithTheTemplateTheClubLinkedToIt() {
        long templateId = createTemplate();
        String body = fixture("entries-v1-unmapped-class.json").replace("\"event\": {",
                "\"event\": {\"race_format_id\": \"fmt-" + run + "\", \"race_format_name\": \"BRCA bump-up\", ");

        ResponseEntity<JsonNode> unlinked = restTemplate.exchange(
                "/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true", HttpMethod.POST,
                new HttpEntity<>(body, adminHeaders()), JsonNode.class);
        JsonNode format = unlinked.getBody().get("raceFormat");
        assertThat(format.get("id").asString()).isEqualTo("fmt-" + run);
        assertThat(format.get("name").asString()).isEqualTo("BRCA bump-up");
        assertThat(format.get("linkedTemplateId").isNull()).isTrue();

        restTemplate.exchange("/api/v1/admin/racehub/format-links", HttpMethod.PUT,
                new HttpEntity<>(Map.of("formatId", "fmt-" + run, "templateId", templateId), adminHeaders()),
                Void.class);

        ResponseEntity<JsonNode> linked = restTemplate.exchange(
                "/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true", HttpMethod.POST,
                new HttpEntity<>(body, adminHeaders()), JsonNode.class);
        assertThat(linked.getBody().get("raceFormat").get("linkedTemplateId").asLong()).isEqualTo(templateId);
        assertThat(linked.getBody().get("raceFormat").get("linkedDayTemplateId").isNull()).isTrue();
    }

    @Test
    void aFileWithNoRaceFormat_hasNoneInThePreview() {
        ResponseEntity<JsonNode> preview = importFixture("entries-v1-unmapped-class.json", true);

        assertThat(preview.getBody().path("raceFormat").isObject()).isFalse();
    }

    @Test
    void linkingAClubClassFromTheClassesScreen_letsTheHeldImportThrough() {
        var linked = restTemplate.exchange("/api/v1/admin/racehub/class-links", HttpMethod.POST,
                new HttpEntity<>(List.of(Map.of("clubClassId", "club-class-electric-" + run,
                        "racingClassId", racingClassOf(buggyClassId))), adminHeaders()), JsonNode.class);
        assertThat(linked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(linked.getBody().get(0).get("classKey").asString()).isEqualTo("club-class-electric-" + run);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-unmapped-class.json", false);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(entry("u1").getEventClassId()).isEqualTo(buggyClassId);
        assertThat(entry("u1").getRacehubClubClassId()).isEqualTo("club-class-electric-" + run);
    }

    @Test
    void aClassIsNeverPlacedByName_evenWhenItsRcClassNameMatchesAClassInTheEvent() {
        // The file names the class "RH Electric Touring <run>", and the event has a class called exactly that
        createEventClass("RH Electric Touring " + run);

        ResponseEntity<JsonNode> preview = importFixture("entries-v1-unmapped-class.json", true);

        assertThat(preview.getBody().get("blocked").asBoolean()).isTrue();
        assertThat(preview.getBody().get("unmappedClasses")).hasSize(1);
        assertThat(importFixture("entries-v1-unmapped-class.json", false).getStatusCode())
                .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(findEntry("u1")).isNull();
    }

    @Test
    void aRowWithNoClubClassId_blocksTheImportWithAnError() {
        String json = fixture("entries-v1-initial.json").replace("      \"club_class_id\": \"club-class-truck-" + run + "\",\n", "");
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=false",
                HttpMethod.POST, new HttpEntity<>(json, adminHeaders()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(resp.getBody().get("errors").toString()).contains("has no club_class_id");
    }

    @Test
    void settlingAnUnlinkedClass_addsItToTheEventWithItsLastFormat_andLinksItClubWide() {
        long templateId = createTemplate();
        long electricRacingClass = racingClassInAnotherEvent("RH Electric Touring " + run, templateId);

        var resp = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "racingClassId", electricRacingClass)));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get(0).get("racingClassCreated").asBoolean()).isFalse();
        long eventClassId = resp.getBody().get(0).get("eventClassId").asLong();
        assertThat(jdbc.queryForObject("select template_id from event_classes where id = ?", Long.class, eventClassId))
                .isEqualTo(templateId);

        assertThat(importFixture("entries-v1-unmapped-class.json", false).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(entry("u1").getEventClassId()).isEqualTo(eventClassId);

        // A second meeting needs no linking: the club-wide link finds the class once it is in the event
        long secondEvent = jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, date('now', '+21 days'), 'OPEN') returning id""", Long.class, "Second " + run);
        jdbc.update("""
                insert into event_classes (event_id, racing_class_id, config_snapshot)
                values (?, ?, '{"type":"TIMED"}')""", secondEvent, electricRacingClass);
        var preview = restTemplate.exchange("/api/v1/admin/events/" + secondEvent + "/racehub-import?dryRun=true",
                HttpMethod.POST, new HttpEntity<>(fixture("entries-v1-unmapped-class.json"), adminHeaders()),
                JsonNode.class);
        // The entry itself was imported into the first event, so this preview is blocked on that, not on the class
        assertThat(preview.getBody().get("unmappedClasses")).isEmpty();
    }

    @Test
    void aFirstMeetingClassIsCreatedLinkedAndAddedToTheEventInOneCall_withTheFormatTheOfficialPicks() {
        long templateId = createTemplate();

        // No "last used" format exists for a new class, so leaving the format out is refused
        var refused = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "createName", "Brand New " + run)));
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        var resp = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "createName", "Brand New " + run,
                "templateId", templateId)));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get(0).get("racingClassCreated").asBoolean()).isTrue();

        // The held file now goes through with no further setup
        assertThat(importFixture("entries-v1-unmapped-class.json", false).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void theClassListSaysWhichClassesHaveALastUsedFormat() {
        long templateId = createTemplate();
        long used = racingClassInAnotherEvent("RH Used " + run, templateId);
        long unused = jdbc.queryForObject("insert into racing_classes (name) values (?) returning id",
                Long.class, "RH Unused " + run);

        var resp = restTemplate.exchange("/api/v1/admin/classes", HttpMethod.GET,
                new HttpEntity<>(adminHeaders()), JsonNode.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode usedClass = null;
        JsonNode unusedClass = null;
        for (JsonNode c : resp.getBody()) {
            if (c.get("id").asLong() == used) usedClass = c;
            if (c.get("id").asLong() == unused) unusedClass = c;
        }
        assertThat(usedClass).isNotNull();
        assertThat(unusedClass).isNotNull();
        assertThat(usedClass.get("lastTemplateId").asLong()).isEqualTo(templateId);
        assertThat(unusedClass.get("lastTemplateId").isNull()).isTrue();
    }

    @Test
    void aLinkedClassThatIsNotInAnotherEventYetIsSuggestedForIt() {
        long electric = racingClassInAnotherEvent("RH Electric Touring " + run, createTemplate());
        assertThat(resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "racingClassId", electric))).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        long emptyEvent = jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, date('now', '+28 days'), 'OPEN') returning id""", Long.class, "Empty " + run);

        var preview = restTemplate.exchange("/api/v1/admin/events/" + emptyEvent + "/racehub-import?dryRun=true",
                HttpMethod.POST, new HttpEntity<>(fixture("entries-v1-unmapped-class.json"), adminHeaders()),
                JsonNode.class);

        JsonNode unmapped = preview.getBody().get("unmappedClasses");
        assertThat(unmapped).hasSize(1);
        assertThat(unmapped.get(0).get("suggestedRacingClassId").asLong()).isEqualTo(electric);
    }

    @Test
    void settlingAnUnlinkedClass_canCreateTheRacingClass_butNeedsAFormatWhenItHasNeverRun() {
        var refused = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "createName", "RH Brand New " + run)));
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        var created = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "createName", "RH Brand New " + run,
                "templateId", createTemplate())));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(created.getBody().get(0).get("racingClassCreated").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from racehub_class_links where class_key = ?",
                Integer.class, "club-class-electric-" + run)).isEqualTo(1);
    }

    @Test
    void settlingAClassWhoseRacingClassIsInTheEventTwice_isRefused() {
        long racingClassId = jdbc.queryForObject("select racing_class_id from event_classes where id = ?",
                Long.class, buggyClassId);
        jdbc.update("""
                insert into event_classes (event_id, racing_class_id, config_snapshot)
                values (?, ?, '{"type":"TIMED"}')""", eventId, racingClassId);

        var resp = resolveClasses(List.of(Map.of(
                "classKey", "club-class-electric-" + run, "racingClassId", racingClassId)));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void settlingNoClasses_isRefused() {
        assertThat(resolveClasses(List.of()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void settlingAClass_needsExactlyOneOfAnExistingClassOrANewName() {
        var neither = resolveClasses(List.of(Map.of("classKey", "club-class-electric-" + run)));
        assertThat(neither.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aFileMakesItsOwnMeeting_andTheSameFileFindsItAgain() {
        var first = restTemplate.exchange("/api/v1/admin/racehub/meeting", HttpMethod.POST,
                new HttpEntity<>(fixture("entries-v1-unmapped-class.json"), adminHeaders()), JsonNode.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody().get("created").asBoolean()).isTrue();
        long newEventId = first.getBody().get("eventId").asLong();
        assertThat(newEventId).isNotEqualTo(eventId);
        assertThat(jdbc.queryForObject("select status from events where id = ?", String.class, newEventId))
                .isEqualTo("DRAFT");

        var again = restTemplate.exchange("/api/v1/admin/racehub/meeting", HttpMethod.POST,
                new HttpEntity<>(fixture("entries-v1-unmapped-class.json"), adminHeaders()), JsonNode.class);
        assertThat(again.getBody().get("created").asBoolean()).isFalse();
        assertThat(again.getBody().get("eventId").asLong()).isEqualTo(newEventId);
    }

    @Test
    void aMeetingNeedsASupportedFileWithADate() {
        var resp = restTemplate.exchange("/api/v1/admin/racehub/meeting", HttpMethod.POST,
                new HttpEntity<>("{\"schema_version\":2,\"revision\":1}", adminHeaders()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anAppliedImportIsRecordedButAPreviewABlockedImportAndAReplayAreNot() {
        importFixture("entries-v1-initial.json", true);
        importFixture("entries-v1-unmapped-class.json", false);
        assertThat(auditRows("ENTRIES_IMPORTED")).isEmpty();

        importFixture("entries-v1-initial.json", false);
        importFixture("entries-v1-initial.json", false);
        importFixture("entries-v1-update.json", false);

        List<Map<String, Object>> rows = auditRows("ENTRIES_IMPORTED");
        assertThat(rows).hasSize(2);
        assertThat(((Number) rows.get(0).get("actor_user_id")).longValue()).isEqualTo(adminUserId);
        assertThat(rows.get(0).get("summary").toString()).contains("2 new").contains("0 withdrawn");
        assertThat(rows.get(0).get("after_json").toString()).contains("Ada Lovelace").contains("\"revision\":4");
        assertThat(rows.get(1).get("summary").toString()).contains("withdrawn");
    }

    @Test
    void replacingClassMappingsRecordsBeforeAndAfter() {
        String url = "/api/v1/admin/events/" + eventId + "/racehub-class-mappings";
        restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(List.of(Map.of(
                "racehubEventClassId", "rh-a-" + run, "eventClassId", buggyClassId)), adminHeaders()), JsonNode.class);
        restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(List.of(Map.of(
                "racehubEventClassId", "rh-a-" + run, "eventClassId", truckClassId)), adminHeaders()), JsonNode.class);

        List<Map<String, Object>> rows = auditRows("CLASS_MAPPINGS_REPLACED");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("before_json")).isEqualTo("{}");
        assertThat(rows.get(1).get("before_json").toString()).contains("rh-a-" + run).contains(String.valueOf(buggyClassId));
        assertThat(rows.get(1).get("after_json").toString()).contains(String.valueOf(truckClassId));
    }

    @Test
    void classMapping_rejectsAClassFromAnotherEvent() {
        var put = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-class-mappings",
                HttpMethod.PUT, new HttpEntity<>(List.of(Map.of(
                        "racehubEventClassId", "rh-class-electric-" + run, "eventClassId", 2001L)), adminHeaders()),
                String.class);
        assertThat(put.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void duplicateTransponder_isAWarningNotAnError() {
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-duplicate-transponder.json", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("blocked").asBoolean()).isFalse();
        assertThat(resp.getBody().get("errors")).isEmpty();
        JsonNode warnings = resp.getBody().get("warnings");
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0).asString())
                .contains("71" + run).contains("Ada Lovelace").contains("Grace Hopper");
        assertThat(entryRepository.findByEventId(eventId)).hasSize(2);
    }

    @Test
    void brcaNumberHeldByAnotherRaceHubCompetitor_blocksTheImportAndNamesWhoHoldsIt() {
        Competitor other = new Competitor();
        other.setDisplayName("Other Holder " + run);
        other.setBrcaNumber("BR" + run);
        other.setExternalSource("RACEHUB");
        other.setExternalId("someone-else-" + run);
        competitorRepository.save(other);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-update.json", true);

        assertThat(resp.getBody().get("blocked").asBoolean()).isTrue();
        assertThat(resp.getBody().get("errors").toString())
                .contains("Ada Lovelace").contains("BRCA number BR" + run)
                .contains("Other Holder " + run + " (already stored)");
    }

    @Test
    void brcaNumberHeldByAWalkIn_isAWarningNotAnError() {
        Competitor walkIn = new Competitor();
        walkIn.setDisplayName("Walk In " + run);
        walkIn.setBrcaNumber("BR" + run);
        competitorRepository.save(walkIn);

        ResponseEntity<JsonNode> resp = importFixture("entries-v1-update.json", true);

        assertThat(resp.getBody().get("blocked").asBoolean()).isFalse();
        assertThat(resp.getBody().get("warnings").toString())
                .contains("Ada Lovelace").contains("Walk In " + run + " (already stored)");
    }

    @Test
    void brcaNumberOfTheSameDriver_isNotBlocked() {
        importFixture("entries-v1-initial.json", false);

        ResponseEntity<JsonNode> again = importFixture("entries-v1-update.json", true);

        assertThat(again.getBody().get("errors").toString()).doesNotContain("BRCA number");
    }

    @Test
    void oneDriverTwiceInAClass_blocksTheImportAndNamesTheClass() {
        // Grace's entry becomes a second entry for Ada in the buggy class
        String json = fixture("entries-v1-duplicate-transponder.json")
                .replace("club-class-truck-" + run, "club-class-buggy-" + run)
                .replace("rh truck " + run, "RH Buggy " + run)
                .replace("drv-grace-" + run, "drv-ada-" + run);
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=false",
                HttpMethod.POST, new HttpEntity<>(json, adminHeaders()), JsonNode.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(resp.getBody().get("blocked").asBoolean()).isTrue();
        assertThat(resp.getBody().get("errors").get(0).asString())
                .isEqualTo("Ada Lovelace would have 2 entries in RH Buggy " + run);
        assertThat(entryRepository.findByEventId(eventId)).isEmpty();
    }

    @Test
    void nullEntry_blocksTheImportWithAnError() {
        String json = fixture("entries-v1-unmapped-class.json").replace("\"entries\": [", "\"entries\": [null, ");
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true",
                HttpMethod.POST, new HttpEntity<>(json, adminHeaders()), JsonNode.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("blocked").asBoolean()).isTrue();
        assertThat(resp.getBody().get("errors").get(0).asString()).contains("null");
    }

    @Test
    void wrongSchemaVersion_isRejected() {
        String json = fixture("entries-v1-initial.json").replace("\"schema_version\": 1", "\"schema_version\": 2");
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import",
                HttpMethod.POST, new HttpEntity<>(json, adminHeaders()), String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void missingRevision_isRejected() {
        String json = fixture("entries-v1-initial.json").replace("\"revision\": 4,", "");
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true",
                HttpMethod.POST, new HttpEntity<>(json, adminHeaders()), String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void nonAdmin_isForbidden() {
        String refereeToken = loginAs(Set.of(Role.REFEREE));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(refereeToken);
        var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true",
                HttpMethod.POST, new HttpEntity<>(fixture("entries-v1-initial.json"), headers), String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void anotherSource_keepsItsEntriesAndCompetitorsApartFromRaceHubs() {
        assertThat(importFixture("entries-v1-initial.json", false).getStatusCode()).isEqualTo(HttpStatus.OK);
        linkClass("OTHER:club-class-buggy-" + run, buggyClassId);
        linkClass("OTHER:club-class-truck-" + run, truckClassId);

        // The same ids from another booking system are different entries and drivers (#41)
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-initial.json", "OTHER", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertSummary(resp.getBody(), 2, 0, 0, 0, 0, 1);
        Entry racehubAda = entry("a1");
        Entry otherAda = entryRepository.findByExternalSourceAndExternalEntryId("OTHER", "a1-" + run).orElseThrow();
        assertThat(otherAda.getId()).isNotEqualTo(racehubAda.getId());
        assertThat(otherAda.getCompetitorId()).isNotEqualTo(racehubAda.getCompetitorId());
        assertThat(otherAda.getEventClassId()).isEqualTo(buggyClassId);
        // Results go back to RaceHub by the club class id, which another system's is not
        assertThat(otherAda.getRacehubClubClassId()).isNull();
        assertThat(racehubAda.getRacehubClubClassId()).isEqualTo("club-class-buggy-" + run);

        Competitor otherDriver = competitorRepository.findById(otherAda.getCompetitorId()).orElseThrow();
        assertThat(otherDriver.getExternalSource()).isEqualTo("OTHER");
        assertThat(otherDriver.getExternalId()).isEqualTo("drv-ada-" + run);
        assertThat(competitorRepository.findByExternalSourceAndExternalId("RACEHUB", "drv-ada-" + run)).isPresent();
        assertThat(entryRepository.findByEventId(eventId)).hasSize(4);

        // Replaying the other system's file matches its own entries, not RaceHub's
        assertSummary(importFixture("entries-v1-initial.json", "OTHER", true).getBody(), 0, 0, 0, 2, 0, 1);
    }

    @Test
    void anotherSource_doesNotLinkTheEventToRaceHub() {
        linkClass("OTHER:club-class-buggy-" + run, buggyClassId);
        linkClass("OTHER:club-class-truck-" + run, truckClassId);
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-initial.json", "OTHER", false);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        var event = jdbc.queryForMap(
                "select racehub_event_id, racehub_last_revision from events where id = ?", eventId);
        assertThat(event.get("racehub_event_id")).isNull();
        assertThat(event.get("racehub_last_revision")).isNull();

        // So a RaceHub file for any RaceHub event can still be imported alongside it
        assertThat(importFixture("entries-v1-initial.json", false).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void anotherSource_hasItsOwnClassLinks() {
        ResponseEntity<JsonNode> preview = importFixture("entries-v1-unmapped-class.json", "OTHER", true);
        assertThat(preview.getBody().get("unmappedClasses").get(0).get("classKey").asString())
                .isEqualTo("OTHER:club-class-electric-" + run);

        // A RaceHub link for the same class id does not apply to the other system's file
        linkClass("club-class-electric-" + run, buggyClassId);
        assertThat(importFixture("entries-v1-unmapped-class.json", "OTHER", true).getBody().get("blocked").asBoolean())
                .isTrue();

        linkClass("OTHER:club-class-electric-" + run, truckClassId);
        ResponseEntity<JsonNode> resp = importFixture("entries-v1-unmapped-class.json", "OTHER", false);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(entryRepository.findByExternalSourceAndExternalEntryId("OTHER", "u1-" + run).orElseThrow()
                .getEventClassId()).isEqualTo(truckClassId);
    }

    @Test
    void sourceThatCannotBeKeptApart_isRejected() {
        for (String source : List.of("CSV", "other", "")) {
            var resp = restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=true",
                    HttpMethod.POST, new HttpEntity<>(withSource(fixture("entries-v1-initial.json"), source),
                            adminHeaders()), String.class);
            assertThat(resp.getStatusCode()).as(source).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private ResponseEntity<JsonNode> importFixture(String name, String source, boolean dryRun) {
        return restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=" + dryRun,
                HttpMethod.POST, new HttpEntity<>(withSource(fixture(name), source), adminHeaders()), JsonNode.class);
    }

    private static String withSource(String json, String source) {
        return json.replace("\"schema_version\": 1,", "\"schema_version\": 1, \"source\": \"" + source + "\",");
    }

    private ResponseEntity<JsonNode> importFixture(String name, boolean dryRun) {
        return restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-import?dryRun=" + dryRun,
                HttpMethod.POST, new HttpEntity<>(fixture(name), adminHeaders()), JsonNode.class);
    }

    private String fixture(String name) {
        try {
            String raw = new ClassPathResource("racehub/" + name).getContentAsString(StandardCharsets.UTF_8);
            return raw.replace("{{run}}", run);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertSummary(JsonNode body, int created, int updated, int withdrawn,
                                      int unchanged, int stale, int skipped) {
        JsonNode s = body.get("summary");
        assertThat(List.of(s.get("created").asInt(), s.get("updated").asInt(), s.get("withdrawn").asInt(),
                s.get("unchanged").asInt(), s.get("stale").asInt(), s.get("skipped").asInt()))
                .as("created, updated, withdrawn, unchanged, stale, skipped")
                .containsExactly(created, updated, withdrawn, unchanged, stale, skipped);
    }

    private Entry entry(String prefix) {
        Entry e = findEntry(prefix);
        assertThat(e).as("entry " + prefix).isNotNull();
        return e;
    }

    private Entry findEntry(String prefix) {
        return entryRepository.findByExternalSourceAndExternalEntryId("RACEHUB", prefix + "-" + run).orElse(null);
    }

    private ResponseEntity<JsonNode> resolveClasses(List<Map<String, Object>> body) {
        return restTemplate.exchange("/api/v1/admin/events/" + eventId + "/racehub-class-links",
                HttpMethod.POST, new HttpEntity<>(body, adminHeaders()), JsonNode.class);
    }

    private long racingClassOf(long eventClassId) {
        return jdbc.queryForObject("select racing_class_id from event_classes where id = ?", Long.class, eventClassId);
    }

    private long createTemplate() {
        return jdbc.queryForObject("insert into race_format_templates (name, config) values (?, '{\"type\":\"TIMED\"}') returning id",
                Long.class, "RH template " + UUID.randomUUID());
    }

    /** A racing class that was entered, from a template, in some earlier event, so it has a last-used format. */
    private long racingClassInAnotherEvent(String name, long templateId) {
        long racingClassId = jdbc.queryForObject("insert into racing_classes (name) values (?) returning id",
                Long.class, name);
        long earlier = jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, date('now', '-7 days'), 'COMPLETED') returning id""", Long.class, "Earlier " + run);
        jdbc.update("""
                insert into event_classes (event_id, racing_class_id, template_id, config_snapshot)
                values (?, ?, ?, '{"type":"TIMED"}')""", earlier, racingClassId, templateId);
        return racingClassId;
    }

    /** The club's link from a class key to the racing class of an event class. */
    private void linkClass(String classKey, long eventClassId) {
        jdbc.update("""
                insert into racehub_class_links (class_key, racing_class_id)
                select ?, racing_class_id from event_classes where id = ?""", classKey, eventClassId);
    }

    private long createEventClass(String racingClassName) {
        long racingClassId = jdbc.queryForObject("""
                insert into racing_classes (name) values (?) returning id""",
                Long.class, racingClassName);
        return jdbc.queryForObject("""
                insert into event_classes (event_id, racing_class_id, config_snapshot)
                values (?, ?, '{"type":"TIMED"}') returning id""",
                Long.class, eventId, racingClassId);
    }

    private List<Map<String, Object>> auditRows(String action) {
        return jdbc.queryForList("select * from audit_log where event_id = ? and action = ? order by id",
                eventId, action);
    }

    private String loginAs(Set<Role> roles) {
        TestAuth.SignedIn signedIn = auth.signIn(roles);
        adminUserId = signedIn.userId();
        return signedIn.token();
    }

    private HttpHeaders adminHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(adminToken);
        return headers;
    }
}
