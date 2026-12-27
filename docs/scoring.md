# Scoring rules

For a plain-English walk-through with worked examples that you can check by hand, read [How points are scored](scoring-guide.md).

How RCTC ranks a driver in a heat, orders qualifying, seeds the finals and awards championship points, and what
each setting changes. It describes what the code does today; where that differs from what a club might expect,
it says so under [Known gaps](#known-gaps). The sources are `QualifyingStandingsService`, `AutoFinalsSeedingService`,
`BumpUpSeedingService`, `ResultSnapshotService` and `ChampionshipStandingsQuery`.

## 1. Placing in one race

Within a heat or final, drivers are ordered by:

1. most laps completed, then
2. earliest finish (the lower total time). In a staggered start the total time runs from each car's own first
   counted crossing, so a car that left later is not put behind for the wait.

A car with no recorded time (it never crossed the line) is placed behind every car on its laps that has one, in the
live order and in the stored result alike: both use one rule (`RaceOrder`), so the screen and the result sheet cannot
order a race differently. Ties on laps and total time keep the timed order, except where the club has switched on
[time to hundredths](#time-precision): then two cars with the same laps and the same time, both having crossed the
line, share a place (a dead heat), again in the live order and the stored result (`DeadHeat`). Qualifying rounds have
their own tie setting (see section 2), and championship points share places by points and countback, not by this rule.
Corrections are applied before the result is stored:

- A **lap penalty** (referee) or a marshal lap adjustment takes laps off (or adds them).
- A **split lap** adds one lap (see "Splitting a missed lap" below).
- A **time penalty** adds its seconds to the driver's total time, so it only changes the order between drivers on
  the same number of laps. Live timing adds it as soon as the referee gives it (to the order, the gaps and the
  total), so the order on screen is already the order the result will have.
- A **marshal penalty of kind "finals lap"** takes one lap off in the first final the driver races in their class
  (see section 4).

Example: Ann 30 laps in 5:01.0, Bob 30 laps in 5:03.0, Cat 29 laps. Order Ann, Bob, Cat. A 5 second time penalty
on Ann makes her 5:06.0, so Bob is first. A one lap penalty on Bob makes him 29 laps, so he drops behind Ann and
ties on laps with Cat, then goes ahead or behind Cat on total time.

## 2. Qualifying order

The format's **qualifying type** decides how a class's heats are combined.

| Qualifying type | What RCTC does |
|---|---|
| `ROUND_BY_ROUND` | Low points, "best X from Y" (section 2.1) |
| `FTQ` | Total laps over all the class's finished qualifying heats, most first, then the single best lap, quickest first, then the entry id so exact ties always come out the same. |
| `FASTEST_LAP` | Each driver's best single lap from any finished qualifying heat, quickest first. A tie goes to more laps in all, then the entry id. A driver with no timed lap follows. |
| `CONSECUTIVE_LAPS` | Each driver's quickest run of N laps in a row inside one heat (N is the format's **Consecutive laps counted**, 1 to 20, default 3; runs never join two heats and a lap with no time ends a run). A driver with no full run follows everyone who has one, by most laps, then best lap. A tie on the run goes to more laps, then best lap, then the entry id. Runs come from the recorded lap times, so a marshal lap adjustment changes the lap count but not the run. |

Starting order: round 1 of qualifying starts in car number order; from round 2 on, each heat starts in the finishing order of the same heat in the previous round, including penalties and marshal laps (a late correction updates it until that heat starts). Cars with no result start at the back. Car numbers stay as they are.

Only finished heats count. An abandoned heat's laps do not count, but everyone on its grid is still ranked (with no
laps if they never crossed the line). Withdrawn entries are left out. Before the first round of a round by round
class has finished, the table shows the laps order so it is never blank.

### 2.1 Low-points qualifying (`ROUND_BY_ROUND`)

1. A round is scored only once **all its heats are finished** (and not all abandoned). A round with a heat still to
   run is left out until it is done.
   The live top board (`/boards/top`) is the one place a part-run round is ranked: it scores the round from its
   finished heats plus the heat on track (counted from its live laps and total time), and lists drivers of unrun
   heats as waiting, behind everyone with a result. Nothing from that projection is stored or used for seeding.
2. In each scored round, everyone on the grid of any of the class's heats in that round is ranked together: most
   laps, then lowest total time. Their **place is their points** (1 for the best, then 2, 3 and so on). Drivers
   with exactly the same laps and total time share the place.
3. A driver who was **not in a round** (a late walk-in, or a no show) scores **one more than the number of drivers
   in that round**.
