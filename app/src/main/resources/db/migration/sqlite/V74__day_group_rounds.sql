-- Day planner (#872): how many rounds a class group runs in its span. Practice and qualifying repeat their heats
-- this many times; a finals group ignores it (its legs and finals rounds come from its rules).
ALTER TABLE day_class_groups ADD COLUMN rounds INTEGER NOT NULL DEFAULT 1 CHECK (rounds BETWEEN 1 AND 10);
