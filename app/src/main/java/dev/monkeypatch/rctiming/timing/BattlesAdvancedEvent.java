package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;

import java.util.List;

/**
 * The race's order was sent again (#969): published by {@link LapTimingService} with the battles as they stand, on the
 * timing thread or a request thread, so {@link FeaturedDriverService} can pick a car for the overlay's lower third.
 *
 * @param raceId     the race
 * @param battles    the cars running close together, best placed group first
 * @param lapCounted whether at least one car has completed a lap, so the order means something
 * @param running    whether the race clock is counting
 */
public record BattlesAdvancedEvent(long raceId, List<BattleGroupDto> battles, boolean lapCounted, boolean running) {}
