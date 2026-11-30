package dev.monkeypatch.rctiming.experimental;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Saving and reading the experimental feature switches (#886). */
class ExperimentalSettingsServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private static final ExperimentalFeature FEATURE = new ExperimentalFeature("tryout", "Try-out", "A feature in test");

    private final ExperimentalSettingsRepository repository = mock(ExperimentalSettingsRepository.class);
    private final AuditService audit = mock(AuditService.class, RETURNS_DEEP_STUBS);
    private final ExperimentalSettingsService service = new ExperimentalSettingsService(repository,
            new ExperimentalFeatures(List.of(FEATURE)), audit, JsonMapper.builder().build(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aClubThatSavedNothingHasEveryExperimentalFeatureOff() {
        when(repository.find()).thenReturn(Optional.empty());

        assertThat(service.isOn("tryout")).isFalse();
    }

    @Test
    void aSavedSwitchIsWrittenAsJsonAndReadBack() {
        var captured = ArgumentCaptor.forClass(String.class);

        ExperimentalSettings saved = service.save(Actor.system("test"), Map.of("tryout", true));

        verify(repository).save(captured.capture(), eq(NOW));
        when(repository.find()).thenReturn(Optional.of(captured.getValue()));
        assertThat(saved.isOn("tryout")).isTrue();
        verify(audit).entry(any(Actor.class), eq("EXPERIMENTAL_SETTINGS_SAVED"));
        assertThat(service.get()).isEqualTo(saved);
    }

    @Test
    void aSwitchForAFeatureNotInTestIsDropped() {
        ExperimentalSettings saved = service.save(Actor.system("test"), Map.of("gone", true));

        assertThat(saved.enabled()).containsOnlyKeys("tryout");
        assertThat(saved.isOn("gone")).isFalse();
    }

    @Test
    void aDocumentFromBeforeTheSwitchesWereKeyedStillReadsAsOff() {
        when(repository.find()).thenReturn(Optional.of("{\"dayPlanner\":true}"));

        assertThat(service.get().enabled()).isEmpty();
        assertThat(service.isOn("dayPlanner")).isFalse();
    }

    @Test
    void aSavedDocumentThatCannotBeReadMeansOff() {
        when(repository.find()).thenReturn(Optional.of("{\"enabled\":\"maybe\"}"));

        assertThat(service.get()).isEqualTo(ExperimentalSettings.defaults());
    }

    @Test
    void theFeaturesInTestAreListedForThePage() {
        assertThat(service.features()).containsExactly(FEATURE);
    }
}
