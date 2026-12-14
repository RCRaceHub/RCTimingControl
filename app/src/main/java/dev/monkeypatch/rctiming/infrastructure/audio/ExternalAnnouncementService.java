package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Has a race's announcer say something an outside tool sent (#750, scope {@code AUDIO_ANNOUNCE}). It sends one
 * {@link AnnouncerCue} of kind {@code announcement} on the race's audio topic, the same message the server's own
 * calls use, so the announcer's browser plays it on the club's {@code raceCalls} outputs with no change to the audio
 * code. The words are spoken as sent (abbreviations expanded), with no pre-made clip. Every announcement is audited
 * with the token that sent it, in the transaction of the call (on the write connection), before the cue is sent. Called
 * on a request thread.
 */
@Service
public class ExternalAnnouncementService {

    /** The most characters one announcement may have. */
    public static final int MAX_TEXT = 200;

    private final RaceRepository races;
    private final LiveTimingHub hub;
    private final AuditService audit;
    private final Clock clock;

    @Autowired
    public ExternalAnnouncementService(RaceRepository races, LiveTimingHub hub, AuditService audit) {
        this(races, hub, audit, Clock.systemUTC());
    }

    ExternalAnnouncementService(RaceRepository races, LiveTimingHub hub, AuditService audit, Clock clock) {
        this.races = races;
        this.hub = hub;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Sends the words to the race's announcer, now.
     *
     * @return the id of the call, as the announcer lists it in "Recent calls"
     * @throws IllegalArgumentException (400) for empty text or more than {@link #MAX_TEXT} characters
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) for an unknown race
     */
    @Transactional
    public String announce(Actor actor, long raceId, String text) {
        // Control characters and line breaks are not speech, and would break the audit line
        String words = text == null ? "" : text.replaceAll("\\p{Cntrl}+", " ").strip();
        if (words.isEmpty() || words.length() > MAX_TEXT) {
            throw new IllegalArgumentException("An announcement needs between 1 and " + MAX_TEXT + " characters");
        }
        Race race = races.getOrThrow(raceId);
        AnnouncerCue cue = AnnouncerCue.of(clock.millis(), "announcement", words, null, "raceCalls", null, null);
        // The audit row first, so a failure to record it sends nothing; the cue goes last
        audit.entry(actor, "AUDIO_ANNOUNCED").entity("race", race.getId()).race(race.getId())
                .summary("Announced \"" + words + "\" on race " + race.getId()).record();
        hub.broadcastAudioCue(race.getId(), cue);
        return cue.id();
    }
}
