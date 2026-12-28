# API Reference

Base URL: `http://localhost:8080/api/v1`

All protected endpoints require `Authorization: Bearer <access_token>`.

## OpenAPI description

The API describes itself as OpenAPI 3, generated from the controllers and DTOs, so it cannot drift from the code:

| Document | Address | Who may fetch it |
|---|---|---|
| Public | `GET /api/v1/openapi/public` | Anyone on the network. Lists only the anonymous read endpoints (events, results, championships, boards, about). |
| Official | `GET /api/v1/openapi/official` | A signed-in official. Lists every other `/api/v1` endpoint. |
| Ext | `GET /api/v1/openapi/ext` | Anyone on the network (the document only; calling the endpoints needs a token). Lists `/api/ext/v1`, the token API below. |

The public and ext documents are also committed as [`docs/openapi/public.json`](openapi/public.json) and [`docs/openapi/ext.json`](openapi/ext.json), and a test fails when a
public or ext endpoint or DTO changes without them, so a change to the contract shows up in review. After a deliberate change,
regenerate them with `./gradlew :app:test --tests '*OpenApiContractIT' -Dopenapi.update=true -x generateJooq` and
commit the files, then regenerate the clients (see [`clients/README.md`](../clients/README.md)). Operation ids are `<controller><Method>` (for example `publicResultsGet`) and are what a generated client
names its methods from. The rest of this page is the hand-written guide with examples; the OpenAPI document is the
reference for field names and types. No RaceHub connection is needed for any of it.

## Clients

A TypeScript client and a Java client, both generated from the two OpenAPI documents, are in [`clients/`](../clients/README.md)
in the source. They are not published anywhere yet.

## Live updates (STOMP)

The live topics, who may subscribe to each and what they carry are in [stomp-contract.md](stomp-contract.md); a test keeps that page in step with the code.

## API tokens and `/api/ext/v1`

For tools that need more than the public data API, an admin makes an API token (see `docs/plans/api-tokens/README.md`
for the plan). A token has a name, one or more scopes (`READ`, `SCREEN_MESSAGE`,
`AUDIO_ANNOUNCE`) and an optional expiry. It is shown once, when it is made; the app keeps only a hash, so a lost token
is replaced, not recovered. Tokens are made, listed and revoked at `/api/v1/admin/api-tokens` (admin only) and every
change is in the audit log, without the token.

A tool sends it as `Authorization: Bearer rct_...` to `/api/ext/v1`, and nowhere else: on any other address the token
means nothing, and an official's sign-in means nothing on `/api/ext/v1`. `GET /api/ext/v1/whoami` says which token a
request carries and what it may do. The two actions are described below.

**`READ` scope.** A token with `READ` may call the data of the public API under `/api/ext/v1` instead: `events`,
`events/{id}`, `events/{id}/races`, `events/{id}/qualifying`, `races/{id}`, `races/{id}/results`, `races/{id}/live`,
`events/{id}/entries`, `championships/{id}` and `championships/{id}/standings`, with the same answers and the same rules (a draft meeting is
404, names are the public form). A token without `READ` gets 403. It is described by `GET /api/v1/openapi/ext`, pinned
to [`docs/openapi/ext.json`](openapi/ext.json) by a test (rerun with `-Dopenapi.update=true` after a deliberate change).
A `READ` token's `events/{id}/entries` also lists every transponder number (see [Who is in each race](#who-is-in-each-race)).
A token may make 120 requests a minute (`rctiming.public-api.token-requests-per-minute`, `0` for no limit); beyond that
the answer is 429 with `Retry-After` in seconds. Every answer carries `X-RateLimit-Limit` and `X-RateLimit-Remaining`.
A tool that wants live data should subscribe to the STOMP topics rather than poll.

**`SCREEN_MESSAGE` scope.** `GET /api/ext/v1/screens` lists the display screens (id and name only). `POST
/api/ext/v1/screens/message` (`screenIds`, `title`, `text`, optional `style`, `level`, `seconds`) puts a full-screen
message on the screens named, and `.../message/clear` takes it down; `.../banner` (`screenIds`, `text`, optional `level`,
`seconds`) and `.../banner/clear` do the same for the strip along the bottom. They use the same service as race control's
screens page, so a screen that is off or too old answers per screen (`ok: false` with the reason) while the call is 200.
A tool cannot change playlists, settings or a screen's address.

**`AUDIO_ANNOUNCE` scope.** `POST /api/ext/v1/announcements` with `raceId` and `text` (1 to 200 characters) has that
race's announcer say the words, on the club's race-call outputs. It answers 202 with the id of the call; 404 for an
unknown race and 400 for empty or long text. It is the same message the server's own calls use, so it plays only where
an announcer page for that race is open, and it is spoken by the browser's voice, with no pre-made clip.

Every action is recorded in the audit log as `system:api-token:<name> (<prefix>)`. Actions have a tighter limit on top
of the one above: 10 a minute per token (`rctiming.public-api.token-actions-per-minute`, `0` for no extra limit); `X-RateLimit-Actions-Remaining` says how many are left. The limits are fixed one-minute windows, so a burst can straddle a minute boundary. A request to screens names at most 20 screens.

The same switch as the public data API controls it: while `rctiming.public-api.enabled` is off, every address under
`/api/ext/v1` answers 404, even with a valid token. Admins can still make and revoke tokens while it is off.

## Who is in each race

`GET /api/v1/public/events/{eventId}/entries`, and the same under `/api/ext/v1` for a `READ` token, answers in one call who is in every race of a meeting that has not finished, in run order. It is for small displays, such as a stand-side screen that tells a racer when they race next, which poll about once a minute. It adds nothing to the boards, the live feed or the practice page.

```json
{
  "races": [
    { "raceId": 501, "entriesFinal": true,
      "entries": [
        { "entryId": 101, "driverName": "Ann Racer", "carNumber": "4", "transponders": ["1234567", "7654321"] }
      ] }
  ]
}
```

- `raceId` is the id used by `events/{id}/races`. Finished races (and abandoned ones) are left out; a race on track or called to the grid is listed.
- `entries` are in grid order, unseeded last. A withdrawn entry is left out. Each entry carries `gridSlot`, its place in the call order of a stagger start counting from 0 (car `n` is called at `n` times the stagger gap); a withdrawn entry is not listed but keeps its slot, so `gridSlot` can be higher than the entry's place in the list. A driver in two classes has one entry, with its own `entryId`, in each class's races.
- `entriesFinal` is `false` while places are still to be filled: a final that takes bump-ups from the final below, until that final has finished (the zombie round for the top final). The list then holds only the drivers placed so far. `carNumber` is null when none is set.
- `driverName` is the public form, as on the boards: full, initials or a stand-in such as `Driver 4`, as the club has set for that driver.
- `limit` (optional, 1 or more) lists only the first races to run; 400 below 1.
- A draft meeting is 404, and while the API switch is off every address is 404, as elsewhere.

**Transponder numbers.** `transponders` holds every number on the entry (primary, secondary, third and fourth, blanks and repeats dropped) as the entry stands now, so a swap made on the day shows at once.

| Caller | `transponders` |
|---|---|
| `READ` token on `/api/ext/v1` | Always listed, for every entry, whatever the name setting says. An admin made the token on purpose. |
| Anonymous, `rctiming.public-api.anonymous-transponders` off (the default) | The field is absent. |
| Anonymous, setting on | Listed, except for a driver whose public name is restricted (initials or hidden): that entry has no `transponders` field, and a number held by such an entry is also left off any other entry in the answer. |

Why the anonymous restriction: a transponder number follows a person from event to event and can be matched to their name where it is known, so listing it beside initials or "Driver 4" would undo the club's choice for that driver. The setting is read at start-up (`application.properties`, or `RCTIMING_PUBLICAPI_ANONYMOUSTRANSPONDERS=true` in Docker). The live feed, the boards and the practice page are not affected and still never carry numbers; see [data-protection.md](data-protection.md#transponder-numbers-on-the-public-data-api).

**Size.** An entry with two seven-digit numbers is about 105 bytes of compact JSON (about 68 without `transponders`); each race adds about 40 for its wrapper. A 200-driver meeting where each driver races one class in three qualifying heats and a final lists each driver in about four races, so the answer at the start of the day is about 800 entries: roughly 85 KB with two numbers each and 55 KB without. It shrinks as races finish. A small client that cannot hold that should pass `limit`: `limit=10` is about 10 races of 10 cars, around 11 KB.

## Public data API

For outside tools, club websites and the small client: read-only, no sign-in, under `/api/v1/public`. It is the stable
surface. The spectator boards under `/api/v1/boards` follow their screens and may change shape; these endpoints change
only with a new API version. Names are shown as the club has set them for the public (full, initials or a stand-in), the
same as on the boards. A meeting that is still a draft does not exist to this API: every address for it answers 404.
Everything is described, with its fields, in the public OpenAPI document.

It is **off by default**. Switch it on with `rctiming.public-api.enabled=true` in `application.properties` in the data folder (in Docker, `RCTIMING_PUBLICAPI_ENABLED=true`) and restart; while it is off every address under `/api/v1/public` answers 404. The spectator boards and the older public endpoints do not depend on it.

Notes for clients:

- Only the older spectator addresses (`/api/v1/boards`, `/api/v1/results`) are unfiltered by meeting status; this API is the one that hides drafts. A championship's standings count every finished race, so a meeting moved back to draft after racing still counts there.
- `/races/{raceId}/live` answers an empty list, not 404, for a race that is not live (including a finished one); read its result instead.
- Only `GET` is open. There is no CORS configuration, so a web page on another origin cannot call it from the browser; call it from a server or script on the venue network.
- Result rows carry the entry and competitor ids the boards already carry; a driver whose name is restricted can still be followed across meetings by that id.

| Address | What it returns |
|---|---|
| `GET /api/v1/public/events` | Every meeting that is not a draft, newest first: id, name, date, status, and the championship it counts towards. Finished meetings stay listed, so results can be read after the day. |
| `GET /api/v1/public/events/{eventId}` | One meeting. |
| `GET /api/v1/public/events/{eventId}/races` | Its races in run order, with status (`PENDING`, `GRID`, `RUNNING`, `STOPPED`, `FINISHED`), class, round and heat. |
| `GET /api/v1/public/events/{eventId}/qualifying` | The overall qualifying order of each class. |
| `GET /api/v1/public/races/{raceId}` | One race with its status. |
| `GET /api/v1/public/races/{raceId}/results` | A finished race's result: positions, and the lap history (every lap of every car with its time and the car's place at the end of it). 404 until the race has a result. |
| `GET /api/v1/public/races/{raceId}/live` | The live table of a race on track, one row per car; empty when the race is not live. A row's `handLap` is true while the car's latest lap was counted by hand or timed from a hand tap. For updates as they happen, subscribe to the race's STOMP topics. |
| `GET /api/v1/public/championships/{championshipId}` | A championship's name and the classes it scores. |
| `GET /api/v1/public/championships/{championshipId}/standings` | Its standings, ranked. |

---

## Auth

### Login

```http
POST /auth/login
Content-Type: application/json

{
  "email": "david@example.com",
  "password": "supersecret123"
}
```

**200 OK**
```json
{
  "accessToken": "eyJ...",
  "id": "1",
  "email": "david@example.com",
  "firstName": "David",
  "lastName": "Anderson",
  "roles": ["ADMIN", "RACE_DIRECTOR"]
}
```

Sets `refresh_token` HttpOnly cookie (7-day TTL, path `/api/v1/auth/refresh`).  
**401 Unauthorized** — invalid credentials (no detail returned, by design).  
**403 Forbidden** — the account holds no official role (`ADMIN`, `RACE_DIRECTOR`, `REFEREE`), or it has been disabled; a disabled account's problem detail carries `"reason": "disabled"`. Only officials sign in; there is no self-registration or emailed password reset. An admin sets passwords on the Officials page, and a locked-out club uses `RCTimingControl reset-admin-password` (see [installing.md](installing.md#locked-out)).

---

### Refresh access token

Requires the `refresh_token` cookie (sent automatically by the browser).

```http
POST /auth/refresh
```

**200 OK** — new access token + rotated refresh cookie.  
**401 Unauthorized** — cookie missing, expired, or revoked, or the account has been disabled.

### Sign out

Uses the same cookie, and the same path, as refresh: the browser sends the cookie only to `/auth/refresh`.

```http
DELETE /auth/refresh
```

**204 No Content** — always, whether or not the cookie was valid. Revokes the refresh token the cookie holds and every token it was rotated into (they share a family), and expires the cookie, so this browser cannot sign back in, even if a refresh was in flight. Other browsers the same official is signed in on are not affected, and the access token already issued works until it expires (15 minutes).

---

## Admin — Club

All admin endpoints require a staff role: `ADMIN`, `RACE_DIRECTOR`, or `REFEREE`.

Reading is open to every official. **Changing** club config, tracks, racing classes, race formats, event classes, events and championships (every `POST`, `PUT`, `PATCH` and `DELETE` on those) needs `ADMIN`, and answers **403** to a race director or referee. A championship's (or one of its classes') best-X-from-Y rule must give both numbers or neither, and X may not exceed Y, or the call answers **400**. Championship **exclusions** are the exception: any official may add or remove one, because a referee records a disqualification. That flow is to be revisited after user testing. The one exception is `POST /admin/events/{id}/transition` (publish, open, close entries, start, complete; an event linked to RaceHub may also go from `DRAFT` straight to `IN_PROGRESS`, and `GET /admin/events/{id}` lists the moves allowed as `allowedTransitions`), which a `RACE_DIRECTOR` may also call, as may generating rounds and seeding finals.

### Get club profile

```http
GET /admin/club/profile
Authorization: Bearer <token>
```

```json
{
  "id": 1,
  "name": "Southside RC Club",
  "email": "info@southsiderc.com",
  "phone": "07700 900000",
  "websiteUrl": "https://southsiderc.com",
  "latitude": 51.5,
  "longitude": -0.1,
  "timezone": "Europe/London"
}
```

---

### Create / update club profile

```http
PUT /admin/club/profile
Authorization: Bearer <token>
Content-Type: application/json

{
  "name": "Southside RC Club",
  "email": "info@southsiderc.com",
  "phone": "07700 900000",
  "websiteUrl": "https://southsiderc.com",
  "latitude": 51.5074,
  "longitude": -0.1278,
  "timezone": "Europe/London"
}
```

Upserts the singleton club profile row. `timezone` must be a valid IANA timezone ID.

---

### Governing body affiliations

```http
GET    /admin/club/affiliations
POST   /admin/club/affiliations          # 201
PUT    /admin/club/affiliations/{id}
DELETE /admin/club/affiliations/{id}     # 204
```

Request body:
```json
{
  "code": "BRCA",
  "displayName": "British Radio Car Association",
  "membershipRequired": true
}
```

`membershipRequired` is stored but not checked when entries are added: entries come from the RaceHub import or are walk-ins added on the day.

---

## Admin — Tracks

### List / get tracks

```http
GET /admin/tracks
GET /admin/tracks/{id}
```

Response includes nested `decoderLoops` and `lapThresholds` arrays.

---

### Create track

```http
POST /admin/tracks
Authorization: Bearer <token>
Content-Type: application/json

{
  "name": "Main Circuit",
  "venueNotes": "Carpet surface, 90m",
  "trackLength": 90.0,
  "startLineToLoopSeconds": 1.5
}
```

