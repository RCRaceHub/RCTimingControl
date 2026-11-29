-- Day planner (#881): the span of the event's day plan that a round belongs to, so auto run can tell when the
-- last heat of one span has finished and the next span begins. Null for rounds made without a plan.
ALTER TABLE rounds ADD COLUMN day_span_id BIGINT REFERENCES day_spans(id) ON DELETE SET NULL;
CREATE INDEX idx_rounds_day_span_id ON rounds (day_span_id);
