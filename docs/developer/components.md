# Components

One Spring Boot process, one SQLite file. The packages below are under `dev.monkeypatch.rctiming`.

```mermaid
flowchart LR
    subgraph venue[Venue network]
        dec[AMB decoder<br/>RC-4 text, TCP 5100<br/>or OpenStint, ZeroMQ 5556]
        sdec[Split-loop decoders<br/>RC-4 text, optional]
        br[Browsers<br/>race control, announcer, boards]
    end

    subgraph app[RCTimingControl process]
        direction TB
        dl[timing.DecoderListener<br/>Netty, own thread]
        sl[timing.split.SplitLoopListener<br/>one Netty source per split decoder]
        sts[timing.split.SectorTimingService<br/>sector times, timing thread]
        lss[timing.split.LiveSectorService<br/>last and best sectors per car]
        te[timingExecutor<br/>single timing thread]
        lts[timing.LapTimingService<br/>in-memory LiveRaceState]
        ltd[timing.LiveTimingDerived<br/>pace, no signal, predicted laps, places gained]
        ltt[timing.LiveTimingTicker<br/>once a second, sends on a flip]
        hub[timing.LiveTimingHub<br/>STOMP broadcast]
        api[api.*<br/>REST controllers]
        sec[security.*<br/>JWT filter and STOMP interceptor]
        dom[domain.*<br/>entities and jOOQ repositories<br/>write side]
        svc[service.*<br/>round generation, seeding, marshal, referee]
        qry[query.*<br/>jOOQ projections<br/>read side]
        sm[domain.race.RaceStateMachineService]
        rx[resultsexport.*<br/>outbox and sender]
        rs[resultsexport.ResultsSiteService<br/>static results pages]
        lf[livefeed.*<br/>publisher]
        ext[api.ext.*, apitoken.*<br/>token API, optional, off by default]
        bk[backup.*, retention.*]
        tls[infrastructure.tls.*<br/>club CA, server certificate,<br/>HTTPS connector]
        tlsfiles[(tls folder<br/>ca.p12, server.p12)]
        cs[domain.club.ClubSettingsService<br/>settings file export and import]
        props[infrastructure.settings.SettingsFile<br/>application.properties]
        scr[screens.*<br/>screen manager: ScreenMonitor,<br/>ScreenControlService, ScreenMessageService,<br/>ScreenMessageHooks, ScreenDiscovery]
        db[(SQLite file<br/>WAL, one writer + read pool)]
    end

    pis[EventScreenDisplay screens<br/>Raspberry Pis, viewer API v1]
    rh[RaceHub<br/>cloud]
    relay[Live feed relay<br/>remote viewers]

    dec -->|passings| dl --> te --> lts
    sdec -->|split passings| sl --> te --> sts
    lts -.->|LapPassingEvent| sts
    sts -->|SectorTimesEvent| lss --> hub
    ltt --> lts
    lts --> ltd
    lts --> hub -->|/topic/race/id/timing, battles, sectors| br
    br -->|REST + JWT| sec --> api
    tools[Outside tools<br/>website, stats, displays] -->|Bearer API token| sec --> ext
    ext --> qry
    ext --> scr
    ext -->|announcement cue| hub
    api --> svc --> dom --> db
    api --> sm
    api --> qry --> db
    sm --> dom
    sm -->|RaceStatusChangedEvent| rx
    sm -->|RaceStatusChangedEvent| lf
    sm -->|RaceStatusChangedEvent| rs
    rs -->|reads the export document| qry
    sm --> hub
    te -.->|finds the running race| dom
    lts -.->|resolves transponder to entry| dom
    rx -->|Results Export v1, HTTPS| rh
    rh -.->|Entry Export v1 file, imported by an official| api
    api -->|asks which events are ready, HTTPS, club key| rh
    lf -->|Live Feed v1, WebSocket| relay
    bk --> db
    api --> scr --> db
    scr -->|HTTP polls and commands, mDNS discovery| pis
    pis -.->|open board pages| br
    br -->|HTTPS, optional| tls
    tls --> tlsfiles
    api --> cs --> dom
    api -->|HTTPS switch, next start| props
    tls -.->|ca.crt download| api
```

## Reading the picture

