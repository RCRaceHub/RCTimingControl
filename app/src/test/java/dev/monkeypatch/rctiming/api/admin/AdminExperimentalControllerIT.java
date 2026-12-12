package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The experimental feature switches: any official reads the list of features in test, only an admin changes it, and a change is audited (#886). */
class AdminExperimentalControllerIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/admin/experimental";

    @Autowired TestAuth auth;
    @Autowired TestHttp restTemplate;

    @Test
    void anAdminSavesAndAnyOfficialSeesEachFeatureInTestWithItsOwnSwitch() {
        String admin = loginAs(Set.of(Role.ADMIN));
        String referee = loginAs(Set.of(Role.REFEREE));

        // A switch for a feature that is not in test is dropped, so a stale one cannot linger; the others are kept
        assertThat(put(admin, Map.of("dayPlanner", true, "raceKeys", true)).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> seen = get(referee);
        assertThat(seen.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode features = seen.getBody().get("features");
        assertThat(features).extracting(f -> f.get("key").asString())
                .containsExactly("nextHeatButton", "raceKeys", "quickFinish", "wrongHeatBulk", "marshalLaps",
                        "reportDialog", "walkInDrawer", "swapPopover", "pinnedWrongHeat", "wrongHeatUnderResults", "startMeetingButton",
                        "plannerPrefill", "copyMeeting", "entryQuickAdd", "entryPaste", "entryInlineTransponder",
                        "meetingChecklist", "dayWrapUp", "printPage", "backupDownload", "menuGroups", "phoneNav",
                        "findMyName", "scheduleToday", "restoreGuide", "autoRunAsk", "rotateHeats", "firstsTieBreak", "landingChooser",
                        "driverVoice", "overlayClock", "publicPractice", "announcerQueue", "voiceGrid");
        assertThat(features).extracting(f -> f.get("enabled").asBoolean())
                .containsExactly(false, true, false, false, false, false, false, false, false, false, false, false,
                        false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false, false);
    }

    @Test
    void anyoneCanSeeWhichSwitchesAreOnWithoutSigningIn() {
        String admin = loginAs(Set.of(Role.ADMIN));
        assertThat(put(admin, Map.of("phoneNav", true, "findMyName", false, "raceKeys", true)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        try {
            ResponseEntity<JsonNode> open = restTemplate.exchange("/api/v1/public/experimental", HttpMethod.GET,
                    HttpEntity.EMPTY, JsonNode.class);
            assertThat(open.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(open.getBody().get("on")).extracting(JsonNode::asString).containsExactly("phoneNav");
        } finally {
            put(admin, Map.of("phoneNav", false, "raceKeys", false));
        }
    }

    @Test
    void aRaceDirectorCannotChangeTheSwitches() {
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));

        assertThat(put(director, Map.of()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void anonymousCallersAreRefused() {
        ResponseEntity<JsonNode> resp = restTemplate.exchange(URL, HttpMethod.GET, HttpEntity.EMPTY, JsonNode.class);

        assertThat(resp.getStatusCode().value()).isIn(401, 403);
    }

    private ResponseEntity<JsonNode> get(String token) {
        return restTemplate.exchange(URL, HttpMethod.GET, new HttpEntity<>(headers(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> put(String token, Map<String, Boolean> enabled) {
        return restTemplate.exchange(URL, HttpMethod.PUT,
                new HttpEntity<>(Map.of("enabled", enabled), headers(token)), JsonNode.class);
    }

    private HttpHeaders headers(String token) {
        return TestAuth.bearer(token);
    }

    private String loginAs(Set<Role> roles) {
        return auth.tokenFor(roles);
    }
}
