package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringCheckService.ItemState;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringCheckService.ItemStatus;

/**
 * Where one checklist item stands for an entry in a race.
 *
 * @param item  the item
 * @param state {@code PASSED}, {@code FAILED} or {@code UNCHECKED}
 * @param note  the note of the latest check, or null
 * @param required whether the item is needed for this race: always for an item for everyone, for a random item only if picked
 */
public record ItemStatusDto(ScrutineeringItemDto item, ItemState state, String note, boolean required) {

    /** The status as the API shows it. */
    public static ItemStatusDto from(ItemStatus s) {
        return new ItemStatusDto(ScrutineeringItemDto.from(s.item()), s.state(), s.note(), s.required());
    }
}
