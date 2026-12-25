-- Scrutineering flags (#1161): a failed post-race check raises a POST_RACE flag that a referee or the race director
-- acts on (a penalty is applied to the entry in that race) or dismisses; nothing is voided automatically. A RECHECK flag is raised by a referee or the
-- race director mid-meeting and blocks the entry's next start until a scrutineer clears it.
CREATE TABLE scrutineering_flags (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    event_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    race_id BIGINT,
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('POST_RACE', 'RECHECK')),
    status VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'PENALISED', 'DISMISSED', 'CLEARED')),
    reason VARCHAR(500),
    raised_by BIGINT,
    raised_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    resolved_by BIGINT,
    resolved_at BIGINT,
    resolution_note VARCHAR(500),
    CONSTRAINT scrutineering_flags_post_race_has_race CHECK (kind <> 'POST_RACE' OR race_id IS NOT NULL),
    CONSTRAINT scrutineering_flags_event_fkey FOREIGN KEY (event_id) REFERENCES events(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_flags_entry_fkey FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_flags_race_fkey FOREIGN KEY (race_id) REFERENCES races(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_flags_raised_by_fkey FOREIGN KEY (raised_by) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT scrutineering_flags_resolved_by_fkey FOREIGN KEY (resolved_by) REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX idx_scrutineering_flags_event ON scrutineering_flags (event_id, status);
CREATE INDEX idx_scrutineering_flags_race ON scrutineering_flags (race_id, status);
