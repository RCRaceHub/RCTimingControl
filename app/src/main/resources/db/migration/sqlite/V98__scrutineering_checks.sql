-- Scrutineering (#1156). A checklist item belongs either to a racing class (the club's template, edited by an admin) or
-- to an event class (the copy an event takes the first time it uses scrutineering, so later template edits leave past
-- events alone, as with race formats). A check is one scrutineer's pass or fail of one item for one entry; checks are
-- never edited or deleted, so the history is kept with the event.
CREATE TABLE scrutineering_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    racing_class_id BIGINT,
    event_class_id BIGINT,
    name VARCHAR(100) NOT NULL,
    limit_text VARCHAR(255),
    applies VARCHAR(10) NOT NULL DEFAULT 'ALL' CHECK (applies IN ('ALL', 'RANDOM')),
    random_percent INTEGER NOT NULL DEFAULT 10 CHECK (random_percent BETWEEN 1 AND 100),
    carry_over VARCHAR(12) NOT NULL DEFAULT 'EVERY_HEAT' CHECK (carry_over IN ('EVERY_HEAT', 'ONCE')),
    post_race BOOLEAN NOT NULL DEFAULT 0 CHECK (post_race IN (0, 1)),
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT scrutineering_items_one_owner CHECK ((racing_class_id IS NULL) <> (event_class_id IS NULL)),
    CONSTRAINT scrutineering_items_racing_class_fkey FOREIGN KEY (racing_class_id) REFERENCES racing_classes(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_items_event_class_fkey FOREIGN KEY (event_class_id) REFERENCES event_classes(id) ON DELETE CASCADE
);
CREATE INDEX idx_scrutineering_items_racing_class ON scrutineering_items (racing_class_id);
CREATE INDEX idx_scrutineering_items_event_class ON scrutineering_items (event_class_id);

CREATE TABLE scrutineering_checks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    race_id BIGINT,
    result VARCHAR(4) NOT NULL CHECK (result IN ('PASS', 'FAIL')),
    post_race BOOLEAN NOT NULL DEFAULT 0 CHECK (post_race IN (0, 1)),
    note VARCHAR(500),
    checked_by BIGINT,
    checked_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    CONSTRAINT scrutineering_checks_item_fkey FOREIGN KEY (item_id) REFERENCES scrutineering_items(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_checks_entry_fkey FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_checks_race_fkey FOREIGN KEY (race_id) REFERENCES races(id) ON DELETE SET NULL,
    CONSTRAINT scrutineering_checks_user_fkey FOREIGN KEY (checked_by) REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX idx_scrutineering_checks_entry ON scrutineering_checks (entry_id, item_id);
