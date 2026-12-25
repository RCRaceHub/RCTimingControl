# How points are scored: a guide you can check by hand

This guide explains, in plain words, how RCTC turns a race result into places, how places become points, and how
points become championship standings. Every rule here is checked against what the program does, and every example is
small enough to work out with a pencil. Anyone should be able to take a set of race results, follow this page, and
arrive at the same numbers the program shows. If they do not, that is a bug in either the program or this page, and we
want to hear about it.

It is written for club officials and racers. The full rule list, every setting and the file formats are in
[Scoring rules](scoring.md); where each built-in number comes from is in `docs/scoring-references.md` in the repository.

## 1. The big picture

Three separate things are scored, in this order. Each one feeds the next.

1. **A race** (a heat or a final). Cars are put in order: most laps first, then the lowest total time.
2. **An event** (one race day) for one class. Qualifying heats are turned into a seeding order, the finals run, and
   the class gets one **event result**: first, second, third and so on across the whole day.
3. **A championship** (several events). Each driver's place in each event's result is turned into **championship
   points**, the best rounds are added up, and the class is ranked.

Points are always worked out again from the stored results, never added up as the day goes on. Fix a result and every
number that depends on it changes.

## 2. Placing in one race

Cars are ordered by:

1. most laps completed, then
2. lowest total time.

That is all. A car that never crossed the line is behind every car that did. Penalties and marshal laps are applied
first: a lap penalty takes laps off, a marshal lap adds or removes one, and a time penalty adds seconds to the total
time (so it only matters between cars on the same number of laps).

*Example.* Ann 30 laps in 5:01.0, Bob 30 laps in 5:03.0, Cat 29 laps. The order is Ann, Bob, Cat. Give Ann a 5 second
penalty and she has 5:06.0, so Bob is first.

Two cars with the same laps **and** exactly the same total time are in a dead heat only if the club has switched on
"time to hundredths"; otherwise the car the timing system saw first stays ahead.

## 3. Qualifying: lowest points wins

This is the usual club system, called *round by round* in the format editor. A class runs several qualifying
**rounds**. Each round has one or more **heats**, because a big class is split over several heats.

### 3.1 Scoring one round

1. A round is scored only when **every one of its heats has finished** (and at least one was not abandoned).
2. Put **everyone on the grid of any heat in that round** into one list, and order it as in section 2: most laps,
   then lowest time. Heats are not scored separately; two heats of ten make one list of twenty.
3. A driver's **points for the round are their place in that list**: 1 for the best, 2 for the next, and so on.
   Where the format's **winner scores 0** switch is on (the ROAR, EFRA and BRCA qualifying systems), the best scores 0,
   then 2, 3 and so on. The examples below use 1, 2, 3; with the switch on, every round winner's 1 becomes a 0.
4. Drivers with exactly the same laps and exactly the same total time share the place (1, 1, 3). A format can switch
   this off ("tied cars do not share a place", used for BRCA), in which case the order of two tied cars is decided by
   their entry number and each gets their own place.
5. A driver who was **not in the round at all** (a late arrival, or someone who did not come that round) scores one
   more than the number of drivers in the round (under BRCA qualifying, the larger of that and every confirmed entry
   in the class plus one). Withdrawn entries are left out and do not count.
6. Under the BRCA rules a driver **on the grid but with no laps** (a car that never started) scores *every confirmed
   entry in the class plus one*, instead of a place. Under other formats that driver is simply last in the round.

### 3.2 Adding the rounds up

Each driver's best X rounds are added; the **lowest total wins**. X is the format's "best heats count". If X is 0,
every round counts. If fewer than X rounds have been run, all the rounds run so far count. The worst rounds are thrown
away, so one bad round can be forgiven.

### 3.3 Breaking a tie on points

Unless the format says otherwise, two drivers on the same total are separated by:

1. the most laps over their counting rounds, then
2. the quickest single lap in those rounds, then
3. the entry's internal id (an arbitrary but fixed order, only so the result never changes between screens).