4. Each driver's **best X rounds** count and the **lowest total wins**. X is the format's "best heats count"
   (`bestHeatsCount`). A count of 0 means every round counts.
5. Ties on points go to the driver with the most laps in their counting rounds, then the quickest lap in them,
   then the entry id.

Example: five drivers, three rounds, best 2 count.

| Round | 1st | 2nd | 3rd | 4th | 5th |
|---|---|---|---|---|---|
| 1 | Ann | Bob | Cat | Dan | Eve |
| 2 | Bob | Ann | Dan | Eve | Cat |
| 3 | Cat | Ann | Bob | Eve | Dan |

| Driver | Places | Best 2 | Total |
|---|---|---|---|
| Ann | 1, 2, 2 | 1 + 2 | 3 |
| Bob | 2, 1, 3 | 1 + 2 | 3 |
| Cat | 3, 5, 1 | 1 + 3 | 4 |
| Dan | 4, 3, 5 | 3 + 4 | 7 |
| Eve | 5, 4, 4 | 4 + 4 | 8 |

Each heat's result shows the driver's points for its round (the place in the table above), once every heat of the round has finished. See [Screens and printouts](screens-and-printouts.md).

Ann and Bob tie on 3. If Ann's counting rounds (round 1 and the second place with more laps) add up to 61 laps and Bob's (2 and 1) to 60, Ann is
ahead. The drop is worth knowing: Dan's 5 in round 3 does not count against him.

A late arrival: Fran joins after round 1 and races rounds 2 and 3 only. Round 1 had five drivers, so Fran scores 6
for it. With best 2 counting that is only used if it is one of her two best.

| Setting | Effect |
|---|---|
| `bestHeatsCount` = 0 | Every round counts, so a single bad round hurts |
| `bestHeatsCount` = 2 of 3 rounds | The worst round is ignored |
| `bestHeatsCount` larger than the rounds run so far | All the rounds run so far count |

Only a bump-up format has `bestHeatsCount`; a points-finals or single race format with `ROUND_BY_ROUND` counts
every round.

### BRCA qualifying (Points Finals)

A Points Finals format with round by round qualifying has three extra settings, all off by default so existing
formats score as above. They follow the BRCA 1/10 off-road rules.

