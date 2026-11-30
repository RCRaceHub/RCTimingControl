-- The triple A main sit-out rule (#945, tracker #942): a driver who wins the first two A final legs sits out the third and
-- scores the did-not-run points (ROAR Rule Book 2026, 14.3.7 and 8.8.6). Race systems gain a doubleWinnerSitsOut switch,
-- read as false when it is missing, so every system and format saved before this scores as it did. Only the built-in ROAR
-- electric system turns it on; a format set from it takes the value the next time it is saved, and a class added afterwards
-- takes it straight away.
UPDATE scoring_systems
   SET config = json_set(config, '$.doubleWinnerSitsOut', json('true')),
       updated_at = CAST(unixepoch('subsec') * 1000000 AS INTEGER)
 WHERE kind = 'RACE' AND name = 'ROAR electric' AND built_in = 1 AND json_valid(config);
