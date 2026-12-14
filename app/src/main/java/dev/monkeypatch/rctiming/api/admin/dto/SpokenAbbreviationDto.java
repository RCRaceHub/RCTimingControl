package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations.Entry;

/**
 * One spoken abbreviation, as sent and received on {@code /api/v1/admin/audio/abbreviations}.
 *
 * @param written what is typed in a class or race name, such as {@code 2WD}
 * @param spoken  what to say instead, such as {@code two wheel drive}
 */
public record SpokenAbbreviationDto(String written, String spoken) {

    public static SpokenAbbreviationDto from(Entry entry) {
        return new SpokenAbbreviationDto(entry.written(), entry.spoken());
    }

    public Entry toEntry() {
        return new Entry(written, spoken);
    }
}
