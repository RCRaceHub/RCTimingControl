package dev.monkeypatch.rctiming.domain.scrutineering;

/** Why a scrutineering flag was raised: a failed check after a race, or an official asking for a recheck. */
public enum ScrutineeringFlagKind {
    /** A post-race check failed; a referee or the race director confirms (the result is voided) or dismisses it. */
    POST_RACE,
    /** An official wants the car checked again; its next start is blocked until a scrutineer clears the flag. */
    RECHECK
}