BRCA formats use a different order: the best single counting round (a 1 + 3 beats a 2 + 2), then the second best, then
most laps, then least time. Reedy formats can use "most 1sts": the most first places among the counting rounds, then
most seconds, and so on, then the fastest counting round.

### 3.4 Worked example

Five drivers, three rounds, best 2 count. Round places (which are also the points):

| Round | 1st | 2nd | 3rd | 4th | 5th |
|---|---|---|---|---|---|
| 1 | Ann | Bob | Cat | Dan | Eve |
| 2 | Bob | Ann | Dan | Eve | Cat |
| 3 | Cat | Ann | Bob | Eve | Dan |

| Driver | Points in rounds 1, 2, 3 | Two best | Total |
|---|---|---|---|
| Ann | 1, 2, 2 | 1 + 2 | 3 |
| Bob | 2, 1, 3 | 1 + 2 | 3 |
| Cat | 3, 5, 1 | 1 + 3 | 4 |
| Dan | 4, 3, 5 | 3 + 4 | 7 |
| Eve | 5, 4, 4 | 4 + 4 | 8 |

Ann and Bob tie on 3. Say Ann's laps were 30, 29, 30 and Bob's were 29, 30, 28. Ann's counting rounds are round 1 and
round 3 (her two rounds worth 2 are round 2 and round 3, and the one with more laps, round 3, is chosen): 30 + 30 = 60
laps. Bob's are round 1 and round 2: 29 + 30 = 59. Ann is ahead on laps.

*A late arrival.* Fran joins after round 1 and races rounds 2 and 3. Round 1 had five drivers, so Fran scores 6 for it.
That 6 is used only if it is one of her two best rounds.

### 3.5 When marshal duty is missed

