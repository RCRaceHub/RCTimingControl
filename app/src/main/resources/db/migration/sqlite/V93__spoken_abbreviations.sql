-- The club's list of abbreviations to spell out when speaking (AUDIO-29): one row (id 1) holding the list as a JSON
-- array of {"written","spoken"}. No row means the built-in list applies; a row with an empty array means none.
CREATE TABLE spoken_abbreviations (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    entries TEXT NOT NULL CHECK (json_valid(entries)),
    updated_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER))
);
