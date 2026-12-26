# Domain model

Entities are plain classes holding ids, not associations, so the diagrams show ids as the links. Each entity has a `@Repository` extending `persistence/JooqRepository`.

## Entities (write side)

```mermaid
classDiagram
    direction LR
    class Event {
        name
        eventDate
        trackId
        racehubEventId
        liveFeedEnabled
        resultsExportRevision
    }
    class RacingClass
    class EventClass {
        eventId
        racingClassId
        templateId
    }
    class RaceHubFormatLink {
        format_key
        template_id
    }
    class RaceHubClassLink {
        classKey : RaceHub club class id
        racingClassId : club-wide, one per key
    }
    class Competitor {
        displayName
        externalId : RaceHub driver id
        brcaNumber
        homeClub
        categories : Junior, Vet, F-Grade tags
        categories : Junior, Vet, F-Grade tags
    }
    class Entry {
        competitorId
        eventId
        eventClassId
        transponderNumberSnapshot
        secondaryTransponderNumber
        thirdTransponderNumber
        fourthTransponderNumber
        externalEntryId
        externalEntryVersion
        withdrawnAt
    }
    class Round {
        eventId
        type : RoundType
        roundNumber
        sequenceInEvent
    }
    class Race {
        roundId
        eventClassId
        heatNumber
        finalLetter
        finalsRound
        status : RaceStatus
        startedAt
        finishedAt
        abandonedAt
        bumpSlots
        runRank
        locked
    }
    class RaceEntry {
        raceId
        entryId
        gridPosition
        carNumber
        locked
    }
    class ResultSnapshot {
        raceId
        positionsJson
        timedPositionsJson
        lapHistoryJson
    }
    class MarshalAdjustment
    class LapSplit {
        raceId
        entryId
        lapNumber
        firstPartMs
        originalLapMs
    }
    class RacePointPenalty {
        raceId
        entryId
        points
    }
    class RaceElimination {
        raceId
        entryId
        eliminatedAt
        revivedAt
    }
    class Penalty
    class IncidentReport

    Event "1" --> "*" EventClass
    Event "1" --> "*" DayPlan : day planner
    DayPlan "1" --> "*" DaySpan
    DaySpan "1" --> "*" DayClassGroup
    DaySpan "1" --> "*" Round : plan-driven rounds record their span
    DayClassGroup "*" --> "*" EventClass : runs together to one set of rules
    DayTemplate "1" --> "1" DayTemplateBody : the whole plan as one JSON document, classes as racing class ids
    DayTemplateBody ..> RacingClass : a template applied to an event maps racing classes onto the event's classes
    RaceHubClassLink "*" --> "1" RacingClass : an import finds the event class through it
    RaceHubFormatLink "*" --> "1" RaceFormatTemplate : the meeting's RaceHub format picks the template for classes the import adds
    Event "1" --> "*" Round
    Event "1" --> "*" Entry
    Competitor "1" --> "*" Entry
    EventClass "1" --> "*" Entry
    Round "1" --> "*" Race
    EventClass "1" --> "*" Race
    Race "1" --> "*" RaceEntry
    Entry "1" --> "*" RaceEntry
    Race "1" --> "0..1" ResultSnapshot
    Race "1" --> "*" MarshalAdjustment
    Race "1" --> "*" LapSplit
    Race "1" --> "*" RaceElimination
    Race "1" --> "*" RacePointPenalty
    Race "1" --> "*" Penalty
    Race "1" --> "*" IncidentReport
    Entry "1" --> "*" MarshalAdjustment
    Entry "1" --> "*" LapSplit
```

