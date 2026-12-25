package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringPick;

/**
 * One random pick.
 *
 * @param itemId  the random checklist item
 * @param entryId the entry picked for it
 */
public record PickDto(Long itemId, Long entryId) {

    /** The pick as the API shows it. */
    public static PickDto from(ScrutineeringPick p) {
        return new PickDto(p.getItemId(), p.getEntryId());
    }
}
