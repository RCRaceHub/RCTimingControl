-- Club-wide minimum lap time (#1193), used where no track or class limit is set and in open practice. 0 is off, the
-- default, so nothing changes on upgrade.
ALTER TABLE club_profiles ADD COLUMN min_lap_ms INTEGER NOT NULL DEFAULT 0
    CHECK (min_lap_ms BETWEEN 0 AND 600000);
