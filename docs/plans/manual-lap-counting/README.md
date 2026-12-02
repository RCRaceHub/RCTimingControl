# Manual lap counting and split-lap corrections

Tracking issue: #956. Design agreed with the club on 2026-12-01.

## Why

A decoder can miss a car, a transponder can fail, and a major failure can need a race counted by hand. Today race
control has a marshal lap adjustment (+1 or -1 lap, live or after the finish), which changes the count but gives a
lap no time and no place in the lap list.

## What a finished heat stores

A finished race keeps `result_snapshots.timed_positions_json` (the result as timed), `positions_json` (the corrected
result that every results page, championship and the RaceHub export read) and `lap_history_json` (each car's place and
lap time after every lap). Corrections are not edits: `ResultSnapshotService.applyCorrections` rebuilds
`positions_json` from the timed result plus every correction record each time one is added. A lap split follows the
same pattern, so nothing the decoder recorded is ever overwritten.

## Phase 1: split a lap on a finished heat

- New table `lap_splits` (race, entry, lap number, the length of the first part in ms, a reason, who, when).
- `LapSplitService` records a split, checks the rules below, then publishes `FinishedRaceCorrected`, which already
  rebuilds the result, recalculates championship points and queues the corrected results for RaceHub.
- A split adds one lap to the car with the total time unchanged (the same effect on laps and total as a +1 marshal
  lap) and replaces one lap in the car's lap list with two. The two halves are estimates, so they do not count for
  best lap; the average follows from total time and laps.
- Rules: only a finished heat; only a heat of the round being run, so once a later round of the event has started
  earlier rounds are locked, and an admin can unlock one with an explicit acknowledgement (heats of the later round that have not started are
  re-gridded from the corrected result, as after any correction); the split time must fall inside the lap; race director and admin only; audit-logged.
- `LapSplitSuggester` (pure) flags a lap close to double the car's own median lap, unless most other cars were also
  slow on that lap (a crash or caution), and suggests the halfway point.
- `GET /api/v1/race-control/race/{raceId}/lap-review` returns each car's laps with flags and splits applied;
  `POST .../lap-split` records a split.
- Frontend: a Lap review page from the finished heat, with the flagged laps highlighted and a split dialog that starts
  halfway and lets the official nudge the time.
- Docs: how splitting works (`docs/scoring.md`), and a walkthrough with screenshots (`docs/lap-corrections.md`).

## Phase 2: hand counting

- A manual passing source beside the decoder: `POST .../manual-passing` goes to the same single timing thread as a
  decoder passing, so it is handled in order with them, and is stamped with the server clock. It does not publish a
  `LapPassingEvent`, because the warm-up and sector listeners read those by transponder number; it calls
  `LapTimingService.countManualLap` directly.
- A tap page for phones and tablets (a button for each car; keyboard entry of a car number was dropped), race director and admin only.
- A tap within a configurable few seconds of the car's decoder passing is dropped as a duplicate and the counter is
  told.
- Hand-timed laps count for laps and position only, not best lap or average.

## Works without RaceHub

Splits and hand counting need no RaceHub. The corrected-results re-send only happens when results export is on.
