# Live updates over STOMP: the contract

The app pushes live data to browsers and tools over STOMP on a WebSocket at `/ws/timing` (native WebSocket, no SockJS).
This page lists every topic, who may subscribe and what it carries. `StompContractTest` fails if a topic is added to
the hubs, renamed or opened to a different audience without this page changing, so the **topics and audiences** here are
what runs. The payload column is written from the code and is not checked by a test yet (see the end).

## Connecting

- **Anonymous:** send `CONNECT` with no `Authorization` header. An anonymous session may `SUBSCRIBE` to the topics marked
  *anonymous* below and may never `SEND`.
- **An official:** send `Authorization: Bearer <access token>` in the `CONNECT` frame (not on the HTTP upgrade). An
  official may subscribe to every topic, whatever their role. A disabled account, or a token issued before a sign-out, is
  refused.
- An API token (`rct_...`, see `docs/api.md`) is not accepted here.

The server only publishes: no topic accepts messages from a client.

## Rules for clients

- Most topics send the **whole current state**, not a change, so a client that misses a message is right again at the
  next one. Topics that are one-off events say so.
- A topic is only sent while its race or event has something to say. On connecting, fetch the current state from the REST
  API (see `docs/api.md`) and then follow the topic.
- Fields may be added to a payload; a client must ignore fields it does not know. A field is never renamed or removed
  without a new API version.
- Durations are milliseconds. Fields ending `AtMs`, `EpochMs` or named `at`, and `lastPassingTimeMs`, are wall-clock
  times in epoch milliseconds. A `Long` or `Integer` field is `null` when it has no value (the leader has no gap).
- A frame is sent as soon as the server has it, except `state` and `bump-up-alert`, which go out only once the change
  that caused them is saved. A client that refetches over REST on any other topic can read data a moment older than the
  frame.
- Topics that carry an event, not state, and are never repeated: `state`, `marshal`, `unknown-transponder` (each
  crossing), `ignored-lap`, `featured`, `bump-up-alert`, `audio` and `driver-cues`. A client that misses one does not get it again.

## Race topics, `/topic/race/{raceId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `timing` | anonymous | list of live rows (below) | the whole table, after each passing, marshal lap, penalty, transponder link or swap, and also from the clock when a derived value changes (pace, signal lost, close), so expect frames with no passing |
| `state` | anonymous | `{raceId, newStatus}`, a race status | when a race changes state, once the change has been saved |
| `battles` | anonymous | list of battle groups `{cars, links, gainingFast}` | as cars run close together, the whole list |
| `sectors` | anonymous | `{sectorCount, overallBestMs, rows}` | only where the club has split decoders |
| `featured` | anonymous | `{raceId, entryId, source, holdMs}` | one-off: the race director picks a driver for the streaming overlay |
| `marshal` | officials | `{raceId, entryId, transponderNumber, lapDelta, actingUserName, adjustedAtEpochMs}` | one-off: a marshal lap given or taken away |
| `unknown-transponder` | officials | `{raceId, transponderNumber, passings, seenAtMs}` | each crossing of a number that matched no entry, or more than one |
| `wrong-heat` | officials | list of `{transponderNumber, entryId, driverName, carNumber, heat, passings, status}` (`carNumber` is a number here, a string elsewhere; `status` is `OPEN`, `APPROVED` or `DISAPPROVED`) | the whole list of cars seen in a heat they are not in |
| `warmup` | officials | `{raceId, seenEntryIds}` | cars of a race on the grid the decoder has seen, the whole list |
| `jump-start` | officials | list of `{entryId, driverName, carNumber, earlyMs, dismissed}` | cars that jumped a stagger start, the whole list |
| `ignored-lap` | officials | `{transponderNumber, driverName, carNumber, sinceMs, minimumMs, atMs}` | one-off: a crossing ignored as sooner than the car's minimum lap |
| `bump-up-alert` | officials | `{finishedRaceId, promotedEntryIds}` | one-off: drivers promoted when a lower final finishes |
| `audio` | officials | an object with a `type`: `cue` (with `kind`, text, clip, route, horn) for grid calls, horns, countdown and finish; `running-order` (with `positions`); or an auto run message such as `next-race-warning` (with `text`) | one-off: the cues the server decides; the announcer's browser only plays them. Switch on `type`, not `kind`: only `cue` has a `kind` |

A live row has: `entryId, driverName, carNumber` (a string), `position, lapsCompleted, lastPassingTimeMs` (epoch), `lastLapMs,
bestLapMs, avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs, totalTimeMs, finished,
timePenaltyMs, startPosition, flyingLap, handLap` (the latest lap was counted by hand, or timed from a hand tap) and `derived` (nullable: `pace, lapState, lapElapsedMs, signalLost,
predictedLaps, placesGained, close, closeGapMs, windowEndsMs`).

`driverName` is the club's public name, for officials as well as spectators (this topic is the same frame for both). The
name is fixed when the race is loaded: a name changed to initials-only mid-race shows on the topics from the next time
the race is loaded.

Battle groups: `cars` are `{entryId, position, driverName, carNumber}`, `links` are `{gapMs, ratePerLapMs, trend,
gainingFast}`. Sector rows are `{entryId, lapNumber, lastMs, bestMs}`.

## Event topics, `/topic/event/{eventId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `driver-cues` | anonymous | `{type, id, at, entryId, kind, segments}` | one-off: a spoken call for one driver's phone. Every car's cues are sent to every subscriber and the phone filters on its own entry id, so the cues (public names and gaps) of all cars in the event are readable |
| `auto-run` | officials | the event's auto run state (typed, `AutoRunService.AutoRunState`; its fields are not pinned by a test) | whenever it changes, the whole state |

## Practice topics, `/topic/practice/{sessionId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `timing` | officials | list of `{position, transponderNumber, userId, racerName, laps, bestLapMs, bestConsecutiveNMs, lastLapMs, runs, isUnknown, matchNote, suggestionCount, notEntered}` (the last three are set only while the experiment *Match practice drivers from history* is on, #1177: `matchNote` says where a name chosen from history came from, `suggestionCount` is how many drivers could own an unknown car, `notEntered` marks a car off the session's event entry list) | the whole table |
| `ignored-lap` | officials | as the race topic, `carNumber` always null | one-off: a crossing ignored as sooner than the club's minimum lap |
| `unknown-transponder` | officials | list of transponder numbers | the whole set seen but not linked |

## System topics

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `/topic/system/decoder-status` | officials | `{decoderState, clock}` | when the decoder connects or drops, and as its clock health changes |
| `/topic/system/decoder-signal` | officials | `{health, passing}`, one of them set per message: `health` is `{noiseDbfs, dcOffset, framesReceived, framesProcessed, jitterP95Ms}`, `passing` is `{transponderNumber, rssiDb, merDb, hitCount, passDurationUs}`; both null means cleared | OpenStint decoders only: a health reading about once a second and one message per passing. An RC-4 club only ever sees the "cleared" message, sent when the decoder settings change |
| `/topic/system/live-feed-status` | officials | `{state, relayHost, missingSettings}` | when the live feed's connection to its relay changes |

## How far the payloads are pinned

Every payload is now a typed class, so a field cannot be renamed by accident. The payloads that used to be built as maps
(`unknown-transponder`, `warmup`, `bump-up-alert` and the auto-run audio cues) have a test, `StompPayloadJsonTest`, that
compares their JSON with the field names above. The audio and driver-voice payloads are read by the announcer's and
drivers' browsers, so they serialise exactly as before. Nothing yet checks the topics' payloads against a published
schema.
