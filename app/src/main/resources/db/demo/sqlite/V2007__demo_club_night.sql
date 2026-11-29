-- A single-day event with its classes and drivers entered but no day plan, for trying the day planner from nothing:
-- plan the day, make the heats and run them. It uses the 2WD Buggy class of the two-day meeting and transponders 101
-- to 106, which the simulator plays.
INSERT INTO events (name, event_date, status, track_id) VALUES
    ('Club Night Practice and Race', '2026-12-12', 'OPEN', (SELECT id FROM tracks WHERE name = 'Rivermead Circuit'));

INSERT INTO event_classes (config_snapshot, template_id, event_id, racing_class_id, finals_count, cars_per_final, bump_count)
SELECT t.config, t.id, (SELECT id FROM events WHERE name = 'Club Night Practice and Race'),
       (SELECT id FROM racing_classes WHERE name = '2WD Buggy'), 1, 8, 0
FROM race_format_templates t WHERE t.name = 'Points Finals, 3 Legs';

INSERT INTO entries (competitor_id, event_id, event_class_id, transponder_number, status)
SELECT c.id, e.id, ec.id, t.transponder, 'CONFIRMED'
FROM (
    SELECT 'Dave Quick' AS name, '101' AS transponder
    UNION ALL SELECT 'Sam Speed', '102'
    UNION ALL SELECT 'Jo Turner', '103'
    UNION ALL SELECT 'Pat Drift', '104'
    UNION ALL SELECT 'Kim Apex', '105'
    UNION ALL SELECT 'Lee Grid', '106'
) t
JOIN competitors c ON c.display_name = t.name
JOIN events e ON e.name = 'Club Night Practice and Race'
JOIN event_classes ec ON ec.event_id = e.id;
