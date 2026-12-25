package dev.monkeypatch.rctiming.domain.format;

/**
 * How a class's qualifying heats are ranked. {@link #ROUND_BY_ROUND} scores low points per round, best X counting;
 * {@link #FTQ} ranks by total laps and then best lap, {@link #FASTEST_LAP} by each driver's best single lap and
 * {@link #CONSECUTIVE_LAPS} by their best run of the format's consecutive laps in one heat.
 * See {@code docs/scoring.md}.
 */
public enum QualifyingType {
    FTQ, ROUND_BY_ROUND, FASTEST_LAP, CONSECUTIVE_LAPS
}
