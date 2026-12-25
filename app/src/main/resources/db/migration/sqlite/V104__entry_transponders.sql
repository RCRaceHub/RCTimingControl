-- Every transponder an entry races on moves to a table (#1177), so an entry can have as many as it needs instead of
-- four. `position` is the slot: 1 the primary, 2 the secondary, 3 and 4 the extras that already existed, then any
-- more. Positions may have gaps (a secondary removed while a third stays keeps its slot). `entries.transponder_number`
-- stays as a copy of position 1 for the indexes and queries that read the primary, and the imported_* columns, which
-- only note what an import file said for the first two slots, are unchanged.
CREATE TABLE entry_transponders (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    entry_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    transponder_number VARCHAR(20) NOT NULL,
    CONSTRAINT entry_transponders_entry_fkey FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
    CONSTRAINT entry_transponders_position_key UNIQUE (entry_id, position),
    CONSTRAINT entry_transponders_number_key UNIQUE (entry_id, transponder_number),
    CONSTRAINT entry_transponders_position_check CHECK (position >= 1)
);
CREATE INDEX idx_entry_transponders_number ON entry_transponders (transponder_number);

-- Carry every existing number over in its slot. A number repeated within one entry keeps its first slot.
INSERT INTO entry_transponders (entry_id, position, transponder_number)
SELECT id, 1, TRIM(transponder_number) FROM entries WHERE TRIM(transponder_number) <> '';
INSERT OR IGNORE INTO entry_transponders (entry_id, position, transponder_number)
SELECT id, 2, TRIM(secondary_transponder_number) FROM entries WHERE TRIM(COALESCE(secondary_transponder_number, '')) <> '';
INSERT OR IGNORE INTO entry_transponders (entry_id, position, transponder_number)
SELECT id, 3, TRIM(third_transponder_number) FROM entries WHERE TRIM(COALESCE(third_transponder_number, '')) <> '';
INSERT OR IGNORE INTO entry_transponders (entry_id, position, transponder_number)
SELECT id, 4, TRIM(fourth_transponder_number) FROM entries WHERE TRIM(COALESCE(fourth_transponder_number, '')) <> '';

DROP INDEX idx_entries_secondary_transponder;
DROP INDEX idx_entries_third_transponder;
DROP INDEX idx_entries_fourth_transponder;
ALTER TABLE entries DROP COLUMN secondary_transponder_number;
ALTER TABLE entries DROP COLUMN third_transponder_number;
ALTER TABLE entries DROP COLUMN fourth_transponder_number;

-- Keeps position 1 in step with the primary column for entries written by plain SQL (the demo club's seed data, a
-- hand-run script). The application writes every position itself and these never disagree with it.
CREATE TRIGGER trg_entries_primary_transponder_insert AFTER INSERT ON entries
BEGIN
    INSERT OR IGNORE INTO entry_transponders (entry_id, position, transponder_number)
    VALUES (NEW.id, 1, NEW.transponder_number);
END;
CREATE TRIGGER trg_entries_primary_transponder_update AFTER UPDATE OF transponder_number ON entries
WHEN NEW.transponder_number <> OLD.transponder_number
BEGIN
    UPDATE entry_transponders SET transponder_number = NEW.transponder_number
    WHERE entry_id = NEW.id AND position = 1;
END;
