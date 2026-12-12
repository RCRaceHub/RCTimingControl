package dev.monkeypatch.rctiming.practice.dto;

/**
 * One named driver in the public practice table (the {@code publicPractice} experiment). Unlike the officials' row it
 * has no transponder number and no user id. Times are milliseconds; a time is null until the driver has one.
 */
public record PublicPracticeRowDto(
        int position,
        String name,
        int laps,
        Long bestLapMs,
        Long bestConsecutiveNMs,
        Long lastLapMs,
        int runs
) {}