A referee can give a driver a **qualifying score** penalty. Their best round is then removed from the count and the next
best takes its place. If that leaves fewer rounds than are counted, each missing round scores one more than the number
of drivers in the biggest round, so a penalty can never help. (The other marshal penalty, a **finals lap**, takes one
lap off the driver's first final.)

### 3.6 Other qualifying types

The format editor also lists *FTQ*, *fastest lap* and *consecutive laps*:

- **FTQ** ranks on total laps over the class's finished qualifying heats, then best single lap.
- **Fastest lap** ranks on each driver's best single lap from any heat, quickest first. A tie goes to the driver with
  more laps in all.
- **Consecutive laps** ranks on each driver's quickest run of N laps in a row inside one heat. N is a setting in the
  format's Qualifying block (1 to 20, default 3). A run never joins two heats, and a lap with no time ends a run.
  A driver who never completes a full run is listed after everyone who has one, ordered by most laps, then best lap.
  A tie on the run goes to more laps, then best lap.

The same order is used everywhere: the qualifying table, finals seeding, the top qualifier, printouts, the public
boards and, for a class with no finals, championship points. The table shows the ranking column in bold.

## 4. Finals

Pressing **Calculate finals** seeds the finals in qualifying order: the best qualifiers go in the A final, the next
block in B, and so on. The lowest final is always the smallest and runs first. Where a format has **bump-ups**, the
best finishers of a lower final move up to the back of the grid above once the lower final has finished.

**How many finals there are.** The number of finals in the format is a minimum, not a limit. When the rounds are generated
(from the day plan or the run order), RCTC already plans enough finals for the drivers entered at the format's grid size or
cars per final, so a Bump Up class with a grid of 6, 2 bump spots and 12 drivers is planned with an A, B and C final
(6, then 4 more for each final above the lowest). Drivers added later are covered when **Calculate finals**
is pressed, RCTC works out how many finals the field needs at the **cars per final** in force (the number the official
sets in the Finals line-up panel, which starts at the format's own grid size) and **adds finals if the generated ones
cannot hold everyone**, so nobody is left out of every final. Counting from the top, the first final holds the cars
per final and each one below holds the cars per final less the bump places (none in a Points Finals format), and extra
finals are added until the field fits, to a limit of 26 (A to Z). The lowest final takes whoever is left, so it is the
smallest and runs first.

*Example.* 12 drivers, a format that generated two finals, cars per final 5: two finals hold only 10, so a third is
added. The A final has ranks 1 to 5, B has 6 to 10 and the new C final has the last 2. With cars per final 6, two finals
are enough (A has 6, B has 6) and no C final is added. If you calculate again with more cars per final, a final that is
no longer needed is removed from the run order again.

Some formats run a final as **legs** (for example BRCA, ROAR and EFRA run the A final in three legs; Reedy in two).

### 4.1 A final in legs

In each leg a driver scores their **finishing place** (1 for the winner; under ROAR the winner scores 0, then 2, 3).
A driver who did not run a leg scores one more than the number of drivers in the final. The best "legs counted" legs
(for BRCA, 2) are added and the **lowest total wins**. A tie goes to the best single counting leg, then the second,
then most laps, then least time. Some systems add extras: ROAR sends the winner of legs 1 and 2 out of leg 3; Reedy
breaks a tie by the place in the last leg.

*Example (BRCA, 3 legs, best 2 count).* Ann finishes 1st, 3rd, 2nd: she scores 1, 3, 2, and her two best are 1 + 2 = 3.
Bob finishes 2nd, 1st, 5th: 2, 1, 5, and his two best are 1 + 2 = 3. They tie on 3; both have a best leg of 1 and a
second best of 2, so the tie goes to laps and then time over the counting legs.

## 5. The event result

The championship does not use heat places. It uses each driver's **place in the event result for their class**.

- **A class with finals:** the result is the A final's order, then the B final's order **leaving out the drivers who
  bumped up**, then the C final's, and so on. A B-final win is **not** first place: it is the next place after
  everyone in the A final.
- **A class with no finals:** the result is the class's overall qualifying order.
- Practice never scores. A final is not placed until every final above it has finished, because its drivers might still
  bump up. A class that runs its finals in rounds or legs is scored from the combined order, and nothing is scored for those
  finals until every leg or round has finished.

*Example.* The A final finishes Ann, Bob, Cat. Cat had bumped up from the B final, which finishes Cat, Dan, Eve.

| Event place | Driver |
|---|---|
| 1 | Ann |
| 2 | Bob |
| 3 | Cat (her A final place; her B final win does not count) |
| 4 | Dan |
| 5 | Eve |

A driver who bumped up and did not start the higher final is placed last in it, ahead of everyone from the final below.

## 6. Championship points

A championship links events (each is a **round**) and scores each driver **per class**. Only the classes added to the
championship score; if none have been added yet, every class with results scores.

### 6.1 The five numbers a championship has

| Setting | Meaning |
|---|---|
| Points scale | The points for each event place: place 1 gets the first value, and so on. A place not in the scale scores 0. |
| Best X from Y | A driver's best X rounds count. If they have X or fewer rounds, all count. Y is shown but does not change any result. Can be set per class. If X is empty, every round counts (X is at least 1; X = 0 would drop everything). |
| TQ bonus | Extra points to the **top qualifier** of the class at an event. |
| A-final bonus | Extra points to whoever **won the A final** of the class at an event. |
| Exclusions | An official can exclude a driver from an event; that round is worth nothing, bonuses included. |

### 6.2 Step by step

For one driver in one class:

1. For every event, find their **event place** (section 5). Their **round points** are the points scale at that place.
2. A driver who was on a grid at the event but has no place (they did not start) has a **DNS round** worth 0 points.
   An excluded round is worth 0 too.
3. **Drops:** keep the best X rounds and drop the rest. "Best" is most points; among rounds worth the same, a DNS is
   kept in preference to a finish that is worth 0, so the 0-point finish is dropped first.
4. Add the points of the rounds that count.
5. **Add the bonuses on top.** The TQ bonus is paid for each event where the driver was top qualifier, and the A-final
   bonus for each event where they won the A final. Bonuses are never dropped with a round: a TQ or A-final bonus earned at an event is still added when that
   event's finishing points are one of the dropped rounds. (Only an excluded round loses its bonuses.)
6. Rank the class by total points, highest first.

> **Why the total can be bigger than the rounds show.** The round column shows only the points from the finishing
> place. Bonuses are added to the total but are not shown in a round. Under BRCA rules a driver who is 2nd at a round
> and also top qualifier shows 129 in the round and has 130 added to their total (129 + 1 for the TQ). That is correct.

### 6.3 Top qualifier and A-final winner

- The **TQ** is the driver at the top of the class's qualifying table once every qualifying heat of the class is
  finished. For a low-points class that is the lowest total, not the most laps. Nobody gets it until qualifying is
  complete, and it is not passed to the next car if the TQ is excluded. A driver with no laps cannot be TQ.
- The **A-final winner** is whoever finished 1st in a finished final lettered A (for a final in legs or rounds, the
  winner of the combined result).
- A Shikabane (fun day) class never scores in a championship and gets no TQ.
- A bonus is paid per driver, per class and per event, so winning in two classes or two events earns each, and winning
  two A finals at one event pays once.

### 6.4 Ties in the standings

Drivers level on points are separated by **countback**: the driver with more wins in their counting rounds is ahead,
then more seconds, then more thirds, then fourths and so on, as far down the places as it takes to break the tie
(it does not stop at third). A dropped or excluded round is not used. Drivers still level share a
position (1, 1, 3).

### 6.5 Worked example

Scale 1st 15, 2nd 12, 3rd 10, 4th 8, 5th 6. TQ bonus 2. A-final bonus 3. Best 2 of 3 rounds.

| Driver | Round 1 | Round 2 | Round 3 | Counting | Bonuses | Total |
|---|---|---|---|---|---|---|
| Ann | 1st = 15 (TQ, A winner) | 3rd = 10 | 2nd = 12 | 15 + 12 = 27 | 2 + 3 | **32** |
| Bob | 2nd = 12 | 1st = 15 (TQ, A winner) | 1st = 15 (A winner) | 15 + 15 = 30 | 2 + 3 + 3 | **38** |
| Cat | 3rd = 10 | 2nd = 12 | 3rd = 10 | 12 + 10 = 22 | none | **22** |
| Dan | 4th = 8 | 4th = 8 | on the grid, did not start = 0 | 8 + 8 = 16 | none | **16** |

Dropped rounds: Ann's round 2 (10), Bob's round 1 (12), Cat's round 3 (10, level with round 1; the later of two equal
rounds is dropped) and Dan's DNS round (0). Notice Ann's total is her 27 plus the 5 from round 1, even though round 1 shows 15.

*A tie.* With best 3 of 3 and no bonuses, Gus finishes 1st, 3rd, 5th and Hal finishes 1st, 4th, 4th. Gus scores
15 + 10 + 6 = 31 and Hal 15 + 8 + 8 = 31. Both have one win and no seconds; Gus has a third and Hal none, so Gus is
ahead.

### 6.6 The overall table

If a championship has "show overall table" switched on, it also has an **Overall** table that ranks every driver of
every scoring class together. A driver's round is their **best** result in any class at that event, the championship's
own best X applies (a class's own best X does not), and the bonuses won in any class are added.

### 6.7 Category tables

A championship can also list categories (Junior, Vet, F-Grade, set per driver). Each category repeats the tables for the
drivers who hold the tag, with the same points, ranked among themselves. The points are the same; only the ranking
changes.

### 6.8 One driver must be one competitor

A championship adds a driver's rounds together by their **competitor record**, not by their name. If the same person
was entered as two different competitors at two events (for example typed in again as a new walk-in each time), the
standings show them twice, with one round each, and neither gets the total they should.

**Avoiding it.** In the walk-in **Add entry** dialog, type part of the name in the **Driver** box. A **Matching
drivers** list appears under it; **click the driver in that list** to use their existing record (it also fills in their
transponder numbers from their last entry). If you type the full name of an existing driver and do not pick them, the
dialog warns that they are already a driver and asks whether it is the same person when you add. Only confirm "new
driver" for someone who has not raced with you before. Entries that come from a RaceHub export or an RC Timing CSV are
matched to existing drivers for you.

**Fixing it afterwards.** Go to **Admin → Competitors**. A **possible duplicates** list at the top shows competitors
with the same name or BRCA number. Click **Merge…** on the one to remove, pick the competitor to keep, read what will
move, and confirm. The duplicate's entries move to the one you keep and the duplicate is deleted. Merging cannot be
undone (every moved entry is audit-logged). It is refused for two drivers linked to different RaceHub profiles, and
for two who both have an active entry in the same class of one event; withdraw one of those entries first. Championship
standings are worked out fresh each time they are opened, so they are right as soon as the merge is done.

## 7. Checking a result by hand

To check a championship row from the printouts:

1. For each event, write down the driver's event place from the finals results (section 5) and look up the points.
2. Mark any DNS rounds (on the grid, no result) as 0 and any excluded round as 0.
3. Cross out all but the best X rounds. Add up what is left.
4. Add the TQ bonus for each event where they were top qualifier and the A-final bonus for each event where they won
   the A final.
5. Compare with the Standings tab. If the standings are close but not equal, the usual causes are a bonus that is not
   shown in the round column, an event that is not yet finished, or an excluded driver.

To check qualifying, take each round's heat sheets together as one list, order by laps then time, number from 1,
add the best X, and look at the table on the Qualifying page. The Round column of a driver's heat result shows their
points for the round once every heat of that round has finished.

## 8. The built-in rule sets

RCTC comes with scoring systems you can pick for a race format and for a championship. A system is only a list of
numbers; picking one copies its values onto the format or championship.

| System | What it sets | Where it comes from |
|---|---|---|
| Club default | Race: every round counts, tied cars share a place, A final is one race. Championship: **an empty points scale** (every place scores 0 until you enter one), no bonuses, every round counts | RCTC's own starting point; fill in a scale before running a championship |
| BRCA 1/10 off-road | Qualifying 0, 2, 3 ... best 2; A final in 3 legs scoring 1, 2, 3 ... best 2 count; championship scale 130 down to 1 (130th place and below get 1), 1 point for TQ, best 4 of 6 | BRCA 2026 1/10 Electric Off-Road Rules (published): 5.2, 15.25, 18.2, 18.3 |
| ROAR electric | Qualifying 0, 2, 3 ... best 2; three A-main legs scoring 0, 2, 3 ... best 2; winner of legs 1 and 2 sits out leg 3 | ROAR Rule Book 2026 (published): 14.3.6, 14.3.7 |
| ROAR electric (series scale from spec) | Championship scale 100, 98, 96, 95, then one less per place | **Not published by ROAR.** From the club's own spec file. |
| EFRA electric (from spec) | Qualifying 0, 2, 3 ... best 3 count; final legs: three, best 2 count, scoring 1, 2, 3 ... | Legs: EFRA Handbook 2026 Appendix 3, 10.3 to 10.6 (published). Qualifying: the club's own spec file, not rule text |
| EFRA GP (series scale from spec) | Championship scale 150, 147, 145, 144 ... | **Not from rule text.** From the club's own spec file |
| Reedy open | Best 2 rounds count; A final in 2 legs, both counting; 8 cars a final; last leg breaks ties (the number of rounds belongs to the format) | Public Reedy Race of Champions web pages; how the two legs combine is assumed |

If you are reviewing this guide, the unsourced rows are the ones we most want checked against the real rules.

## 9. What we would like feedback on

These are places where RCTC makes a choice that the rule books do not spell out. If your club does it differently,
please say so.

1. A driver who did not run is scored **one more than the number of drivers** (or, under BRCA qualifying, every
   registered entry plus one). BRCA 18.3 gives a flat 10 points to a leg with no result; RCTC does not.
2. A driver who is on the grid at an event but does not start scores **0 championship points** and the round counts
   as a round raced.
3. A **B final win is worth the place after the last driver of the A final**, never first.
4. The **TQ bonus** goes to the top of the class's qualifying standings once all heats are finished.
5. In a class with no finals the event result is the **overall qualifying order**.
6. When fewer than X events have been run, **every event counts**; nothing is added for a missed event.
7. The ROAR and EFRA series point scales are not from rule books (see section 8).
8. Championship countback goes by **wins, then seconds, then thirds**, and ignores dropped rounds. BRCA 18.6 says "the
   highest scores that counted decide, then the next highest", which is nearly the same but is not identical for every
   scale.
