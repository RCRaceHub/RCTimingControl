-- Heat organiser locks (#1119): an official can lock one driver's place in a heat, or a whole heat, so moves and
-- grid changes leave it alone. Stored with the race so every laptop sees the same locks.
ALTER TABLE races ADD COLUMN locked BOOLEAN NOT NULL DEFAULT 0 CHECK (locked IN (0, 1));
ALTER TABLE race_entries ADD COLUMN locked BOOLEAN NOT NULL DEFAULT 0 CHECK (locked IN (0, 1));
