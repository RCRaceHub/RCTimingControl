-- Scrutineering random picks (#1156): a random item is drawn once per round, for all of the round's heats together.
-- scrutineering_draws records that an item has been drawn for a round (even when nobody was picked), so a draw is
-- never repeated by accident; scrutineering_picks holds the entries picked.
CREATE TABLE scrutineering_draws (
    round_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    PRIMARY KEY (round_id, item_id),
    CONSTRAINT scrutineering_draws_round_fkey FOREIGN KEY (round_id) REFERENCES rounds(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_draws_item_fkey FOREIGN KEY (item_id) REFERENCES scrutineering_items(id) ON DELETE CASCADE
);

CREATE TABLE scrutineering_picks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    round_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    CONSTRAINT scrutineering_picks_unique UNIQUE (round_id, item_id, entry_id),
    CONSTRAINT scrutineering_picks_round_fkey FOREIGN KEY (round_id) REFERENCES rounds(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_picks_item_fkey FOREIGN KEY (item_id) REFERENCES scrutineering_items(id) ON DELETE CASCADE,
    CONSTRAINT scrutineering_picks_entry_fkey FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE
);
CREATE INDEX idx_scrutineering_picks_entry ON scrutineering_picks (entry_id);
