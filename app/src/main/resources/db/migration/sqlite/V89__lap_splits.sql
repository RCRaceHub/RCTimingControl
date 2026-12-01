-- Lap splits (#956): an official splits one long lap of a finished heat into two, because the decoder missed a
-- crossing. The timed result is never changed; each split is a correction record that the result is rebuilt from,
-- like a marshal lap. lap_number is the lap's number in the timed result (so it stays the same whatever else is
-- split), first_part_ms is how long the first of the two new laps is, and the second takes the rest of the lap.
CREATE TABLE lap_splits (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    race_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    lap_number INTEGER NOT NULL,
    first_part_ms BIGINT NOT NULL,
    original_lap_ms BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL DEFAULT '',
    acting_user_id BIGINT NOT NULL,
    acting_user_name VARCHAR(200) NOT NULL,
    split_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT lap_splits_lap_number_check CHECK (lap_number >= 1),
    CONSTRAINT lap_splits_parts_check CHECK (first_part_ms > 0 AND first_part_ms < original_lap_ms),
    CONSTRAINT lap_splits_race_entry_lap_key UNIQUE (race_id, entry_id, lap_number),
    CONSTRAINT lap_splits_entry_id_fkey FOREIGN KEY (entry_id) REFERENCES entries(id),
    CONSTRAINT lap_splits_race_id_fkey FOREIGN KEY (race_id) REFERENCES races(id) ON DELETE CASCADE
);
CREATE INDEX idx_lap_splits_race_id ON lap_splits (race_id);