- **Write side and read side.** Entities and their `@Repository` classes (`domain.*`) change data; `query.*` builds views in SQL. Both go through jOOQ. See [architecture](../architecture.md#cqrs-lite-split).
- **The timing thread.** The decoder thread only hands passings to `timingExecutor`; they are handled one at a time, in decoder order, and passings are applied only on that thread. Marshal laps, penalties and transponder links come from request threads, and `LiveRaceState`'s locking serialises them with the passings. Live positions are never written to the database during a race.
- **HTTPS.** When `rctiming.https.enabled` is on, `HttpsConnectorCustomizer` adds a second Tomcat connector beside HTTP. `TlsService` keeps a club certificate authority and a server certificate in the data folder's `tls` folder, re-issues the server certificate when the laptop gains a name or it nears expiry (checked every ten minutes), and tells the connector to reload. Only the authority's certificate is served, at `/api/v1/about/ca.crt`.
- **Screen manager.** `ScreenMonitor` polls every known screen's `/status` on virtual threads every five seconds and keeps the readings in memory; `ScreenControlService` sends pushes and controls outside any database transaction and records the outcome through `ScreenService`; `ScreenDiscovery` browses `_eventscreen._tcp` on each venue interface and parks unknown screens in `PendingScreens` (memory only) until an official adds them, unless `auto-add` is on. `ScreenMessageService` puts messages and banners on the screens the same way (all at once, one result per screen) and does "Finals are up" as a playlist push followed by an announcement on the screens that took it; the presets and hook switches live in `MessageSettingsService` (one JSON row, `display_message_settings`). `ScreenMessageHooks` listens, after commit, for the last qualifying heat finishing (`RaceStatusChangedEvent`) and for `FinalsPublished` (published by `FinalsLineupService.confirm`) and queues the opt-in sends on its own thread. Screens are keyed by the id they report, and the pages they are told to open use the server's venue-network addresses, never `localhost`.
- **Events.** `RaceStatusChangedEvent` is how the state machine tells audio, the race clock, the live feed, results export and practice that a race moved, without depending on them.
- **Announcer cues.** `AnnouncerCueService` turns `RaceStatusChangedEvent`s and `CarFinishedEvent`s (published by `LapTimingService` the first time a car's row is finished) into `AnnouncerCue`s on `/topic/race/{id}/audio`. Timed cues (stagger calls, countdown, final beeps, time up, next race) run on the service's own two-thread scheduler and are cancelled on a stop, finish or restart; the browser only plays what it receives. The end-of-time timer also publishes a `RaceTimeUpEvent` for a timed race with the horn and countdown off (#1066).
- **Token API (#750).** `ExtTokenFilter` runs after the JWT filter (which skips `/api/ext/`) and handles only `/api/ext/v1/**`: while `rctiming.public-api.enabled` is off it answers 404; otherwise it looks the bearer token up by its SHA-256 hash (`ApiTokenService`), refuses revoked or expired ones, counts the request against `ApiTokenRateLimiter` (one fixed minute window per token, a second tighter one for actions) and puts `API_TOKEN` and `SCOPE_<name>` authorities on the request. `SecurityConfig` has one rule per address and scope, with `denyAll` for the rest. `ExtReadController` calls `PublicDataService`, the same query the public API uses (its `entries` call, who is in each race, is the one place transponder numbers leave RCTC: `PublicRaceEntriesQuery` reads them and `PublicDataService` lists them for a token, or for an anonymous caller only when `anonymous-transponders` is on and the name is not restricted); `ExtScreenController` calls `ScreenMessageService`; `ExtAnnouncementController` calls `ExternalAnnouncementService`, which writes the audit row and then has `LiveTimingHub` send an `AnnouncerCue` of kind `announcement` on `/topic/race/{id}/audio`. Actors are recorded as `system:api-token:<name> (<prefix>)`. `PublicApiProperties` holds the switch and the limits.
- **Public practice.** `PublicPracticeController` (`GET /api/v1/boards/practice`, open like the other boards) calls `PublicPracticeService`, which picks the running practice session (else the newest stopped one) and maps `PracticeTimingService.getSnapshot` to `PublicPracticeRowDto`s, dropping unknown and unnamed cars and the transponder number. The `/practice` page polls it every 4 seconds; there is no WebSocket topic, so the anonymous topic whitelist is unchanged.
- **Driver voice (#1007).** `LapTimingService.sendRows` publishes a `TimingRowsSentEvent` with each table it sends. `DriverVoiceService` hands it to a per-race `DriverCueBuilder` (pure Java, one per race, remembers each car's laps, place, gaps and penalty from the previous table) and publishes the resulting `DriverCue`s on `/topic/event/{eventId}/driver-cues` through `LiveTimingHub`, so a phone subscribes once for the meeting. The topic is on the anonymous whitelist in `WebSocketJwtChannelInterceptor`. A cue is a list of segments (lap, best, position, ahead, behind, penalty, flag); the `/listen` page drops the segments the driver switched off and speaks the rest with the browser's speech synthesis. The race director's per-race off switch is in memory in `DriverVoiceService`.
