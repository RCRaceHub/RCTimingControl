-- Reedy Race of Champions Invitational format template (#955, idea #950). Heats only: six 5 minute qualifying rounds of up to
-- 10 cars, the best 5 rounds counting, place in a round as the points, the heats reshuffled each round so everyone meets
-- (rotateHeats), a tie going to the most 1sts then 2nds then the fastest counting round (firstsTieBreak), and no finals
-- (heatsOnly). Each class (4WD, 2WD) is scored alone. The finals numbers are only there because the format type needs them.
-- Not added again if the club already has a template of that name.
INSERT INTO race_format_templates (name, config)
SELECT 'Reedy invitational (heats only)',
 '{"type":"POINTS_FINALS","qualifyingHeats":6,"finalsCount":1,"finalDurationMinutes":5,"heatDurationMinutes":5,"qualifyingStartType":"GRID","finalsStartType":"GRID","qualifyingType":"ROUND_BY_ROUND","racePaddingMinutes":2,"staggerIntervalSeconds":5,"bestHeatsCount":5,"splitTiedPlaces":false,"brcaQualifying":false,"maxCarsPerHeat":10,"rotateHeats":true,"firstsTieBreak":true,"heatsOnly":true}'
WHERE NOT EXISTS (SELECT 1 FROM race_format_templates WHERE name = 'Reedy invitational (heats only)');
