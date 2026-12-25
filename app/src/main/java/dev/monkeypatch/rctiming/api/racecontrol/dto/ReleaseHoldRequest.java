package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.Size;

/**
 * The body of a release.
 *
 * @param reason why the start goes ahead; required when drivers are still unchecked, kept in the audit log
 */
public record ReleaseHoldRequest(@Size(max = 500) String reason) {
}
