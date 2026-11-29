package dev.monkeypatch.rctiming.domain.dayplan;

/**
 * What a span of the day is for (#870). Qualifying and finals are required in an event's plan; the rest are
 * optional. A {@link #BREAK} holds no class groups.
 */
public enum SpanType {
    /** Open track for everyone, no heats, never scored. */
    FREE_PRACTICE,
    /** Timed heats whose result seeds qualifying. */
    SEEDED_PRACTICE,
    QUALIFYING,
    FINALS,
    /** A single extra race at the end of the day. */
    ONE_OFF,
    /** Lunch or a track repair: only takes time. */
    BREAK;

    /** True for the two kinds of practice, which can set their own heat length and start type. */
    public boolean isPractice() {
        return this == FREE_PRACTICE || this == SEEDED_PRACTICE;
    }

    /** True for a type that runs heats for class groups, that is every type but a break. */
    public boolean holdsGroups() {
        return this != BREAK;
    }
}
