-- Scrutineering (#1156): a race on the grid can be held until its drivers are checked. Start is refused while the
-- flag is set. It is a flag on the race, not a race state, so the state machine is unchanged.
ALTER TABLE races ADD COLUMN scrutineering_hold BOOLEAN NOT NULL DEFAULT 0 CHECK (scrutineering_hold IN (0, 1));
