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

## Reedy Race of Champions (Open)

Source: the public Reedy International Off-road Race of Champions pages (reedyrace.com: the classes page, the 2017 and
2020 rules pages and the 2018 handout). They give the Open class as 4 qualifying rounds with 2 of the 4 counting
("qual points"), mains of 8 drivers with 2 bump-ups, a double A main with "the higher finishing position in the second
main determining the tie breaker", 5 minute qualifiers and 10 minute mains. The built-in *Reedy open (from the Reedy
site)* race system (migration V91) sets best 2, A final in 2 legs both counting, 8 cars a final and the last-leg
tie-break. The rounds count, bump spots, grid size and race lengths belong to the format.

Not in those pages, so assumed: that a leg is scored by finishing place (1, 2, 3 ...), how the two A mains combine into
a class result (taken as the sum of both, lowest wins), how main grids are formed from qualifying, and the start type of
the mains. Check any of these against the event's own rules sheet.

## EFRA

The EFRA Handbook 2026, Appendix 3 (Electric Cars), rules 10.3 to 10.9 were supplied as pasted text. The rest of the
EFRA settings come from the club's own EFRA electric scoring spec, which cites the appendix but does not quote it, so
those are labelled "from spec". The built-in *EFRA electric (from spec)* race system and *EFRA GP (series scale from
spec)* championship system are migration V88.

| Setting | Value | Source |
|---|---|---|
| Final legs | "All finals will be run in three legs"; each leg is a separate race; run from slow to fast | Handbook 10.3 |
| Legs counted | Best 2 of 3 | 10.4 |
| Leg points | 1 for the winner, 2 for second, up to 10 for tenth | 10.5 |
| Final tie | Single highest finishing position in the legs that counted, then laps and time from the highest finishing position, then the second best | 10.6 |
| No finals completed | Results are taken from qualifying positions | 10.9 |
| Qualifying | 0 for the round's best, 2 for second and so on; equal laps and time share the place; best 3 of 5 rounds count | Spec only |
| Series scale | 150, 147, 145, 144, 143, then one less per place to 1 at 147th | Spec only |

The spec's sit-out (the winner of legs 1 and 2 skips leg 3) and its "lower finals run once" are **not** in 10.3 to 10.9
(10.3 puts every final in three legs), so the system has the sit-out off. To run every final in legs, set the
event's **Finals in legs** to **every final**; the A final alone is the default.

Where RCTC differs: a driver with no laps scores entrants plus one in qualifying, and one more than the drivers in a
leg, where the spec and BRCA 18.3 say 10 for a no-result leg; the final tie-break adds laps and time over the counting
legs instead of taking the highest-finishing leg first; the rounds that count do not fall to 2 or 1 when fewer rounds run,
so set it on the format; and the series drop rounds and tie-breaks are not built, so set best X of Y on the championship
by hand.
