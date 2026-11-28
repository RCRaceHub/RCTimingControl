-- Transponder hints (#836): race control looks up who has used an unknown number before. Entries are searched by each
-- of their four numbers and practice drivers by number alone, so those lookups stay quick with years of history.
CREATE INDEX idx_entries_transponder ON entries (transponder_number);
CREATE INDEX idx_entries_secondary_transponder ON entries (secondary_transponder_number);
CREATE INDEX idx_entries_third_transponder ON entries (third_transponder_number);
CREATE INDEX idx_entries_fourth_transponder ON entries (fourth_transponder_number);
CREATE INDEX idx_practice_drivers_transponder ON practice_drivers (transponder_number);
