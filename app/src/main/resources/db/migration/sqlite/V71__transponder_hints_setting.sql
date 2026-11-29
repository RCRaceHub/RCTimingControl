-- Whether race control suggests who owns an unknown transponder (#836). On by default; an admin can switch it off with
-- the live timing settings. 1 keeps the suggestions.
ALTER TABLE club_profiles ADD COLUMN transponder_hints BOOLEAN NOT NULL DEFAULT 1 CHECK (transponder_hints IN (0, 1));
