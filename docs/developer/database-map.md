# Database map

A readable map of every table in the SQLite database (72 tables, migrations V1 to V99 in `app/src/main/resources/db/migration/sqlite`). It is split into areas, one diagram each, so none is too big to read. A line between two tables is a real foreign key; the crow's foot end is the "many" side. The older single diagram in [Domain model](domain-model.md#tables-entity-relationship) carries the per-column notes.

Times are UTC microseconds in `BIGINT` columns. Race positions during a live race are never stored; only the final `result_snapshots` row is.

## The big picture

Six tables are the spine. Almost everything else hangs off one of them.

```mermaid
erDiagram
    tracks ||--o{ events : "held at"
    events ||--o{ event_classes : "classes running"
    racing_classes ||--o{ event_classes : "club-wide class"
    events ||--o{ entries : "drivers entered"
    competitors ||--o{ entries : "who"
    event_classes ||--o{ entries : "in which class"
    events ||--o{ rounds : "qualifying, finals"
    rounds ||--o{ races : "heats and finals"
    event_classes ||--o{ races : "for which class"
    races ||--o{ race_entries : "grid"
    entries ||--o{ race_entries : "car in the race"
    races ||--o| result_snapshots : "final result"
```

Read it as: an **event** at a **track** has **event classes** (a club **racing class** plus a snapshot of its race format). **Competitors** (people, kept across events) are entered as **entries** in an event class. The event is run as **rounds**, each made of **races**; a **race entry** puts one entry on one race's grid, and when the race finishes one **result snapshot** keeps the outcome.

## Club set-up, officials and tokens

```mermaid
erDiagram
    tracks ||--o{ decoder_loops : "loops at the track"
    tracks ||--o{ track_lap_thresholds : "lap limits"
    racing_classes ||--o{ track_lap_thresholds : "per class"
    users ||--o{ user_roles : "ADMIN, RACE_DIRECTOR, REFEREE"
    users ||--o{ refresh_tokens : "sign-in sessions"
    users ||--o{ api_tokens : "created_by_user_id, no foreign key"
    race_format_templates }o--o{ scoring_systems : "picked by id inside the config JSON"
    club_profiles
    governing_body_affiliations
    split_decoders
    spoken_abbreviations
    experimental_settings
```

- `club_profiles` is one row: the club's name, decoder host and port, audio settings and so on.
- `racing_classes` and `race_format_templates` are club-wide libraries. An event copies a template into `event_classes.config_snapshot`, so editing a template never changes an existing event.
- `scoring_systems` holds race and championship scoring rules as JSON. The links to them live inside JSON or are copied, so there is no foreign key.
- `split_decoders`, `spoken_abbreviations` and `experimental_settings` are stand-alone settings tables.

## Event, day planner and RaceHub links

```mermaid
erDiagram
    events ||--o{ event_classes : "classes"
    race_format_templates ||--o{ event_classes : "template_id, snapshot taken"
    racing_classes ||--o{ event_classes : ""
    events ||--o{ day_plans : "one per day"
    day_plans ||--o{ day_spans : "practice, qualifying, finals"
    day_spans ||--o{ day_class_groups : "classes sharing rules"
    day_spans ||--o{ day_group_classes : "span_id"
    day_class_groups ||--o{ day_group_classes : ""
    event_classes ||--o{ day_group_classes : ""
    day_spans ||--o{ rounds : "rounds generated from a span"
    events ||--o{ rounds : ""
    events ||--o{ event_sponsors : "overlay sponsor bar"
    events ||--o{ entry_feeds : "entry feed URLs"
    events ||--o{ results_outbox : "results queued for RaceHub"
    events ||--o{ racehub_class_mappings : "per event class mapping"
    event_classes ||--o{ racehub_class_mappings : ""
    racing_classes ||--o{ racehub_class_links : "club-wide, by club class id"
    race_format_templates ||--o{ racehub_format_links : ""
    day_templates ||--o{ racehub_day_template_links : ""
```

- `day_templates` stores a whole plan as JSON (reusable); applying one copies it into `day_plans` and below.
- `rounds.day_span_id` is nullable: rounds can exist without a planner.
- The `racehub_*` tables only matter when the club connects to RaceHub. RCTC works with them empty.

## Competitors and entries

