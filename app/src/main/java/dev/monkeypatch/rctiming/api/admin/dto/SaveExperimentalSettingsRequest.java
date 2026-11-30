package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/** The body of {@code PUT /api/v1/admin/experimental}: each feature key and whether it is on (#886). */
public record SaveExperimentalSettingsRequest(@NotNull Map<String, Boolean> enabled) {}
