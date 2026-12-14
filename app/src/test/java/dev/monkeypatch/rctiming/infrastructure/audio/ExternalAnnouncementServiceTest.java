package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** An outside announcement goes to the race's announcer as an ordinary cue, and bad text sends nothing. */
class ExternalAnnouncementServiceTest {

    private final RaceRepository races = mock(RaceRepository.class);
    private final LiveTimingHub hub = mock(LiveTimingHub.class);
    private final AuditService audit = mock(AuditService.class, RETURNS_DEEP_STUBS);
    private final Clock clock = Clock.fixed(Instant.ofEpochMilli(5_000), ZoneOffset.UTC);
    private final ExternalAnnouncementService service = new ExternalAnnouncementService(races, hub, audit, clock);

    @Test
    void theWordsGoToTheRacesAnnouncerAsAnAnnouncementCue() {
        Race race = new Race();
        race.setId(7L);
        when(races.getOrThrow(7L)).thenReturn(race);

        String id = service.announce(Actor.system("api-token:x"), 7, "  Lunch is ready  ");

        ArgumentCaptor<dev.monkeypatch.rctiming.timing.dto.AudioMessage> sent =
                ArgumentCaptor.forClass(dev.monkeypatch.rctiming.timing.dto.AudioMessage.class);
        verify(hub).broadcastAudioCue(org.mockito.ArgumentMatchers.eq(7L), sent.capture());
        AnnouncerCue cue = (AnnouncerCue) sent.getValue();
        assertThat(cue.type()).isEqualTo("cue");
        assertThat(cue.kind()).isEqualTo("announcement");
        assertThat(cue.text()).isEqualTo("Lunch is ready");
        assertThat(cue.route()).isEqualTo("raceCalls");
        assertThat(cue.at()).isEqualTo(5_000);
        assertThat(cue.clipKey()).isNull();
        assertThat(id).isEqualTo(cue.id());
    }

    @Test
    void emptyOrTooLongTextSendsNothing() {
        assertThatThrownBy(() -> service.announce(Actor.system("t"), 7, "   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.announce(Actor.system("t"), 7, "x".repeat(201)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(hub, never()).broadcastAudioCue(anyLong(), org.mockito.ArgumentMatchers.any());
    }
}
