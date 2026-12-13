package dev.monkeypatch.rctiming.domain.format;

/**
 * What a stagger start does with a car that crosses the line before its turn (#1038). A format sets one per class, so
 * each class can follow its own club's rule. Only a stagger start reads it. Saved in a format's JSON by name; a config
 * saved without one reads {@link #LOSE_EARLY_LAP}, so every existing format keeps the rule it had.
 */
public enum JumpStartRule {
    /**
     * The early crossing is flagged to the referee but not counted, and the car's own time starts at its next
     * crossing, so its window ends later than the others' (the rule before #1038, and the default).
     */
    LOSE_EARLY_LAP,
    /**
     * The early crossing is flagged and not counted, but the car's window still ends at its slot plus the race
     * length, like a car that started on time: the car loses the time it spent before its next crossing, however late that is
     * (the max race window's cap on a late start does not apply).
     */
    KEEP_SLOT_WINDOW,
    /**
     * The early crossing counts as the car's start and its window follows the slot; the flag goes to the referee, who
     * applies any time or lap penalty from the flag.
     */
    COUNT_AND_PENALISE;

    /** A missing rule, as in a config saved before #1038, reads the default. */
    public static JumpStartRule orDefault(JumpStartRule rule) {
        return rule == null ? LOSE_EARLY_LAP : rule;
    }
}