Racing transponders belong to an `Entry`, not to a `Competitor`: any number of numbers per entry (the table `entry_transponders`, primary first, #1177), not unique across the system. Separately, each `Competitor` has a list of every number they have ever been linked to (`competitor_transponders`, #1177), filled as entries and practice namings are saved. Races never read it; open practice uses it to recognise a driver who is not on the event's entry list.

## Services around the race (write side)

```mermaid
classDiagram
    direction TB
    class RaceStateMachineService {
        callGrid(Race)
        start(Race)
        stop(Race)
        finish(Race)
        abandon(Race)
        restart(Race)
    }
    class LapTimingService {
        onLapPassing(LapPassingEvent)
        applyMarshalAdjustment()
        applyLapPenalty()
        applyTimePenalty()
        releaseState(raceId)
    }
    class LiveRaceState {
        applyLapPassing()
        calculatePositions()
        advanceBattles()
        runtimeLinks
    }
    class LiveTimingHub {
        broadcastTimingUpdate()
        broadcastBattles()
        broadcastStateChange()
        broadcastUnknownTransponder()
    }
    class ResultSnapshotService {
        snapshot(raceId)
    }
    class RoundGeneratorService
    class ChampionshipSeedingQuery
    class BumpUpSeedingService
    class FinalsRoundsService
    class FinalsPlacing
    FinalsRoundsService --> FinalsPlacing
    ChampionshipStandingsQuery --> FinalsRoundsService
    class AutoFinalsSeedingService
    class FinalsLineupService
    class DecoderListener
    class SplitLoopListener
    class SectorTimingService
    class SectorTimesEvent
    class LiveSectorService
    class LapSectorRepository
    class LapSectorQuery

    DecoderListener ..> LapTimingService : LapPassingEvent
    SplitLoopListener ..> SectorTimingService : SplitPassingEvent
    DecoderListener ..> SectorTimingService : LapPassingEvent (finish crossing)
    SectorTimingService ..> SectorTimesEvent
    SectorTimesEvent ..> LiveSectorService : last and best sectors per car
    LiveSectorService --> LiveTimingHub : /topic/race/id/sectors
    LiveSectorService --> LapSectorRepository : save on FINISHED, delete on RaceRestartedEvent
    LapTimingService o-- LiveRaceState : one per running race
    LapTimingService --> LiveTimingHub
    RaceStateMachineService --> LapTimingService
    RaceStateMachineService --> LiveTimingHub
    RaceStateMachineService --> ResultSnapshotService
    RaceStateMachineService --> RoundGeneratorService
    RoundGeneratorService --> ChampionshipSeedingQuery : standings seed the first heats
    RaceStateMachineService --> BumpUpSeedingService
    FinalsLineupService --> AutoFinalsSeedingService
```

## Tables (entity relationship)

For a readable map of every table, split by area, see [Database map](database-map.md). This diagram keeps the per-column notes.

The core of the SQLite schema (`app/src/main/resources/db/migration/sqlite`). Audit tables, tokens and the practice tables are left out.

```mermaid
erDiagram
    tracks ||--o{ events : "hosts"
    events ||--o{ event_classes : ""
    events ||--o{ day_plans : "day planner"
    day_plans ||--o{ day_spans : ""
    day_spans ||--o{ day_class_groups : ""
    day_spans ||--o{ rounds : "rounds made from a plan (nullable)"
    day_class_groups ||--o{ day_group_classes : ""
    event_classes ||--o{ day_group_classes : ""
    day_templates {
        text body "the whole plan as JSON, classes as racing class ids"
    }
    events ||--o{ rounds : ""
    events ||--o{ entries : ""
    events ||--o{ results_outbox : ""
    racing_classes ||--o{ event_classes : ""
    race_format_templates ||--o{ event_classes : "snapshot at assignment"
    scoring_systems ||--o{ race_format_templates : "picked by id in the Points Finals config; values copied on save and on adding a class"
    scoring_systems ||--o{ championships : "applied by copy: fields and points scale, no link kept"
    scoring_systems {
        text kind "RACE or CHAMPIONSHIP"
        bool built_in "locked, clone to change"
        json config "type: CLASSIC, BRCA, PLACE_POINTS"
    }
    racing_classes {
        text colour "#rrggbb picked by the club, null for none"
    }
    championships {
        text split_categories "category tags the standings are also split by, comma separated"
    }
    board_views {
        text slug "address: /boards/view/slug, unique"
        int columns "1 to 3"
        json panels "ordered: type, top, span; no foreign keys, a layout only"
    }
    audio_templates {
        text name "unique ignoring case"
        json settings "a ClubAudioSettings copy without the club's sound files; no foreign keys"
    }
    overlay_themes {
        text name "unique, e.g. BRCA, Club"
        boolean is_default "at most one true (partial unique index): the theme the plain /boards/overlay opens; club-wide"
        json design "the Overlay Designer's choices; opened as /boards/overlay?look=id; a look only; its sponsors are overlay_theme_sponsors"
    }
    overlay_themes ||--o{ overlay_theme_sponsors : "sponsors the theme owns; shown instead of the event's when any; cascade on delete"
    competitors ||--o{ entries : ""
    competitors ||--o{ competitor_transponders : "every number the driver has had; kept as history"
    events ||--o{ event_sponsors : "name and logo for the overlay's sponsor bar"
    competitors ||--o| competitor_media : "optional headshot and driver sponsors; erased on anonymise and merge"
    entries ||--o| entry_photos : "optional car photo"
    entries ||--o| entry_car_colours : "optional car colours (#685); not personal data, so kept on anonymise"
    event_sponsors {
        text logo_url "object storage /storage/..., random name"
        int sort_order "display order"
    }
    overlay_theme_sponsors {
        text logo_url "object storage /storage/..., random name"
        int sort_order "display order"
    }
    competitor_media {
        text headshot_url "object storage"
        text sponsors "up to 5, newline separated"
    }
    entry_photos {
        text car_photo_url "object storage"
    }
    entry_car_colours {
        text colours "1 to 4 #rrggbb, comma separated"
    }
    event_classes ||--o{ entries : ""
    rounds ||--o{ races : ""
    event_classes ||--o{ races : ""
    races ||--o{ race_entries : "dns flag"
    entries ||--o{ race_entries : ""
    races ||--o| result_snapshots : ""
    races ||--o{ marshal_adjustments : ""
    races ||--o{ lap_splits : "split laps"
    races ||--o{ race_eliminations : "Shikabane"
    races ||--o{ race_point_penalties : "Shikabane"
    races ||--o{ penalties : ""
    racing_classes ||--o{ scrutineering_items : "club template"
    event_classes ||--o{ scrutineering_items : "event copy"
    scrutineering_items ||--o{ scrutineering_checks : "pass or fail, never edited"
    entries ||--o{ scrutineering_checks : ""
    rounds ||--o{ scrutineering_picks : "random draw per round"
    scrutineering_items ||--o{ scrutineering_picks : ""
    entries ||--o{ scrutineering_flags : "post-race or recheck"
    races ||--o{ scrutineering_flags : "post-race flag, penalty or dismissal"
    races ||--o{ incident_reports : ""
    entries ||--o{ marshal_adjustments : ""
    championships ||--o{ championship_classes : ""
    championships ||--o{ championship_event_links : ""
    events ||--o{ championship_event_links : ""
    racing_classes ||--o{ championship_classes : ""
    users ||--o{ user_roles : ""
```