`startLineToLoopSeconds` is optional, 0 to 60 (**400** outside that), and is how long a car takes from its start line to
the timing loop (#1038). A create without it saves 0; an update without it keeps the track's current value. The track
answers with `startLineToLoopSeconds`. A format's `jumpStartRule` (`LOSE_EARLY_LAP`, `KEEP_SLOT_WINDOW` or
`COUNT_AND_PENALISE`; absent reads as `LOSE_EARLY_LAP`) sits beside its stagger interval in the format JSON.

---

### Decoder loops

```http
POST   /admin/tracks/{trackId}/loops
PUT    /admin/tracks/loops/{loopId}
DELETE /admin/tracks/loops/{loopId}     # 204
```

Request body:
```json
{
  "loopId": "LOOP_01",
  "displayName": "Start/Finish",
  "loopType": "FINISH_LINE",
  "isScoringLoop": true
}
```

`loopType` values: `FINISH_LINE`, `CHICANE`, `OTHER`

---

### Lap thresholds

```http
POST   /admin/tracks/{trackId}/thresholds
DELETE /admin/tracks/thresholds/{thresholdId}     # 204
```

Request body:
```json
{
  "racingClassId": null,
  "minLapMs": 15000,
  "maxLastLapMs": 90000
}
```

`racingClassId: null` = track-wide default. Set to a class ID to override for a specific class.

---

## Admin — Event Classes

```http
DELETE /admin/events/{eventId}/classes/{classId}?withdrawEntries=false    # 204
```

Takes a class out of an event; `ADMIN`; audited as `EVENT_CLASS_REMOVED`. Answers **409** if races have been generated for the class (delete the run order first), or if it has active entries and `withdrawEntries` is not `true`. With `withdrawEntries=true` those entries are withdrawn first (kept, never deleted). 404 for an unknown class, 400 if it belongs to another event.

```
PUT /admin/events/{eventId}/classes/{classId}/format    # body {"templateId": 3}, 200
```

Gives the class another race format: a fresh snapshot of the template, with any override cleared; `ADMIN`; audited as `EVENT_CLASS_FORMAT_CHANGED`. Answers **409** if races have been generated for the class (delete the run order first), 404 for an unknown class or template, 400 if the class belongs to another event.

---

## Admin — Racing Classes

```http
GET    /admin/classes
GET    /admin/classes/{id}
POST   /admin/classes          # 201
PUT    /admin/classes/{id}
DELETE /admin/classes/{id}     # 204
```

`GET /admin/classes` also gives each class `lastTemplateId`, the format template it was last entered with (null when it never was). The import screen uses it to offer "the format it last used" only for a class that has one.

Request body:
```json
{
  "name": "1:10 Electric Touring Car",
  "description": "17.5T blinky spec",
  "colour": "#2563eb"
}
```

---

## Admin — Race Formats

### CRUD

```http
GET    /admin/formats
GET    /admin/formats/{id}
POST   /admin/formats          # 201
PUT    /admin/formats/{id}
DELETE /admin/formats/{id}     # 204
```

The server checks a format's numbers on every save from a client (create, update, an event class's overrides and the day plan's class formats) and answers **400** with the setting and its range when one is out of range: race, heat and final lengths 1 to 1440 minutes (a Shikabane heat may have 0 minutes when it ends after laps), stagger interval 0 to 600 seconds, Bump Up grid size 1 to 64 and bump places 0 to the grid size, Shikabane mains 0 to 26 with a main grid size of 1 to 64, plus the finals and legs limits. Formats already saved still load.

The `config` field is type-discriminated by `type`. Three format types are supported:

**Timed race** (`TIMED`):
```json
{
  "name": "5-Minute Qualifier",
  "config": {
    "type": "TIMED",
    "durationSeconds": 300,
    "warmupSeconds": 30,
    "startType": "Le_MANS",
    "qualifyingType": "BEST_LAP"
  }
}
```

**Bump-up** (`BUMP_UP`):
```json
{
  "name": "Bump-Up Final",
  "config": {
    "type": "BUMP_UP",
    "durationSeconds": 300,
    "warmupSeconds": 0,
    "startType": "ROLLING",
    "qualifyingType": "BEST_LAP",
    "bumpsPerFinal": 2
  }
}
```

**Points finals** (`POINTS_FINALS`):
```json
{
  "name": "Points Finals",
  "config": {
    "type": "POINTS_FINALS",
    "durationSeconds": 300,
    "warmupSeconds": 0,
    "startType": "ROLLING",
    "qualifyingType": "BEST_LAP",
    "numberOfFinals": 3,
    "pointsTable": [10, 8, 6, 5, 4, 3, 2, 1]
  }
}
```

---

### Defaults for a new format

```http
GET /admin/formats/defaults
```

Any official. Returns one config for each format type (`TIMED`, `POINTS_FINALS`, `BUMP_UP`, `SHIKABANE`) with the settings a new format of that type starts with. Each can be saved as it stands; the admin forms and the setup wizard start from these.

Two more reads give a client the numbers other forms start from (any official):

```http
GET /admin/day-plan-defaults
GET /admin/events/{id}/round-defaults
```

`day-plan-defaults` answers `{ gapSeconds, spans: [{ type, windowMinutes }] }`, what a new day-planner span starts with. `round-defaults` answers the numbers to start the round generator from, in the shape of the `generate-rounds` body: `practiceRoundsCount`, `qualifyingRoundsCount` (the most qualifying heats any class's format asks for, else 3), `maxCarsPerHeat`, `minCarsPerHeat` and, for each class, `finalsCount` and `staggerIntervalSeconds` from its format. 404 for an unknown event. They are suggestions: generating checks what it is given.

### Export format config

```http
GET /admin/formats/{id}/export
Authorization: Bearer <token>
Accept: application/json          # or: application/yaml
```

Returns the config as JSON or YAML depending on the `Accept` header.

---

### Import format config

```http
POST /admin/formats/import?name=My+Template
Authorization: Bearer <token>
Content-Type: application/json    # or: application/yaml

{
  "type": "TIMED",
  "durationSeconds": 300,
  "warmupSeconds": 30,
  "startType": "LE_MANS",
  "qualifyingType": "BEST_LAP"
}
```

YAML example:
```http
POST /admin/formats/import?name=Imported+Qualifier
Authorization: Bearer <token>
Content-Type: application/yaml

type: TIMED
durationSeconds: 300
warmupSeconds: 30
startType: LE_MANS
qualifyingType: BEST_LAP
```

**201 Created** — returns the full `RaceFormatTemplateDto`.

---

---

## Events — Public schedule

No authentication required.

```http
GET /events
```

Returns the published events (published, open, entries closed or in progress), soonest first: each one's `id`, `name`, `eventDate`, its finished races in run order (`finishedRaces`: each one's `id`, `roundLabel` such as "Qualifying 2" or "B Final", `className`, `heatNumber` and `isFinal`) and the championship it counts towards (`championshipId`, or null). Entry windows belong to RaceHub, so the schedule does not show them.

---

## Admin — RaceHub import

Entries come from RaceHub's Entry Export v1 JSON. RaceHub owns booking, racer identity and payment; the export carries only what timing needs, with no contact, date of birth, guardian or payment data.

### Import an export

```http
POST /admin/events/{eventId}/racehub-import?dryRun=true
Authorization: Bearer <token>
Content-Type: application/json

{ "schema_version": 1, "event": { ... }, "revision": 12, "entries": [ ... ] }
```

Requires `ADMIN`. With `dryRun=true` it returns the preview and saves nothing. Each entry is matched by its RaceHub `entry_id` and applied only if its `entry_version` is higher than the one already imported, so a replay is safe. A withdrawn entry is marked `WITHDRAWN`, never deleted, and keeps its race history. Each entry's driver becomes a competitor, matched by RaceHub driver ID.

**200 OK** (or **422** for a real import blocked by classes with no club link or invalid rows, with nothing saved):
```json
{
  "dryRun": true, "blocked": false, "applied": false,
  "racehubEventName": "Winter Series Round 4", "revision": 12,
  "summary": { "created": 18, "updated": 2, "withdrawn": 1, "unchanged": 0, "stale": 0, "skipped": 0 },
  "unmappedClasses": [], "errors": [], "warnings": [],
  "rows": [ { "entryId": "…", "entryVersion": 3, "driverDisplayName": "Sam Speed", "action": "CREATE", "eventClassId": 11, "rctcEntryId": null } ]
}
```

`action` is `CREATE`, `UPDATE`, `WITHDRAW`, `UNCHANGED` (a replay), `STALE` (an older version) or `SKIP` (withdrawn and never imported).

