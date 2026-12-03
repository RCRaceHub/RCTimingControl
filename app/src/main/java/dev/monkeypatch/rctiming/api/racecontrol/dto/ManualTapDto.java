package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.racecontrol.ManualLapService;

/**
 * One hand tap as the tap page shows it, the answer to {@code POST .../manual-passing} and the rows of
 * {@code GET .../manual-passings}.
 *
 * @param tapId     the tap's number in its race, from 1
 * @param entryId   the car tapped
 * @param carNumber the car's number in this race, or null if it has none recorded
 * @param driver    the driver's name as live timing shows it
 * @param outcome   {@code COUNTED}, {@code DUPLICATE} (the decoder or an earlier tap just counted it) or
 *                  {@code ALREADY_FLAGGED}
 * @param undone    whether the tap was taken back
 * @param atMs      when the tap was made, in UTC milliseconds
 * @param lapsAfter the car's laps once the tap was handled
 */
public record ManualTapDto(long tapId, long entryId, String carNumber, String driver, String outcome, boolean undone,
                           long atMs, int lapsAfter) {

    public static ManualTapDto from(ManualLapService.Tap view) {
        var tap = view.tap();
        return new ManualTapDto(tap.id(), tap.entryId(), view.carNumber(), view.driver(), tap.outcome().name(),
                tap.undone(), tap.atMs(), tap.lapsAfter());
    }
}
