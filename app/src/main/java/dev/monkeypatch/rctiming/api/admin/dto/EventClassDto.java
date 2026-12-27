package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassService;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;

import java.util.Map;

/**
 * A racing class in an event, with the race format it runs. {@code configSnapshot} is the format copied from the
 * template when the class was added (FORMAT-06) and {@code configOverride} the patch laid over it for this event
 * (FORMAT-07), null if none. Event classes with the same {@code combinedRaceGroup} race together but score
 * separately; it is null otherwise. {@code templateName}, {@code templateConfig}, {@code differsFromTemplate} and {@code hasRaces} say where
 * the copy stands against its template and whether it can still be updated from it (#1029); they are only filled
 * in on an event's class list.
 */
public record EventClassDto(
        Long id,
        Long eventId,
        Long racingClassId,
        Long templateId,
        RaceFormatConfig configSnapshot,
        Map<String, Object> configOverride,
        Long combinedRaceGroup,
        String templateName,
        boolean differsFromTemplate,
        boolean hasRaces,
        RaceFormatConfig templateConfig
) {
    /** The class with no template status: the template fields are null or false. */
    public static EventClassDto from(EventClass ec) {
        return from(ec, null);
    }

    /**
     * The class with where its format stands against its template (#1029); {@code status} is null where it is not
     * worked out, or the class has no template left.
     */
    public static EventClassDto from(EventClass ec, EventClassService.TemplateStatus status) {
        return new EventClassDto(
                ec.getId(),
                ec.getEventId(),
                ec.getRacingClassId(),
                ec.getTemplateId(),
                ec.getConfigSnapshot(),
                ec.getConfigOverride(),
                ec.getCombinedRaceGroup(),
                status == null ? null : status.templateName(),
                status != null && status.differs(),
                status != null && status.hasRaces(),
                status == null ? null : status.templateConfig()
        );
    }
}
