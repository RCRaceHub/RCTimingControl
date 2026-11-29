package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.persistence.convert.JsonTextConverter;
import tools.jackson.core.type.TypeReference;

/** Stores a {@link DayTemplateBody} as JSON text in {@code day_templates.body}. */
public class DayTemplateBodyConverter extends JsonTextConverter<DayTemplateBody> {

    public DayTemplateBodyConverter() {
        super(new TypeReference<>() {});
    }
}
