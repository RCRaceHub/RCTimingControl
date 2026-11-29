-- A timed practice span runs heats like seeded practice but its results do not seed qualifying (#869); a seeded
-- practice span does. Every span saved so far keeps seeding, so the default is 1. Only read for practice spans, and
-- only while the experimental Day planner switch is on (#886).
ALTER TABLE day_spans ADD COLUMN seeds_qualifying INTEGER NOT NULL DEFAULT 1 CHECK (seeds_qualifying IN (0, 1));
