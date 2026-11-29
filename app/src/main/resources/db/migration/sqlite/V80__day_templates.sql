-- Day templates (#871): a club's saved day plan (days, spans, class groups with their rules) to start a new
-- event's plan from. The whole plan is one JSON document, like a race format template's config, because a template
-- is only ever read and written whole and a copy is taken when it is applied (snapshot at assignment, FORMAT-06).
-- Classes in the document are the club's racing class ids, so a template fits any event that enters those classes.
-- Additive: used only while the experimental Day planner switch is on (#886).
CREATE TABLE day_templates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name VARCHAR(150) NOT NULL CHECK (length(trim(name)) > 0),
    description TEXT,
    body TEXT NOT NULL CHECK (json_valid(body)),
    created_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    updated_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT uq_day_templates_name UNIQUE (name)
);
