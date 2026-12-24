# Simulator that follows RCTC

## Why

The simulator sent a fixed list of transponders for the whole session. A real heat has its own cars, a grid call, a start and a finish, so a fixed list never exercised the race-day flows: the wrong-heat check, secondary transponders, warm-up crossings, jump starts. Following RCTC makes a simulated meeting behave like a real one.

## How

`--mode=follow` asks RCTC every five seconds which heat is on the track, using the read-scope API token (`/api/ext/v1`: events, races with their status, entries with their transponders). Nothing is written to RCTC. The decoder's own stream goes to RCTC as before.

| RCTC says | The simulator does |
|-----------|--------------------|
| Race on the grid | Loads that heat's entries (the secondary transponder for about one in ten), and about nine in ten cross once on a warm-up lap within 3 to 23 seconds |
| Race running | The cars set off in grid order about 0.6 s apart, then lap with the behaviour of `--mode=realistic`, except that in a heat a car leaves the track rarely and for 15 to 60 seconds, not the minutes seen in long practice sessions. About one car in thirty goes early and crosses within the first second, which is a jump start in a staggered start |
| Race stopped | Nothing is sent. On resume each car crosses after the time it had left to the line when the race stopped, so none bunch up or are lost |
| Finished, or none | The cars are dropped. The next heat that goes to the grid loads its own cars |

## Limits

- RCTC's read API shows a race's status, not which car has been called, so the grid call stands for "cars called". A per-car call needs a new read endpoint or a push from RCTC, and is left until the flow shows it is needed.
- A jump start only counts in RCTC for staggered starts. In a plain start the early car just crosses first.
- If RCTC cannot be reached the simulator keeps the last heat and logs one warning.
- RaceHub is not involved: the simulator only talks to RCTC, so it works for clubs without RaceHub.
