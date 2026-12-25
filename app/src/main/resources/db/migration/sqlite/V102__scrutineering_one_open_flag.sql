-- One open flag per car, kind and race (#1161): a second failed post-race check on the same race, or a second
-- recheck request, joins the open flag instead of raising another. A recheck has no race, so its race id counts as 0.
-- Any duplicates already there are dismissed first, keeping the oldest.
UPDATE scrutineering_flags SET status = 'DISMISSED', resolution_note = 'Duplicate'
WHERE status = 'OPEN' AND id NOT IN (
    SELECT MIN(id) FROM scrutineering_flags WHERE status = 'OPEN' GROUP BY entry_id, kind, COALESCE(race_id, 0));
CREATE UNIQUE INDEX idx_scrutineering_flags_one_open
    ON scrutineering_flags (entry_id, kind, COALESCE(race_id, 0)) WHERE status = 'OPEN';
