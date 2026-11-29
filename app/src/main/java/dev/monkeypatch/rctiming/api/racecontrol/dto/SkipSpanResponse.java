package dev.monkeypatch.rctiming.api.racecontrol.dto;

/**
 * The answer to skipping the rest of a day plan span: how many unstarted races were abandoned.
 *
 * @param abandoned the number of races abandoned
 */
public record SkipSpanResponse(int abandoned) {}
