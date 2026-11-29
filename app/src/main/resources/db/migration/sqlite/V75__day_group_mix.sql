-- Day planner (#872): whether a class group's classes race in shared, mixed heats. Off by default: the classes of a
-- group share rules but each races its own heats and has its own result, unless the official ticks "race together".
ALTER TABLE day_class_groups ADD COLUMN mix_classes INTEGER NOT NULL DEFAULT 0 CHECK (mix_classes IN (0, 1));
