package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringApplies;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringCarryOver;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * One checklist item, as read and as saved. The order of the list is the order shown.
 *
 * @param id            the item's id when read; ignored when saving
 * @param name          what is checked, such as Weight
 * @param limitText     the limit shown to the scrutineer as text, or null
 * @param applies       {@code ALL} drivers or a {@code RANDOM} draw each round
 * @param randomPercent for a random item, the share of drivers drawn, 1 to 100
 * @param carryOver     {@code EVERY_HEAT}, or {@code ONCE} per meeting until the car changes
 * @param postRace      whether the item is also checked after the race
 */
public record ScrutineeringItemDto(Long id, @NotBlank @Size(max = 100) String name,
                                   @Size(max = 255) String limitText, @NotNull ScrutineeringApplies applies,
                                   @Min(1) @Max(100) int randomPercent, @NotNull ScrutineeringCarryOver carryOver,
                                   boolean postRace) {

    /** The item as the API shows it. */
    public static ScrutineeringItemDto from(ScrutineeringItem i) {
        return new ScrutineeringItemDto(i.getId(), i.getName(), i.getLimitText(), i.getApplies(),
                i.getRandomPercent(), i.getCarryOver(), i.isPostRace());
    }

    /** A new entity carrying the saved fields; the service sets the owner and the order. */
    public ScrutineeringItem toEntity() {
        ScrutineeringItem item = new ScrutineeringItem();
        item.setName(name.strip());
        item.setLimitText(limitText == null || limitText.isBlank() ? null : limitText.strip());
        item.setApplies(applies);
        item.setRandomPercent(randomPercent);
        item.setCarryOver(carryOver);
        item.setPostRace(postRace);
        return item;
    }
}
