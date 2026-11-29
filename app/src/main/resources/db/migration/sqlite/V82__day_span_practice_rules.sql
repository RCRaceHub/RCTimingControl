-- A practice span can run its heats to its own length and start type instead of the class's format (#869): free and
-- seeded practice are not scored, so they need no rules of their own beyond these two. Null keeps the class's format.
-- Additive: used only while the experimental Day planner switch is on (#886).
ALTER TABLE day_spans ADD COLUMN heat_minutes INTEGER CHECK (heat_minutes IS NULL OR heat_minutes BETWEEN 1 AND 240);
ALTER TABLE day_spans ADD COLUMN start_type VARCHAR(20) CHECK (start_type IS NULL OR start_type IN ('STAGGER', 'GRID', 'ROLLING'));
