# Race lifecycle

`RaceStateMachineService` owns every status change (`domain.race`). Each command checks one table of allowed transitions and throws `IllegalStateTransitionException` (HTTP 409) otherwise.

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> GRID: callGrid
    GRID --> PENDING: take the grid call back
    GRID --> RUNNING: start
    RUNNING --> STOPPED: stop
    STOPPED --> RUNNING: start (resume, keeps first start time)
    RUNNING --> FINISHED: finish
    STOPPED --> FINISHED: finish
    PENDING --> FINISHED: abandon
    GRID --> FINISHED: abandon
    RUNNING --> FINISHED: abandon
    STOPPED --> FINISHED: abandon
    note right of FINISHED
        abandon sets finishedAt and abandonedAt.
        restart is not in the table: it works from any state,
        clears the times and the result snapshot, and only
        broadcasts (no RaceStatusChangedEvent).
    end note
```

**Scrutineering hold (#1156).** The hold is a flag on the race (`races.scrutineering_hold`), not a state, so the table above is unchanged. `callGrid` sets it when the event's mode is Hold and any driver on the grid is not cleared (`ScrutineeringHoldService.applyOnGrid`); the first `start` is refused with HTTP 409 while it is set; recording the last needed check, or a race director, referee or admin releasing it (with a reason when drivers are unchecked, audited), clears it; `restart` clears it. Auto run's tick catches the refusal and holds with the message shown on race control. The flag is ignored while the `scrutineering` experiment is off.

**Scrutineering flags (#1161).** A recheck flag (`scrutineering_flags`, kind RECHECK) counts the entry as uncleared in `ScrutineeringHoldService.uncleared`, and raising one sets the hold on any grid race the entry is in. A failed post-race check on a finished race raises a POST_RACE flag; when a referee or the race director confirms it, `ScrutineeringFlagService` publishes `FinishedRaceCorrected`, and `ResultSnapshotService` lists the entry as not run, so the stored result, championship points and results export are rebuilt.

`callGrid` and the first `start` of a final also require every qualifying heat of its class to be finished (an abandoned heat counts as finished).

## What happens when a race reaches FINISHED

`move(race, FINISHED)` in `RaceStateMachineService`:

1. saves the race (so listeners read its new status and times from the database);
2. publishes `RaceStatusChangedEvent` and broadcasts to `/topic/race/{id}/state`;
3. `applyFinishingOrderToNextRace`: a practice or qualifier heat sets the starting grid of the same heat in the next round; a lower final promotes bump-up drivers into the next final up and broadcasts a bump-up alert;
4. `ResultSnapshotService.snapshot` persists the result snapshot (the only time positions are stored);
Finals are not seeded by the finish: an official presses Calculate finals, and `AutoFinalsSeedingService.reseed` seeds them from the snapshots; `FinalsLineupService` then edits the grids until a final is called. Once every qualifying heat is finished the cockpit gives way to the finals line-up screen (`FinalsLineupService.review`, `events.finals_lineup_confirmed_at`) until race control confirms the line-ups; seeding again clears the confirmation.

## Rounds around a race

```mermaid
flowchart LR
    P[PRACTICE round] -->|finishing order = next practice grid only| Q[QUALIFIER rounds]
    Q -->|each heat's finishing order = same heat's grid in the next round| Q
    Q -->|all heats finished, official presses Calculate finals| S[finals calculated, then reviewed and edited in the line-up panel]
    S --> F[FINAL rounds: A, B, C ...]
    F -->|B/C finish: bump-up| F
```

Practice does not set qualifying order (qualifying starts in car number order); qualifier to qualifier does. Heat 1 of a class starts in car number order; every later round starts each heat in the finishing order of the same heat in the round before, taken from the stored result so penalties and marshal laps count, and re-applied if a correction changes it before that heat starts. Cars that did not appear in the result start behind the finishers. Car numbers never change with the grid.

## The event around the races

The race day has its own states (`domain.event`). `EventStateMachineService` only checks the transition; `EventService.transition` saves it, and completing an event publishes `EventCompleted`, which asks for a day-close [results export](sequences.md#results-export-to-racehub).

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PUBLISHED
    PUBLISHED --> OPEN
    PUBLISHED --> DRAFT
    OPEN --> ENTRIES_CLOSED
    ENTRIES_CLOSED --> IN_PROGRESS
    DRAFT --> IN_PROGRESS : RaceHub-linked event only
    PUBLISHED --> IN_PROGRESS : RaceHub-linked event only
    OPEN --> IN_PROGRESS : RaceHub-linked event only
    IN_PROGRESS --> COMPLETED
    COMPLETED --> [*]
```

A meeting linked to RaceHub (it has a `racehubEventId`) may go from `DRAFT`, `PUBLISHED` or `OPEN` straight to `IN_PROGRESS` (the link can arrive late, when the first import links an event made by hand): RaceHub owns booking and has already closed entries, so publishing, opening and closing entries mean nothing for it. The event detail carries `allowedTransitions`, from `EventStateMachineService.allowedMoves`, so the admin screen never keeps its own copy of the table.
