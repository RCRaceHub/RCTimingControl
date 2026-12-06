-- Reedy Race of Champions Open scoring (#952, idea #950). Race systems gain a lastLegBreaksTies switch, read as false when it is
-- missing, so every system and format saved before this scores as it did. The built-in "Reedy open (from the Reedy site)" system
-- follows the Reedy off-road Open class: qualifying best 2 of the rounds counting, 8 cars a final filled from the top, and the A
-- final run twice (the double A main) with both legs counting, scored by finishing place, a tie on points going to the better
-- place in the second A main. The qualifying rounds, bump spots and race lengths belong to the format, not the system. What is
-- and is not sourced is in docs/scoring-references.md. The insert ignores a club's own system with the same kind and name.
INSERT OR IGNORE INTO scoring_systems (kind, name, built_in, config) VALUES
('RACE', 'Reedy open (from the Reedy site)', 1, '{"type":"CLASSIC","bestHeatsCount":2,"splitTiedPlaces":false,"maxRaceWindowSeconds":0,"finalLegs":2,"legsCounted":2,"carsPerFinal":8,"fillTopFirst":true,"winnerScoresZeroInQualifying":false,"winnerScoresZeroInLegs":false,"doubleWinnerSitsOut":false,"lastLegBreaksTies":true}');
