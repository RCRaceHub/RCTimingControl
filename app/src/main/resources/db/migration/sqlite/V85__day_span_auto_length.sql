-- A span can keep its own length up to date from the event's entries and the classes' formats (#869): when the planner
-- opens, an Auto span's window is worked out again. Every span saved so far was set by hand, so the default is 0.
-- Only read while the experimental Day planner switch is on (#886).
ALTER TABLE day_spans ADD COLUMN auto_length INTEGER NOT NULL DEFAULT 0 CHECK (auto_length IN (0, 1));
