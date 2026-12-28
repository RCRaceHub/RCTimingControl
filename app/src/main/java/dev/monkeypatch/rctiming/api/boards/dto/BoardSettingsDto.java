package dev.monkeypatch.rctiming.api.boards.dto;

import java.util.List;

/**
 * The club's thresholds a board draws with, the answer of {@code GET /api/v1/boards/settings} (#505), in milliseconds.
 * {@code closeGapMs} is how near the car ahead is shown as close (0 switches the amber row off); {@code lateMarginMs}
 * is how far past its average lap a car is before its lap bar turns red; {@code truncateToHundredths} says times are shown to hundredths of a second, cut and
 * never rounded; {@code hiddenRowIcons} are the row icons
 * (pace, flying, lap, close, lapped, penalty, signal) the club has switched off on the timing screens;
 * {@code scaleCarImages} is the experimental switch {@code liveCarImages}, which gives the Live Race screen large
 * car photos sized to the heat. It is here, not on an admin endpoint, because the boards are anonymous.
 */
public record BoardSettingsDto(int closeGapMs, int lateMarginMs, boolean truncateToHundredths,
                               List<String> hiddenRowIcons, boolean scaleCarImages) {
}