```mermaid
erDiagram
    competitors ||--o{ entries : "one per event and class"
    events ||--o{ entries : ""
    event_classes ||--o{ entries : ""
    competitors ||--o| competitor_media : "headshot, sponsors"
    competitors ||--o{ competitor_audit_log : "changes and merges"
    competitors ||--o{ competitor_transponders : "every number the driver has had"
    entries ||--o| entry_photos : "car photo"
    entries ||--o| entry_car_colours : "up to 4 colours"
    entries ||--o{ entry_audit_log : "transponder swaps, withdrawals"
    users ||--o{ entry_audit_log : "who did it"
    users ||--o{ competitor_audit_log : "who did it"
```

- Racing transponders are columns on `entries` (primary plus secondary, third and fourth), not unique across the system. Races time from these.
- `entry_transponders` (#1177) holds every number an entry races on, one row per number with a `position` (1 is the primary), unique on entry and position and on entry and number. There is no limit. `entries.transponder_number` stays as a copy of position 1 (kept in step by two triggers, so plain SQL inserts for demo data still work); the old secondary, third and fourth columns are gone. `Entry` loads the rows into an ordered list (`JooqRepository.afterLoad`) and `EntryRepository.save` rewrites them. The migration carried every existing number over in order. The `imported_*` columns are unchanged.
- `competitor_transponders` (#1177) is the driver's whole history of numbers: one row per driver and number, unique on the pair, with a label, a source (`ENTRY`, `IMPORT`, `PRACTICE` or `MANUAL`), first and last seen, and `active` (false means no longer in use, kept as history). It fills itself when an entry or a practice naming is saved (`EntryRepository.save`, `PracticeDriverRepository.save`), is merged on a competitor merge, and is edited by hand on the competitor. A number can belong to several drivers (a hire transponder). Only practice matching and suggestions read it; timing never does. The migration backfilled it from every entry and practice naming.
- `competitors.external_id` is the RaceHub driver id and `entries.external_entry_id` the RaceHub entry id. Neither is a foreign key, they are just values to match on import.
- Competitors have no login. `users` is officials only.

## Races, results and penalties

```mermaid
erDiagram
    rounds ||--o{ races : ""
    event_classes ||--o{ races : ""
    races ||--o{ race_entries : "grid place, car number, dns"
    entries ||--o{ race_entries : ""
    races ||--o| result_snapshots : "positions JSON, written at FINISHED"
    races ||--o{ marshal_adjustments : "lap +1 or -1"
    races ||--o{ lap_splits : "split laps"
    races ||--o{ lap_sectors : "sector times (split decoders)"
    races ||--o{ penalties : "referee time and lap penalties"
    races ||--o{ race_point_penalties : "points penalties"
    races ||--o{ race_eliminations : "elimination formats"
    races ||--o{ incident_reports : ""
    races ||--o{ unknown_transponder_link : "transponder linked to an entry"
    users ||--o{ unknown_transponder_link : "linked_by_user_id"
    races ||--o{ marshal_absences : "marshal did not turn up"
    events ||--o{ marshal_absences : ""
    marshal_absences ||--o{ marshal_penalties : ""
    events ||--o{ marshal_penalties : ""
    entries ||--o{ marshal_adjustments : ""
    entries ||--o{ lap_splits : ""
    entries ||--o{ penalties : ""
    entries ||--o{ race_point_penalties : ""
    entries ||--o{ race_eliminations : ""
    entries ||--o{ incident_reports : ""
    entries ||--o{ unknown_transponder_link : ""
    entries ||--o{ marshal_absences : "the entry whose marshal duty it was"
    entries ||--o{ marshal_penalties : ""
```

- Individual laps are not stored: laps are counted in memory during the race and kept as JSON (`lap_history_json`, `positions_json`) in the one `result_snapshots` row at the end.
- `lap_sectors.entry_id` has no foreign key.

## Scrutineering

```mermaid
erDiagram
    racing_classes ||--o{ scrutineering_items : "club checklist"
    event_classes ||--o{ scrutineering_items : "copy for the event"
    scrutineering_items ||--o{ scrutineering_checks : "pass or fail, never edited"
    entries ||--o{ scrutineering_checks : ""
    races ||--o{ scrutineering_checks : "post-race checks"
    users ||--o{ scrutineering_checks : "checked_by"
    rounds ||--o{ scrutineering_draws : "random draw per round"
    scrutineering_items ||--o{ scrutineering_draws : ""
    rounds ||--o{ scrutineering_picks : "who is picked"
    scrutineering_items ||--o{ scrutineering_picks : ""
    entries ||--o{ scrutineering_picks : ""
    events ||--o{ scrutineering_flags : "failed post-race check"
    entries ||--o{ scrutineering_flags : ""
    races ||--o{ scrutineering_flags : ""
    users ||--o{ scrutineering_flags : "raised_by, resolved_by"
```

## Championships

```mermaid
erDiagram
    championships ||--o{ championship_classes : "classes that score"
    racing_classes ||--o{ championship_classes : ""
    championships ||--o{ championship_event_links : "events counted"
    events ||--o{ championship_event_links : ""
    championships ||--o{ championship_points_scale : "points per position"
    championships ||--o{ championship_exclusions : "driver left out of an event"
    competitors ||--o{ championship_exclusions : "driver_id"
    events ||--o{ championship_exclusions : ""
    users ||--o{ championship_exclusions : "created_by"
```

Standings are never stored. They are worked out on demand from `result_snapshots` of the linked events.

## Open practice

```mermaid
erDiagram
    events ||--o{ practice_sessions : "optional link"
    day_spans ||--o{ practice_sessions : "optional link"
    users ||--o{ practice_sessions : "created_by_user_id"
    practice_sessions ||--o{ practice_laps : "every lap, grouped into runs"
    users ||--o{ practice_laps : "user_id"
    practice_sessions ||--o{ practice_drivers : "transponder to driver"
    competitors ||--o{ practice_drivers : ""
```

Practice is outside any heat, so it has its own laps table keyed by transponder number.

## Audit and logs

```mermaid
erDiagram
    users ||--o{ audit_log : "actor_user_id"
    users ||--o{ official_audit_log : "actor_user_id, official_user_id"
    entries ||--o{ entry_audit_log : ""
    competitors ||--o{ competitor_audit_log : ""
```

`audit_log` has `entity_id`, `event_id` and `race_id` as plain values (no foreign keys), so a row survives its subject being deleted. Nightly retention clears expired tokens and, if the club sets a limit, old audit rows; never race history.

## Screens, overlay and boards

```mermaid
erDiagram
    overlay_themes ||--o{ overlay_theme_sponsors : "theme-owned sponsors"
    display_playlists ||--o{ display_screens : "playlist_id, no foreign key"
    board_views
    audio_templates
    display_message_settings
```

These are presentation settings. `board_views`, `audio_templates` and `display_message_settings` hold JSON layouts and link to nothing.

## Links that are not foreign keys

Worth knowing, because the database will not enforce or cascade them:

| Column | Points at | Why no foreign key |
|--------|-----------|--------------------|
| `competitors.external_id`, `entries.external_entry_id`, `entries.racehub_club_class_id` | RaceHub's ids | Another system's ids, matched on import |
| `events.racehub_event_id`, `racehub_class_mappings.racehub_event_class_id` | RaceHub's ids | Same |
| `lap_sectors.entry_id` | `entries.id` | High-volume rows written during a race |
| `marshal_adjustments.acting_user_id`, `lap_splits.acting_user_id`, `api_tokens.created_by_user_id` | `users.id` | Kept with a name beside it so history survives a user going |
| `audit_log.entity_id`, `event_id`, `race_id` | any | Audit rows must outlive what they describe |
| `display_screens.playlist_id` | `display_playlists.id` | Screens manage their own assignment |
| JSON inside `race_format_templates.config`, `day_templates.body`, `result_snapshots.*_json` | scoring systems, racing classes, entries | Documents copied at a point in time |

## Where each table lives in the code

Write side: an entity and a `@Repository` extending `persistence/JooqRepository` in the domain module. Read side: jOOQ query classes in the query module. The jOOQ classes for every table are generated from these migrations into `app/src/generated/jooq` (`tables/`), so that folder is the quickest way to see a table's exact columns.

## Keeping this true

Change the matching diagram in the same pull request as a migration that adds a table or a foreign key (see [Developer docs](README.md#keeping-them-true)).
