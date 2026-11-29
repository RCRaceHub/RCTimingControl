-- An open practice session started from a free practice span of the day plan (#869) points at that span, so race
-- control can tell the span has been run and carry on to the next one. Null for every other session.
ALTER TABLE practice_sessions ADD COLUMN day_span_id BIGINT REFERENCES day_spans(id) ON DELETE SET NULL;
