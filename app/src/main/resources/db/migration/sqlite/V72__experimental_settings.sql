-- Experimental features (#886): one row (id 1) holding, as JSON, which experimental features the admin has switched
-- on, so a new feature can ship behind a switch and be turned off again without a rebuild. No row means every
-- experimental feature is off. The first one is the day planner (#869).
CREATE TABLE experimental_settings (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    settings TEXT NOT NULL CHECK (json_valid(settings)),
    updated_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER))
);
