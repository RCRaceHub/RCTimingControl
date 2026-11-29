-- Day planner (#870): one plan per event day, split into typed spans (free or seeded practice, qualifying, finals,
-- a one-off race, a break), each holding class groups that run to their own rules. Additive: the old per-class
-- formats are untouched and the planner is used only while the experimental switch is on (#886).
-- Times are minutes after midnight, so a plan has no time zone and an estimate can be shifted without dates.
CREATE TABLE day_plans (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    event_id BIGINT NOT NULL,
    day_number INTEGER NOT NULL CHECK (day_number >= 1),
    plan_date TEXT CHECK (plan_date IS NULL OR date(plan_date) IS NOT NULL),
    start_minute INTEGER NOT NULL DEFAULT 540 CHECK (start_minute BETWEEN 0 AND 1439),
    created_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    updated_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT day_plans_event_id_fkey FOREIGN KEY (event_id) REFERENCES events(id) ON DELETE CASCADE,
    CONSTRAINT day_plans_event_day_key UNIQUE (event_id, day_number)
);

CREATE TABLE day_spans (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    day_plan_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    span_type TEXT NOT NULL CHECK (span_type IN
        ('FREE_PRACTICE', 'SEEDED_PRACTICE', 'QUALIFYING', 'FINALS', 'ONE_OFF', 'BREAK')),
    name TEXT,
    window_minutes INTEGER NOT NULL CHECK (window_minutes >= 0),
    gap_seconds INTEGER NOT NULL DEFAULT 120 CHECK (gap_seconds >= 0),
    interlaced INTEGER NOT NULL DEFAULT 1 CHECK (interlaced IN (0, 1)),
    auto_advance INTEGER NOT NULL DEFAULT 1 CHECK (auto_advance IN (0, 1)),
    count_earlier_days INTEGER NOT NULL DEFAULT 0 CHECK (count_earlier_days IN (0, 1)),
    CONSTRAINT day_spans_plan_id_fkey FOREIGN KEY (day_plan_id) REFERENCES day_plans(id) ON DELETE CASCADE,
    CONSTRAINT day_spans_plan_position_key UNIQUE (day_plan_id, position)
);

CREATE TABLE day_class_groups (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    span_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    rules_config TEXT CHECK (rules_config IS NULL OR json_valid(rules_config)),
    CONSTRAINT day_class_groups_span_id_fkey FOREIGN KEY (span_id) REFERENCES day_spans(id) ON DELETE CASCADE,
    CONSTRAINT day_class_groups_span_position_key UNIQUE (span_id, position)
);

-- span_id is repeated here so the database itself refuses a class in two groups of one span.
CREATE TABLE day_group_classes (
    group_id BIGINT NOT NULL,
    span_id BIGINT NOT NULL,
    event_class_id BIGINT NOT NULL,
    PRIMARY KEY (group_id, event_class_id),
    CONSTRAINT day_group_classes_group_id_fkey FOREIGN KEY (group_id) REFERENCES day_class_groups(id) ON DELETE CASCADE,
    CONSTRAINT day_group_classes_span_id_fkey FOREIGN KEY (span_id) REFERENCES day_spans(id) ON DELETE CASCADE,
    CONSTRAINT day_group_classes_event_class_id_fkey FOREIGN KEY (event_class_id) REFERENCES event_classes(id) ON DELETE CASCADE,
    CONSTRAINT day_group_classes_span_class_key UNIQUE (span_id, event_class_id)
);

CREATE INDEX day_group_classes_event_class_idx ON day_group_classes(event_class_id);
