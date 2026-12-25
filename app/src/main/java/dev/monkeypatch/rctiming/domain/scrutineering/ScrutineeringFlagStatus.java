package dev.monkeypatch.rctiming.domain.scrutineering;

/** Where a scrutineering flag stands. Only {@code OPEN} flags need anyone's attention. */
public enum ScrutineeringFlagStatus {
    /** Raised and not yet decided. */
    OPEN,
    /** A post-race flag a referee or the race director confirmed: the entry's result in the race is voided. */
    CONFIRMED,
    /** Decided against: a post-race flag not upheld, or a recheck an official withdrew. */
    DISMISSED,
    /** A recheck a scrutineer cleared. */
    CLEARED
}
