# Points scale references

Where each championship points scale, TQ point and drop rule in RCTC comes from. A value goes into a preset or a
built-in scoring system only when it is quoted here from a published document. Nothing is added "from memory", and a
change to a built-in scale needs a new reference below first.

Last checked: 2026-11-24.

## BRCA 1/10 off-road (built in)

Source: **2026 BRCA 10th Electric Off Road Rules, "Operating Rules" 2026 V1** (the BRCA 1/10th Off-Road section rules,
15 pages, BRCA website, 1/10 off-road documents).

| Rule | Value | Where |
|---|---|---|
| Points per place | A final winner 130, second 129 "and so on down to 130th place and beyond who will receive 1 point" | 18.2 |
| TQ point | "At National and Regional Sanctioned events the driver who achieves TQ will be awarded one extra point" | 18.2 |
| Rounds counted | National Championship: six events per class, the best four scores count | 5.2 |
| Tied positions in a final | Equal position and points, the next place receiving 2 less | 18.4 |
| Championship ties | The highest scores that counted decide, then the next highest, and so on; otherwise equal | 18.6 |
| A final legs | Three legs, 1 point for a leg win down to 10 for tenth, best two count, lowest wins | 18.3 |
| Qualifying (Round by Round) | 0 points for the best, 2 for second, 3 for third and so on; best 2 rounds count | 15.25 |

The built-in BRCA race system sets "qualifying winner scores 0" for 15.25 (migration V86). Legs stay 1, 2, 3 (18.3).

The built-in "BRCA 1/10 off-road" championship system and the "Start from" list in the points scale editor use the 130 to 1
scale, a TQ bonus of 1, and best 4 of 6 (migration V63). A Regional series may differ (the East Mids and South West
Regional Series pages say best 3 count and one TQ point; points per place are by final position), so a club running a
regional series sets its own best X.

Also read: BRCA 10th Off Road Mid East Regional Series page (https://www.brca.org/10th-off-road-east-mids-regional-series)
and South West Regionals page (https://www.brca.org/events/10th-off-road-south-west-regionals).

## ROAR

The ROAR Rule Book (https://www.roarracing.com/downloads/ROAR_Rule_Book.pdf, effective 16 Oct 2026, 92 pages) has
no championship or season points table and no TQ bonus point, so there is no ROAR championship scoring system. What it
does set is how one event is scored:

| Rule | Value | Where |
|---|---|---|
| Qual-Points | "The Top Qualifier in each round gets zero points, second gets two points, third gets three points, etc., increasing by one point per position" | 14.3.6 |
| Rounds counted | Sum of each driver's best two rounds' points (best two of three rounds, 3.11.5) | 14.3.6 |
| Qualifying ties | Best single finishing rank, then the best single laps/time of the two counting rounds | 14.3.6 |
| Only two rounds run | The single best points count, the second best round breaks a tie | 14.3.6 |
| Triple A Main | National Championship electric classes run three A-Mains scored with Qual-Points, the best two count; ties go to the best single finishing rank, then the most laps in the least time of the fastest counting run | 14.3.7 |
| Triple A sit-out | A driver who wins the first two mains sits out the third | 14.3.7, 8.8.6 (built; migration V87 turns it on for the ROAR electric system) |
| Bump-ups | Mains are set with two bump-ups (club-level 3.11 scoring) | 3.11.6 |

ROAR National Guidelines, Appendix C (https://www.roarracing.com/downloads/roarnationalsguidelines.pdf, revised
10/13/2026), 14.9.2.2 and 14.9.2.3 say the same for the AAA mains.

The old ROAR preset button (20, 17, 15, 13, 12, 11, 10, 9, 8, 7) had no source and was removed. The built-in *ROAR
electric* race system follows the rows above (migration V86). The built-in *ROAR electric (series
scale from spec)* championship system is **not** from a ROAR document: ROAR publishes no series points. Its scale (100, 98,
96, 95, then one less per place down to 1) comes from the club's own ROAR spec file, which calls it the usual high-points
industry model, and its name says so. Nothing else in that spec (attendance and fastest lap bonuses, the finale
multiplier) is built.
