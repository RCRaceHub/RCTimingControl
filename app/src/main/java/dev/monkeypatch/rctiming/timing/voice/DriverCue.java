package dev.monkeypatch.rctiming.timing.voice;

import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations;
import java.util.List;
import java.util.UUID;

/**
 * One spoken message for one driver's earpiece, sent on {@code /topic/event/{eventId}/driver-cues} (the driver voice
 * experiment, #1007). The server works out what is worth saying and words it; the driver's phone plays only the cues
 * whose {@code entryId} it follows, after dropping the {@link Segment}s the driver switched off.
 *
 * @param type     always {@code "driverCue"}, so a client can tell it from other messages
 * @param id       unique to this cue
 * @param at       when the server sent it, in UTC milliseconds
 * @param entryId  the entry (car) the cue is for
 * @param kind     {@code lap} (a lap was counted), {@code penalty} or {@code flag}
 * @param segments the parts of the message in the order they are spoken
 */
public record DriverCue(String type, String id, long at, long entryId, String kind, List<Segment> segments) {

    /**
     * One part of a cue.
     *
     * @param kind {@code lap}, {@code best}, {@code position}, {@code ahead}, {@code behind}, {@code penalty} or
     *             {@code flag}; the phone's settings switch each kind on or off
     * @param text the words to say
     * @param gapMs for {@code ahead} and {@code behind}, the gap in milliseconds, so the phone can leave out a gap
     *              longer than the driver wants to hear; null for other kinds
     * @param closing for {@code ahead} and {@code behind}, true when the gap is closing, so the phone can drop the
     *                trend words if the driver does not want them
     */
    public record Segment(String kind, String text, Long gapMs, boolean closing) {

        /** Abbreviations in the words are spelled out for the phone's voice. */
        public Segment {
            text = SpokenAbbreviations.expand(text);
        }

        /** A segment with no gap. */
        public static Segment of(String kind, String text) {
            return new Segment(kind, text, null, false);
        }
    }

    /** A cue stamped with a new id and the time it is sent. */
    public static DriverCue of(long at, long entryId, String kind, List<Segment> segments) {
        return new DriverCue("driverCue", UUID.randomUUID().toString(), at, entryId, kind, List.copyOf(segments));
    }
}
