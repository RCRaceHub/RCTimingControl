# Sequences

Each diagram follows one thing through the code. Class names are the real ones, under `dev.monkeypatch.rctiming`.

- [A lap passing, decoder to browser](#a-lap-passing-decoder-to-browser)
- [Starting and finishing a race](#starting-and-finishing-a-race)
- [Results export to RaceHub](#results-export-to-racehub)
- [Officials' printouts](#officials-printouts)
- [The overlay's chart and ticker](#the-overlays-chart-and-ticker)
- [Live feed to the relay](#live-feed-to-the-relay)
- [Taking a RaceHub event](#taking-a-racehub-event)
- [Importing entries from RaceHub](#importing-entries-from-racehub)
- [Signing in and staying signed in](#signing-in-and-staying-signed-in)

## A lap passing, decoder to browser

The decoder thread never touches the database. Everything after `timingExecutor.execute` runs on the one timing thread, so passings are handled one at a time in decoder order.

```mermaid
sequenceDiagram
    participant Dec as AMB decoder
    participant DL as DecoderListener<br/>(Netty thread)
    participant TE as timingExecutor<br/>(timing thread)
    participant RR as RaceRepository
    participant LTS as LapTimingService
    participant WHF as WrongHeatFinder
    participant WU as WarmUpCheckService
    participant LRS as LiveRaceState
    participant Hub as LiveTimingHub
    participant B as Browsers

    Dec->>DL: RC-4 PASSING line (transponder, time)
    DL->>TE: onPassing(generation, passing)
    TE->>TE: drop it if the source was retired meanwhile
    TE->>RR: findFirstByStatus(RUNNING)
    RR-->>TE: running race id, or NO_RACE
    TE->>LTS: publish LapPassingEvent(raceId, transponder, rtcTime)
    alt no race is running
        LTS->>LTS: ignore (practice listens to the same event)
        opt a race is on the grid and the number is one of its entries
            Note over WU: a second listener on the same event
            WU->>Hub: broadcastWarmUp(raceId, seenEntryIds), first sighting only
            Hub-->>B: /topic/race/id/warmup
        end
    else a race is running
        LTS->>LRS: getRuntimeLink(transponder), else resolveEntryId
        opt a stagger start and the car's first crossing is after its slot
            LTS->>LRS: onStaggerCrossing(entryId, elapsedMs, maxLateMs), start offset moves to the crossing
        end
        LTS->>LRS: applyLapPassing(event, entryId, now, windowEnded)
        opt no entry matches (or more than one), first sighting of that transponder
            LTS->>WHF: find(raceId, transponder)
            alt it belongs to a driver who is in another heat of the event
                LTS->>LRS: recordWrongHeat(flag)
                LTS->>Hub: broadcastWrongHeat(raceId, flags)
                Hub-->>B: /topic/race/id/wrong-heat
            else nobody holds it
                LTS->>Hub: broadcastUnknownTransponder(raceId, transponder)
                Hub-->>B: /topic/race/id/unknown-transponder
            end
        end
        opt a stagger start and the car crossed before its start offset
            LTS->>LRS: recordJumpStart(entryId, earlyMs), first time only
            LTS->>Hub: broadcastJumpStarts(raceId, jumpStarts)
            LTS-->>LTS: publish JumpStartDetectedEvent (JumpStartAudit writes JUMP_START_DETECTED)
            Hub-->>B: /topic/race/id/jump-start
        end
        LTS->>Hub: broadcastTimingUpdate(raceId, calculatePositions())
        Hub-->>B: /topic/race/id/timing
        LTS->>LRS: advanceBattles(rows), BattleTracker
        LTS->>Hub: broadcastBattles(raceId, battles)
        Hub-->>B: /topic/race/id/battles
        opt every car has had its whole window
            LTS->>LTS: publish AllCarsFlaggedEvent(raceId)
            Note over LTS: AutoFinish finishes the race
        end
    end
```

A car that crosses the line before its turn in a stagger start is flagged to the referee, who decides on a penalty or takes no action. "Before its turn" is the car's slot plus the track's start line to loop time, less the grace. What the early crossing does is the format's `JumpStartRule` (carried on `RacePlan`, applied in `LiveRaceState.isBeforeSlot` and `onStaggerCrossing`): the default leaves it out and starts the car's window at its next crossing, `KEEP_SLOT_WINDOW` leaves it out but keeps the window at the slot, and `COUNT_AND_PENALISE` counts it as the start (the passing is timed as usual). The detection is audited as `JUMP_START_DETECTED`. Taking no action (`RefereeService.dismissJumpStart`) writes a `JUMP_START_DISMISSED` audit row and marks the entry dismissed in `LiveRaceState`; the list is broadcast again, the alert goes and the entry keeps its lozenge. A penalty dismisses it the same way and writes a `JUMP_START_PENALISED` row beside its `PENALTY_APPLIED` one.

The unknown-transponder prompt carries only the number. The race control screen then asks `GET /race-control/race/{id}/transponders/{number}/hints` (`TransponderHintService`), which runs on a request thread and the read pool, not the timing thread: it reads the number's earlier uses (`TransponderHintQuery`: entries by any of their four numbers, practice namings) and the cars in the race that `LiveRaceState.timedEntryIds` says have not crossed the line, and suggests the owners. A hint only carries an entry to link when that driver is in the race and not yet timed.

A decoder crossing sooner than the car's minimum lap (`LapThresholdQuery`: class limit, then track default, then the club's) is not counted. `LapTimingService` sends it on `/topic/race/{id}/ignored-lap` and publishes a `LapIgnoredEvent`, which `MinimumLapAudit` writes to the audit log off the timing thread. Open practice does the same with the club's figure.

An unknown transponder is never silently credited: it goes to the race director, who links it to an entry (`TransponderLinkService`), and the link applies back over the passings already seen. An entry that has already passed in the race is refused, so no entry is timed on two linked numbers.

A number that belongs to a driver who is in the event but in another heat is a **wrong-heat** flag instead (`WrongHeatFinder`, kept in `LiveRaceState`, broadcast on `/topic/race/{id}/wrong-heat`). Its passings are held back like an unknown number's. **Approve** (`TransponderLinkService.approveWrongHeat`) adds the driver to the race at the back of the grid and links the number, so the laps are credited back to the start; **Disapprove** keeps them out and the flag is not raised again. Both are audited, and an official can still approve a disapproved driver.

## Starting and finishing a race

```mermaid
sequenceDiagram
    participant RD as Race director (browser)
    participant C as RaceControlController
    participant RCS as RaceControlService
    participant SM as RaceStateMachineService
    participant RRp as RaceRepository
    participant Bus as ApplicationEventPublisher
    participant Hub as LiveTimingHub
    participant RS as ResultSnapshotService

    RD->>C: POST start
    C->>RCS: start(actor, raceId) in one write transaction
    RCS->>SM: start(race)
    SM->>SM: requireAllowed(RUNNING), requireQualifyingComplete
    SM->>RRp: save(race with startedAt)
    SM->>Bus: RaceStatusChangedEvent(RUNNING)
    Note over Bus: LapTimingService, RaceClockService, AutoRunService,<br/>results export, live feed, practice and audio react
    SM->>Hub: broadcastStateChange(RUNNING)
    Hub-->>RD: /topic/race/id/state

    RD->>C: POST finish
    C->>RCS: finish(actor, raceId)
    RCS->>SM: finish(race)
    SM->>RRp: save(race with finishedAt)
    SM->>Bus: RaceStatusChangedEvent(FINISHED)
    SM->>Hub: broadcastStateChange(FINISHED)
    SM->>SM: applyFinishingOrderToNextRace (grid for the next heat, or bump-up)
    SM->>RS: snapshot(raceId)
    RS->>RS: positions from LiveRaceState, saved as a ResultSnapshot
    RS->>RS: after commit, LapTimingService.releaseState(raceId)
```

A Bump Up class can also run its A final in legs (#944): `BumpUpConfig.finalLegs` makes `FinalsRoundWriter` plan the A final as several races of one round (the lower finals stay single races), `BumpUpSeedingService.applyBumpUpResults` fills the bump-ups into leg 1 and then calls `FinalLegs.syncGrids` so the later legs copy that grid, and `FinalLegsService` adds the legs up with `FinalLegScoring`, reading `legsCounted`, `winnerScoresZeroInLegs` and `lastLegBreaksTies` (Reedy: a tie on leg points goes to the better place in the last leg, ahead of the countback) through `RaceFormatService` from either a Points Finals or a Bump Up format. A format cannot have both legs and rounds of finals. With `doubleWinnerSitsOut` (ROAR, #945) `RaceStateMachineService` calls `FinalLegSitOutService.applyAfterLeg` after leg 2's snapshot, which removes a driver who won legs 1 and 2 from leg 3's grid; `FinalLegScoring` already scores a driver absent from a leg as did-not-run.

A Bump Up class run in rounds of finals (#865) has one race per final per round, marked by `finalsRound`. Bump-ups stay within the round. `FinalsRoundsService` places the whole class in each round with `FinalsPlacing` and adds the rounds up with `FinalLegScoring.rankPlaced`; the championship standings, finals board, podium and race control all read it, and nothing is stored.

Shikabane eliminations are not state changes either: `RaceEliminationService` saves a `RaceElimination` row for a car marked dead (or a revival), and `ResultSnapshotService` reads the active rows when it works out the heat result, ordering the dead after the survivors through `ShikabaneOrdering`. On a finished race it publishes `FinishedRaceCorrected` so the result is rebuilt. When a Shikabane heat finishes, `RaceStateMachineService` calls `ShikabaneGridService` after the snapshot to draw the next heat's grid (reverse of the result, then cumulative `ShikabaneHeatScores`). A Shikabane class with `mains` above 0 has finals too: `AutoFinalsSeedingService` (on the official's Calculate finals) seeds them through `BumpUpSeedingService` using the config's `mainGridSize` and `promotionSpots`, and a finishing lower main promotes its best finishers as in a bump-up format. A zombie round is a final with letter `Z` that `BumpUpSeedingService` leaves out of the seeding, fills with everyone outside A when the main below A finishes, and whose winner is promoted into A through the extra bump place A is given.

Hand taps (#956) reach live timing beside the decoder: `ManualLapController` calls `ManualLapService`, which hands the tap to the single timing thread (`timingExecutor`), so it is handled in order with decoder passings, and waits for the answer. `LapTimingService.countManualLap` calls `LiveRaceState.applyManualPassing`, which drops a tap within the club's duplicate window of the car's decoder passing or last tap, and otherwise counts a lap and rebroadcasts positions like a decoder passing. A decoder passing that follows a tap within the window is absorbed instead of counted. The tap's lap time is kept in the lap list but left out of best, last and average lap.

Marshal laps are not state changes: `MarshalService` saves a `MarshalAdjustment` and calls `LapTimingService.applyMarshalAdjustment`, which recalculates and rebroadcasts positions.

## Race audio routing

The server decides what is said and when for the race calls (`AnnouncerCueService`, #968): it turns race commands and car finishes into cues (text, clip key, route, horn) on `/topic/race/{id}/audio`, schedules the timed ones (stagger calls, end-of-race countdown, final beeps, time up, next race) from the race clock and cancels them on a stop, finish or restart. The one end-of-time timer is always set for a timed race, whatever the horn and countdown switches say, and at zero it publishes a `RaceTimeUpEvent` for other listeners (#1066). A rolling start's clock is held until its first car crosses, so its timers are set when `RaceClockService` publishes a `RaceClockStartedEvent` (from `onFirstPassing`), not at the start command. Race control only plays them, and keeps the lap beep, which is a local sound. Each sound goes through `routeCue` in `lib/audioOutput.ts`, which looks up the outputs the club ticked for it in `lib/audioRouting.ts` (kept in `localStorage`). It plays the sound on race control's tab if that output is ticked and sends the rest to the other tabs of the same browser over a `BroadcastChannel`. An audio output page announces itself on the channel every three seconds; a sound ticked for an output that has not been heard from for six seconds plays on race control instead of being lost. An audio output page (`/audio-output/{id}`) listens for cues meant for its output and plays them on its sound card (`setSinkId`) and speaker side (a stereo pan), speaking text, cut into pieces of at most 100 characters and played in turn, with the club's Piper voice because the browser voice cannot leave the default card.

```mermaid
sequenceDiagram
    participant RC as Race control tab
    participant Route as routeCue
    participant Store as Routing (localStorage)
    participant Chan as BroadcastChannel
    participant Out as Audio output tab
    participant Piper as Server (Piper preview)

    RC->>Route: routeCue(sound, volume, cue)
    Route->>Store: outputs ticked for this sound
    alt race control ticked
        Route->>RC: play horn, beep, clip or browser voice here
    end
    Route->>Chan: cue for the other ticked outputs
    Chan-->>Out: cue (only if its output id is listed)
    alt cue is a horn or beep
        Out->>Out: play on the chosen sound card and side
    else cue is a spoken line
        Out->>Piper: POST spoken-name/preview (text)
        Piper-->>Out: wav, played on the chosen sound card
        Note over Out: browser voice on the default card if Piper is down
    end
```

### Announcer queue

Spoken lines and pre-made clips do not play on their own: `lib/announcerQueue.ts` (`AnnouncerQueue`, pure and unit tested) says one call at a time per tab. `routeCue` gives each call an importance from the sound it is routed as (`importanceOf`): **high** is race control (horn lead-ins, grid, stagger, countdown, stop/resume, finish), **medium** is next race and running order, **low** is car-by-car finishes and practice laps.

```mermaid
flowchart TD
    A[routeCue: speech or clip with importance] --> Q[AnnouncerQueue.enqueue]
    Q -->|nothing playing| P[start call]
    Q -->|high arrives, lower call playing| C{time left}
    C -->|low under 0.4 s, medium under 2.5 s, or high playing| W[let it finish; high is next in line]
    C -->|otherwise| F[fade 150 ms and stop; waiting low calls cleared; a cut medium call is said again after]
    P --> D[done: next call; low calls past staleMs are dropped]
    H[horn, tick, lap beep] -->|duck 30 percent for its length| P
```

Order is high, medium, low, first in first out within each. Silence clears everything and fades the call playing. A Piper line knows its time left only on its last piece; the browser voice never does, so it is faded. With the switch off the older per-tab chain below is used.

### Spoken line queue

Every spoken line, on race control or an audio output page, goes through one queue per tab in `lib/audioOutput.ts` (`speakHere`), so lines never overlap and one `Silence` can cut them all.

- **Order.** Lines made by Piper wait for the one before. The browser voice keeps its own queue.
- **Optional lines.** A speech cue may carry `staleMs`. Open practice's lap calls send 8 seconds. When its turn comes, a line that has waited longer is dropped, and on the browser voice a line is dropped if the voice is already busy. This is what stops a bunch of cars building a backlog that takes minutes to clear. Race calls carry no limit and are always said.
- **Speed.** A speech cue may carry `rate` (1 to 2). Piper clips play with `playbackRate` (pitch is kept); the browser voice uses the utterance rate.
- **Silence.** `silenceSpeech()` bumps a generation counter (queued lines of an older generation never play), stops the Piper clip playing, cancels the browser voice, and posts `{silence: true}` on the `BroadcastChannel` so other tabs of the browser do the same. Horns, beeps and pre-made clips are short and are not cut. A tab that receives the message does not send it on.

## Results export to RaceHub

The export is an outbox, so a finish never waits on the network and a crash loses nothing.

```mermaid
sequenceDiagram
    participant SM as RaceStateMachineService
    participant T as ResultsExportTriggers
    participant ES as ResultsExportService
    participant DB as SQLite (events, results_outbox)
    participant S as ResultsSender
    participant RH as RaceHub

    SM-->>T: RaceStatusChangedEvent(FINISHED)<br/>(also FinishedRaceCorrected, EventCompleted)
    T->>ES: requestForRace(raceId, reason)
    ES->>DB: mark the event "export pending" (same transaction as the change)
    loop every ~2 s (scheduler thread)
        T->>ES: pendingEventIds()
        T->>ES: queuePending(eventId)
        ES->>DB: build Results Export v1, insert outbox row
    end
    opt official presses Re-upload on the events list
        Note over ES,DB: reupload(): next revision, whole event, supersedes waiting rows
        ES->>DB: insert outbox row directly (reason DAY_CLOSE, forced) and audit it
    end
    loop every ~15 s (scheduler thread)
        S->>DB: due outbox rows
        S->>RH: POST results (idempotency key per item)
        alt accepted
            S->>DB: mark sent
        else RaceHub ignored it (holds this revision or higher)
            alt forced (Re-upload)
                S->>ES: rebaseAboveHeld(eventId, held revision)
                ES->>DB: counter above held, queue the whole event again, audit
            else automatic
                S->>DB: fail, naming the revision RaceHub holds
            end
        else failed
            S->>DB: record the error, retry later with a growing wait
        end
    end
```

Format: [Results Export v1](../results-export-v1.md).

## Officials' printouts

The round summary, final results, meeting pack and heat result are print-styled web pages (the browser does the paper or Save as PDF). They read from one officials-only endpoint, so they show real names where the public pages follow each competitor's public name setting, and they add the grid each driver started from.

```mermaid
sequenceDiagram
    participant B as Browser (print page)
    participant C as RaceControlController
    participant Q as EventResultsQuery
    participant R as ResultSnapshotQuery
    participant DB as SQLite (read pool)

    B->>C: GET /race-control/event/{id}/results (or /race/{id}/result)
    C->>Q: forEvent / forRace
    Q->>DB: finished races in run order, grid positions
    loop each finished race
        Q->>R: load(raceId)
        R->>DB: stored result snapshot and club branding
    end
    Q-->>C: EventResultsDto (real names, start positions)
    C-->>B: JSON
    B->>B: group by class, round or finals, then window.print()
```

The qualifying standings in a meeting pack come from the existing `GET /race-control/event/{id}/qualifying`. The championship sheet is the public standings page plus `GET /championships/{id}/info` for the class names.

## The overlay's chart and ticker

The streaming overlay and the Live race screen (`/boards/live-race`) all draw the same position chart. The running order comes live over STOMP; the places lap by lap come from one anonymous read that is repeated whenever the field's total laps change. The ticker's text is read on a slow poll. The chart read holds `LiveRaceState`'s lock only to copy the rows and lap times; the ordering is worked out after the lock is released.

```mermaid
sequenceDiagram
    participant B as Browser (OBS)
    participant BC as RaceBoardController,<br/>EventBoardController
    participant LRS as LiveRaceState
    participant LO as LapOrder
    participant BTS as BoardTickerService
    participant Q as BoardQuery,<br/>PreRaceReadinessQuery,<br/>QualifyingTableService
    participant RHS as RaceHighlightsService

    B->>BC: GET /boards/races/{id}/position-history<br/>(when total laps change)
    BC->>LRS: lapOrder() (under the state lock)
    LRS->>LO: LapOrder.of(rows, state)
    LO-->>BC: places(): lap, entry, position
    BC-->>B: [{lap, entryId, position}]
    B->>BC: GET /boards/ticker (every 20 s)
    BC->>BTS: forEvent(eventId)
    BTS->>Q: next race, grid call, marshal duty, top qualifiers
    BTS-->>BC: names through PublicNames
    BC-->>B: TickerDto
    B->>BC: GET /boards/races/{id}/highlights (every 20 s)
    BC->>RHS: forRace(raceId)
    RHS->>LRS: live rows and lap times, else the stored result and grid
    RHS->>Q: other finished heats of the round
    RHS-->>BC: RaceHighlights.of(runs) for the heat and the round
    BC-->>B: RaceHighlightsDto
```

The ticker's standouts (most places gained and lost, best 3 and 5 lap average) come from `RaceHighlightsService`, which gathers one run per car (a live heat from `LiveRaceState`, a finished one from its stored result and grid) and hands them to the pure `RaceHighlights`; the round is every other finished heat of the round and class plus the heat itself.

The Now and next board polls the same ticker endpoint for the next drivers and marshals.

The Live top screen (`/boards/top`) and the overlay's timing tower (the projected qualifying place on each row of a qualifying heat) poll `GET /boards/live-qualifying` every three seconds. `EventBoardService` (called by `EventBoardController`) picks the qualifying heat (the one on track, else the last qualifying heat finished, even once the finals are running)and passes the heat's live rows from `LapTimingService.peek` to `LiveQualifyingService`. That asks `QualifyingStandingsService.projectedResultsFor` twice: once with the heat counted (`Overlay.live`, or `Overlay.stored` after it finished) and once without it (`Overlay.without`) for the places before. For the Round table it asks `projectedRoundFor` the same two ways. Practice heats go to `LiveQualifyingService.forPracticeHeat` and finals to `LiveFinalService.forLeg`, which ranks the legs with `FinalLegScoring` (the same scoring as the finals result), the running leg counted from its live rows. A final running, or one that finished last, takes the board over from the qualifying table until qualifying is the latest thing raced. Only the board's response is built; nothing is stored.

```mermaid
sequenceDiagram
    participant B as Browser (/boards/top)
    participant BC as EventBoardController,<br/>EventBoardService
    participant LTS as LapTimingService
    participant LQ as LiveQualifyingService
    participant QS as QualifyingStandingsService
    B->>BC: GET /boards/live-qualifying (every 3 s)
    BC->>LTS: peek(raceId).calculatePositions()
    BC->>LQ: forHeat(raceId, liveRows)
    LQ->>QS: projectedResultsFor(class, Overlay.live)
    LQ->>QS: projectedResultsFor(class, Overlay.without)
    LQ-->>BC: rows with position, previous place, live, waiting
    BC-->>B: LiveQualifyingDto
```

A saved board view (`/boards/view/{slug}`) reads only its layout from `GET /boards/views/{slug}` (`PublicBoardViewController` and `BoardViewService`). The page follows the race on track once through `useBoardRace` and each panel then polls the same public endpoints as the stand-alone boards, so a view adds no timing load of its own.

`LapOrder` is also what `ResultSnapshotService` uses to store the lap history of a finished race, so the printed chart and the live chart agree. Both start at lap 0, each car's place on the grid (`LapOrder.startPlaces`, from the row's start position); a car with no grid place, or a result stored before lap 0 existed, starts at lap 1. Lap 0 carries no lap time, so code reading lap times skips it.

## Live feed to the relay

```mermaid
sequenceDiagram
    participant P as LiveFeedPublisher<br/>(own thread, 1 s tick)
    participant LTS as LapTimingService
    participant Conn as LiveFeedConnection
    participant R as Relay
    participant V as Remote viewers

    loop every second
        P->>LTS: running order of each race on the grid or running<br/>in an event with the feed on
        alt order or status changed, or a few seconds passed
            P->>Conn: send Live Feed v1 message
            Conn->>R: over the one outbound WebSocket
            R-->>V: fan out
        end
    end
    Note over P,Conn: A slow or missing relay only delays this thread.<br/>A dropped connection is reopened with a growing wait.
```

Format: [Live feed v1](../live-feed-v1.md).

## Importing entries from RaceHub

```mermaid
sequenceDiagram
    participant O as Official (browser)
    participant C as api.admin import controller
    participant I as RaceHubImportService
    participant DB as SQLite

    O->>C: POST racehub-import?dryRun=true (Entry Export v1 file)
    C->>I: importEntries(actor, eventId, export, dryRun = true)
    I->>I: check schema_version = 1 and revision
    I->>DB: read club class links, existing entries and competitors
    I-->>O: RaceHubImportResult (new, changed, withdrawn, classes with no club link, warnings, errors)
    O->>C: same POST with dryRun=false (apply)
    C->>I: importEntries(actor, eventId, export, false)
    alt errors or classes with no club link
        I-->>O: nothing is applied
    else clean
        I->>DB: upsert competitors and entries by entry_id<br/>(higher entry_version wins, withdraw never delete)
        I->>DB: audit rows
        I-->>O: result
    end
```

### Linking the club's RaceHub classes

```mermaid
sequenceDiagram
    participant O as Official (browser)
    participant K as RaceHubClassesController
    participant S as RaceHubClassesService
    participant R as RaceHub (GET /api/rctc/v1/classes)
    participant L as RaceHubClassLinkService
    participant DB as SQLite

    O->>K: GET /admin/racehub/classes
    K->>S: list() (no transaction open)
    S->>R: fetch with the club's key
    R-->>S: the club's classes, inactive included
    S->>DB: read club links and racing classes
    S-->>O: classes with linked and suggested racing class (or error)
    O->>K: POST /admin/racehub/class-links
    K->>L: link(actor, resolutions)
    L->>DB: racehub_class_links keyed by club_class_id, audit RACEHUB_CLASS_LINKED
    Note over O,DB: An import with a club_class_id that has no link is held,<br/>and fetching the list again offers the new class to link
```

### Linking the club's RaceHub race formats

```mermaid
sequenceDiagram
    participant O as Official (browser)
    participant K as RaceHubClassesController
    participant F as RaceHubFormatsService
    participant R as RaceHub (GET /api/rctc/v1/formats)
    participant I as RaceHubImportService
    participant DB as SQLite

    O->>K: GET /admin/racehub/formats
    K->>F: list() (no transaction open)
    F->>R: fetch with the club's key
    F->>DB: read racehub_format_links
    F-->>O: formats with linked template (or error)
    O->>K: PUT /admin/racehub/format-links
    K->>F: link(actor, formatId, templateId)
    F->>DB: racehub_format_links keyed by race_format_id, audit RACEHUB_FORMAT_LINKED
    Note over O,I: An import preview reads event.race_format_id, looks up the link<br/>and answers raceFormat.linkedTemplateId. The held-classes panel defaults<br/>each class it adds to that template; no link means the last-used format as before.
```

Entries are never created for a racer login: competitors have no account.

### Pictures named by the file (#699)

The import saves car colours but never downloads a picture: a download would hold the write transaction. It answers with the links, and the page asks for them afterwards.

```mermaid
sequenceDiagram
    participant O as Official (browser)
    participant C as PhotoImportController
    participant P as PhotoImportService
    participant F as PhotoFetcher
    participant M as DriverMediaService
    participant H as Picture host

    O->>C: import applied, answer has photoLinks
    O->>C: POST photo-import (links, replaceExisting)
    C->>P: fetchAll(actor, eventId, links, replaceExisting)
    loop each link, no transaction open
        P->>P: in the event? name shown in full? picture already held?
        P->>F: fetch(url, 2 MB)
        F->>H: GET https (public hosts only, no redirects)
        H-->>F: picture bytes
        P->>M: importHeadshot / importCarPhoto (own write transaction)
        M->>M: sniff PNG or JPEG, decode, re-encode, store, audit row
    end
    P-->>O: outcome per link (STORED, SKIPPED, FAILED) and stored addresses
    opt Remove the background ticked
        O->>O: cut-out in the browser (#698), PUT the PNG through the ordinary upload endpoint
    end
```

## Messages and banners on the screens (#716)

```mermaid
sequenceDiagram
    participant O as Official (Screens page)
    participant C as AdminScreenMessageController
    participant M as ScreenMessageService
    participant S as ScreenControlService
    participant V as ViewerClient
    participant P as Screens (agent 0.6.0+)
    participant H as ScreenMessageHooks
    participant L as FinalsLineupService

    O->>C: POST /admin/screens/finals-up (screens, playlist, announcement)
    C->>M: finalsUp
    M->>S: push(playlist) to all screens at once
    S->>V: PUT /playlist
    V->>P: playlist replaced
    M->>M: keep the screens whose push worked
    M->>S: onEach(put up the announcement)
    S->>V: PUT /message (bearer token)
    V->>P: message drawn by the screen itself
    M-->>C: one result list per step
    C-->>O: playlist step and announcement step, per screen
    Note over L,H: the opt-in hooks do the same without an official
    L->>L: confirm the finals line-ups (first time)
    L-->>H: FinalsPublished, after the commit
    H->>M: finalsUp(settings: playlist, announcement) on its own thread
```

A message, a banner and their clear calls go through the same per-screen send, so a screen that is off or an agent older than 0.6.0 (404) is one failed result and never stops the rest. The hold when qualifying ends comes from `RaceStatusChangedEvent`: after the commit `ScreenMessageHooks` asks `FinalsLineupService.review` whether the finals line-up review is now due, which is true only once every qualifying heat has finished.

The third hook, `ScreenHeatResultsHook`, also listens to `RaceStatusChangedEvent` after the commit and only queues work on its own scheduler thread. A finished qualifying heat or final (per the settings) is noted as its event's latest; after the pause the Results board is shown with `ScreenControlService.show` on the chosen screens that have no temporary page or message, sent with the longest time as its duration. A GRID or RUNNING race of the event, or a five-second check finding auto run's next start within the configured minutes (`AutoRunService.boardView`), takes it down with `clearShow`, only on screens whose reported override is still that address.

The fourth hook, `ScreenSponsorsHook` (the Sponsors board when racing is quiet, #1205), also listens to `RaceStatusChangedEvent` after the commit: a finish starts its settle time and a grid call or start re-checks at once; otherwise its own thread checks every five seconds. It is quiet when `BoardQuery.dayProgress` and auto run's board view say so (held, before or after the day, or a long wait) and the event has sponsors (`EventBoardService.sponsorsPageList`); it then shows the Sponsors board on idle chosen screens and clears it from the screens still showing it when racing picks up. `ScreenOccupancy` holds the shared priority rule: an official's page or message, then heat results (which replace the sponsors page), then sponsors.

## An outside tool announces a line (#750)

```mermaid
sequenceDiagram
    participant T as Outside tool
    participant F as ExtTokenFilter
    participant L as ApiTokenRateLimiter
    participant C as ExtAnnouncementController
    participant X as ExternalAnnouncementService
    participant A as AuditService
    participant H as LiveTimingHub
    participant B as Announcer page

    T->>F: POST /api/ext/v1/announcements (Bearer rct_...)
    F->>F: switch on? token known, not revoked or expired
    F->>L: count the request and the action
    L-->>F: allowed (or 429 with Retry-After)
    F->>C: authorities API_TOKEN, SCOPE_AUDIO_ANNOUNCE
    C->>X: announce(actor, raceId, text)
    X->>X: strip control characters, 1 to 200 characters, race must exist (404)
    X->>A: record AUDIO_ANNOUNCED (same transaction)
    X->>H: AnnouncerCue kind announcement
    H-->>B: /topic/race/{id}/audio
    C-->>T: 202 with the call id
```

The audit row is written before the cue is sent, so a refused call plays nothing and a played call is always on record. The cue is spoken by the browser's own voice on an announcer page for that race; the server makes no clip for it. Screen messages take the same route through `ExtScreenController` and `ScreenMessageService`, and reads call `PublicDataService`.

## Signing in and staying signed in

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as AuthService
    participant J as JwtTokenService
    participant F as JwtAuthenticationFilter
    participant W as WebSocketJwtChannelInterceptor

    B->>A: POST /api/v1/auth/login (email, password)
    A->>A: check password, official, enabled (audit every attempt)
    A->>J: generateAccessToken(user) (15 min by default)
    A-->>B: access token + refresh token
    B->>F: REST with Authorization: Bearer
    F->>F: valid token signs the request in, else anonymous
    Note over F: SecurityConfig then decides if anonymous is enough
    B->>W: STOMP CONNECT with the token
    W->>W: anonymous may subscribe to a race's timing and state topics only, and never send
    B->>A: POST /api/v1/auth/refresh before expiry
    A->>A: rotate (compare-and-set), reuse of an old token is refused
    A-->>B: new access token + new refresh token
```

## Taking a RaceHub event

```mermaid
sequenceDiagram
    participant UI as Find RaceHub events dialog
    participant C as RaceHubEventsController
    participant S as RaceHubEventsService
    participant RH as RaceHub (cloud)
    participant ES as EventService
    participant FS as EntryFeedService
    UI->>C: GET /admin/racehub/events?state=ready|open|all&from=&to=
    C->>S: list(view, from, to)
    S->>RH: GET events?state=...&from=&to= (below the RaceHub address, club key as bearer)
    RH-->>S: events for that view, with booking and release fields
    Note over S: dates also filtered here, so a RaceHub that ignores them still works
    S-->>UI: events, each with the RCTC event already linked to it
    UI->>C: POST /admin/racehub/events/{id}/take?state=...
    C->>S: take(view)
    S->>RH: GET events again, same view (outside any transaction)
    Note over S: entries address must be on the RaceHub address's host
    Note over S,FS: one transaction
    S->>ES: create event (name, date) if none has this RaceHub id
    S->>FS: save feed (entries address, club key, auto-fetch on)
    Note over FS: entry feed scheduler then pulls the entries
```

An event taken early keeps being fetched. The scheduler (`EntryFeedScheduler.fetchDue`, a minute after the last run) fetches the feeds that are due: hourly until a week before the event, every five minutes after, and any overdue feed shortly after start-up. A fetch sends `?since_revision=` and a 304 means nothing is newer. A clean revision is applied; once a run order exists, new or changed entries are held for an official; a 404 or 410 stops automatic fetching. **Update from RaceHub** (`POST .../entry-feed/update`) runs the same fetch at once.

```mermaid
sequenceDiagram
    participant Sch as EntryFeedScheduler
    participant FS as EntryFeedService
    participant RH as RaceHub (cloud)
    participant IS as RaceHubImportService
    Sch->>FS: autoFetch(feed) for each due feed
    FS->>RH: GET entries?since_revision=N
    alt 304 Not Modified
        RH-->>FS: nothing newer
        FS->>FS: record UNCHANGED
    else 404 or 410
        RH-->>FS: not served
        FS->>FS: record FAILED, auto-fetch off, entries kept
    else new revision
        RH-->>FS: Entry Export v1
        opt a run order exists
            FS->>IS: preview
            Note over FS: new or changed entries: hold for an official
        end
        FS->>IS: import (clean revision)
        FS->>FS: record APPLIED with what changed
    end
```

RaceHub is only ever asked, never called. See [racehub-expectations.md](../racehub-expectations.md#finding-events-ready-for-timing).

## Auto run at the end of a day plan span

A plan-driven round records its span (`rounds.day_span_id`). When a race finishes, auto run notes the span it belonged to. Planning the next race, it asks `SpanHandover` whether to hold between the two spans: only when the span that ended is set to wait for the director. The Auto run panel's Confirm button is the ordinary `go` call.

```mermaid
sequenceDiagram
    participant SM as RaceStateMachineService
    participant AR as AutoRunService
    participant SH as SpanHandover
    participant UI as Race control
    SM->>AR: RaceStatusChangedEvent FINISHED
    AR->>AR: remember the finished race's span id, replan
    opt next race is a final with an empty grid
        AR->>SH: seedFinals(eventId, carryOn): calculate finals, confirm line-ups only when carrying on
    end
    AR->>SH: holdBetween(finishedSpan, nextSpan)
    alt span ends with autoAdvance off
        SH-->>AR: Hold(next span name)
        AR->>UI: HELD, SPAN_HANDOVER, Confirm button
        UI->>AR: POST go (director confirms)
        AR->>AR: release, count down to the next heat
    else autoAdvance on, same span, no plan
        SH-->>AR: no hold
        AR->>AR: count down after the usual gap
    end
```

## Day plan: making heats and finals, and finals across days

`PlannedRoundGenerator` turns the saved plan into rounds. Practice and qualifying spans make heats. A class in several finals spans (finals begun on one day and finished on the next) still gets one set of finals: `FinalsRoundWriter` writes each final once, lowest first, and gives each round to the first of the class's finals spans with time left (`SpanWindow` budgets), the last span taking the rest. A class's qualifying and finals results are read across all its rounds, so a later day picks up where the class left off.

```mermaid
sequenceDiagram
    participant P as PlannedRoundGenerator
    participant W as FinalsRoundWriter
    participant R as RoundRepository
    P->>P: walk spans in plan order, note each class's finals spans (its chain)
    P->>R: heats for practice and qualifying spans
    loop each distinct chain of finals spans
        P->>W: write(classes, SpanWindow chain)
        loop each final, lowest first
            W->>W: pick the first span with room (legs x length + gap)
            W->>R: save round with that span id
        end
    end
```

## Day plan: a class's format is edited from the planner

A class has one race format (`event_classes.config_snapshot`, with an optional override). The planner reads it as `classFormats` on the plan, shows each span only its slice (qualifying settings in a qualifying span, finals settings in a finals span, none in practice), and sends back only the classes the official changed. `DayPlanService.replace` writes a changed format as the class's own snapshot, clears its override and template, and audits it. Rules still held by a group (a plan saved before this) are copied to the class once and the group keeps none. A class that already has races is refused (409).

```mermaid
sequenceDiagram
    participant UI as Planner (span editor)
    participant C as DayPlanController
    participant S as DayPlanService
    participant E as EventClassRepository
    UI->>C: PUT day-plan {days, classFormats: edited only}
    C->>S: replace(actor, eventId, spec)
    S->>S: validate plan, collect formats (edited, then legacy group rules)
    loop each listed class
        S->>S: skip when equal to the effective format
        S->>E: races exist? refuse with 409
        S->>E: save snapshot, clear override and template, audit row
    end
    S->>S: rewrite days, spans, groups (groups keep no rules)
    S-->>UI: plan with classFormats
```

## Day plan: a free practice span runs an open practice session

A free practice span makes no heats, so the day plan cannot tell it has been run from races. Race control starts an open practice session tied to the span, and the span counts as run once that session has stopped.

```mermaid
sequenceDiagram
    actor Director
    participant Banner as DayProgressBanner
    participant API as PracticeSessionController
    participant Svc as PracticeSessionService
    participant Prog as DayProgressService

    Director->>Banner: Start practice session (current span is free practice)
    Banner->>API: POST /practice-sessions {eventId, daySpanId}
    API->>Svc: create (the span must be a free practice span of the event)
    Banner->>API: POST /practice-sessions/{id}/start
    Director->>Banner: Back to the run order
    Banner->>API: POST /practice-sessions/{id}/stop
    Note over Prog: practice_sessions.day_span_id marks the span run once its session is STOPPED,<br/>or once a later span of the day has started a race
    Prog-->>Banner: the next span is CURRENT
```

## Estimating a span's length (#869)

The planner asks for a suggestion for the plan on screen (saved or not). The service counts each span's classes' confirmed entries and reads their formats, the pure `SpanLengthEstimator` does the arithmetic, and nothing is written. A span on Auto (`day_spans.auto_length`) is estimated once when the planner opens, and the planner applies the answer to its unsaved copy.

```mermaid
sequenceDiagram
    participant UI as Planner page
    participant C as DayPlanController
    participant S as DayPlanEstimateService
    participant E as SpanLengthEstimator
    participant R as EntryRepository
    UI->>C: POST /day-plan/estimate (days, classFormats)
    C->>S: estimate(eventId, spec, minCarsPerHeat)
    loop each span, group, class
        S->>R: confirmed entries of the class
        S->>E: estimate(type, gap, heat length, groups)
        E-->>S: minutes and the working
    end
    S-->>C: one suggestion per span, in plan order
    C-->>UI: spans (minutes, gapMinutes, lines)
    UI->>UI: Apply or Auto sets the span's window, Save keeps it
```

## Reviewing the heats before generating (#885)

The planner's Review and generate button asks for a preview of the saved plan. `PlannedRoundGenerator.preview` deals the heats exactly as `generate` does (same `heatsFor`, same snake deal) but writes nothing and does not copy group rules onto classes. It also returns checks: a group with no class, classes with no confirmed driver, a heat smaller than the fewest cars worth a heat. The preview also lists each heat's drivers (entry id and name, in car order). The screen lets an official drag drivers between the heats of a group; its confirm button calls generate (or regenerate when a run order exists), sending the groups that were rearranged as `heatLineups`. `generate` swaps each named group's dealt heats for the line-up after checking it holds exactly the drivers the deal would use (409 if entries changed since the review), and drops empty heats.

```mermaid
sequenceDiagram
    participant UI as Review dialog
    participant C as DayPlanController
    participant O as EventRunOrderService
    participant G as PlannedRoundGenerator
    UI->>C: POST /day-plan/generate-preview (maxCarsPerHeat)
    C->>O: previewFromPlan(eventId, max, min)
    O->>G: preview (read only)
    G-->>O: spans, heat sizes, checks, runOrderExists
    O-->>UI: shown span by span
    UI->>C: POST /generate or /regenerate on confirm
```

### Voice speed and name styles

`ClubAudioSettings.Tuning.voice` holds a master speed, a speed per sound route and a name style per route (`NameStyle`: FULL, FIRST, NUMBER, NONE). Names are applied on the server when a call is worded: `AnnouncerCueService` (stagger, car finish, marshals), `RunningOrderAnnouncementService` and `AudioPreGenerationService` (pre-made clips) all go through `SpokenNames`, so a clip and a live call agree. A changed name style changes the clip set (`clipsDifferFrom`); a changed speed does not. Speeds are applied in the browser: `useVoiceSpeeds` gives `audioOutput.setVoiceSpeeds` the settings, and `routeCue` stamps `rate` (master times the route's speed) on each speech or clip cue, which the announcer queue plays with `playbackRate` or the speech rate.

```mermaid
flowchart LR
  S[Audio settings voice] -->|name style| W[Server words the call / makes the clip]
  S -->|speeds| H[useVoiceSpeeds]
  H --> R[routeCue sets rate]
  W --> C[cue over /audio]
  C --> R
  R --> Q[Announcer queue plays at rate]
```

### Busy-track names in open practice (experiment `busyTrack`)

`usePracticeSpeech` works out each lap call's name step in the browser: it notes when each transponder's lap count last rose (client clock), counts those within `ON_TRACK_WINDOW_MS`, and `namesForBusyTrack` maps that count to `full`, `first` or `number`, one step quieter when `CALL_BURST` calls went out within `CALL_BURST_WINDOW_MS`. `lapCallText` words the call; nothing is sent to the server and race calls (`AnnouncerCueService`) are untouched.

```mermaid
flowchart LR
  T[Practice timing rows] --> L[Note laps that rose]
  L --> C[Cars lapped in last minute]
  C --> N[namesForBusyTrack]
  B[Recent call burst] --> N
  P[Prefs: cut-offs, First names only] --> N
  N --> W[lapCallText: name, first name or number]
  W --> R[routeCue practiceLaps]
```
