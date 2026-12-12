package dev.monkeypatch.rctiming.practice.dto;

import java.util.List;

/**
 * The open practice table a driver reads on their phone. {@code status} is {@code RUNNING}, {@code STOPPED} (the
 * latest session, shown as ended) or {@code NONE} when no session has run, in which case the name is null and the
 * rows are empty. {@code bestLapN} is how many consecutive laps the "best N laps" column averages.
 */
public record PublicPracticeDto(
        String status,
        String sessionName,
        Integer bestLapN,
        List<PublicPracticeRowDto> rows
) {}
