-- #1038: how long a car takes from the start line to the timing loop, in seconds. A crossing of the loop counts as
-- a jump start in a stagger start only if it is earlier than the car's slot plus this time. 0 keeps today's rule.
ALTER TABLE tracks ADD COLUMN start_line_to_loop_seconds REAL NOT NULL DEFAULT 0;
