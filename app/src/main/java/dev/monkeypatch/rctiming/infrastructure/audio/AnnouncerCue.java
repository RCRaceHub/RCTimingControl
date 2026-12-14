package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations;
import dev.monkeypatch.rctiming.timing.dto.AudioMessage;
import java.util.UUID;

/**
 * One "say or play this now" instruction for the announcer's browser, sent on {@code /topic/race/{id}/audio} (#968).
 * The server decides what is said and when; the browser only plays it, on the outputs the club routed for
 * {@code route}.
 *
 * @param type      always {@code "cue"}, so a client can tell it from the running order and auto run's lines on the
 *                  same topic
 * @param id        unique to this cue, so a client can list or de-duplicate calls
 * @param at        when the server sent it, in UTC milliseconds
 * @param kind      what the call is for, for the "Recent calls" list: {@code gridCall}, {@code staggerCall},
 *                  {@code countdown}, {@code finalBeep}, {@code timeUp}, {@code startHorn}, {@code go},
 *                  {@code stop}, {@code resume}, {@code finishHorn}, {@code raceFinished}, {@code abandon},
 *                  {@code carFinish}, {@code nextRace} or {@code announcement} (words sent by an outside tool)
 * @param text      the words to say; also the fallback when {@code clipKey} has no pre-made clip. Null for a horn
 *                  alone
 * @param clipKey   the key of the pre-generated clip to play instead of speaking {@code text}, or null
 * @param route     which of the club's outputs it goes to ({@code raceCalls}, {@code countdown}, {@code stagger},
 *                  {@code carFinish}, {@code nextRace}, {@code raceFinished}, {@code startHorn}, {@code finishHorn} or
 *                  {@code tick})
 * @param horn      a horn to sound first: {@code start}, {@code finish}, {@code tick} or {@code tickLast}; null for none
 * @param afterHorn the horn whose length to wait before speaking, {@code start} or {@code finish}; null to speak at once.
 *                  The browser knows how long the club's horn sound is, so it keeps the wait
 */
public record AnnouncerCue(String type, String id, long at, String kind, String text, String clipKey, String route,
                           String horn, String afterHorn) implements AudioMessage {

    /** A cue stamped with a new id and the time it is sent. */
    public static AnnouncerCue of(long at, String kind, String text, String clipKey, String route, String horn,
                                  String afterHorn) {
        return new AnnouncerCue("cue", UUID.randomUUID().toString(), at, kind,
                SpokenAbbreviations.expand(text), clipKey, route, horn, afterHorn);
    }
}
