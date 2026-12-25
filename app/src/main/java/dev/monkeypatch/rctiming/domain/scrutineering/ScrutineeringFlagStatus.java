package dev.monkeypatch.rctiming.domain.scrutineering;

/** Where a scrutineering flag stands. Only {@code OPEN} flags need anyone's attention. */
public enum ScrutineeringFlagStatus {
    /** Raised and not yet decided. */
    OPEN,
    /** A post-race flag a referee or the race director acted on by applying a penalty in the race. */
    PENALISED,
    /** Decided against: a post-race flag with no action taken, or a recheck an official withdrew. */
    DISMISSED,
    /** A recheck a scrutineer cleared. */
    CLEARED
}
