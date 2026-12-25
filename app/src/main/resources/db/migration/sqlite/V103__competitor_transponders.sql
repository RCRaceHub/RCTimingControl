-- Every transponder number a competitor has been linked to (#1177): one row per driver and number, kept for good.
-- Filled when a number is used on an entry, linked in race control, named in practice or brought in by an import,
-- and by hand on the competitor. A number may belong to more than one driver (a hire transponder), so the number
-- alone is not unique. `active` false means the driver no longer uses it; the row stays as history.
CREATE TABLE competitor_transponders (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    competitor_id BIGINT NOT NULL,
    transponder_number VARCHAR(50) NOT NULL,
    label VARCHAR(100),
    source VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT 1,
    first_seen_at BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL,
    created_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT competitor_transponders_competitor_fkey FOREIGN KEY (competitor_id) REFERENCES competitors(id) ON DELETE CASCADE,
    CONSTRAINT competitor_transponders_key UNIQUE (competitor_id, transponder_number),
    CONSTRAINT competitor_transponders_source_check CHECK (source IN ('ENTRY', 'IMPORT', 'LINK', 'PRACTICE', 'MANUAL'))
);
CREATE INDEX idx_competitor_transponders_number ON competitor_transponders (transponder_number, last_seen_at);

-- Backfill from every entry (all four numbers) and every practice naming. One row per driver and number, however
-- many events used it; first and last seen come from the entry's or naming's own time.
INSERT INTO competitor_transponders (competitor_id, transponder_number, source, first_seen_at, last_seen_at)
SELECT competitor_id, number, MIN(source), MIN(seen_at), MAX(seen_at)
FROM (
    SELECT competitor_id, transponder_number AS number, 'ENTRY' AS source, submitted_at AS seen_at FROM entries
    UNION ALL
    SELECT competitor_id, secondary_transponder_number, 'ENTRY', submitted_at FROM entries
    UNION ALL
    SELECT competitor_id, third_transponder_number, 'ENTRY', submitted_at FROM entries
    UNION ALL
    SELECT competitor_id, fourth_transponder_number, 'ENTRY', submitted_at FROM entries
    UNION ALL
    SELECT competitor_id, transponder_number, 'PRACTICE', created_at FROM practice_drivers
)
WHERE competitor_id IS NOT NULL AND number IS NOT NULL AND TRIM(number) <> ''
GROUP BY competitor_id, number;
