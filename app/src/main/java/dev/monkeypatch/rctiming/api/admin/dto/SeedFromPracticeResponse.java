package dev.monkeypatch.rctiming.api.admin.dto;

/**
 * What seeding qualifying from practice did: how many driver places in the qualifying heats were dealt, and how many
 * of those drivers had no practice time and so kept their old place in the seeding.
 */
public record SeedFromPracticeResponse(int drivers, int withoutTime) {}
