-- How long after a car's decoder passing, or after a hand tap, another hand tap for the same car is dropped as a
-- duplicate (#956), in milliseconds. 0 turns the check off. Set with the live timing settings.
ALTER TABLE club_profiles ADD COLUMN manual_duplicate_window_ms INTEGER NOT NULL DEFAULT 3000
    CHECK (manual_duplicate_window_ms BETWEEN 0 AND 30000);
