-- Links a race format of the club's RaceHub (its id, as the entry export's event.race_format_id carries it) to one of
-- the club's day templates (#871), once for the whole club. It sits beside racehub_format_links, which keeps serving
-- the old format templates while the experimental Day planner switch is off. Deleting the day template removes its
-- links, so a meeting then falls back to the official picking a plan, as with no RaceHub.
CREATE TABLE racehub_day_template_links (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    format_key VARCHAR(150) NOT NULL,
    day_template_id BIGINT NOT NULL,
    created_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    updated_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT uq_racehub_day_template_links UNIQUE (format_key),
    CONSTRAINT racehub_day_template_links_template_fkey FOREIGN KEY (day_template_id) REFERENCES day_templates(id) ON DELETE CASCADE
);
CREATE INDEX idx_racehub_day_template_links_template_id ON racehub_day_template_links (day_template_id);
