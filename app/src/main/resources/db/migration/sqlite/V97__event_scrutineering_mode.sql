-- Scrutineering (#1156): whether an event collects technical checks at all, and whether an unchecked driver holds the
-- start. OFF is how every existing event behaves. Only used while the scrutineering experiment switch is on.
ALTER TABLE events ADD COLUMN scrutineering_mode VARCHAR(10) NOT NULL DEFAULT 'OFF'
    CONSTRAINT events_scrutineering_mode_check CHECK (scrutineering_mode IN ('OFF', 'RECORD', 'HOLD'));
