package dev.monkeypatch.rctiming.domain.transponder;

/**
 * Which of an entry's transponders a swap changes (L6, L11, #482). The third and fourth are optional extras.
 * {@link #ADDITIONAL} adds a number after all the others, so an entry can hold any number of transponders (#1177);
 * it only ever adds, so a blank number is ignored.
 */
public enum TransponderSlot {
    PRIMARY,
    SECONDARY,
    THIRD,
    FOURTH,
    ADDITIONAL
}
