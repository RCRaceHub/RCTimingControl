package dev.monkeypatch.rctiming.api.pub.dto;

import java.util.List;

/** The experimental switches that are on, by key, for pages that anyone can open (no sign-in). */
public record PublicExperimentsDto(List<String> on) {}
