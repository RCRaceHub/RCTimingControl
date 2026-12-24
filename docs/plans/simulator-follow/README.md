# Simulator that follows RCTC

## Why

The simulator sent a fixed list of transponders for the whole session. A real heat has its own cars, a grid call, a start and a finish, so a fixed list never exercised the race-day flows: the wrong-heat check, secondary transponders, warm-up crossings, jump starts. Following RCTC makes a simulated meeting behave like a real one.

## How

`--mode=follow` asks RCTC every five seconds which heat is on the track, using the read-scope API token (`/api/ext/v1`: events, races with their status, entries with their transponders). Nothing is written to RCTC. The decoder's own stream goes to RCTC as before.

| RCTC says | The simulator does |
|-----------|--------------------|
| Race on the grid | Loads that heat's entries (the secondary transponder for about one in ten), and about nine in ten cross once on a warm-up lap within 1 to 10 seconds of the grid call, so none is still to come when the race starts, as long as the grid lasts more than about 10 seconds plus the second it takes to see the start |
| Race running | The cars set off, then lap with the behaviour of `--mode=realistic`, except that in a heat a car leaves the track rarely and for 15 to 60 seconds, not the minutes seen in long practice sessions. In a stagger start each car crosses just after its own call (the race start plus its place in the grid times the gap), and about one car in thirty goes early, crossing 1.5 to 4 s before its call, which RCTC flags as a jump start. In other starts the cars cross in grid order about 0.6 s apart and an early one is first across |
| Race stopped | Nothing is sent. On resume each car crosses after the time it had left to the line when the race stopped, so none bunch up or are lost |
| Finished, or none | The cars are dropped. The next heat that goes to the grid loads its own cars |

## Limits

- RCTC's read API shows a race's status and the grid order of its entries, not which car has been called. In a stagger start the simulator works the calls out from the race clock (the gap between cars, `staggerIntervalMs`, and the time since the start) and the grid order. In other starts the grid call stands for "cars called".
- A jump start only counts in RCTC for staggered starts. In a plain start the early car just crosses first.
- The call times come from the grid order of the entries and the race clock. RCTC keeps a withdrawn entry's grid slot, but the entries feed leaves withdrawn entries out, so after a driver is withdrawn from a generated race every car behind them in the grid crosses one gap early and RCTC flags it. Fix, if it matters: put each entry's slot number in the entries feed.
- If RCTC cannot be reached the simulator keeps the last heat and logs one warning.
- RaceHub is not involved: the simulator only talks to RCTC, so it works for clubs without RaceHub.

## Which events it looks in

Every five seconds (every second, one request, while a race is on the grid, so the start is seen within a second) it reads the events list and then the races of up to six events that are not completed: first the event the live race was in last time, then events in progress, then the rest newest first. If there are more than six open events, half of the slots rotate through the older ones, so a race that goes live in an old meeting is found within a few polls. That is at most seven requests a poll, 84 a minute, inside the token's limit of 120. A poll of a running race also reads the race's clock (`/api/v1/boards/races/{id}/clock`, anonymous, so it does not count against the token); it carries the stagger gap and the time since the start, which fix each car's call.

## Lap times

Laps follow what the real recordings show: tight on the fast side and spread on the slow side, with a car's slow laps and rare off-track stops on top. Very short laps (2.5 to 5 s) in real data are ghost or double reads of one crossing, so they come only from the ghost-read model, never from the lap-time noise.
