-- A two-day meeting for trying the experimental day planner (#869): 2WD and 4WD buggy, twelve drivers each, with
-- seeded practice and qualifying for both classes on Saturday, 2WD finals the same day and 4WD finals on Sunday.
-- The plan is saved but no heats are made yet, so the first thing to try is Generate heats and finals. The Day
-- planner switch is turned on so the Plan the day button is there straight away. The simulator plays transponders
-- 101 to 124, which these entries use.
INSERT INTO racing_classes (name, description) VALUES
    ('2WD Buggy', '1/10 two wheel drive buggy'),
    ('4WD Buggy', '1/10 four wheel drive buggy');

INSERT INTO events (name, event_date, status, track_id) VALUES
    ('Wyvern Spring Nationals', '2026-12-05', 'OPEN', (SELECT id FROM tracks WHERE name = 'Rivermead Circuit'));

INSERT INTO event_classes (config_snapshot, template_id, event_id, racing_class_id, finals_count, cars_per_final, bump_count)
SELECT t.config, t.id, (SELECT id FROM events WHERE name = 'Wyvern Spring Nationals'),
       (SELECT id FROM racing_classes WHERE name = c.class_name), 2, 8, 0
FROM (SELECT '2WD Buggy' AS class_name UNION ALL SELECT '4WD Buggy') c
JOIN race_format_templates t ON t.name = 'Points Finals, 3 Legs';

-- Sixteen more drivers; the eight Round 4 racers also drive 2WD
INSERT INTO competitors (display_name) VALUES
    ('Alex Moreton'), ('Beth Calder'), ('Chris Dalby'), ('Dina Forsyth'),
    ('Eli Hartwell'), ('Faye Ingram'), ('Gus Jarrow'), ('Hana Kerrigan'),
    ('Ivan Lowther'), ('Jade Marlow'), ('Kyle Norwood'), ('Lena Oakley'),
    ('Mark Pembry'), ('Nell Quarrie'), ('Omar Rudge'), ('Pia Sutcliffe');

INSERT INTO entries (competitor_id, event_id, event_class_id, transponder_number, status)
SELECT c.id, e.id, ec.id, t.transponder, 'CONFIRMED'
FROM (
    SELECT 'Dave Quick' AS name, '2WD Buggy' AS class_name, '101' AS transponder
    UNION ALL SELECT 'Sam Speed', '2WD Buggy', '102'
    UNION ALL SELECT 'Jo Turner', '2WD Buggy', '103'
    UNION ALL SELECT 'Pat Drift', '2WD Buggy', '104'
    UNION ALL SELECT 'Kim Apex', '2WD Buggy', '105'
    UNION ALL SELECT 'Lee Grid', '2WD Buggy', '106'
    UNION ALL SELECT 'Max Lap', '2WD Buggy', '107'
    UNION ALL SELECT 'Nina Pole', '2WD Buggy', '108'
    UNION ALL SELECT 'Alex Moreton', '2WD Buggy', '109'
    UNION ALL SELECT 'Beth Calder', '2WD Buggy', '110'
    UNION ALL SELECT 'Chris Dalby', '2WD Buggy', '111'
    UNION ALL SELECT 'Dina Forsyth', '2WD Buggy', '112'
    UNION ALL SELECT 'Eli Hartwell', '4WD Buggy', '113'
    UNION ALL SELECT 'Faye Ingram', '4WD Buggy', '114'
    UNION ALL SELECT 'Gus Jarrow', '4WD Buggy', '115'
    UNION ALL SELECT 'Hana Kerrigan', '4WD Buggy', '116'
    UNION ALL SELECT 'Ivan Lowther', '4WD Buggy', '117'
    UNION ALL SELECT 'Jade Marlow', '4WD Buggy', '118'
    UNION ALL SELECT 'Kyle Norwood', '4WD Buggy', '119'
    UNION ALL SELECT 'Lena Oakley', '4WD Buggy', '120'
    UNION ALL SELECT 'Mark Pembry', '4WD Buggy', '121'
    UNION ALL SELECT 'Nell Quarrie', '4WD Buggy', '122'
    UNION ALL SELECT 'Omar Rudge', '4WD Buggy', '123'
    UNION ALL SELECT 'Pia Sutcliffe', '4WD Buggy', '124'
) t
JOIN competitors c ON c.display_name = t.name
JOIN events e ON e.name = 'Wyvern Spring Nationals'
JOIN racing_classes rc ON rc.name = t.class_name
JOIN event_classes ec ON ec.event_id = e.id AND ec.racing_class_id = rc.id;

-- The plan: Saturday practice, qualifying and 2WD finals, Sunday 4WD finals
INSERT INTO day_plans (event_id, day_number, plan_date, start_minute)
SELECT id, 1, '2026-12-05', 540 FROM events WHERE name = 'Wyvern Spring Nationals';
INSERT INTO day_plans (event_id, day_number, plan_date, start_minute)
SELECT id, 2, '2026-12-06', 540 FROM events WHERE name = 'Wyvern Spring Nationals';

INSERT INTO day_spans (day_plan_id, position, span_type, name, window_minutes, gap_seconds, interlaced, auto_advance, heat_minutes, start_type)
SELECT p.id, s.position, s.span_type, s.name, s.window_minutes, 120, 1, s.auto_advance, s.heat_minutes, s.start_type
FROM day_plans p
JOIN (
    SELECT 1 AS day_number, 0 AS position, 'SEEDED_PRACTICE' AS span_type, 'Seeded practice' AS name, 40 AS window_minutes, 1 AS auto_advance, 3 AS heat_minutes, 'GRID' AS start_type
    UNION ALL SELECT 1, 1, 'QUALIFYING', 'Qualifying', 90, 1, NULL, NULL
    UNION ALL SELECT 1, 2, 'BREAK', 'Lunch', 30, 1, NULL, NULL
    UNION ALL SELECT 1, 3, 'FINALS', '2WD finals', 45, 0, NULL, NULL
    UNION ALL SELECT 2, 0, 'FINALS', '4WD finals', 60, 0, NULL, NULL
) s ON s.day_number = p.day_number
WHERE p.event_id = (SELECT id FROM events WHERE name = 'Wyvern Spring Nationals');

-- One group per span, each with the class or classes that run in it
INSERT INTO day_class_groups (span_id, position, name, rules_config, rounds, mix_classes)
SELECT sp.id, 0, g.group_name, t.config, g.rounds, 0
FROM day_spans sp
JOIN day_plans p ON p.id = sp.day_plan_id
JOIN (
    SELECT 1 AS day_number, 0 AS position, 'Buggies' AS group_name, 2 AS rounds
    UNION ALL SELECT 1, 1, 'Buggies', 3
    UNION ALL SELECT 1, 3, '2WD', 1
    UNION ALL SELECT 2, 0, '4WD', 1
) g ON g.day_number = p.day_number AND g.position = sp.position
JOIN race_format_templates t ON t.name = 'Points Finals, 3 Legs'
WHERE p.event_id = (SELECT id FROM events WHERE name = 'Wyvern Spring Nationals');

INSERT INTO day_group_classes (group_id, span_id, event_class_id)
SELECT g.id, g.span_id, ec.id
FROM day_class_groups g
JOIN day_spans sp ON sp.id = g.span_id
JOIN day_plans p ON p.id = sp.day_plan_id
JOIN event_classes ec ON ec.event_id = p.event_id
JOIN racing_classes rc ON rc.id = ec.racing_class_id
WHERE p.event_id = (SELECT id FROM events WHERE name = 'Wyvern Spring Nationals')
  AND (g.name = 'Buggies' OR (g.name = '2WD' AND rc.name = '2WD Buggy') OR (g.name = '4WD' AND rc.name = '4WD Buggy'));

INSERT INTO experimental_settings (id, settings) VALUES (1, '{"dayPlanner":true}')
ON CONFLICT(id) DO UPDATE SET settings = excluded.settings;