| Setting | Effect |
|---|---|
| Best heats count | How many rounds count (0 counts them all), as for a bump-up format. BRCA counts the best 2 of 4 |
| Tied cars do not share a place | The Nth car in order in a round scores N points even when it ties with another on laps and time. The order of two exactly tied cars falls to the entry id. With [time to hundredths](#time-precision) on, cars tied on laps and time always share a place |
| BRCA qualifying | A driver with no laps in a round (a no show or a car that never started) scores **every registered entry in the class plus one**, rather than a place. A tie on points goes to the best single counting round, then the second best (so 1 + 3 beats 2 + 2), then the most laps over the counting rounds, then the least time over them |
| Most 1sts tie-break (Reedy heats, `firstsTieBreak`) | A tie on points goes to the most 1st places among the counting rounds, then the most 2nds and so on (a 1 + 1 + 4 beats a 2 + 2 + 2), then the fastest counting round: most laps, then least time. Used with Best heats count 5 of 6 for the Reedy Invitational. Off by default. Switch on the experiment "Most 1sts tie-break" to get a tick for it in a Bump Up or Points Finals format's qualifying settings. If BRCA qualifying is also on, BRCA's order wins |

Example, best 2 of 4 counting: Ann scores 1, 3, 5, 6 and Bob 2, 2, 4, 7. Both total 4 from their best two. Ann's best
round (1) beats Bob's (2), so Ann is ahead, whatever their laps.

### Counting laps by hand

When a decoder fails, or one car has no working transponder, a race director or admin can count laps by hand from the
heat's **Hand count** button in race control, which opens a page with a big button for each car. Tap a car as it
crosses the line. It works for a whole heat with no decoder, and for a few cars in a timed heat; there is no per-car
switch.

- A hand lap counts for **laps and position**, with the time of the tap. It does **not** count for best lap, last lap
  or average lap, because a tap is not accurate enough, and neither does the lap after it, which starts at the tap.
- A tap within the **hand tap duplicate window** (3 seconds by default, set with the live timing settings; 0 turns it
  off) of that car's decoder passing, or of an earlier tap on it, is ignored and the button says so. A decoder passing
  that arrives just after a tap is the same crossing and is not counted again. The window is the larger of that
  setting and 40 percent of the car's typical lap (the median of its last five laps), so on a 13 second lap a tap
  up to 5 seconds either side of the decoder crossing is the same crossing (#1037).
- **Undo last tap** takes back the latest counted tap, until the car has another passing. It cannot take back the tap that finished the heat; use a marshal lap
  adjustment for that. Every tap and undo is
  recorded in the audit log.

### Splitting a missed lap

When the decoder misses a car at the line, the car's next lap is about twice as long as usual and the heat is one
lap short. On a finished heat a race director or admin can **split** that long lap in two from **Review laps** (see
the [walkthrough](walkthroughs/13-split-a-lap.md)).

- The timed result is never edited. A split is saved as a correction (who, when, which lap, where, and a reason), and
  the stored result is worked out again from the timed result and every correction, as it is for a marshal lap or a
  penalty.
- The car gets **one more lap**. Its **total time does not change**, so the order between cars changes only because of
  the extra lap, exactly as with a marshal "add a lap".
- The two new laps are **estimates**: they are marked as such and do not count for **best lap**, because the
  crossing time was not recorded. The car's average follows from its total time and its new lap count.
- Championship points, the round's points and the results sent to RaceHub are worked out again from the corrected
  result.
- **Suggestions.** A lap is flagged when it is between 1.75 and 2.35 times the car's own median lap, unless at least
  half of the other cars were also slow on that lap (a crash or caution slows everyone). The suggested split is the
  middle of the lap; the official can move it. A car with fewer than three timed laps is never flagged.
- **Which heats.** Only a finished heat of the round being run. Once a later round of the event has started, earlier
  rounds are locked because the later grids were seeded from them; an admin can unlock one on purpose. As after any
  correction, heats of the later round that have not started are set up again from the corrected result, and started
  ones are left alone. If a marshal already added a lap to the car after the finish, the split screen warns that
  splitting the same missed crossing would count it twice. A lap can be split once, and restarting a heat removes its splits.

### Did not start (DNS)

A race director or admin can mark a car **DNS** in a heat from race control: the Grid Called panel's **Did not start** column, live timing for a car with no laps, or the finished result. The car is listed last in the heat with no laps, no time and a **DNS** label (race control, the public results page, the boards, the finals page and the heat printout), and a driver can only be marked while they have completed no lap, so a car that ran and then went missing is a DNF and keeps its laps instead. Marking works on a finished heat as well: the result is worked out again and sent to RaceHub again. **Undo DNS** takes the mark back.

In a low-points qualifying class the DNS car scores as a driver who did not run: under the BRCA rules every registered entry in the class plus one, otherwise last place in the round. In a points-for-place class it takes last place. In a championship a DNS in a round that the driver was on the grid for scores 0 and is an ordinary round for best X, as above. **Automatic DNS:** in a qualifying heat, a car on the grid that the decoder never saw cross the line, and that a marshal has credited no lap to, is marked DNS when the heat finishes, with no one pressing anything. A car that crossed the line at all keeps its row, so one that started and broke down is not a DNS. Nothing is marked if the decoder saw no car at all in the heat (it was probably off), and finals never mark a car automatically, since a final's grid holds drivers who bumped up to the final above. A withdrawn entry is left out. If a car that did race was marked automatically (for example its transponder was not read), **Undo DNS** on the finished result records that it started and takes the DNS label off; its row then reads 0 laps like any car the decoder missed, and a marshal adjustment can credit its laps. A heat that was abandoned, or where no timed car completed a lap, never marks a car automatically. The mark stays on a car when the heat is restarted. Results sent to RaceHub carry a DNS car as a row with no laps and no time (the export has no separate DNS marker), and live timing shows the car's laps until the result is stored. Each mark and each undo is written to the audit log.

### Winner scores 0 (ROAR, EFRA and BRCA Qual-Points)

A Points Finals format has two switches, both off by default so existing formats score as above. **Qualifying winner
scores 0** gives the top place in a round 0 points and the second place 2, then 3, 4 and so on, as ROAR 14.3.6 and BRCA
15.25 say (a driver who did not run still scores every entry plus one under the BRCA qualifying switch). **A final leg
winner scores 0** does the same in each leg of an A final run in legs, which is the ROAR triple A main; BRCA legs stay 1,
2, 3 (rule 18.3). Counting rounds, tie-breaks and drops work as before; only the winner's points change. A system sets
both switches.

**Winner of the first two legs sits out the third** (ROAR 14.3.7 and 8.8.6) is a third switch on the same formats and
systems, off unless a system turns it on (the built-in ROAR electric system does). When the second A final leg finishes,
a driver who won both leg 1 and leg 2 is taken off leg 3's grid, and scores the did-not-run points for it (one more than
the number of drivers, as for any leg a driver did not run). It only acts while leg 3 has not been called, and a leg
with no stored result (abandoned) never triggers it. The change is written to the audit log as `A_FINAL_LEG_SIT_OUT`.

**A tie on leg points goes to the last leg** (Reedy open) is another switch on the same formats and systems, off unless a
system turns it on (the built-in *Reedy open* system does). With it on, two drivers level on the points of their counting
legs are ordered by their place in the last leg run, so the better finisher in the second A main wins ("the higher
finishing position in the second main determining the tie breaker"). The countback described above applies only if they
are still level. With it off, the best single counting leg decides first, as before.

Example (Reedy open, two legs, both count): Ann 1st then 4th and Bob 2nd then 3rd both total 5. The switch puts Bob
ahead because he finished 3rd in leg 2 against Ann's 4th. Without it Ann's win in leg 1 would put her ahead.

Example (ROAR, best 2 of 3 rounds): Ann 1st, 3rd, 2nd scores 0, 3, 2, so her best two are 0 + 2 = 2; Bob 2nd, 1st, 5th
scores 2, 0, 5 and also 2. The tie goes to the best single round, which is Ann's and Bob's 0, then to laps and time.

### Maximum race window

A timed race ends when its clock runs out and each car takes the flag on its next crossing. A Points Finals format can
also set a **max race window**, counted from the start of the race (from the last car's start in a stagger start). The format editor takes it in minutes.
BRCA uses 390 seconds, 6:30, for a 5 minute race. When the window is reached the race is finished, whatever the cars
are doing, and a car that has not crossed the line to complete its last lap keeps the laps it completed (its lap in
progress is not counted). Such a car is marked **DNF** beside its laps on the results (race control, the public results
page, the boards, the finals page and the heat printout). It keeps its laps and its place, so scoring is unchanged: the
label only says it did not take the flag. A car that took the flag in time, or a race finished by race control or by the
last lap timeout, carries no mark. 0 means no window; the track's max last lap wait is then the only backstop.

### A final in legs

A Points Finals or Bump Up format can run a final as several legs (BRCA: 3, ROAR: 3, EFRA: 3, Reedy open: 2). A Bump Up
format fills the bump-ups into the final's first leg, and the later legs copy that grid (see
[Race types](race-types.md#a-final-in-legs)). The event's **Finals in legs** setting (race control's
status bar; `GET/PUT /api/v1/race-control/events/{eventId}/final-legs-scope`) says which finals: **the A final only**
(the default, as at nationals) or **every final**. It is read when the rounds are generated, so choose it first; finals
that already exist keep their legs. A final that is not in legs is a single race. The round generator makes one race for
each leg in the final's round, and every leg starts from the
same grid, in qualifying order: seeding and any change to the line-up in the finals panel reach all the legs that have not
been called yet. In the run order leg 1 is "A Final" and the others "A Final, Leg 2" and so on (likewise for B and the rest when every
final runs in legs).

In each leg a driver scores their finishing place (1 for the winner, ranked by laps then time as in section 1). A driver
who did not run a leg scores one more than the number of drivers in the final. The **legs counted** setting (BRCA: 2)
keeps each driver's best legs, the lowest total wins, and a tie goes to the best single counting leg, then the second
best (1 + 3 beats 2 + 2), then the most laps and the least time over the counting legs. Until every leg has finished the order shows the legs run so far.
Officials see it from `GET /api/v1/race-control/event/{eventId}/final-legs`, which lists every final that has legs.

Championship points use the combined order (see section 5): each final in legs is placed from it once every leg has
finished, and the A final's winner earns the A-final bonus. The public results board shows the combined order while the A final's last finished leg is the race on show, and the finals printouts always show it, with each leg's points and the legs that count.

### Finals in rounds

A Bump Up class can run its A final in legs (see [Race types](race-types.md#a-final-in-legs)): the lower finals run
once, the bump-ups settle into the A grid, then the A runs its legs, scored as the legs of a Points Finals A final are.

A Bump Up class can run its finals in several rounds (see [Race types](race-types.md#rounds-of-finals)). Each round
gives one order for the whole class: the A final's order, then the B final's without the drivers who bumped up, and so
on. A driver's place in that order is their points for the round. The best **rounds counted** rounds are added (0
counts them all) and the lowest total wins. A tie goes to the best single counting round, then the next best, then the
most laps and the least time over the counting rounds. A driver with no place in a round scores one more than the
number of drivers in the class's finals.

A round counts once all its finals have finished. A round with an abandoned final does not count. The order is
provisional until every round has finished. The finals results page and the finals printouts show it, and officials
can read it from `GET /api/v1/race-control/event/{eventId}/final-rounds`.

A championship takes the combined order as the class's one finals result for the event: points are scored from it once,
and its winner earns the A-final bonus once. Nothing is scored for the class's finals until every round has finished,
and the individual finals show no championship points.

### Shikabane heats

In a Shikabane class (see [Race types](race-types.md#44-shikabane)) a heat is placed by elimination, not only by
laps: cars alive at the end first, in the order of section 1, then the dead, last to die first. Eliminations are marked
by race control, and a car that was marked dead before it ever crossed the line still gets a place (with no laps). The
class is ranked as low-points qualifying, so a car's place in each heat is its points, less the format's zombie bonus
for each revival and plus the false start penalty for each false start. A car with no row in the result is placed after
the last that has one. With mains, the heat totals seed them as a bump-up format's finals are seeded (best drivers in
the A main) and each main is ranked by its own result; see [Race types](race-types.md#44-shikabane). When the class is split into several heats, each heat is an independent overall race: the
qualifying table lists heat by heat, with positions restarting in each, and points are never added across heats. The lowest total over the heats wins and a tie goes to the most laps over all the heats.

## 3. Seeding the finals

Finals are calculated when an official presses **Calculate finals** in race control's Finals line-up panel, which is
refused until every qualifying heat is finished (and not all abandoned) and once any final has been called. Nothing is
calculated by itself, so a re-run heat, a correction or a marshal penalty given after a heat finished is picked up by
pressing the button again, which replaces any hand edits to the line-ups. The official sets the cars per final (it
starts at the size of a qualifying heat); a bump-up or Shikabane format keeps its bump spots. If the finals have not been generated, nothing is calculated. A final cannot start until every qualifying heat of its class is
finished.

The grid of each final follows qualifying order. The layout depends on the format:

| Format | Cars per final | Bump spots |
|---|---|---|
| Bump-up | the format's grid size (grown if the field would not fit) | the format's bump spots (at most grid size - 1) |
| Points finals, timed race, or a bump-up format with no grid size | `ceil(drivers / finals)` | none |

The number of finals is the number the round generator made for the class.

If the field is too small to fill every final, the lowest finals are left empty rather than one in the middle: 8 drivers
with 4 cars a final and three finals gives an A final (ranks 1 to 4) and a B final (5 to 8), and the C final is removed from the run order. Calculating again with fewer cars per final puts a removed final back. Generating the rounds already plans the finals the entered drivers need at the format's own grid size or cars per final. If the cars per final need more finals than the class was generated with (7 drivers at 4 cars a final, on a class generated with one final), the missing finals are added too, so the field is never left in one big A final.

A Points Finals format can set **cars per final** and **fill A first**. With fill A first every final above the lowest takes a full
grid: the A final is ranks 1 to the cars per final, B the next block, and the lowest final
takes whoever is left, so with 25 drivers and 10 cars each the C final has 5. Nobody bumps up. A lowest final nobody is left for is removed from the run order, as above: 7 drivers at 4 cars a final over three finals gives A with 4 and B with 3. If the field would not
fit, the grid grows as above.

Example (bump-up, grid size 10, bump spots 2, two finals, 18 drivers):

- **B final**: the rest, ranks 9 to 18 (10 cars), gridded in qualifying order.
- **A final**: ranks 1 to 8 plus **2 bump places**, which stay empty until the B final finishes. Then the top two
  finishers of the B final are added to the back of the A grid (positions 9 and 10, marked as bumped).
- A third final (C) feeds B in the same way, and B's bumped drivers sit at the back of B's grid.

If the grid would not fit the field, it grows: with 20 drivers, grid size 10, 2 bump spots and two finals, the grid
becomes 11 (B ranks 10 to 20; A ranks 1 to 9 plus 2 bumps), so nobody is left out.

The finals are filled from the top: the A final takes the best qualifiers for its places, B the next block, and the lowest final, which runs first, takes whoever is left, so the lowest final is always the smallest. Example (points finals, two finals, 15 drivers): A has 8 (ranks 1 to 8) and B has 7. Eight drivers over three finals give 3, 3 and 2. A short bump-up field works the same way: 14 drivers, grid size 10, 2 bump spots, two finals gives A ranks 1 to 8 plus 2 bump places and B ranks 9 to 14.

## 4. Marshal duty

Everyone is assumed to be marshalling; nothing needs confirming. A driver who misses their marshal duty is
recorded by the referee, who then applies a penalty of the kind they choose. Applying a penalty to a driver with no
recorded miss records one automatically. Both kinds are recorded per penalty:

| Kind | Effect |
|---|---|
| Qualifying score | The driver's **best qualifying round does not count** (round by round only). The next best round takes its place. If that leaves fewer rounds than are counted, each missing one scores one more than the number of drivers in the largest round, so a penalty can never help a driver. Each qualifying score penalty removes one more best round. |
| Finals lap | **One lap comes off** (per penalty) the driver's result in the **first final they race** in their class, judged by the order the finals run. A class run as "best 2 of 3" finals is not charged three times. The lap is taken off when the final's result is worked out, even if the penalty was given later. |

Example (the table in 2.1, best 2 counting): Bob misses a marshal duty and gets a qualifying score penalty. His
best round (round 2, place 1) is dropped, so his counting rounds are round 1 (2) and round 3 (3): 5 points, which
puts him behind Cat (4). Ann is unchanged on 3.

A qualifying penalty after the finals were calculated needs Calculate finals pressed again to take effect on the grids.

## 5. Championship points

A class run to the Shikabane format never scores in a championship and gets no top
qualifier bonus: Shikabane is for fun days (see [Race types](race-types.md#44-shikabane)).

A championship links events (each event is a round) and scores each driver per class.

| Setting | What it does |
|---|---|
| Points scale | Points per finishing position (position 1 gets the first value and so on; a position not in the scale scores 0) |
| Category splits | Category tags such as Junior, Vet or F-Grade (set per driver on the Competitors page) that the championship gives their own tables, in addition to the class and overall tables. Each split repeats every table for the drivers who hold the tag, with the points they earned, ranked again among themselves, so a junior who is 3rd overall is 3rd in the combined table and 1st in the Junior table. Splits use the same points, best X from Y, exclusions and countback as the main tables; a driver who holds several tags appears in each. Chosen per championship on its Config tab. They are left out of the results sent to RaceHub and do not affect seeding. |
| Overall table | When switched on, the standings also have an **Overall** table that ranks every driver of every scoring class together on championship points, so a win in either class scores the same. A driver's round is their best result in any class at that event, their best X rounds count by the championship's own rule (a class override does not apply), and the bonuses they won in any class are added. It is left out of the results sent to RaceHub. |
| Classes | Only the classes added to the championship score. A championship with no classes added yet scores every class that has results. |
| Best X from Y | A driver's best X rounds count and the rest are dropped; a driver with X rounds or fewer keeps them all, so a round not raced costs nothing beyond the points it would have scored. Can be set per class; an empty X falls back to the championship's. With no X every round counts. X and Y are set together and X can't be above Y (the server refuses it). Y is kept for display and does not change the result. A DNS or excluded round is an ordinary round here, worth 0, so it is dropped first. |
| TQ bonus points | Extra points to the driver who topped qualifying in the class at a round |
| A-final winner bonus points | Extra points to whoever won the A final in the class at a round |
| Exclusions | An official can exclude a driver from a round: that round is worth nothing, bonuses included |

How a round is scored:

- A championship scores each driver's place in the **event's overall result**. Where the class has finals, that is
  the place across the whole round of finals: the A final's order, then the B final's without the drivers who bumped
  up into the A, then the C final's, and so on. A B final win is therefore not a first place, and a driver who
  bumped up has their A final place. A class with no finals scores from its **overall qualifying order** (section 2),
  placed across all its heats, once every qualifying heat is finished. Practice never scores. The points are the
  points scale at that place.
- Each final's result shows these points beside the place (see [Screens and printouts](screens-and-printouts.md)).
- A final is not placed until every final above it has finished, since its drivers may still bump up. A driver who bumped up and did not start the higher final is classed last in it, ahead of everyone from the final below, in the order they finished that final. If nobody raced the higher final, the final below keeps its own places.
- Example of stacked finals: the A final finishes Ann, Bob, Cat and the B final Cat (who bumped up), Dan, Eve.
  The round's places are Ann 1, Bob 2, Cat 3, Dan 4, Eve 5. Cat's B final win does not count.
- Abandoned races are not excluded from position points: if one has a stored result, its rows score.
- A driver on the grid at a round with no result in it has a **DNS** round, worth 0 points, which is an ordinary round
  for best X (and the first to be dropped after a finish worth nothing).
- **Drops**: every round past the driver's best X is dropped. "Worst" is fewest points, then the worse position,
  so a finish worth nothing is dropped before a DNS.
- Bonuses are **per driver, per class and per round**: winning in two classes or two rounds earns each, and winning two A finals in one event pays once. The TQ goes to the driver at the top of the class's qualifying table once all its qualifying heats are finished (lowest points for a low-points class, otherwise most laps then best lap), so it is not given out part way through qualifying. The A-final bonus goes to whoever finished 1st in a finished final lettered A.
- The class table is ordered by total points, then by **countback**: the driver with more wins in their counting
  rounds ahead, then more seconds, and so on (a dropped or excluded round is not used). Drivers still level share a
  position (1, 1, 3), in the table and in the results sent to RaceHub, and stand by name.

Example: scale 1st 15, 2nd 12, 3rd 10, 4th 8, 5th 6; TQ bonus 2; A-final bonus 3; best 2 from 3 rounds. Dan, in one
class that runs finals:

| Round | Place in the finals | Round points |
|---|---|---|
| 1 | 1st (15), also TQ and A-final winner | 15 |
| 2 | 3rd (10) | 10 |
| 3 | on the grid but did not start | 0 (DNS) |

His best 2 rounds count, so round 3 is dropped: 15 + 10 = 25. The bonuses are added after the drops, per round won,
so Dan also gets the TQ bonus (2) and the A-final bonus (3) for round 1: **30**. A bonus is never dropped with its
round. Had Dan simply not been on the grid in round 3, there would be no round 3 for him and the total is the same.

## 6. Scoring systems

A **scoring system** is a named, saved set of scoring rules, in two kinds: *race* systems (rounds counted, tied places,
A final legs, cut-off window, and default finals layout) and *championship* systems (points scale, best X from Y,
bonuses, overall table). Admins manage them on the **Scoring systems** tab of **Racing setup** in the admin panel (under Configuration → Racing setup): create
a race or championship system, edit or delete a custom one, clone any system, export one to a file and import a file as a
new system. The same operations are available under `/api/v1/admin/scoring-systems`. Race directors and referees can read
and export them through the API.

Nine are built in and locked: a *Club default* and *BRCA 1/10 off-road* of each kind, *Reedy open (from the Reedy site)* (race), *ROAR electric* (race) and *ROAR electric (series scale from spec)* (championship), and *EFRA electric (from spec)* (race) and *EFRA GP (series scale from spec)* (championship); clone one to change it. The EFRA final legs follow EFRA Handbook 2026 Appendix 3 (10.3 to 10.5); the EFRA qualifying and series scale come from the club's own spec, and the names say so. The ROAR series scale is not published by ROAR: it is the 100, 98, 96, 95 then one less per place scale from the club's ROAR spec, and the name says so. The BRCA
championship system holds the published BRCA points: 130 for 1st, 129 for 2nd and so on down to 1 (130th place and
beyond score 1), one extra point for the TQ, and the best 4 of 6 rounds counting (2026 BRCA 1/10th Electric Off-Road
Rules, rules 5.2 and 18.2). Those are the National Championship values, so applying it to a regional championship needs
the best X changed (regional series count the best 3 of their rounds), and the TQ point applies only at National and
Regional events. Where each built-in value comes from is in `docs/scoring-references.md` in the repository. Each system
is JSON with a `type`: `CLASSIC`, `BRCA`, `ROAR` or `EFRA` for races, `PLACE_POINTS` for championships. A file carries only numbers and
switches, never logic, so a genuinely new kind of rule is a new `type` in the app. Values are range-checked on save and
import, and every change is audited.

**The file format.** An exported system is a JSON (or YAML) file holding just its rules; the name is given when it is
imported (the Scoring Systems page uses the file's name). A race system:

```json
{
  "type": "BRCA",
  "bestHeatsCount": 2,
  "splitTiedPlaces": true,
  "maxRaceWindowSeconds": 390,
  "finalLegs": 3,
  "legsCounted": 2,
  "carsPerFinal": 10,
  "fillTopFirst": true,
  "winnerScoresZeroInQualifying": true,
  "winnerScoresZeroInLegs": false
}
```

A championship system:

```json
{
  "type": "PLACE_POINTS",
  "bestX": 8,
  "bestY": 10,
  "tqBonusPoints": 0,
  "aFinalWinnerBonusPoints": 0,
  "showOverallTable": true,
  "pointsScale": [{ "position": 1, "points": 100 }, { "position": 2, "points": 95 }]
}
```

Limits: best heats 0 to 50; race window 0 to 86400 seconds; A final legs 1 to 10 with legs counted no more than the legs;
cars per final 0 to 50; for a championship, best X at least 1 and no more than best Y, and best Y at most 100 (set both or
leave both out to count every round), bonuses and points 0 to 10000, places 1 to 200 in the scale, each place once. A field left out counts as 0 or
false, so check an imported file on the page. A name that is already taken for that kind (ignoring capitals and spaces)
is refused.

**Race formats.** A Points Finals format has a **Scoring system** picker. Choosing one fills best heats count, tied
places, BRCA qualifying, the race window, cars per final, fill A first, A final legs and legs counted from the system, and
saving the format copies them again. When the format is added to an event class, the class takes the system's values as
they are that day, so editing a system afterwards never changes a class already set up. Changing one of those options by
hand in the editor stops the format following the system ("Set by hand"). Editing a system does not rewrite the
formats that name it; the numbers on the formats page are those of the last save, and a class added later takes the
system's current values. Exporting a format leaves the system out of the file (the scoring options in it are already the
system's values), so a file imports the same on any club's machine. A system a format uses cannot be deleted. The
scoring itself is unchanged: the same settings are read as before, so formats saved earlier score exactly as they did.
A Bump Up format has the same picker. It takes best heats count, tied places, BRCA qualifying, the two winner-scores-0
switches, A final legs and legs counted (a format that runs rounds of finals keeps its rounds and takes no legs); its grid size and bump spots stay its own, and the race window, cars per final
and fill A first do not apply to it. Timed formats do not use systems yet.

**On printouts.** The officials' results printouts (round summary, final results, meeting pack) say "Scored under
<system name>" at the top of each class whose format was set from a scoring system. A class whose format was set by hand,
or whose system has since been deleted, shows nothing. The live boards and the public pages do not show it.

**Championships.** On a championship's Config tab, an admin can pick a championship scoring system and **Apply** it. This
copies the rounds scoring (best X from Y), the TQ and A final bonuses, the overall table setting and the whole points scale
onto the championship, in one step that is recorded in the audit log with the values before and after. Nothing is linked:
the name, classes, rounds and exclusions stay as they are, every field can still be edited, and editing the system later
does not change a championship it was applied to.

### Running BRCA, ROAR or EFRA rules

A step-by-step guide with pictures and a checklist is [walkthrough 12](walkthroughs/12-rule-sets.md).

Pick one of the built-in race systems (section 6) on the race format, then the matching championship system on the
championship. What each one sets, and where its numbers come from, is in `docs/scoring-references.md`.

| System | Qualifying | A final legs | Sit-out | Source |
|---|---|---|---|---|
| BRCA 1/10 off-road | 0, 2, 3 ..., best 2 count | 3 legs of 1, 2, 3 ..., best 2 count | No | BRCA 2026 rules 15.25 and 18.3 |
| ROAR electric | 0, 2, 3 ..., best 2 count | 3 legs of 0, 2, 3 ..., best 2 count | Winner of legs 1 and 2 skips leg 3 | ROAR Rule Book 2026, 14.3.6 and 14.3.7 |
| EFRA electric (from spec) | 0, 2, 3 ..., best 3 of 5 count (club spec) | 3 legs of 1, 2, 3 ..., best 2 count | No | EFRA Handbook 2026 App. 3, 10.3 to 10.6 |

Only the A final runs in legs by default. EFRA puts every final in legs, so set the event's **Finals in legs** to
**every final** for an EFRA event. The two series scales in the championship systems (ROAR 100, 98, 96, 95 ...; EFRA 150,
147, 145, 144 ...) are from the club's own specs, not published rules, and their names say so.

## Time precision

The AMB decoder gives each passing to the millisecond, and RCTC keeps it to the millisecond: a lap time is one decoder
timestamp minus the car's previous one, so the server clock never enters a lap time. Some rule books (reported for EFRA;
the wording is not confirmed here) and other timing systems work to hundredths of a second, cutting the extra digit off
rather than rounding it. **Admin → Club → Live timing thresholds → Time to hundredths of a second** (off by default,
one setting for the club) does that.

With it on, the decoder's own time is cut to a hundredth before anything is worked out from it, so every lap time, total
time, gap and best lap is a whole number of hundredths and they add up. Every screen and board then shows two decimals; the
results site pages and exports still carry the milliseconds, which are already whole hundredths. Times cut this way are
stored cut, so switching the option off later does not bring the thousandths back for races already run. Cars with the same laps and the same total time share a place (1, 1, 3), and in
qualifying they score the same points, as the EFRA tie rules say; a tie on total points then goes to the usual
countback. Change it between races, not during one: a change reaches the next passing and can move later times by
less than a hundredth. Split (sector) times are not cut. With the setting off, nothing changes.

## Known gaps

- **`FTQ`** uses total laps then best lap. **`FASTEST_LAP`** and **`CONSECUTIVE_LAPS`** follow their names (best single lap; best N laps in a row), as set out in the qualifying types table above.
