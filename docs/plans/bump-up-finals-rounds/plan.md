# Bump Up finals in rounds (#865)

A Bump Up class can run its finals in rounds, like qualifying. One round of finals is every final run once, lowest
first, with bump-ups inside the round.

## Rules (agreed)

- Format settings `finalsRounds` (1 to 10, default 1) and `finalsRoundsCounted` (0 = all).
- Every class runs round 1 before any class starts round 2.
- Every round starts from the same calculated line-ups. Edits apply to all rounds and lock once the first final is
  called.
- Bump-ups stay within their round.
- Each round gives a class-wide order (A finishers, then those left in B, then C). Position is points; lowest total
  over the counting rounds wins. Ties: best counting round, next best, most laps, least time.
- The order is provisional until all rounds finish. A round with an abandoned final does not count.
- A championship takes one combined finals result per class per event; points and the A final winner bonus once.

## Design

- `races.finals_round` (nullable): null when the class has one round of finals, so single-round events behave and read
  as before; 1..N otherwise. A final is identified by class, finals round and letter.
- Later rounds copy round 1's grids, as later legs copy leg 1's.

## Stages

1. Config, editor, migration.
2. Round generation, seeding, restore, line-up editing and bump-ups per round.
3. Combined table and championship.
4. Labels and screens: race control, boards, announcer, printouts, live feed, results site, results export
   (additive `finals_round` field).
5. Docs, diagrams, review.

## Places that identify a final by class and letter only

`BumpUpSeedingService`, `FinalLegs`, `FinalsLineupService`, `FinalLegsService`, `LiveFinalService`,
`FinalsBoardService`, `FinalsMarshalPenalties`, `BoardQuery.bumpUpPlaces`, `BoardController`,
`PreRaceReadinessQuery`, `ChampionshipStandingsQuery`, `FinalsRunOrderService`.

## To check

`ChampionshipStandingsQuery.overallFinalPositions` groups finals by `round_id`, but the generator makes one round for
each final. Confirm with a test whether A and B finals are placed as one set.

## Progress

Done (commit `df628845`):

- `BumpUpConfig.finalsRounds` / `finalsRoundsCounted`, `RaceFormatService.finalsRounds` / `finalsRoundsCounted`.
- Migration `V70__finals_rounds.sql` and `Race.finalsRound`.
- Generation, seeding, restore, bump-ups, line-up copying and edit locking per round.
- Tests passing: `domain.round.*`, `domain.format.*`, portability and migration tests. The full suite has not been run.

The generated jOOQ code for `finals_round` was edited by hand. A local `generateJooq` rewrites many unrelated files
(for example `BIGINT` columns become `Integer`) and then fails to compile, so build with `-x generateJooq`.

Still to do:

- Tests for line-up editing and locking, and for restoring dropped finals, with more than one round.
- Format editor fields and TypeScript type, including the missing Bump Up stagger interval (stage 1).
- `PreRaceReadinessQuery.isLowerFinalOfSameClass` and `BoardQuery.bumpUpPlaces`: check them per round.
- `LiveFinalService`, `FinalsBoardService`, `FinalLegsService` group finals by letter, so they would treat rounds as
  legs. Group by finals round too.
- Stages 3 to 5. Until stage 3, a championship scores each round's finals separately, so do not merge before it.
  Bump Up has no legs, so combined scoring needs its own class-wide order per round (rules above).
- Results export: add `finals_round` to schema, example and `docs/results-export-v1.md`.
