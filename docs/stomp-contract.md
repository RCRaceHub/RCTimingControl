# Live updates over STOMP: the contract

The app pushes live data to browsers and tools over STOMP on a WebSocket at `/ws/timing` (native WebSocket, no SockJS).
This page lists every topic, who may subscribe and what it carries. `StompContractTest` fails if a topic is added,
renamed or opened to a different audience without this page changing, so what is written here is what runs.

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
- Times are milliseconds unless the name says otherwise.

## Race topics, `/topic/race/{raceId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `timing` | anonymous | list of live rows (below) | after each passing and each marshal lap, penalty or transponder link, the whole table |
| `state` | anonymous | `{raceId, newStatus}`, a race status | when a race changes state, once the change has been saved |
| `battles` | anonymous | list of battle groups `{cars, links, gainingFast}` | as cars run close together, the whole list |
| `sectors` | anonymous | `{sectorCount, overallBestMs, rows}` | only where the club has split decoders |
| `featured` | anonymous | `{raceId, entryId, source, holdMs}` | one-off: the race director picks a driver for the streaming overlay |
| `marshal` | officials | `{raceId, entryId, transponderNumber, lapDelta, actingUserName, adjustedAtEpochMs}` | a marshal lap given or taken away |
| `unknown-transponder` | officials | `{raceId, transponderNumber, passings, seenAtMs}` | each crossing of a number that matched no entry, or more than one |
| `wrong-heat` | officials | list of `{transponderNumber, entryId, driverName, carNumber, heat, passings, status}` | the whole list of cars seen in a heat they are not in |
| `warmup` | officials | `{raceId, seenEntryIds}` | cars of a race on the grid the decoder has seen, the whole list |
| `jump-start` | officials | list of `{entryId, driverName, carNumber, earlyMs, dismissed}` | cars that jumped a stagger start, the whole list |
| `bump-up-alert` | officials | `{finishedRaceId, promotedEntryIds}` | one-off: drivers promoted when a lower final finishes |
| `audio` | officials | an announcer cue, an object with a `kind` | one-off: the cues the server decides (grid call, horns, countdown, finish, running order); the announcer's browser only plays them |

A live row has: `entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs, lastLapMs, bestLapMs,
avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs, totalTimeMs, finished,
timePenaltyMs, startPosition, flyingLap, derived`. Names on the anonymous topics follow the club's public-name setting.

## Event topics, `/topic/event/{eventId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `driver-cues` | anonymous | `{type, id, at, entryId, kind, segments}` | one-off: a spoken call for one driver's phone; the phone filters on its own entry id |
| `auto-run` | officials | the event's auto run state | whenever it changes |

## Practice topics, `/topic/practice/{sessionId}/...`

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `timing` | officials | list of `{position, transponderNumber, userId, racerName, laps, bestLapMs, bestConsecutiveNMs, lastLapMs, runs, isUnknown}` | the whole table |
| `unknown-transponder` | officials | list of transponder numbers | the whole set seen but not linked |

## System topics

| Topic | Who | Payload | Sent |
|---|---|---|---|
| `/topic/system/decoder-status` | officials | `{decoderState, clock}` | when the decoder connects or drops, and as its clock health changes |
| `/topic/system/live-feed-status` | officials | `{state, relayHost, missingSettings}` | when the live feed's connection to its relay changes |

## What is not yet pinned

The `audio`, `driver-cues` and `auto-run` payloads, and the maps on `unknown-transponder`, `warmup` and `bump-up-alert`,
are built in code without a typed class, so their field lists above come from reading the code, not from a schema.
Giving each a class (without changing a field name) is the next step of #1052; the audio and driver-voice payloads are
read by the announcer's and drivers' browsers, so they will only be given a class that serialises exactly as now.