A transponder swapped on the day survives a re-import (#50). When an update carries a different number for a slot swapped on the day, the swapped number is kept, a warning names both numbers, and the file's number is stored on the entry as `importedTransponderNumber` (or `importedSecondaryTransponderNumber`). The entry list shows it. Nothing is blocked, and swapping to the file's number clears it.

### The file format, for any booking system

The whole RaceHub API contract is also published as OpenAPI 3.1 in [racehub-api/openapi.yaml](racehub-api/openapi.yaml); the end-to-end guide is [racehub-import.md](racehub-import.md).

Entry Export v1 is the format any booking system can produce to send its entries to RCTC, not only RaceHub. Its JSON Schema (draft 2020-12) is `app/src/main/resources/racehub/entry-export-v1.schema.json`, and a test checks every import test file against it.

| Field | Meaning |
|-------|---------|
| `schema_version` | Always `1` |
| `source` | Optional. The system the ids come from: up to 30 capital letters, digits or underscores, starting with a letter. Defaults to `RACEHUB`. `CSV` is taken by the RC-Timing CSV import. |
| `event` | `id` (required), and optionally `external_reference`, `name`, `event_local_date` (YYYY-MM-DD), `timezone`, and `race_format_id` / `race_format_name` (the race format the organiser chose for the whole meeting; null or absent when none, see [racehub-expectations.md](racehub-expectations.md)) |
| `revision` | A number that goes up each time the system exports this event |
| `generated_at` | Optional ISO-8601 time the file was made |
| `entries` | One object per entry, below |

Each entry needs `entry_id`, `entry_version` (goes up each time the entry changes), `entry_status` (`CONFIRMED` or `WITHDRAWN`), `driver_profile_id` (the system's id for the driver) and `club_class_id` (the club-level id of the class, stable across meetings: RCTC links it to one of its racing classes once, and never matches a class by name; `event_class_id` is no longer read). The rest are optional: `race_day_status` (`NOT_ARRIVED` or `ARRIVED`), `rc_class_name`, `class_name`, `driver_display_name`, `brca_number`, `brca_source`, `home_club`, `age_category`, `grade`, `primary_transponder`, `secondary_transponder`, `club_car_requested` and `club_car_name`, and, from #699, `headshot_url`, `car_photo_url` (both `https` addresses) and `car_colours` (up to four `#rrggbb`); see [what RCTC expects from RaceHub](racehub-expectations.md). Any other field is ignored, so contact, date of birth or payment data sent by mistake is never stored.

Entries, drivers and class links are kept per `source`, so another system's ids never meet RaceHub's: a file with `"source": "OTHER"` and the same ids as a RaceHub file makes its own entries and competitors. Only a RaceHub file links the event to a RaceHub event, so results go back to RaceHub only for RaceHub entries. In Results Export v1, an entry from any other source is sent like a walk-in, by its RCTC ids.

### Pictures named by an import (#699)

A real RaceHub, feed or CSV import answers with `photoLinks`: `[ { "kind": "HEADSHOT", "competitorId": 7, "entryId": null, "url": "https://…" }, { "kind": "CAR_PHOTO", "competitorId": null, "entryId": 9, "url": "https://…" } ]` for the rows it created, updated or found unchanged. It is empty for a dry run and a blocked import. The import saves car colours itself but never fetches a picture inside its transaction. An unusable address or colour list is a warning in the preview, never an error.

```http
POST /admin/events/{eventId}/photo-import
Content-Type: application/json

{ "links": [ { "kind": "HEADSHOT", "competitorId": 7, "url": "https://…" } ], "replaceExisting": false }
```

Requires `ADMIN`; at most 1000 links (400 above that), 404 for an unknown event. It answers **200** with `{ "stored": 1, "skipped": 0, "failed": 0, "items": [ { "kind", "competitorId", "entryId", "status": "STORED", "message": null, "storedUrl": "/storage/photos/….png" } ] }`, one item per link in order, so one bad address never stops the rest. Each link is fetched by the server (`https` only, public hosts only, no redirects, 20 seconds, PNG or JPEG by content up to 2 MB and 25 million pixels) and stored as an upload is. A link is `SKIPPED` when the driver's name is not shown in full or a picture is already held and `replaceExisting` is false, and `FAILED` when the target is not in the event, the address is unusable or the fetch or image check fails (`message` is fixed text saying why; the address is not echoed). Each stored picture writes an audit row (`DRIVER_HEADSHOT_IMPORTED` or `ENTRY_CAR_PHOTO_IMPORTED`) naming the competitor or entry by id.

### Per-meeting class mappings (RC-Timing CSV import only)

```http
GET /admin/events/{eventId}/racehub-class-mappings
PUT /admin/events/{eventId}/racehub-class-mappings

[ { "racehubEventClassId": "CSV:2wd buggy", "eventClassId": 11 } ]
```

Requires `ADMIN`. The RC-Timing CSV import places a class by this event's mapping, keyed `CSV:` and the file's class name in lower case (or `CSV:#` and a Class Number), then by racing class name ignoring case. `PUT` replaces the event's mappings. The RaceHub import and the entry feed do not use them: they resolve classes through the club-wide links below. (The field is still called `racehubEventClassId` for compatibility; it holds the CSV key.)

### Making the event for a file

```http
POST /admin/racehub/meeting
```

The body is an Entry Export. Requires `ADMIN`. Answers `{ "eventId": 12, "name": "Club Round 3", "created": true }`. A RaceHub file is matched to an event by the file's RaceHub event id and linked to it (the same match the Find RaceHub events picker uses); when none exists, a DRAFT event is created from the file's `event.name` and `event.event_local_date`. A file from another booking system makes an event that is not linked to RaceHub. Nothing is imported: the Events page then opens the event with the file ready to preview. 400 for a file that is not schema version 1, has no `event`, or gives no usable date. Audited.

### The club's RaceHub race formats

`GET /admin/racehub/formats` asks RaceHub for the club's race formats (`GET /api/rctc/v1/formats`, same key and address rule as the class list) and answers `{ "formats": [ { "id", "name", "active", "linkedTemplateId" } ], "error": null }`. As with classes, an unreachable RaceHub is **200** with `error` set. `PUT /admin/racehub/format-links` with `{ "formatId", "templateId" }` links a RaceHub format to one of RCTC's format templates for the whole club; a null `templateId` removes the link. 404 for an unknown template; audited as `RACEHUB_FORMAT_LINKED` / `RACEHUB_FORMAT_UNLINKED`. Requires `ADMIN`. An import preview carries `raceFormat: { id, name, linkedTemplateId }` (null when the file names no format) so the held-classes panel can default each class it adds to that template. A format with no link, or a file with no format, changes nothing.

A format can also link to a **day template** (#871), which the import offers as the event's plan. `GET /admin/racehub/day-template-links` answers `{ "<format id>": <day template id> }` and asks RaceHub for nothing. `PUT /admin/racehub/day-template-links` with `{ "formatId", "dayTemplateId" }` links a format to a day template for the whole club (null removes the link; 404 for an unknown template; audited as `RACEHUB_DAY_TEMPLATE_LINKED` / `RACEHUB_DAY_TEMPLATE_UNLINKED`; `ADMIN`). The import preview's `raceFormat` also carries `linkedDayTemplateId`. This changes no RaceHub-facing API.

### The club's RaceHub classes

```http
GET  /admin/racehub/classes
POST /admin/racehub/class-links
GET  /admin/racehub/formats
PUT  /admin/racehub/format-links

[ { "clubClassId": "12", "racingClassId": 7 },
  { "clubClassId": "13", "createName": "2WD Stock" } ]
```

Requires `ADMIN`. `GET` asks RaceHub for the club's classes (`GET /api/rctc/v1/classes`, with the club's key, at the events address under RaceHub's address with `events` swapped for `classes`) and answers `{ "classes": [ { "id", "name", "rcClassName", "active", "linkedRacingClassId", "suggestedRacingClassId" } ], "error": null, "raceHubUrl": "https://racehub.example", "tokenSet": true }`. `raceHubUrl` is RaceHub's address in use (null when none) and `tokenSet` says whether the club has a key, saved in the app or in the settings file (the key itself is never sent), so the screen and the setup wizard can say which one is missing; the address is saved with `PUT /admin/racehub/address`. RaceHub's list is read as either a bare array or an object holding it under `classes`. Inactive classes are included, so they can still be linked: old meetings refer to them. A RaceHub that cannot be reached is still **200** with `error` set and no classes, so the "RaceHub classes" screen can say why; asking again re-fetches. For a class with no link, `suggestedRacingClassId` is the one racing class with the same name as its `rc_class_name` (or `name`), offered only as a choice for an official to confirm.

`POST` links classes for the whole club, with no event involved. Each item gives either an existing `racingClassId` or a `createName` for a new racing class, never both (400); a class linked again moves to the racing class now given. Answers **200** with one `{ classKey, racingClassId, eventClassId: null, racingClassCreated }` per item; audited as `RACEHUB_CLASS_LINKED`. Deleting a racing class removes its links.

### Classes an import was held on

```http
POST /admin/events/{eventId}/racehub-class-links

[ { "classKey": "12", "racingClassId": 7 },
  { "classKey": "13", "createName": "2WD Stock", "templateId": 3 } ]
```

After upgrading from per-meeting class ids, entries already imported have no stored club class id until their event is imported again (a file, or the feed after a new revision); their results go back to RaceHub without `club_class_id` until then.

Requires `ADMIN`. A RaceHub file, or a feed revision, whose `club_class_id` has no link is **held**: nothing is saved and the entry is never dropped or placed by name. Its `unmappedClasses` lists each such class as `{ classKey, rcClassName, className, entryCount, suggestedRacingClassId }`, where `classKey` is the club class id (for another source, `<SOURCE>:<club class id>`). The same is true of a linked class whose racing class is not in this event once. This call links each `classKey` as above and also puts the racing class in the event (with the format template it was last entered with, or `templateId`; 400 if it has never been entered and none is given). `suggestedRacingClassId` is the racing class the club already linked the class to, when it is not in this event yet. If the club added a class in RaceHub since the links were made, `GET /admin/racehub/classes` fetches the list again.

A file from another source is keyed by that source, a colon and its `club_class_id`, such as `OTHER:c1a2…`.

### Pull from a URL (entry feed)

RCTC runs on a venue laptop that other systems usually can't reach, so instead of being sent entries it can fetch an Entry Export v1 file from a URL. Each event has at most one feed.

```http
GET    /admin/events/{eventId}/entry-feed
PUT    /admin/events/{eventId}/entry-feed
DELETE /admin/events/{eventId}/entry-feed
POST   /admin/events/{eventId}/entry-feed/fetch
POST   /admin/events/{eventId}/entry-feed/update
POST   /admin/events/{eventId}/entry-feed/preview
POST   /admin/events/{eventId}/entry-feed/apply
```

All require `ADMIN`. `GET` answers **204** when the event has no feed. `PUT` saves it:

```json
{ "url": "https://booking.example.org/events/123/entries", "token": "…", "autoFetch": true }
```

- `url` must be `https`, or `http` only to the laptop itself (`localhost` or a loopback address).
- `token` is sent as `Authorization: Bearer`. Leave it out to keep the saved token; an empty string removes it. It is stored encrypted with a key kept in the data folder (`entry-feed-key`), so a copy of the database alone, such as a backup, doesn't give it away. A token saved on another laptop can't be read and has to be entered again.
- Changing the URL drops any file fetched from the old one, and its last outcome.

The feed comes back as:

```json
{
  "url": "https://booking.example.org/events/123/entries",
  "tokenSaved": true, "tokenHint": "f00d", "autoFetch": true,
  "lastFetchAt": "2026-10-06T09:30:00Z", "lastStatus": "WAITING",
  "lastMessage": "Fetched revision 7. Check it and confirm the import.",
  "appliedRevision": 6, "waiting": true, "waitingRevision": 7
}
```

The token itself is never sent back. `tokenHint` is its last four characters, shown only when the token is at least eight long. `lastStatus` is `APPLIED`, `UNCHANGED` (the file's `revision` was already applied), `WAITING` (a fetched file waits for an official), `AUTH_FAILED` (the feed answered 401 or 403) or `FAILED`, with `lastMessage` saying why.

`fetch` fetches now and returns the feed. A failure is recorded in the feed rather than returned as an error. A new revision is checked with a dry run and held for an official (`WAITING`); nothing is imported until `apply`. `preview` and `apply` work like the [RaceHub import](#import-an-export) on the held file, including a **422** when something blocks it, and answer **404** when no file is waiting. Only the fields Entry Export v1 knows are kept in the held file.

`update` is **Update from RaceHub**: it fetches now with the automatic poll's rules, whether or not `autoFetch` is on. A new revision that imports cleanly is applied (`APPLIED`), one that something would block is held for an official (`WAITING`), and an unchanged one answers `UNCHANGED`. It answers **404** when the event has no feed and **409** for a completed event, whose entries a late revision must not change (use `fetch` and `apply` by hand). Audited.

With `autoFetch` on, the feed is fetched every five minutes (`rctiming.entry-feed.interval-ms`). A new revision that imports cleanly is applied straight away. The import is all or nothing, so a file that something would block, such as an unmapped class, is held whole for an official to review, with the reason in `lastMessage`.

`GET /admin/entry-feeds` (ADMIN) lists every event's feed in short, for the Events list: `[ { "eventId": 7, "autoFetch": true, "lastFetchAt": "…", "lastStatus": "APPLIED", "lastMessage": "2 new, 1 withdrawn (revision 7)", "appliedRevision": 7, "waiting": false } ]`. It carries no address and no token. A feed that answers 404 or 410 (the event was cancelled or taken down at the source) is recorded as `FAILED` with that reason and its `autoFetch` is turned off; the entries already imported are kept.

### RaceHub address

```http
PUT /api/v1/admin/racehub/address
```
Requires `ADMIN`. Body `{ "address": "https://racehub.example" }`. The one place RaceHub's address is set: results, **Find RaceHub events**, the class and format lists and imports all find their paths from it (`/api/rctc/v1/results`, `/events?state=ready`, `/classes`, `/formats`). Anything from `/api/` on is dropped, so an old full address can be pasted. **200 OK** — `{ "address": "https://racehub.example", "savedAddress": "https://racehub.example", "source": "SAVED", "resultsUrl": "https://racehub.example/api/rctc/v1/results" }`; a blank `address` clears the saved one, so `rctiming.racehub.url` from the settings file applies (`savedAddress` null). **400** unless it is `https://` (plain `http://` only to this machine), or if it carries a user name or password. Saving it replaces the older separate results and events addresses of a club that set those one by one. Audited as `RACEHUB_URL_CHANGED`, naming the host only.

### Find RaceHub events

RaceHub can't call this laptop, so RCTC asks it which of the club's events are ready for timing and an official takes one. Under `/api/v1/admin/racehub/events`; all require `ADMIN`. The request to RaceHub carries the club's key (`rctiming.racehub.token`, the one results are sent with) as a bearer token, and goes to the events address below the one RaceHub address (set with `PUT /admin/racehub/address`). The expected answer is described in [racehub-expectations.md](racehub-expectations.md#finding-events-ready-for-timing).

```http
GET  /admin/racehub/events?state=ready|open|all&from=2026-12-01&to=2027-02-28
POST /admin/racehub/events/{raceHubEventId}/take?state=ready|open|all
```

`GET` answers **200** whatever RaceHub says, so the page can show why a list is empty:

```json
{ "raceHubUrl": "https://racehub.example", "tokenSet": true, "error": null,
  "events": [ { "raceHubEventId": "E-7", "name": "Club Champs", "eventDate": "2026-11-14", "venue": "Test Track",
                "entryCount": 42, "linkedEventId": null, "bookingOpenAt": "2026-10-01T09:00:00Z",
                "bookingCloseAt": "2026-11-10T18:00:00Z", "bookingState": "closed",
                "releasedAt": "2026-11-12T10:00:00Z" } ] }
```

`state` chooses the view: `ready` (released to timing, the default), `open` (open for sign-up) or `all` (every upcoming event). `from` and `to` are ISO dates, inclusive, on the event's date; RCTC applies them itself as well, so a RaceHub that ignores them still gives the range asked for. **400** for an unknown `state`, a bad date, or `from` after `to`. `take` takes the same `state`, so an event that is open for sign-up but not yet released can be taken; it asks RaceHub for that view again, and answers **400** if RaceHub has not given the event an entries address. The booking fields are null when RaceHub does not send them.

`error` is set (and `events` empty) when no address is saved, the key is not set, RaceHub can't be reached or refuses the key, or its answer isn't a list of events. The key is never sent back, only `tokenSet`. `linkedEventId` is the RCTC event whose RaceHub event id matches, so an event already taken is shown as taken.

`raceHubUrl` is RaceHub's address in use (null when none is set); it is saved with `PUT /admin/racehub/address`, see [RaceHub address](#racehub-address).

`POST .../take` asks RaceHub again and takes that event: it creates an RCTC event in `DRAFT` (name and date from RaceHub, no track) if none has that RaceHub event id, remembers the id, then sets the event's [entry feed](#pull-from-a-url-entry-feed) to the `entries_url` RaceHub gave, with the club's key and `autoFetch` on. Answers the RCTC event. **404** if RaceHub no longer offers the event, **409** if RaceHub can't be asked (the reason is in the problem detail), **400** if the entries address is unusable or on a different host from RaceHub's address, since the club's key is only ever sent to that host. Taking an event already taken only refreshes its feed. Nothing is imported by taking: the feed's own preview, or its automatic fetch, brings the entries in.

---

## Admin — RC-Timing CSV import

For clubs moving off RC-Timing. The file is an RC-Timing 2025 style driver CSV: a header row naming the columns, in any order and any subset of `Name,BRCA Number,Club Number,Class Number,Class,Formula Number,Member Type Number,Grade,PT No,PT No 2,Junior,Paid Status,Car Make,Entry Desc`. It needs `Name` and `Class` or `Class Number`. RC-Timing files have no quoting, so a name or car make with a comma or double quote is rejected with the line number. The file may be UTF-8 or the Windows code page that RC-Timing and Excel save in.

```http
POST /admin/events/{eventId}/csv-import?dryRun=true
Authorization: Bearer <token>
Content-Type: multipart/form-data

file=<the .csv>
```

Requires `ADMIN`. The file has no entry ids, versions or withdrawals, so nothing is applied on trust:

- Each booked row is keyed by its BRCA number, or its name when the BRCA number is 0, and the event class it is placed in. So a class given by name in one file and by `Class Number` in the next is the same entry.
- The driver is matched to a competitor already in RCTC from any source (an earlier CSV import, RaceHub or a walk-in) by BRCA number, or by name when neither has a BRCA number, so their results stay together. A new competitor is made only when there is no single match. A competitor from RaceHub or a walk-in is never renamed by the file, and a driver already entered in a class from another source blocks the import rather than getting a second entry there.
- `Entry Desc` = `entry` (or no `Entry Desc` column) books the driver in. `update` rows are skipped, since they only change RC-Timing's member archive.
- `PT No` and `PT No 2` are the primary and secondary transponders (`0` = none). `Grade`, `Junior`, `Member Type Number`, `Formula Number` and `Car Make` are shown in the preview only. `Club Number` and `Paid Status` are ignored, and no payment data is stored.
- A class is placed by the event's class mappings, then by racing class name ignoring case, then, for a row with only a `Class Number`, by the event's classes in the order they were added. A class name that matches nothing is never placed by its number; it is listed for mapping.

The preview sorts every row into a `group`: `NEW`, `CHANGED` (with each field's old and new value), `UNCHANGED` or `SKIPPED`. It also lists, as `MISSING`, the active entries an earlier CSV import made for this event that this file leaves out. Walk-ins and RaceHub entries are never missing.

To apply, post the same file without `dryRun`, with the picks as extra form fields:

```
file=<the .csv>
update=<key of a CHANGED row>      (repeat for each row to update)
withdraw=<entryId of a MISSING row> (repeat for each entry to withdraw)
```

New rows are always created; only the picked changed rows are updated and only the picked missing entries are withdrawn (never deleted). A pick that no longer matches the file or the event blocks the import, so preview again.

**200 OK** (or **422** for a real import blocked by bad rows, unmapped classes, a stale pick or a BRCA number held by two different competitors from the same source, with nothing saved):
```json
{
  "dryRun": true, "blocked": false, "applied": false,
  "summary": { "newEntries": 5, "changed": 1, "unchanged": 0, "missing": 1, "skipped": 1, "created": 0, "updated": 0, "withdrawn": 0 },
  "unmappedClasses": [ { "key": "CSV:nitro truggy", "className": "Nitro Truggy", "classNumber": null, "entryCount": 2 } ],
  "errors": [], "warnings": [ "Transponder 7123456 is used by more than one entry: Ada Lovelace, Grace Hopper", "Ada Lovelace has BRCA number 12345, which Walk In (already stored) also has. If they are the same person, merge them from the possible-duplicates review" ],
  "rows": [ {
    "group": "CHANGED", "key": "21/brca:12345/class:11", "line": 2, "name": "Ada Lovelace",
    "brcaNumber": 12345, "className": "2WD Buggy", "classNumber": 1, "eventClassId": 11, "entryId": 301,
    "primaryTransponder": "7723456", "secondaryTransponder": "7223456",
    "changes": [ { "field": "Transponder", "before": "7123456", "after": "7723456" } ],
    "info": { "Grade": "80", "Car Make": "Associated" }, "applied": false, "reason": null
  } ]
}
```

A `MISSING` row has no `key` or `line`; pick it by `entryId`. A `SKIPPED` row gives its `reason`. A changed field is `Status`, `Name` (only for a competitor the CSV import made), `Transponder` or `Second transponder`.

---

## Admin — Competitors

```http
GET /admin/competitors
Authorization: Bearer <token>
```

Requires an official role. Lists competitors: the people entries point at. A competitor has no account. One imported from RaceHub is keyed by its RaceHub driver ID; a walk-in is created by name. Results, live timing and championship standings group by competitor. Each row carries `spokenName`, how the name is said aloud, or `null` when none is set, and `speechName`, what the announcer actually says: the spoken name, else the display name tidied for speech (brackets, symbols and spacing removed, ALL CAPITALS in normal capitals).

### Set how a name is said aloud

```http
PUT /admin/competitors/{id}/spoken-name
Authorization: Bearer <token>
Content-Type: application/json

{ "spokenName": "Shiv-awn Keen" }
```

Requires `ADMIN`, `RACE_DIRECTOR` or `REFEREE`, so a name can be fixed on the day. Every real change is recorded with who made it (see below); saving the same value again records nothing. Send an empty string to clear it. The text is trimmed and can be at most 100 characters (400 otherwise); an unknown competitor is 404. Returns the competitor. The grid-call audio uses it from the next race to reach the grid (the clips are made then), the running order from its next announcement, and a RaceHub or CSV re-import never changes it.

### Set a competitor's categories

```http
PUT /admin/competitors/{id}/categories
Authorization: Bearer <token>
Content-Type: application/json

{ "categories": ["Junior", "F-Grade"] }
```

Requires `ADMIN` or `RACE_DIRECTOR`. Sets the category tags a driver holds (Junior, Vet, F-Grade and so on); an empty list clears them. Tags are trimmed and repeats (ignoring case) are dropped; at most 8, each at most 30 characters with no comma (400 otherwise). Returns the competitor with `categories`. Audited as `COMPETITOR_CATEGORIES_CHANGED`. A championship can split its standings by these tags.

### Set a championship's category splits

```http
PUT /admin/championships/{id}/split-categories
Authorization: Bearer <token>
Content-Type: application/json

{ "categories": ["Junior", "Vet"] }
```

Requires `ADMIN`. Lists the tags the championship also produces standings for, in display order, with the same limits as above (400 otherwise, 404 for an unknown championship). Standings (`GET /championships/{id}` and the admin `standings`) then carry extra rows with `category` set to the tag: each repeats the class and overall tables for the drivers who hold it, with the points they earned, ranked again among themselves. Rows of the class and overall tables have `category` null. The public `GET /championships/{id}/info` lists `splits`. Audited as `CHAMPIONSHIP_SPLITS_CHANGED`.

### Get a competitor's last transponders

```http
GET /admin/competitors/{id}/last-transponders
Authorization: Bearer <token>
```

Requires an official role. The transponder numbers on the competitor's newest entry in any event: `{ "primaryTransponder": "1234", "secondaryTransponder": null, "thirdTransponder": null, "fourthTransponder": null }`. All four are `null` when they have no entries. `transponders` lists every number in order, however many (#1177). The add-entry form uses it to fill in the numbers when a returning driver is picked.

### List and edit a competitor's transponders

```http
GET  /admin/competitors/{id}/transponders
POST /admin/competitors/{id}/transponders
PUT  /admin/competitors/{id}/transponders/{number}
Authorization: Bearer <token>
```

The list is every transponder number the competitor has been linked to (#1177), kept for good: `[{ "transponderNumber": "7654321", "label": "Spare", "source": "ENTRY", "active": true, "firstSeenAt": "...", "lastSeenAt": "..." }]`, most recently seen first. `source` is `ENTRY`, `IMPORT`, `PRACTICE` or `MANUAL`; the list fills itself whenever an entry (any way it is saved: walk-in, import, swap or race control link) or a practice naming is saved, so an import that carries a number the driver already has only moves its last-seen time and never adds a second row. `GET` is open to any official (**404** for an unknown competitor). `POST` takes `{ "transponderNumber", "label" }`, needs `ADMIN` or `RACE_DIRECTOR`, adds the number (or brings back one marked no longer in use) and answers with the list; **400** for a blank number. `PUT` takes `{ "active", "label" }` (a field left out is unchanged, a blank label clears it), needs `ADMIN` or `RACE_DIRECTOR`, answers with the list and gives **404** if the competitor has no such number. A number with `active` false stays as history but is not used to name cars. None of this changes an entry's own numbers, which are what races time from. `POST` and `PUT` are audited.

### See who changed how a name is said

```http
GET /admin/competitors/{id}/changes
Authorization: Bearer <token>
```

Admin only. Newest first: `[{ "at": "...", "by": "Dana Director", "action": "SPOKEN_NAME_CHANGED", "before": null, "after": "Shiv-awn Keen" }]`. The history follows a competitor through a merge.

### Hear it in the announcer voice

```http
POST /admin/competitors/spoken-name/preview
Authorization: Bearer <token>
Content-Type: application/json

{ "text": "Shiv-awn Keen" }
```

Any official. Returns `audio/wav` made with the club's current voice. 503 when the voice service is not running.

### List possible duplicates

```http
GET /admin/competitors/possible-duplicates
Authorization: Bearer <token>
```

Admin only. Groups of competitors that may be one person entered twice: `[{ "reason": "Same name", "competitors": [ ... ] }]`. The reason is `Same name`, `Same BRCA number` or `Same name and BRCA number`. A name matches ignoring case and spacing.

### Merge a duplicate into the competitor to keep

```http
GET /admin/competitors/merge-preview?keepId=7&duplicateId=12
Authorization: Bearer <token>
```

Admin only. Shows what the merge would do and changes nothing: `keep` and `duplicate` (each with `entries`), `entriesToMove`, `eventsAffected`, `exclusionsToMove`, `resultingSpokenName`, `resultingExternalSource`, `warnings`, `blockers` and `canMerge`. `blockers` list why it can't go ahead: both are linked to different RaceHub drivers, or both have an active entry in the same class of an event.

```http
POST /admin/competitors/merge
Authorization: Bearer <token>
Content-Type: application/json

{ "keepId": 7, "duplicateId": 12 }
```

Admin only. Moves the duplicate's entries and championship exclusions to `keepId` and deletes the duplicate, in one transaction, and returns `{ "keptCompetitorId": 7, "entriesMoved": 3, "exclusionsMoved": 0 }`. Each moved entry gets an audit row with the action `COMPETITOR_MERGED`. The kept competitor keeps its own name and fills a missing BRCA number, home club and spoken name from the duplicate. A RaceHub id moves to the kept competitor when it has none, so the next import still finds them. **409** with `{ "code": "COMPETITOR_MERGE_REFUSED", "blockers": [...] }` when it can't go ahead; **400** for the same competitor twice; **404** for an unknown one.

---

## Admin — Entry management

### Add a walk-in entry

```http
POST /admin/entries
Authorization: Bearer <token>
Content-Type: application/json

{
  "eventId": 5,
  "eventClassId": 11,
  "competitorName": "Wendy Walkin",
  "primaryTransponder": "1234567",
  "secondaryTransponder": "7654321",
  "thirdTransponder": "7654322"
}
```

Requires `ADMIN` or `RACE_DIRECTOR`. Give either `competitorId` (an existing competitor) or `competitorName` (a new one), not both. `secondaryTransponder`, `thirdTransponder` and `fourthTransponder` are optional extras (up to four numbers), and laps from any of them count. **201 Created** with `{ "entry": {...}, "competitorId": 7, "warnings": [...] }` (`competitorId` is the driver, to enter them in another class); a transponder another active entry in the event uses is a warning. **409** if the competitor already has an entry in the class or the event is completed. A new `competitorName` that matches an existing competitor (same name, ignoring case and spacing) is refused with **409** and `{ "code": "POSSIBLE_DUPLICATE_COMPETITOR", "matches": [{ "id": 7, "displayName": "Wendy Walkin", "brcaNumber": null, "homeClub": null, "spokenName": null }] }`. Send that `competitorId` to use them, or add `"confirmNewCompetitor": true` to say this is a different person.

---

### Withdraw an entry

```http
POST /admin/entries/{id}/withdraw
Authorization: Bearer <token>
Content-Type: application/json

{ "reason": "Driver went home" }
```

Requires `ADMIN` or `RACE_DIRECTOR`. Marks the entry `WITHDRAWN` and writes an audit log row.

---

### See what has happened to an entry

```http
GET /admin/entries/{id}/history
Authorization: Bearer <token>
```

Admin only; **404** for an unknown entry. Oldest first: `[{ "at": "...", "actor": "Dana Director", "summary": "Withdrawn", "reason": "Driver went home" }]`. It lists a walk-in being added, transponder swaps, a competitor merge and withdrawal by an official. Changes made by importing an entry file are recorded once per import, not per entry, so they are not listed. `actor` is a name only, and `reason` is null where the action asks for none.

---

## Race control — Lifecycle commands

```
POST /race-control/race/{raceId}/call-grid
POST /race-control/race/{raceId}/start        (also resumes a stopped race)
POST /race-control/race/{raceId}/stop
POST /race-control/race/{raceId}/finish
POST /race-control/race/{raceId}/abandon
POST /race-control/race/{raceId}/restart
```

Require `RACE_DIRECTOR` or `ADMIN`. Each answers **200** with no body, **404** for an unknown race, and **409** for a command the race's state does not allow (`restart` works from any state). Each writes one row to the audit log (`GET /admin/audit`) in the same transaction as the change, so a refused command leaves no row: `RACE_GRID_CALLED`, `RACE_STARTED`, `RACE_RESUMED`, `RACE_STOPPED`, `RACE_FINISHED`, `RACE_ABANDONED`, `RACE_RESTARTED`. The row names the official, the race and the event, and holds the status before and after. A restart also keeps what it throws away in the row's `before`: the race's times, its stored result (`resultSnapshot`), the marshal laps (`marshalLaps`) and lap/time penalties (`penalties`) given during the run, and the live positions held in memory. A restart removes the marshal laps and penalties so the re-run starts clean; incident reports and marshal absences stay.

## Race control — Did not start

```
GET  /race-control/race/{raceId}/dns          -> { "entryIds": [..] }
POST /race-control/race/{raceId}/dns          { "entryId" }
POST /race-control/race/{raceId}/dns/undo     { "entryId" }
```

Reading is open to `RACE_DIRECTOR`, `REFEREE` and `ADMIN`; marking and undoing need `RACE_DIRECTOR` or `ADMIN`. A marked car is listed last in the race's result with no laps and `dns: true`. Allowed in any race status, and on a finished race the result is rebuilt and sent again. **404** for an unknown race, **400** for a bad body, **409** if the entry is not in the race, is already marked (or, for undo, is not), or has completed a lap. Audited as `ENTRY_DID_NOT_START` and `ENTRY_DID_NOT_START_UNDONE`.

## Race control — Run order, heats and finals

Read endpoints are open to `RACE_DIRECTOR`, `REFEREE` and `ADMIN`; the commands need `RACE_DIRECTOR` or `ADMIN`. Every command answers **204** with no body unless stated, and writes a row to the audit log unless stated.

```
GET  /race-control/event/{eventId}/run-order
GET  /race-control/event/{eventId}/qualifying
GET  /race-control/event/{eventId}/final-legs
GET  /race-control/event/{eventId}/final-rounds
GET  /race-control/event/{eventId}/finals-lineup
GET  /race-control/event/{eventId}/finals-review
POST /race-control/event/{eventId}/finals-lineup/confirm
GET  /race-control/event/{eventId}/results            (any signed-in official)
GET  /race-control/race/{raceId}/result               (any signed-in official)
```

`POST /race-control/race/{raceId}/move-later` with `{ "afterRaceId": 12, "restartFirst": false }` (race director or admin) runs a pending race straight after a later pending race of the event (**204**). With `restartFirst` true a race on the grid, running or stopped is restarted from scratch in the same step, after every check has passed, so a refused move discards nothing. With `restartFirst` true a race on the grid, running or stopped is restarted from scratch in the same step, after every check has passed, so a refused move discards nothing. **404** for an unknown race; **409** if either race has been called or started, the target is not later in the run order, the race is a bump-up final, the move would pass a race of the same class that must stay after it (a later round, or another final), or it would leave its day plan span. It sets each race's run rank, like `move-final`, and is audit-logged as `HEAT_MOVED_LATER`.

`run-order` lists the event's races in running order with their status, which is how race control and the Referee View pick a race. Each item also has `current` (the race is on the grid or the track) and `next` (the first pending race while no race is current, so at most one item has it), so a client does not work out which race is next itself. `qualifying` is each class's overall qualifying table, the order its finals are seeded from. `final-legs` is the combined result of each class's A final that is run in legs (best legs added, lowest wins), empty when no class has legs. `final-rounds` is the combined result of each class that runs its finals in rounds (`eventClassId`, `className`, `rounds`, `roundsCounted`, `scoredRounds`, `complete` and `rows` shaped as for `final-legs`), empty when none does. `results` and `race/{raceId}/result` return finished races with the real driver names and each driver's starting grid position, for the heat result, round summary, final results and meeting pack printouts; **404** for an unknown event, or a race with no stored result.

`finals-lineup` has one item per class: `{ "eventClassId", "className", "qualifyingComplete", "calculated", "started", "defaultCarsPerFinal", "finals": [ { "raceId", "letter", "status", "bumpSlots", "editable", "drivers": [ { "entryId", "driverName", "gridPosition", "carNumber", "qualifyingPosition" } ] } ] }`. `qualifyingComplete` says every qualifying heat is finished (not all abandoned), `started` says a final has left PENDING and the line-ups are locked, and `defaultCarsPerFinal` is the class's format setting for cars per final (a Points Finals format's cars per final, a Bump Up grid size, a Shikabane main grid size), or the largest qualifying heat when the format sets none.

```
POST /race-control/event/{eventId}/qualifying/{eventClassId}/seed-finals
POST /race-control/race/{raceId}/finals/move
POST /race-control/race/{raceId}/finals/swap
POST /race-control/race/{raceId}/move-entry
POST /race-control/race/{raceId}/move-grid
POST /race-control/race/{raceId}/add-entry
POST /race-control/race/{raceId}/marshal-adjustment
POST /race-control/race/{raceId}/manual-passing
POST /race-control/race/{raceId}/manual-passing/undo
GET  /race-control/race/{raceId}/manual-passings
POST /race-control/race/{raceId}/skip-to
POST /race-control/race/{raceId}/featured-driver
```

- `finals-review` answers `{ "required": true, "confirmedAt": null }`. `required` is true when the event has finals, every qualifying heat of every class with finals is finished, no final has left PENDING and the line-ups are unconfirmed; race control then shows the finals line-up screen instead of the cockpit. `POST finals-lineup/confirm` (no body) confirms the line-ups and answers the same shape with `confirmedAt` set (confirming again keeps the first time). **404** for an unknown event; **409** if the event has no finals, a qualifying heat is unfinished, a class that finished qualifying has not been calculated, or a final has started. Audited as `FINALS_LINEUP_CONFIRMED`; calculating the finals again clears the confirmation.
- `POST /race-control/event/{eventId}/seed-all-finals` is **Calculate finals for all classes**: the optional body `{ "carsPerFinal": { "7": 4 } }` gives the cars per final (1 to 100) by event class id, and a class not listed uses its format's grid size (**400** for a value outside that); it calculates every class of the event that is ready (finals exist, every qualifying heat finished and not all abandoned, no final started), each with its format's default layout, and leaves the others alone. **200** `{ "calculated": [7, 8], "skipped": { "9": "Qualifying is not finished" } }` (event class ids); **404** if the event has no classes. It replaces hand edits in the classes it calculates and writes one `FINALS_SEEDED` audit row for each.
- `seed-finals` is **Calculate finals**. The finals are no longer seeded when the last qualifier finishes: an official asks for them. The optional body `{ "carsPerFinal": 10 }` (1 to 100) sets the grid size; without it the class format's own grid size is used, and the grid grows if the field would not fit. Calling it again recalculates from the qualifying results and replaces hand edits. **404** if the class is not in the event; **409** if a qualifying heat is unfinished (or all were abandoned), the class has no finals, or a final has started.
- `finals/move` takes `{ "entryId", "targetRaceId", "targetPosition" }` and moves a driver from the final in the path to another pending final of the same class, to a grid place (the back of the grid when `targetPosition` is null). `finals/swap` takes `{ "entryId", "otherRaceId", "otherEntryId" }` and swaps two drivers' grid places and car numbers, on one final or across two. **400** for the same final or driver, different classes, or emptying a final; **404** if a driver is not in their final; **409** if either final has been called or started.
- `move-entry` takes `{ "entryId", "targetRaceId", "allRounds": false }` and moves a driver out of the pending heat in the path into another pending heat of the same class, in the same round or, with `allRounds`, in every practice and qualifying round where both heats are still pending. Both heats are then renumbered so grid places run 1 to N and each car number equals its grid place (heats without grid places keep their numbers). **400** if the heats are the same, in different classes or events, are finals, or (without `allRounds`) are in different rounds; **409** if either heat has been called or started.
- `move-grid` takes `{ "entryId", "targetPosition", "allRounds": false }` and puts a driver at a grid place (counted from 1, past the back means last) in the pending heat in the path; the others shift and the heat is renumbered so each car number equals its grid place. With `allRounds` the same move is made in every other practice and qualifying round where the same heat is pending and holds the driver. **400** for a final (use `finals/move`, which now also accepts the driver's own final as target) or a heat without grid places; **404** if the driver is not in the heat; **409** if the heat has been called or started. Admin or race director. Audited as `RACE_GRID_CHANGED` with the order before and after as `entryId:carNumber`.
- `add-entry` takes `{ "entryId", "allRounds": false }` and puts an entry that is in no heat yet, such as a walk-in added after the run order was generated, at the back of the pending heat in the path. With `allRounds` it is also added to the same heat in every other practice and qualifying round where that heat is still pending (rounds already run are skipped). In a heat with grid places the entry's car number is its grid place (the last), and nobody else is renumbered; in a heat without, it takes the next free number. **400** if the heat is a final, or the entry is withdrawn or not of the heat's class; **404** for an unknown heat or entry; **409** if the heat has been called or started, or the entry is already in a heat of the round. Admin or race director. Audited as `ENTRY_ADDED_TO_HEAT`.
- `marshal-adjustment` takes `{ "entryId", "transponderNumber" (optional: the entry's primary transponder when left out), "lapDelta": 1 }` (`1` or `-1`) and adds or takes off a lap by hand; positions are recalculated, or a finished race's result is rebuilt. **400** for any other delta, **409** when a lap is taken off a car that has none in live timing (a double click). It answers **200** with no body, and is recorded as a marshal adjustment (who, and the race's state at the time) rather than in the audit log.
- `manual-passing` takes `{ "entryId" }` and counts a lap for that car by hand (#956), stamped with the server clock; race director or admin. It answers **200** `{ "tapId", "entryId", "carNumber", "driver", "outcome", "undone", "atMs", "lapsAfter" }`. `outcome` is `COUNTED`, `DUPLICATE` (the car's decoder passing, or an earlier tap, was less than the club's duplicate window ago: nothing changes) or `ALREADY_FLAGGED`. **404** if the race or car is not found, **409** if the race is not running. Audited as `MANUAL_LAP_COUNTED`. `manual-passing/undo` (no body) takes back the latest counted tap and answers it with `undone` true; **409** if there is none, the car has since had another passing, or the finish has been asked for; audited as `MANUAL_LAP_UNDONE`. `GET manual-passings` lists the race's taps, newest last. A hand lap counts for laps and position, not for best, last or average lap.
- `skip-to` takes `{ "targetRaceId" }`, checks the target is in the same event and answers `{ "eventId", "activeRaceId" }`. It changes nothing on the server and writes no audit row; the client keeps the active-race pointer. **404** if either race is missing, **400** if the target is in another event.
- `featured-driver` takes `{ "entryId" }` and sends it on `/topic/race/{raceId}/featured` as `{ "raceId", "entryId", "source": "director", "holdMs" }`, so the streaming overlay shows that driver's lower third (#533). The server also chooses battle cars (#969): once a lap has been counted in a running race it sends the leader of the first battle with a car in the top three places, as the same frame with `"source": "battle"`, never while a pick is on screen and not for the same car again within 90 seconds of its leaving the screen. `holdMs` (8000) is how long to keep it up, and an overlay set to show only one kind of pick ignores the other. Race director or admin. **204**; it changes no data and writes no audit row. **404** if the race is missing or the entry is not in it. Anonymous clients may subscribe to the topic; it carries the entry id only.

## Race control — Entry search & transponder swap

Open to any official (`ADMIN`, `RACE_DIRECTOR` or `REFEREE`). Withdrawn entries are never returned.

```http
GET  /race-control/events/{eventId}/entries/search?query=jane
```

`search` is a case-insensitive name match, to find the entry to swap. Each item is `{ "entryId": 101, "competitorName": "Jane Doe", "competitorId": 7, "spokenName": null, "speechName": "Jane Doe", "className": "Stock Buggy", "transponderNumber": "1234567", "secondaryTransponderNumber": null, "importedTransponderNumber": null, "importedSecondaryTransponderNumber": null, "thirdTransponderNumber": null, "fourthTransponderNumber": null, "transponders": ["1234567"] }`. `transponders` is every number the entry has, in order (#1177; the four named fields stay for older readers). A swap with `slot` `ADDITIONAL` adds a number after the others. Refusals are Problem Details with a readable `detail` and a code in `error`.

```http
POST /race-control/events/{eventId}/entries/{entryId}/transponder-swap
Content-Type: application/json

{ "slot": "PRIMARY", "newTransponderNumber": "7654321" }
```

Send either `slot` or `position`. `position` (from 1, the primary) is the place among the entry's numbers as `transponders` lists them, so a fifth or later number can be changed or removed; a place one past the last adds a number, and removing a number closes the list up. Optional `expectedOldNumber` is the number the caller saw at that place: if the list has changed since, nothing is changed and the answer is **409** `no_such_position` (also given for a place beyond the end). The swap screen uses it. `slot` is `PRIMARY`, `SECONDARY`, `THIRD`, `FOURTH` or `ADDITIONAL` (adds the number after all the others, so an entry can hold any number; #1177). A blank number removes any but the primary. **200 OK** with `{ "entryId": 101, "slot": "PRIMARY", "oldTransponderNumber": "1234567", "newTransponderNumber": "7654321" }`; the change is written to the entry audit log as `TRANSPONDER_SWAP`, and laps count on the new number from the next passing. **409** `race_under_way` if the change is asked for while the entry is in a running or stopped race (a transponder is never changed during a race), `transponder_already_assigned` if another competitor's entry in the event uses the number (the same competitor's other entries may share it), or `entry_withdrawn`. **400** `same_as_other_transponder` or `primary_required`.

The pre-race readiness grid call (`GET /race-control/race/{raceId}/pre-race-readiness`) carries `racehubArrival` on each slot, and `seenEntryIds`, the entries whose transponder the decoder has picked up since the grid was called (the warm-up check; also pushed on `/topic/race/{raceId}/warmup`). For a final with bump slots, `marshalDuty` is empty and `marshalsPending` is true until the final below finishes, and then it leaves out the drivers who moved up.

## Race control — Race entries, transponder links and history

```http
GET  /race-control/race/{raceId}/entries
POST /race-control/race/{raceId}/transponders/link   { "transponderNumber": "1234567", "entryId": 101 }
POST /race-control/race/{raceId}/transponders/relink { "transponderNumber": "1234567", "entryId": 102 }
GET  /race-control/race/{raceId}/history
GET  /race-control/race/{raceId}/jump-starts
```

`entries` lists everyone in the race, in any state, for linking a transponder or picking a driver for an incident or penalty (`RACE_DIRECTOR`, `REFEREE` or `ADMIN`). `transponders/link` links an unknown transponder to an entry, credits the laps it has already done and saves the number on the entry (a swap: it replaces the primary when the entry has only that, and otherwise normally the secondary, or after the others when all four are used), so later races at the event need no relinking, answering `{ "lapsCredited": 3 }` (`RACE_DIRECTOR` or `ADMIN`). It answers **409** if the race is not running or stopped, the number is linked to another entry, or the entry has already passed the line in this race (a transponder is not changed during a race). `GET transponders/linked` lists the numbers linked in this race as `[{ "transponderNumber", "entryId", "driverName", "carNumber", "laps" }]` (`RACE_DIRECTOR` or `ADMIN`). `transponders/relink` moves a number linked in this race to another entry, taking its laps with it, or unlinks it (back to unknown) when `entryId` is omitted, answering `{ "lapsMoved": 3 }` (`RACE_DIRECTOR` or `ADMIN`, audited as `TRANSPONDER_LINK_CHANGED`, #1034). It answers **409** if the race is not running or stopped, the number is not linked in this race, the first driver also has laps from another number or counted by hand (they can't be separated), or the new driver is already being timed; **400** if the entry is not in the race. A secondary, third or fourth number the link saved on the first driver's entry is taken off it; a primary number stays and is corrected on the Transponders page. `transponders/swap` takes `{ "entryIdA", "entryIdB" }` and swaps the laps of two drivers whose cars carried each other's transponders, answering 204 (`RACE_DIRECTOR` or `ADMIN`, audited as `TRANSPONDERS_SWAPPED`). Each driver gets the laps the other's number made, and later crossings follow. It answers **409** if the race is not running or stopped, a driver has not crossed the line, or a driver has laps from more than one number or counted by hand; **400** if an entry is not in the race. The numbers saved on the entries are not changed. `GET /race-control/race/{raceId}/transponders/{number}/hints` suggests who owns an unknown number (`RACE_DIRECTOR`, `REFEREE` or `ADMIN`, read only): `[{ "kind": "USED_BEFORE", "entryId": 101, "driverName": "Dave Smith", "carNumber": "7", "detail": "Used it before: 4WD Buggy, Round 3 (2026-10-12)" }]`. `kind` is `USED_BEFORE` (the number was on the driver's entry, in any of its slots, in any event), `PRACTICE` (named on it in open practice) or `NOT_SEEN_YET` (a car in this race that has not crossed the line, only offered when three or fewer are left). Newest use first, one per driver, at most 8. `entryId` is the driver's entry in this race, for `transponders/link`; it is null for a driver who is not in the race or is already being timed, so a hint can never be linked into a double count. **404** for an unknown race, **400** for a number over 50 characters. `history` is the race's own audit log rows (`RACE_DIRECTOR`, `REFEREE` or `ADMIN`). `wrong-heat` lists the drivers whose transponders were seen in this race although they are in another heat, as `[{ "transponderNumber": "2002", "entryId": 12, "driverName": "...", "carNumber": 4, "heat": "Heat 2", "passings": 3, "status": "OPEN" }]` (`status` is `OPEN`, `APPROVED` or `DISAPPROVED`; `RACE_DIRECTOR`, `REFEREE` or `ADMIN`); changes arrive on `/topic/race/{raceId}/wrong-heat`. `wrong-heat/approve` takes `{ "transponderNumber" }`, adds the driver to the race at the back of the grid, credits the passings so far and answers `{ "lapsCredited": 3 }`; `wrong-heat/disapprove` keeps them out (204). Both are audited, need a running or stopped race (**409** otherwise, or when the number has no flag, or for a disapproval of an approved driver) and are open to `RACE_DIRECTOR`, `REFEREE` or `ADMIN`. `jump-starts` lists the cars that crossed the line before their turn in a staggered start, as `[{ "entryId": 101, "driverName": "...", "carNumber": "12", "earlyMs": 2400, "dismissed": false }]`, empty for other starts and once the race has finished (`RACE_DIRECTOR`, `REFEREE` or `ADMIN`); later ones arrive on `/topic/race/{raceId}/jump-start`. `GET /boards/races/{raceId}/closes-in` (public) answers `{ "closesInMs": 18000 }`, the time left before the running race is closed by force once its clock has run out, or `null` while no limit is counting down. Each live timing row carries `totalTimeMs`, the time from the race start to the car's last crossing (`null` before it has crossed) and `startPosition`, the car's 1-based grid place (`null` when it had none), which the boards compare with `position` for the places-gained arrows. A race's results come from the public `GET /results/{raceId}`, and its live timing from `GET /boards/races/{raceId}/live-timing`. Each live timing row, from that read and on `/topic/race/{raceId}/timing`, carries `derived`, the values the server works out so that no client has to repeat the rules or know the timing laptop's clock: `pace` (`on`, `off` or `null`), `lapState` (`under` the car's average lap, `at` it, or `late` once past the club's `lateMarginMs`) with `lapElapsedMs` (how long the car had been on its lap when the message was made, so a lap bar can keep moving with the client's own timer), `signalLost` (no crossing for three average laps, at least 15 s), `predictedLaps` (a timed race only), `placesGained` (against the grid, ranked among the cars that have crossed), `close` (within the club's `closeGapMs` of the car ahead) `closeGapMs` (the gap where a car could count as close, for a board with its own threshold) and `windowEndsMs` (in a stagger start, when the car's own window ends on the race clock, in milliseconds; `null` for other starts). The time values are `null` while the race clock is not running or for a car with no average lap or that has finished. `lapsDown` and `intervalLapsDown` are held at 0 until every car has had a lap counted. The server re-sends the table about once a second when one of these values flips, with no new passing.

---

## Race control — Referee

Open to `REFEREE` and `ADMIN`. A race director who is not also a referee gets **403**. Each answers **200** with the record it saved and a row in the audit log.

```
POST /race-control/referee/race/{raceId}/incident-report
POST /race-control/referee/race/{raceId}/penalty
POST /race-control/referee/race/{raceId}/jump-start/{entryId}/dismiss
POST /race-control/referee/race/{raceId}/marshal-absent
POST /race-control/referee/race/{raceId}/apply-marshal-penalty
```

- `incident-report` takes `{ "entryId", "incidentType", "description" }`, all required (the type is free text; the screen offers Jump start, Collision, Shortcut, Dangerous driving and Other). Audited as `INCIDENT_RAISED`.
- `penalty` takes `{ "entryId", "penaltyType": "LAP", "value": 1, "reason" }`. `LAP` takes whole laps off the live timing straight away (at most 100); `TIME` adds seconds when the result is worked out. **400** for a bad body or a non-whole lap count. Audited as `PENALTY_APPLIED`; on a finished race its result is rebuilt and, for a RaceHub event, queued to be sent again.
- `jump-start/{entryId}/dismiss` takes no body and records that the referee took no action on the entry's jump start (see `jump-starts` above): the alert goes, the entry stays listed with `"dismissed": true`. **204**; **409** if the entry has no jump start in the race in progress. Applying a penalty to the entry dismisses it too. Audited as `JUMP_START_DISMISSED`. The whole life of a jump start is in the audit log and the race history: `JUMP_START_DETECTED` when the timing code sees it (actor `system:timing`), then `JUMP_START_DISMISSED` or `JUMP_START_PENALISED` for the referee's decision.
- `marshal-absent` takes `{ "entryId", "eventId" }` and records that the entry missed its marshal duty. It does not penalise. Everyone is assumed to be marshalling, so this is only for a driver who was not.
- `apply-marshal-penalty` takes `{ "entryId", "eventId", "kind", "absenceId", "notes" }`, where `kind` is `QUALIFYING_SCORE` (loses the best qualifying round) or `FINALS_LAP` (a lap off in the first final). `absenceId` is optional: left out, the entry's latest absence without a penalty is used, and if there is none the miss is recorded by this call. **409** if the entry is not in the event or the absence already has a penalty. Audited as `MARSHAL_PENALTY_APPLIED`.

## Race control — Shikabane eliminations

```
GET  /race-control/race/{raceId}/eliminations
POST /race-control/race/{raceId}/eliminations/eliminate
POST /race-control/race/{raceId}/eliminations/revive
POST /race-control/race/{raceId}/eliminations/undo
POST /race-control/race/{raceId}/eliminations/false-start
POST /race-control/race/{raceId}/eliminations/false-start/undo
```

`GET` (`RACE_DIRECTOR`, `REFEREE` or `ADMIN`) answers whether the race is a Shikabane race and its eliminations and revivals, oldest first; race control shows its elimination buttons only when `shikabane` is true. **404** for an unknown race. The commands (`RACE_DIRECTOR` or `ADMIN`) all take `{ "entryId" }` and are audited. `eliminate` marks a car dead and `revive` brings back a dead car (a zombie), each answering **200** with the row; `undo` takes back an elimination made by mistake. `false-start` gives the car the format's false start penalty points (it can be given more than once) and `false-start/undo` takes back the latest. See [shikabane-guide.md](shikabane-guide.md).

## Practice sessions

```
POST /practice-sessions                       (ADMIN, RACE_DIRECTOR)
GET  /practice-sessions                       (any official)
GET  /practice-sessions/day                   (any official)
GET  /practice-sessions/{id}                  (any official)
PUT  /practice-sessions/{id}/event            (ADMIN, RACE_DIRECTOR)  body {eventId|null}; 409 for a day-plan span session
POST /practice-sessions/{id}/start            (ADMIN, RACE_DIRECTOR)
POST /practice-sessions/{id}/stop             (ADMIN, RACE_DIRECTOR)
GET  /practice-sessions/{id}/snapshot         (any official)
GET  /practice-sessions/{id}/results          (any official)
GET  /practice-sessions/{id}/drivers          (any official)
POST /practice-sessions/{id}/link-transponder (ADMIN, RACE_DIRECTOR)
```

Open practice is a timing session with no heats and no result that scores. `POST` takes `{ "name", "eventId", "bestLapN", "pauseSeconds" }`, all optional: `bestLapN` is how many consecutive laps the average is taken over (default 5) and `pauseSeconds` is how long a transponder may be quiet before its next lap starts a new run (default 180). It answers **201** with the session, in state `IDLE`. `start` (`IDLE` to `RUNNING`) and `stop` (`RUNNING` to `STOPPED`) answer the session and **409** for a state that does not allow them; `start` also answers **409** while a race is running, since practice and racing share the one decoder. Every session body carries `raceRunning`, true for an `IDLE` session while a race is running (false otherwise), so the screens can disable Start. `GET` lists recent sessions, newest first (`limit`, default 10). `snapshot` is the live timing rows sorted by position, and `results` is the same rows for a stopped session. `day` adds each driver up across every session that started on `date` (today when omitted, read in the club's time zone), averaging the best `bestLapN` laps of a run (5 when omitted).

`link-transponder` takes `{ "transponderNumber", "competitorId", "newName", "confirmNewCompetitor" }` and names a transponder in a session: an existing competitor, or a new walk-in made from `newName`. A name that matches someone already there answers **409** with the matches unless `confirmNewCompetitor` is true. **400** for a missing or over-long number, **404** for an unknown session. `GET /practice-sessions/transponders/{number}/owners` (any official) lists the drivers whose transponder list holds the number, most recent first: `[{ "competitorId", "displayName", "lastSeenAt", "source" }]`. It is empty while the experiment *Match practice drivers from history* is off. `drivers` lists the transponders named in a session. Changes are audited. Live rows arrive on `/topic/practice/{sessionId}/timing` and unknown transponders on `/topic/practice/{sessionId}/unknown-transponder`.

## Admin — Audio horns

**Announcer cues.** The server decides what is said and when, so any client can follow a race by playing what arrives on `/topic/race/{raceId}/audio`. A cue is `{ "type": "cue", "id", "at", "kind", "text", "clipKey", "route", "horn", "afterHorn" }`: `kind` is one of `gridCall`, `startHorn`, `go`, `staggerCall`, `countdown`, `finalBeep`, `timeUp`, `stop`, `resume`, `finishHorn`, `raceFinished`, `abandon`, `carFinish` or `nextRace`; `text` is the words in the club's wording (null for a horn alone); `clipKey` names the pre-made clip (`grid-{entryId}`, `countdown-{seconds}`, `finish`, `car-finish-{entryId}`) to play instead of speaking `text`; `route` is the sound's name in the club's output routing; `horn` (`start`, `finish`, `tick`, `tickLast`) is a horn to sound first, and `afterHorn` (`start` or `finish`) says to wait that horn's length before speaking. Cues follow the race commands (grid call, start, stop, resume, finish, abandon), each car taking the flag, and the race clock for the countdown, so a stop cancels the calls still to come and a resume works them out again. Which calls are sent follows the club's audio switches. The same topic still carries `running-order` and auto run's `next-race-warning`, `auto-run-held` and `start-countdown` messages, which have no `cue` type.

The announcer settings themselves are `GET` and `PATCH /race-control/settings/audio` (`ADMIN` or `RACE_DIRECTOR`), used by race control's panel and the admin audio page alike. `PATCH` saves only the fields it is sent, including the default Piper voice `defaultVoiceId` (blank keeps the stored one), answers the settings as saved, and is **400** for a value out of range (for example `runningOrderPercent` 1 to 100, `startCountdownSeconds` 0 to 60, `timeUpText` at most 200 characters). `hornSounds` is ignored on a write. The change is audited with the values before and after.

```
PUT    /admin/audio/horns/{horn}        (multipart form data)
DELETE /admin/audio/horns/{horn}
```

`ADMIN` or `RACE_DIRECTOR`. `PUT /settings` saves the club-wide audio switches and the default Piper voice and answers the body as sent, **400** for a value out of range (for example `runningOrderPercent` 1 to 100, `startCountdownSeconds` 0 to 60, `timeUpText` at most 200 characters). A null optional field keeps its saved value, and `hornSounds` is ignored on a write. The change is audited with the values before and after.

`PUT /horns/{horn}` replaces a sound with the club's own file. `horn` is `start`, `finish`, `tick`, `lap-beep`, `faster-beep` or `slower-beep`. The form carries `file` (at most 1 MB) and `durationMs` (100 to 10000, how long it plays so race control can wait before a spoken line). **400** for a missing, oversized or unsupported file or a duration outside the range. `DELETE` goes back to the built-in sound. Both answer the club's sounds as saved.

## Admin — Scoring systems

Reading is open to `ADMIN`, `RACE_DIRECTOR` and `REFEREE`; changes need `ADMIN` and are audited.

```
GET    /admin/scoring-systems?kind=RACE        (kind is RACE or CHAMPIONSHIP; omit for all)
GET    /admin/scoring-systems/{id}
POST   /admin/scoring-systems
POST   /admin/scoring-systems/{id}/clone
PUT    /admin/scoring-systems/{id}
DELETE /admin/scoring-systems/{id}
GET    /admin/scoring-systems/{id}/export      (Accept: application/json or application/yaml)
POST   /admin/scoring-systems/import           (JSON or YAML body, named by `name`)
POST   /admin/championships/{id}/scoring-system/{systemId}
```

A system is a named set of scoring options a race format or a championship can follow, such as BRCA 1/10 off-road. `POST` and `clone` answer **201**; **400** when a value is out of range or an import cannot be read, **404** for an unknown system, **409** when the name is taken or when changing or deleting a built-in system (clone it instead). Applying a system to a championship copies its options onto the championship, which stays editable; changing the system afterwards does not change the championship. What each option does is in [scoring.md](scoring.md).

## Club — Logo, live timing thresholds and privacy notice

```
PUT /admin/club/logo                (multipart form data, part `file`; ADMIN)
GET /admin/club/live-timing-settings (any official)
PUT /admin/club/live-timing-settings (ADMIN)
GET /admin/club/privacy-notice      (any official)
PUT /admin/club/privacy-notice      (ADMIN)
GET /privacy-notice                 (anonymous)
GET /admin/retention                (ADMIN)
```

`live-timing-settings` is `{ "battleGapMs", "battleTrendMsPerLap", "battleFastMsPerLap", "battleHoldLaps", "closeGapMs", "lateMarginMs", "truncateToHundredths", "transponderHints", "manualDuplicateWindowMs", "minLapMs", "hiddenRowIcons" }`, the club's thresholds (#505). `minLapMs` (default 0, off; may be left out; up to 600000) is the club's [minimum lap](race-types.md#lap-filters) (#1193). `transponderHints` (default `true`, may be left out for on) switches the suggestions of who owns an unknown transponder (#836) on or off; off makes `GET .../transponders/{number}/hints` answer an empty list with no lookup. `truncateToHundredths` (default `false`, may be left out for off) cuts every time to hundredths of a second, truncated and never rounded; see [Time precision](scoring.md#time-precision). `hiddenRowIcons` lists the row icons switched off on race control and the boards (#696), from `pace`, `flying`, `lap`, `close`, `lapped`, `penalty` and `signal`, and may be left out for none; an unknown name is **400**. `GET /boards/settings` answers it too. The defaults are 2000, 150, 300, 2, 1000 and 1000. `battleGapMs` is how near the car ahead makes an on-track battle (0 switches battles off, up to 10000); `battleTrendMsPerLap` is the change in the gap each lap beyond which it is closing or growing (up to 2000); `battleFastMsPerLap` is the closing rate that marks a car gaining fast (up to 5000, and not below the trend figure); `battleHoldLaps` is how many laps a pair stays a battle after it drops outside the gap (up to 10); `closeGapMs` is how near the car ahead is shown as close, the amber row (0 is off, up to 60000); `lateMarginMs` is how far past its average lap a car is before its lap bar turns red (up to 10000). **400** for a value out of range. A change reaches races in progress at their next update and is audited as `LIVE_TIMING_SETTINGS_CHANGED` with the values before and after. `logo` replaces the club logo with the uploaded image and answers the URL it is served from; **400** for a missing, oversized or unsupported file. `PUT /admin/club/privacy-notice` takes `{ "text" }`, where blank goes back to the default notice and more than 20000 characters is **400**. The public `GET /privacy-notice` answers `{ "clubName", "email", "phone", "text" }`: the club's own text, or the default if it has not written one. `GET /admin/retention` answers `{ "failedSignInDays", "auditDays", "runOnStartup" }`, how long the nightly clean-up keeps refused sign-ins and every other audit row (0 keeps those for ever), and whether it also runs when the app starts; the Backups page shows it. The periods are set with `rctiming.retention.failed-sign-in-days` and `rctiming.retention.audit-days`.

## Admin — Screens

The screen manager (#708): EventScreenDisplay viewers on the venue network. Reads (`GET`) are open to `ADMIN`, `RACE_DIRECTOR` and `REFEREE`; everything else is `ADMIN` or `RACE_DIRECTOR` and audited. A screen is keyed by the `screenId` it reports. The saved token is never returned, only `hasToken`.

`GET /admin/screens` answers `{ "discoveryEnabled", "screens": [...], "found": [...] }`; `found` lists screens mDNS has heard that nobody has added (kept in memory for five minutes after they were last heard), each `{ "screenId", "name", "host", "port", "agentVersion", "authRequired", "seenAt" }`, added with `POST /admin/screens` using their host and port (unless `rctiming.screens.auto-add` is on); each entry of `screens` is, each screen `{ "id", "screenId", "name", "host", "port", "agentVersion", "apiVersion", "hasToken", "playlistId", "playlistName", "pushedRevision", "pushedSource", "pushedAt", "lastSeenAt", "connection", "error", "statusAt", "clockSkewSeconds", "drifted", "warnings", "live" }`. `connection` is `ONLINE`, `UNREACHABLE` (missed a few polls), `OFFLINE` (missed about half a minute of polls) or `UNKNOWN` (not polled yet). `drifted` is true when the revision or source the screen reports differs from what the manager last pushed. `warnings` are sentences: the page's server cannot be reached, the browser is down or has restarted, the clock is out, an API version other than 1. `live` is the screen's last status flattened (`state`, `paused`, `time`, `index`, `playlistLength`, `playlistRevision`, `playlistSource`, `currentUrl`, `currentLabel`, `currentEndsAt`, `overrideUrl`, `overrideUntil`, `pageReachable`, `browserRunning`, `browserRestarts`, `browserLastError`), or `null` before it has ever answered. The server polls the screens itself, so this is cheap to call every few seconds.

`POST /admin/screens` takes `{ "host", "port"?, "token"? }` (port 8080 when left out), reads the screen's `/info` and adds it, or updates it if its id is already known; **201**, **400** for a bad host or port, **502** if the screen cannot be reached or refuses. `POST /admin/screens/scan` asks the network now (**204**). `DELETE /admin/screens/{id}` forgets a screen (**204**, **404**). `PUT /admin/screens/token` takes `{ "screenIds", "token" }`; a blank token clears it (**204**).

`GET /admin/screens/board-pages` answers `{ "baseUrls": ["http://192.168.1.5:8080/"], "pages": [{ "label", "path" }] }`: the app's own boards and saved custom views, and the addresses the screens can reach the server at (never `localhost`).

`GET`, `POST /admin/screen-playlists` and `PUT`, `DELETE /admin/screen-playlists/{id}` keep saved playlists `{ "id", "name", "defaultDuration", "items": [{ "url", "duration", "label", "id" }] }`. Each item needs an absolute http(s) `url`; `duration` is whole seconds from 5 (blank for the playlist default); a playlist holds 1 to 100 pages. Unless `rctiming.screens.restrict-pages` is off, every page (in a playlist, a push or a temporary page) must be on one of this server's venue-network hosts or in `rctiming.screens.allowed-hosts`, else **400**. **400** for a bad field, **409** for a name already used. Changing a playlist does not touch the screens.

The commands below take screen ids and answer **200** with one result per screen, `[{ "id", "screenId", "name", "ok", "error" }]`: a screen that refuses or cannot be reached does not stop the rest, and a 401 from a screen says it needs a token.

| Request | Body | Does |
|---|---|---|
| `POST /admin/screens/push` | `{ "playlistId", "screenIds" }` | Replaces each screen's playlist, tagged `rctc:playlist-{id}`, and remembers the revision it gave back |
| `POST /admin/screens/{id}/repush` | none | Pushes the screen's assigned playlist again (after drift) |
| `POST /admin/screens/control/{action}` | `{ "screenIds", "page"? }` | `next`, `previous`, `pause`, `resume`, `reload`, or `goto` with `page` counting from 1; **400** for an unknown action |
| `POST /admin/screens/show` | `{ "screenIds", "url", "seconds"?, "label"? }` | A temporary page for `seconds`, or until cleared when left out |
| `POST /admin/screens/show/clear` | `{ "screenIds" }` | Ends the temporary page |

### Messages and banners

Messages and banners (#716) use the screens' agent 0.6.0 and later. They take screen ids and answer **200** with one result per screen like the commands above; a screen on an older agent answers `"error": "This screen cannot show messages yet. Update it to 0.6.0"`, and an agent's own 400 text (for example a title that is too long) is passed through. All are `ADMIN` or `RACE_DIRECTOR` and audited, except `GET message-settings`.

| Request | Body | Does |
|---|---|---|
| `POST /admin/screens/message` | `{ "screenIds", "title", "text"?, "style"?, "level"?, "seconds"? }` | A full-screen message. `title` up to 120 characters; `text` up to 500; `style` is `hold` (default) or `announce`; `level` is `info` (default), `warning` or `urgent`; `seconds` left out means until cleared. **400** for a bad field, before anything is sent |
| `POST /admin/screens/message/clear` | `{ "screenIds" }` | Takes the message down |
| `POST /admin/screens/banner` | `{ "screenIds", "text", "level"?, "seconds"? }` | A strip along the bottom; `text` up to 500 characters |
| `POST /admin/screens/banner/clear` | `{ "screenIds" }` | Takes the banner down |
| `POST /admin/screens/finals-up` | `{ "screenIds", "playlistId"?, "title", "text"?, "level"?, "seconds"? }` | Pushes the playlist (when given), then announces. Answers `{ "playlist": [results], "message": [results] }`; a screen whose playlist failed is also listed as failed under `message` and is not announced on |
| `GET /admin/screens/message-settings` | none | The saved presets and hooks, or the defaults (any official) |
| `PUT /admin/screens/message-settings` | the same shape | Replaces them; **400** for a bad preset, a duplicate name or more than 30; **404** for an unknown playlist |

The settings are `{ "presets": [{ "name", "message": { "title", "text", "style", "level", "seconds" } }], "hooks": { "holdAfterQualifying", "holdMessage", "announceFinals", "finalsPlaylistId", "finalsMessage" } }`. Both hooks are off by default and send to every screen.

Each screen in `GET /admin/screens` now also carries `features` (what its agent offers, or `null` until read) and, inside `live`, `message` (`style`, `title`, `text`, `level`, `since`, `until`) and `banner` (`text`, `level`, `since`, `until`, `visible`), or `null`. Times are the screen's own clock in Unix seconds; `until` is `null` for one with no end; `visible: false` means the screen cannot draw the banner over the page now showing.

## Spectator boards

No authentication: these are the read-only feeds behind the venue TV boards at `/boards/now-next`, `/boards/live-race` and `/boards/results`. Each takes an optional `eventId`; without it the board shows the event with a race on track, or failing that the most recent event in progress, so it keeps its event between races. The board is empty (every field `null`, `results` empty) only when the requested `eventId` doesn't exist, or none was given and no event is racing or in progress.

```http
GET /boards/now-next?eventId=7
```
**200 OK** — `{ "eventId": 7, "eventName": "Club Round 3", "currentRace": {...} | null, "nextRace": {...} | null, "lastCompletedRace": {...} | null }`. Each race is `{ "raceId": 501, "label": "Qualifying 1 — Stock Buggy — Heat 2", "roundType": "QUALIFIER", "roundNumber": 1, "className": "Stock Buggy", "heatNumber": 2, "finalLetter": null, "status": "RUNNING" }`. `currentRace` is the `RUNNING` race, falling back to a `STOPPED` one; `nextRace` is a race already called to the grid, else the first `PENDING` race in run order (so a race the director skipped ahead to shows once its grid is called); `lastCompletedRace` is the most recently finished.

```http
GET /boards/results?eventId=7
```
**200 OK** — `{ "eventId": 7, "eventName": "Club Round 3", "race": {...} | null, "results": [ResultRow] }`: the last finished race and its result snapshot rows (the same rows as `GET /results/{raceId}`). `results` is empty until the snapshot is written.

```http
GET /boards/qualifying?eventId=7
```
**200 OK** — `{ "eventId": 7, "eventName": "Club Round 3", "tables": [QualifyingTable] }`: the qualifying standings per class, in the same shape as the race control qualifying table, for the Qualifying tab of the public page at `/results`. Event resolution is the same as the other boards. Names follow the public name rule. `tables` is empty when no event is found. Each row has `rounds`, the driver's place in each finished round in round order as `{ "place": 2, "counted": false }` (`counted` is false for a dropped round), and is empty unless the class ranks round by round.

```http
GET /boards/finals?eventId=7
```
**200 OK** — `{ "eventId": 7, "eventName": "Club Round 3", "classes": [ { "eventClassId": 1, "className": "1/10 Buggy", "finalsFinished": 2, "finalsTotal": 3, "finals": [ { "letter": "A", "status": "FINISHED", "results": [ResultRow], "legs": {...} | null } ] } ] }`, for the Finals tab of the public page at `/results`. Each class lists its finals in letter order (the zombie round is not one); a class with no finals yet is left out. `results` is the finished final's result rows, empty until it has finished. `legs` is the A final's combined result (the same shape as `GET /race-control/event/{eventId}/final-legs`) when it is run in legs, and is then the final's order; `results` holds leg 1's. A class that runs its finals in rounds lists each round's finals with `finalsRound`, and has `rounds`, the combined result (the shape of `final-rounds`), else null. Event resolution is the same as the other boards, and names follow the public name rule. `classes` is empty when no event is found.

```http
GET /boards/podium?eventId=7
```
**200 OK** — `{ "eventId": 7, "eventName": "Club Round 3", "classes": [ { "eventClassId": 1, "className": "1/10 Buggy", "complete": true, "aFinalAbandoned": false, "podium": [ { "position": 1, "driverName": "Ann Racer", "carNumber": "1" } ], "categoryLeaders": [ { "category": "Junior", "driverName": "Di Young", "carNumber": "4", "overallPosition": 4 } ] } ] }`, for the Podium tab of the public page at `/results`. `podium` is the first three of the class's finished A final (the combined order when it is run in legs), empty until the A final has finished. `categoryLeaders` has, for each category tag held by a finisher, the best-placed driver among the class's finals taken together (A, then B and so on); `complete` is false while any final of the class is still to finish, so the leaders are the best so far. A class with no finished final is left out. Event resolution is the same as the other boards, and names follow the public name rule.

```http
GET /boards/races/{raceId}/live-timing
```
**200 OK** — the race's current live timing rows (the same shape as the `/topic/race/{raceId}/timing` frames), or `[]` before the first passing. Boards, and the race control and referee live timing panels, use it once to fill the table, then follow STOMP.

```http
GET /boards/races/{raceId}/sectors
```
**200 OK** — the race's sector times where the club has split decoders (#676): `{ "sectorCount": 3, "overallBestMs": [4000, 4800, 6000], "rows": [ { "entryId": 31, "lapNumber": 2, "lastMs": [4000, 4900, 6100], "bestMs": [4000, 4800, 6000] } ] }`. `sectorCount` is one more than the enabled split decoders and 0 when there are none, so a page shows no sector columns. `lastMs` is the car's latest lap that had every split, `bestMs` its fastest time in each sector, `overallBestMs` the fastest of anyone (null until someone has a time). Rows are empty until a car has a lap with every split, and for a race that is not the latest with sector times. The same board is sent on `/topic/race/{raceId}/sectors` after each such lap, and an empty board when the race is put back to pending.

```http
GET /boards/races/{raceId}/sector-results
```
**200 OK** — the sector times saved when the race finished (#676): `{ "sectorCount": 3, "overallBestMs": [4000, 4800, 6000], "drivers": [ { "entryId": 31, "bestMs": [4000, 4800, 6000], "laps": [ { "lapNumber": 2, "sectorMs": [4000, 4900, 6100] } ] } ] }`. `sectorCount` is 0 (and `drivers` empty) when the race has none, which is every race at a club with one decoder. Anonymous, like the other board reads.

```http
GET /boards/races/{raceId}/battles
```
**200 OK** — the cars running close together in the race, as the timing laptop works them out (#505): `[ { "cars": [ { "entryId": 31, "position": 4, "driverName": "Sam Second", "carNumber": "4" }, { "entryId": 22, "position": 5, "driverName": "Ann Racer", "carNumber": "9" } ], "links": [ { "gapMs": 800, "ratePerLapMs": -350, "trend": "CLOSING", "gainingFast": true } ], "gainingFast": true } ]`. Each element is one battle (two cars) or a train (three or more, each close to the next). `cars` run from the front to the back and `links` has the gap between each car and the one behind, so one entry fewer. `gapMs` is the gap in the order as of the car behind's last crossing, time penalties included. `ratePerLapMs` is how much the gap changes each of that car's laps, negative while closing, and null until two of its laps have been seen. `trend` is `CLOSING` or `GROWING` beyond 150 ms a lap, `HOLDING` between, `UNKNOWN` before there is a rate; `gainingFast` is a closing rate of 300 ms a lap or more. A battle is two adjacent cars on the same lap within the club's battle gap (2 s unless the club has changed it under Club, Live timing), kept for two laps after they drop outside it. Groups with a car gaining fast come first, then by the tightest gap. `[]` when no cars are close or the race has no live timing. The same list is sent on `/topic/race/{raceId}/battles` after every update to the order, and an empty list when a battle ends or the race is released, so an app can subscribe instead of polling.

```http
GET /boards/settings
```
**200 OK** — `{ "closeGapMs": 1000, "lateMarginMs": 1000, "truncateToHundredths": false, "hiddenRowIcons": [], "scaleCarImages": false }`, the club's thresholds the boards draw with (#505), and whether times are shown to hundredths: how near the car ahead is shown as close, and how far past its average lap a car is before its lap bar turns red. The address option `close=` on a board still wins over `closeGapMs`. `scaleCarImages` is true while the experimental switch `liveCarImages` is on: the Live Race board then draws large car photos sized to the heat. The battle thresholds are applied by the timing laptop and are not here.

```http
GET /boards/races/{raceId}/clock
```
**200 OK** — `{ "raceId": 412, "status": "RUNNING", "elapsedMs": 183400, "durationMs": 300000, "remainingMs": 116600, "running": true, "staggerIntervalMs": 5000, "startLineToLoopMs": 0 }`, for the streaming overlay at `/boards/overlay`. `elapsedMs` is race time so far, not counting time stopped; while `running` is true a client counts on from it locally. `durationMs` and `remainingMs` are null when the race's format sets no length. For a race the app hasn't seen change since it started, the time is worked out from its start and finish times, so a stop before the restart isn't allowed for. `staggerIntervalMs` is the gap between one car's call and the next in grid order for a stagger start (0 for any other start): car `n`, counting from 0 in grid order, is due at `n * staggerIntervalMs` on the clock, and a crossing before that plus `startLineToLoopMs` is a jump start. Both are added in this answer only. **404** for an unknown race.

```http
GET /boards/races/{raceId}/round-fastest-lap
```
**200 OK** — `{ "lapMs": 18500, "driverName": "Sam Second" }`, the fastest lap in the other finished heats of the race's round and class, for the overlay's stats ticker. Names follow the public name rule. Both fields are null when no other heat has finished.

```http
GET /boards/races/{raceId}/highlights
```
**200 OK** — `{ "heat": S, "round": S }` where `S` is `{ "gained": M, "lost": M, "avg3": M, "avg5": M }` and `M` is `{ "driverName": "Ada Lovelace", "value": 3 }` or null. The standouts of the heat (live while it runs, from its stored result once finished) and of the round (every other finished heat of the round and class plus this one), for the overlay's ticker. `gained` and `lost` count places against the grid (a car with no grid place counts for neither); `avg3` and `avg5` are the best average lap, in milliseconds, over three and five laps in a row (an unknown lap time breaks a run; a stored result from before lap times were kept gives none). A mark is null when nobody earned it. Names follow the public name rule.

```http
GET /boards/races/{raceId}/position-history
```
**200 OK** — `[ { "lap": 1, "entryId": 31, "position": 2 }, ... ]`, the place each car held at the moment the leader completed each lap so far, for the live position chart. Every car that has completed a lap is ranked at every lap (laps completed, then when it last crossed), so a car that stopped or was lapped steps down as it is passed and no two cars share a place. `[]` for a race with no live state (not started, or finished: its stored result has the history). If a marshal adjustment has changed any car's lap count the crossing order can't be trusted, so every place is the car's current position.

```http
GET /boards/races/{raceId}/media
```
**200 OK** — `[ { "entryId": 31, "headshotUrl": "/storage/photos/9f2c….jpg", "carPhotoUrl": null, "sponsors": ["Acme Tyres"] } ]`, the pictures and driver sponsors the public may see for the cars in a race (#520), in grid order. Cars with nothing to show are left out, and a driver whose name is set to initials only or hidden is always left out (#265).

Officials manage them under `/api/v1/admin`: `GET /competitors/{id}/media` (any official; `{ headshotUrl, sponsors }`), `PUT /competitors/{id}/media/sponsors {names}` (up to 5, 100 characters each), `PUT` and `DELETE /competitors/{id}/media/headshot` (multipart `file`, PNG or JPEG up to 2 MB; a PNG keeps its transparency, which is how a photo with its background removed in the browser arrives), and `GET`, `PUT` and `DELETE /entries/{id}/car-photo`. Changes are ADMIN or RACE_DIRECTOR and audited; 400 for a bad file or list, 404 for an unknown competitor or entry.

```http
GET /boards/sponsors?eventId={id}&themeId={id}
```
**200 OK** — `[ { "id": 3, "name": "Acme Hobbies", "logoUrl": "/storage/sponsors/3-1761400000000.png" } ]`, the event's sponsors in display order, for the overlay's sponsor bar (#518). `logoUrl` is null for a sponsor without a logo. `[]` when the event has none. `eventId` defaults to the event racing now. With `themeId` (the overlay opened with `?look=ID`) the overlay theme's own sponsors come back instead when it has any; a theme that is gone or has none falls back to the event's.

Officials manage them under `/api/v1/admin/events/{eventId}/sponsors`: `GET` (any official), `POST {name}` (201), `PUT /{id} {name}`, `PUT /order {ids}`, `DELETE /{id}` (204) and `PUT /{id}/logo` (multipart `file`, PNG or JPEG up to 2 MB), all ADMIN or RACE_DIRECTOR and audited. 400 for a blank name or a bad logo, 404 for an unknown event or sponsor.

An overlay theme's sponsors are managed the same way under `/api/v1/admin/overlay-themes/{themeId}/sponsors` (`GET` for any official; changes ADMIN or RACE_DIRECTOR, audited as `OVERLAY_THEME_SPONSOR_*`); 404 for an unknown theme or a sponsor of another theme.

```http
GET /boards/ticker?eventId={id}
```
**200 OK** — `{ "nextRace": "Qualifying 2 — Buggy — Heat 1", "nextDrivers": ["Ann Racer"], "marshals": ["Bob Racer"], "marshalsPending": false, "topQualifiers": [ { "className": "Buggy", "driverName": "Ann Racer", "bestLapMs": 18500 } ] }`, for the overlay's scrolling ticker. `nextDrivers` are in grid order; `marshals` are the drivers of the race before the next one (for the first race of an event, the last race of its own round); for a final that takes bump-ups, `marshals` is empty and `marshalsPending` is true until the final below finishes, and then it leaves out the drivers who moved up; `topQualifiers` has a class once it has finished a qualifying heat. Names follow the public name rule. `eventId` defaults to the event racing now.

**Anonymous STOMP.** A client may `CONNECT` to `/ws/timing` with no `Authorization` header. Such a session may only `SUBSCRIBE` to `/topic/race/{raceId}/timing`, `/topic/race/{raceId}/state`, `/topic/race/{raceId}/battles` and `/topic/race/{raceId}/sectors`; any other subscription and every `SEND` is dropped. A `CONNECT` carrying a token that does not validate is still refused.

---

## Admin — Backups

`ADMIN` only. The app also backs up by itself when an event is marked `COMPLETED` and every night (see `docs/development.md` → Backups).

```http
GET /api/v1/admin/backups
```
**200 OK** — `{ "directory": "/media/usb/rctiming", "backups": [BackupFile] }`, newest first. Each `BackupFile` is `{ "name": "rctiming-20261004-220000-day-close.db", "sizeBytes": 3145728, "createdAt": "2026-10-04T22:00:00Z", "reason": "day-close" }`; `reason` is `manual`, `nightly` or `day-close`.

```http
POST /api/v1/admin/backups
```
**201 Created** — the new `BackupFile`. Safe while a race is running. **500** with a `detail` message when the backup folder can't be written (missing, read-only or full).

```http
GET /api/v1/admin/backups/{name}/download
```
**200 OK** — the backup file as an attachment. **404** when `name` is not one of the listed backups. The file is the whole database, so it is admin only and sent with `Cache-Control: no-store`; the request is recorded in the audit log as `BACKUP_DOWNLOADED`.

---

## Admin — Officials

`ADMIN` only. Officials are never deleted, only disabled, so their name stays on everything they did. Every change is logged with who made it.

```http
GET /api/v1/admin/officials
```
**200 OK** — `[Official]`, the ones who can sign in first, then by name. Each `Official` is `{ "id": 2, "email": "rob@club.example", "firstName": "Rob", "lastName": "Smith", "roles": ["RACE_DIRECTOR", "REFEREE"], "enabled": true, "disabledAt": null, "createdAt": "2026-10-01T18:00:00Z" }`.

```http
POST /api/v1/admin/officials
{ "email": "rob@club.example", "firstName": "Rob", "lastName": "Smith", "password": "at-least-8", "roles": ["RACE_DIRECTOR"] }
```
**201 Created** — the new `Official`, who can sign in straight away. **400** for a missing field, a password under 8 characters or no roles; **409** when the email is already used.

```http
PUT /api/v1/admin/officials/{id}/roles      { "roles": ["ADMIN", "REFEREE"] }
PUT /api/v1/admin/officials/{id}/password   { "password": "at-least-8" }
POST /api/v1/admin/officials/{id}/disable
POST /api/v1/admin/officials/{id}/enable
```
`roles`, `disable` and `enable` answer **200 OK** with the updated `Official`; `password` answers **204 No Content**. Setting a password or disabling signs the official out of every session: their refresh tokens are revoked, their live timing (STOMP) connections are closed straight away and can't reconnect with a token issued before the change, and an access token they already hold works for REST calls for at most 15 minutes. **409** with a `detail` when the change would leave no admin who can sign in, or when an admin disables themselves. **404** for an unknown id.

```http
GET /api/v1/admin/officials/changes?before=7&size=50
```
**200 OK** — changes, newest first, one page at a time. `size` is 50 unless given (at most 200); `before` is the id of the oldest change already shown, so the page after it comes back, and leaving it out starts at the newest. A page shorter than `size` is the last. Each change: `[{ "id": 7, "at": "2026-10-04T19:12:00Z", "officialId": 2, "officialName": "Rob Smith", "action": "ROLES_CHANGED", "detail": "RACE_DIRECTOR → ADMIN, RACE_DIRECTOR", "actorId": 1, "actorName": "Dave Admin" }]`. `action` is `ADDED`, `ROLES_CHANGED`, `PASSWORD_SET`, `DISABLED` or `ENABLED`. `actorId` and `actorName` are null for a change made with `reset-admin-password`.

---

## Admin — Audit log

`ADMIN` only. Every action an official takes that changes data, and the system's own background changes, is one row (see AUDIT-01 in [REQUIREMENTS.md](REQUIREMENTS.md)). Rows are only ever added.

```http
GET /api/v1/admin/audit?entityType=race&raceId=42&from=2026-10-04T00:00:00Z&page=0&size=50
```

Newest first. Every filter is optional and the ones given must all match: `entityType`, `entityId` (text, since an id can be an email), `action` (such as `RACE_STARTED`), `actorUserId`, `eventId`, `raceId`, `from` (inclusive) and `to` (exclusive), both ISO date-times. `size` is 50 unless given and at most 200. **200 OK**:

```json
{
  "entries": [{
    "id": 311, "at": "2026-10-04T19:12:00Z", "actorUserId": 1, "actor": "Dave Admin <dave@example.com>",
    "source": "UI", "action": "RACE_STARTED", "entityType": "race", "entityId": "42", "eventId": 7, "raceId": 42,
    "summary": "Started heat 1 (race 42)", "before": "GRID", "after": "RUNNING"
  }],
  "total": 1, "page": 0, "size": 50
}
```

`source` is `UI` (a request through the app), `CLI` (a command line tool, with `actorUserId` null and `actor` like `cli:rob`) or `SYSTEM` (a background job, `actor` like `system:bump-up`). `before` and `after` are the stored JSON values, or null. There is no screen for the log yet; the referee view shows a race's own history from `GET /api/v1/race-control/race/{raceId}/history`, and an admin sees an entry's on the entry list.

---

## Admin — Results to RaceHub

`ADMIN` only. Exports are queued and sent by the app itself; see [results-export-v1.md](results-export-v1.md) for the file and when it is sent.

```http
GET /api/v1/admin/results-exports
```
**200 OK** — `{ "sendingEnabled": true, "resultsUrl": "https://racehub.example/api/rctc/v1/results", "raceHubUrl": "https://racehub.example", "addressSource": "SETTINGS_FILE", "missingSettings": [], "keySource": "SETTINGS_FILE", "publishTarget": "RACEHUB", "chosenTarget": null, "exports": [Export] }`, the newest 100 first. `publishTarget` is where results are published now and `chosenTarget` is the club's own choice, null when it has not made one (see below). `resultsUrl` is where results are sent: RaceHub's address plus `/api/rctc/v1/results`. `raceHubUrl` is that address in use and `addressSource` where it comes from: `SAVED` (set with `PUT /admin/racehub/address`), `SETTINGS_FILE` (`rctiming.racehub.url`), `SEPARATE` (the older results and events addresses, used only while neither is set) or `NONE`. `sendingEnabled` is false until both the RaceHub address and key are set, and exports wait until then; `missingSettings` names what is still needed. `keySource` is where the RaceHub key comes from: `SAVED` (set below), `SETTINGS_FILE` or `NONE`; the key itself is never returned. Each `Export` is `{ "id": 9, "eventId": 21, "eventName": "Club Round 3", "revision": 3, "reason": "CORRECTION", "status": "FAILED", "attempts": 2, "nextAttemptAt": "2026-10-18T15:50:00Z", "lastError": "RaceHub answered 503: ...", "createdAt": "2026-10-18T15:43:02Z", "sentAt": null }`. `reason` is `RACE_FINISHED`, `CORRECTION` or `DAY_CLOSE`; `status` is `QUEUED`, `FAILED`, `SENT` or `SUPERSEDED`.

```http
PUT /api/v1/admin/results-exports/key
```
Body `{ "key": "the-key-from-racehub" }`. **200 OK** — the same body as the list. Saves a new RaceHub key, encrypted in a `racehub-key` file in the data folder (not the database), and gives it to the entry feeds that point at RaceHub's host. It wins over `rctiming.racehub.token` and is used by the next request to RaceHub, with no restart, so a key can be rotated. **400** for a blank key or one with spaces. Audited as `RACEHUB_KEY_CHANGED`, never with the key.

```http
DELETE /api/v1/admin/results-exports/key
```
**200 OK** — the same body as the list. Forgets the saved key so the settings file's applies again (the RaceHub entry feeds are given that key too). Audited as `RACEHUB_KEY_CLEARED`.

```http
PUT /api/v1/admin/results-exports/target
```
Body `{ "target": "RACEHUB" }`, where `target` is `NONE`, `RACEHUB`, `SITE` or `BOTH`, or null to clear the choice. **200 OK** — the same body as the list. With no choice, results go to RaceHub when a RaceHub address is set (in this panel or the settings file) and nowhere otherwise. Only `RACEHUB` and `BOTH` queue exports for RaceHub; `SITE` is the results site: it queues nothing for RaceHub, and the pages are built from `GET /api/v1/admin/results-site.zip` or written to `rctiming.results-site.directory`. Exports already waiting are still sent. **400** for any other value. Audited as `RESULTS_PUBLISH_TARGET_CHANGED`.

```http
POST /api/v1/admin/results-exports/{id}/retry
```
**204 No Content** — a waiting or failed export is sent with the next batch instead of waiting out its backoff. A sent or superseded one is left alone. **404** for an unknown id.

```http
POST /api/v1/admin/events/{eventId}/results-export/reupload
```
**202 Accepted** — `{ "exportId": 12, "revision": 4 }`. Builds the event's results as they stand now and queues them for RaceHub again, replacing any export of that event still waiting; the sender takes it on its next pass. Sent with reason `DAY_CLOSE`. Repeating it is safe: each call takes the next revision and RaceHub keeps the highest. The queued export is forced: if RaceHub answers that it ignored it because it already holds that revision or a higher one (RCTC reinstalled or reset), the sender queues the event again one above RaceHub's revision, audited as `RESULTS_EXPORT_REBASED`. An export that is not forced and is ignored fails with the revision RaceHub holds in its error. Audited as `RESULTS_EXPORT_REUPLOADED`. **404** for an unknown event; **409** when the event did not come from RaceHub or the club's publishing choice leaves RaceHub out.

```http
GET /api/v1/admin/events/{eventId}/results-export
```
**200 OK** — the event's results as they stand now, as a Results Export v1 document, with `Content-Disposition: attachment; filename="results-event-{eventId}-r{revision}.json"`. Works for any event, imported from RaceHub or not, and queues nothing. **404** for an unknown event.

---

```http
GET /api/v1/admin/results-site.zip
```
`ADMIN` only. The results site (#359) as a zip of static web pages (`index.html` and `events/<id>.html`), built now from every event's Results Export v1 document, so it carries display names, positions, laps, times, penalties and championship standings but no lap-by-lap times. Available whatever the publish choice is. **200 OK** with `application/zip`.

## Race control — Live feed

See [live-feed-v1.md](live-feed-v1.md) for what is sent and when. Any official may read; only `RACE_DIRECTOR` or `ADMIN` may change an event's setting.

```http
GET /api/v1/race-control/live-feed/status
```
**200 OK** — `{ "state": "CONNECTED", "relayHost": "relay.example", "missingSettings": [] }`. `state` is `NOT_SET_UP` (the relay address or key is missing, named in `missingSettings`), `IDLE`, `CONNECTING`, `CONNECTED` or `RECONNECTING`. The same object is pushed to `/topic/system/live-feed-status` whenever the state changes.

```http
GET /api/v1/race-control/events/{eventId}/live-feed
PUT /api/v1/race-control/events/{eventId}/live-feed   { "enabled": true }
```
**200 OK** — `{ "enabled": true }`: whether the event's races are sent. **404** for an unknown event; **403** for a `PUT` by a referee.

---

## Race control — Auto run

Runs an event's races one after another (#338). Any official may read; only `RACE_DIRECTOR` or `ADMIN` may change it. Every call answers with the state: `{ "eventId": 1, "armed": true, "phase": "WAITING", "nextRaceId": 12, "nextRaceLabel": "Qualifying 2 — Buggy — Heat 1", "startAt": "2026-10-17T10:03:00Z", "heldReason": null, "heldMessage": null, "gapSeconds": 180, "holdBeforeFinals": true, "autoStart": false }`. `phase` is `WAITING` (counting to the start), `RACING` (waiting for a race under way) or `HELD` (`heldReason` is `FINALS`, `SPAN_HANDOVER` (the day plan waits for the director to confirm the next span; `heldMessage` is its name), `NO_DRIVERS` or `REFUSED`), and null when auto run is off.

```http
GET  /api/v1/race-control/events/{eventId}/auto-run
POST /api/v1/race-control/events/{eventId}/auto-run/go          (switches on, or resumes after a hold)
POST /api/v1/race-control/events/{eventId}/auto-run/stop
POST /api/v1/race-control/events/{eventId}/auto-run/skip-to     { "seconds": 30 }
PUT  /api/v1/race-control/events/{eventId}/auto-run/settings    { "gapSeconds": 180, "holdBeforeFinals": true, "autoStart": true }
GET  /api/v1/race-control/events/{eventId}/day-progress          (day planner: current span, ahead/behind plan, estimated end; { "planned": false } when the event has no plan)
POST /api/v1/race-control/events/{eventId}/day-progress/spans/{spanId}/skip   (RACE_DIRECTOR or ADMIN: abandons the span's races not yet on the grid; { "abandoned": n }; 409 when none left)
```
**404** for an unknown event; **403** for a change by a referee; **400** for a gap outside 0 to 3600 seconds. The state is pushed to `/topic/event/{eventId}/auto-run` whenever it changes. The announcements go out on the next race's `/topic/race/{raceId}/audio` (which also carries the announcer cues described under race control audio) as `{ "type": "next-race-warning", "text": "…" }`, `{ "type": "auto-run-held", "text": "…" }` and `{ "type": "start-countdown", "seconds": 10 }`.

---

## Admin — Secure connection (HTTPS)

Administrators only. HTTPS runs beside HTTP when `rctiming.https.enabled=true`; see [installing.md](installing.md#secure-connection-https).

```
GET  /api/v1/admin/tls
POST /api/v1/admin/tls/regenerate-server
POST /api/v1/admin/tls/regenerate-ca
```

All three return the state: `enabled`, `port`, `urls`, `names` (what the server certificate covers), `caExpires`, `serverExpires` and `caFingerprint` (SHA-256). The two `POST`s make a new server certificate signed by the same club authority, or a new authority and server certificate (devices must then install the new authority); both answer 409 when HTTPS is off and write an audit row.

Anyone on the venue network can download the club authority's certificate (the public part only) from `GET /api/v1/about/ca.crt`, a PEM file sent as an attachment. It answers 404 when HTTPS is off. `GET /api/v1/about` also returns `httpsEnabled` and `httpsAddresses`.

## Admin — Club settings file

Administrators only (#510).

```
GET  /api/v1/admin/club/settings/export
POST /api/v1/admin/club/settings/import?apply=false
PUT  /api/v1/admin/tls/setting
```

`export` downloads a JSON file with `format` `rctc-club-settings`, `version` 1 and the sections `club`, `audio` (without horn sound files), `voiceId`, `liveTiming`, `decoder`, `resultsPublishTarget`, `privacyNotice` and `governingBodies`. A missing section is left alone on import.

`import` takes that file as the body. With `apply=false` (the default) it changes nothing and answers the sections in the file as `[{name, summary, changes}]`; with `apply=true` it applies them in one transaction, each through the same checks and audit rows as the Club page, and answers the same list. 400 for a file that is not a settings file, is another version, or holds an invalid setting; then nothing is changed.

`PUT /api/v1/admin/tls/setting` takes `{enabled, port?}` and writes `rctiming.https.enabled` and `rctiming.https.port` to `application.properties` in the data folder; it takes effect at the next restart. 400 for a port outside 1 to 65535 or the same as the plain HTTP port. The state answered by `GET /api/v1/admin/tls` gains `switchedOn`, `configuredPort` and `restartNeeded`.

## Error responses

All errors use [RFC 9457 Problem Details](https://www.rfc-editor.org/rfc/rfc9457):

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Invalid timezone: Europe/Londonn"
}
```

Validation errors include a field-level `errors` map:
```json
{
  "status": 400,
  "errors": {
    "name": "must not be blank",
    "email": "must be a well-formed email address"
  }
}
```
