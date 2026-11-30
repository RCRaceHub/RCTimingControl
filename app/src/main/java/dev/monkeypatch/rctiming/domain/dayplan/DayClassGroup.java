package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;

/**
 * A set of classes that run together to one set of rules inside a {@link DaySpan} (table {@code day_class_groups},
 * #870). {@code rules} is the same sealed config the old per-class format used, so the generator and scoring can
 * read it unchanged; null means the group has no rules yet. The member classes live in {@code day_group_classes}
 * and are read and written through {@link DayClassGroupRepository}.
 */
public class DayClassGroup implements Identified {

    private Long id;
    private Long spanId;
    private Integer position;
    private String name;
    /** Rounds of heats the group runs in its span, 1 to 10. */
    private Integer rounds = 1;
    /** True to race the group's classes in shared, mixed heats; false (the default) gives each class its own heats. */
    private boolean mixClasses;
    private RaceFormatConfig rules;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getSpanId() { return spanId; }
    public void setSpanId(Long spanId) { this.spanId = spanId; }

    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public Integer getRounds() { return rounds; }
    public void setRounds(Integer rounds) { this.rounds = rounds; }

    public boolean isMixClasses() { return mixClasses; }
    public void setMixClasses(boolean mixClasses) { this.mixClasses = mixClasses; }

    public RaceFormatConfig getRules() { return rules; }
    public void setRules(RaceFormatConfig rules) { this.rules = rules; }
}
