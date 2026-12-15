# OBS integration: race signals, scenes and horns

**Status: planned, not started. Nothing here is built.** Tracker [#1064](https://github.com/RCRaceHub/RCTimingControl/issues/1064). Researched on 2026-12-14 from the code and public OBS documentation. No part of it has been tried against a real copy of OBS.

The streaming overlay (`/boards/overlay`, #29) shows live timing in OBS. This page looks at the other direction: letting race events make OBS do something, starting with scene changes and the start and end horns.

**Direction:** an optional module with nothing on screen, which a club switches on or off. RCTC connects to OBS itself; the overlay is not involved. See [Activating it](#activating-it). The [draft setup guide](setup-guide.md) walks through both sides, with mock-ups of the screens.

## What we want

1. The stream **changes scene** by itself: a waiting screen between races, the live view while one is on.
2. Viewers **hear** the start and end horns.
3. Later: replays, and other moments such as fastest lap, battles and the featured driver.

Scene changes need RCTC to control OBS. Hearing a horn does not have to, but with OBS on a second PC that is the route chosen.

## What has been decided

Settled on 2026-12-14.

| Question | Decision |
|---|---|
| Where OBS runs | On a **second PC**: streaming is too heavy to share the timing laptop |
| End of a timed race | The horn viewers expect is at **time up**, not when the last car crosses |
| What OBS does | Changes from a waiting scene to a live scene and back, and sounds the horns. See [the flow](#the-scene-and-horn-flow) |
| Replays | **Not in the first version.** Look again after a meeting or two of streaming |
| OBS version | No setup exists yet: build against the current release from Steam |

Out of scope: open practice, driving cameras directly, and editing or publishing video.

## How it works today

| What | Where | What it means for OBS |
|---|---|---|
| The server decides when each horn sounds | `infrastructure/audio/AnnouncerCueService` | The right moments are already known on the server |
| Horn cues go out on `/topic/race/{raceId}/audio` | `AnnouncerCue` kinds `startHorn` and `finishHorn` | The topic is for officials only, so the overlay cannot read it |
| A horn cue is sent only if the club has that horn on | `ClubAudioSettings.startHorn`, `finishHorn` | A club that sounds its own horn gets no cue |
| The end-of-time timer is scheduled only if the finish horn or the countdown is on | `AnnouncerCueService.scheduleEndOfRace` | Same problem for "time up" |
| The overlay reads `/topic/race/{raceId}/state` | `pages/boards/useBoardRace` | It carries status changes, open to anonymous pages |
| The overlay follows only a `RUNNING` or `STOPPED` race | `BoardQuery.currentRace` | **It is not listening when a race starts.** It finds out on the next poll, up to 5 seconds later |
| Built-in horns are generated in the browser; a club may upload its own | `frontend/src/lib/sounds.ts`, `/storage/**` | The files are public, but their addresses are in the officials-only audio settings |

So the overlay cannot trigger anything on time at a start today without a server change.

## What OBS offers

### The browser source's JavaScript object

A page shown in an OBS browser source gets `window.obsstudio`. The user grants a permission level on each source ("Page permissions" in its properties).

| Permission | The page can |
|---|---|
| No access | Read the permission level |
| Read OBS status | Ask whether OBS is recording, streaming or running the replay buffer |
| Read user information | List scenes and transitions |
| Basic | Save the replay buffer |
| Advanced | Start and stop the replay buffer, change scene and transition |
| All | Start and stop streaming, recording and the virtual camera |

It cannot show or hide sources, set text, play media or add recording chapters. A page has no way to send a custom message to an OBS script or plugin. It can listen for OBS events such as a scene change or a saved replay.

Source: [obs-browser README](https://github.com/obsproject/obs-browser/blob/master/README.md).

### obs-websocket

Built into OBS, on port 4455, set up under **Tools**. A password is generated on first use. It gives nearly full control:

| Request | Use | Since |
|---|---|---|
| `SetCurrentProgramScene` | Change scene | 5.0 |
| `SetSceneItemEnabled`, `SetSourceFilterEnabled` | Show a source or filter | 5.0 |
| `SetInputSettings`, `TriggerMediaInputAction` | Set text, play a sound or clip | 5.0 |
| `SaveReplayBuffer` | Save the last seconds | 5.0 |
| `TriggerHotkeyByName` | Run anything with a hotkey | 5.0 |
| `CreateRecordChapter` | Mark the recording | 5.5, Hybrid MP4 only |

Source: [protocol reference](https://github.com/obsproject/obs-websocket/blob/master/docs/generated/protocol.md) and [README](https://github.com/obsproject/obs-websocket/blob/master/README.md). Neither says whether TLS is supported; assume plain `ws://`.

## One route for each job

The two routes are the **overlay page** (a browser source in OBS) and the **direct connection** (RCTC to obs-websocket). No job should be switched on through both.

| Job | Overlay page | Direct connection | Use |
|---|---|---|---|
| Show timing, lower third, ticker on the stream | Yes, this is the overlay today | No. It can only show or hide a source that already exists | Overlay |
| Change scene or transition | Yes | Yes | Direct |
| Start, stop or save the replay buffer (later) | Yes | Yes | Direct |
| Start or stop recording, streaming, virtual camera | Yes, with full permission | Yes | Direct |
| Show or hide a source or filter, set text | No | Yes | Direct |
| Recording chapters, hotkeys | No | Yes | Direct |
| Horn sound | Page plays it | Restarts a media source | Direct, or captured computer audio. See below |
| The overlay changing what it draws when OBS changes scene | Yes | No | Overlay, if ever wanted |

So the direct connection covers every OBS action, and the overlay stays what it is now: something to look at. **The overlay calls nothing in OBS.** The page route needs a browser source to be loaded (it need not be visible, as long as "Shutdown source when not visible" is off). The direct connection needs no page at all.

What is given up by not using the page: it needs no password, and it could play the club's own horn sounds with no setup in OBS.

## Part 1: hearing the horns

| Option | Work | Good | Bad |
|---|---|---|---|
| **H1. Capture the computer's audio** in OBS, on the PC that already plays the announcer | None | Works today, carries every call | With OBS on a second PC it needs an audio cable between them; picks up anything else the PC plays |
| **H2. The module restarts a media source** in OBS that holds the horn sound | Comes with the module | No overlay needed; OBS can be on a second PC; own volume in OBS | The streamer adds the sound files to OBS, so a changed club horn must be copied over |
| **H3. The overlay plays the horns itself** | Small to medium | Uses the club's own sounds automatically | Visual page needed, plus the race signals feed and a public way to get the sounds |

Use **one** of these. Capturing the computer's audio and also restarting a media source would sound every horn twice, so the module's horn action should say so where it is set up. H3 is not planned.

H2 may not need the files copied: a media source can read a web address, and uploaded horn sounds are already public under `/storage/**`, so the module could point the source at them. Untested, and the built-in horns are not files.

**H2 is the plan**, as OBS runs on a second PC, so "play media" is in the first version. H1 stays as the fallback for a club that runs OBS on the timing laptop.

## Part 2: acting on the start and end

### Race signals

OBS needs to know when things happen, whatever the announcer's switches are set to.

| Signal | When | Notes |
|---|---|---|
| `GRID` | A race is called to the grid | The moment to go live, so viewers see the cars line up |
| `CALLED_OFF` | A race that is on the grid is abandoned, or one that is on the grid or on track is restarted | It will not finish, so the stream goes back to waiting |
| `START` | A race moves to `RUNNING` and it is not a resume | Once per start, stagger starts included |
| `TIME_UP` | A timed race's clock reaches zero | **The end horn viewers expect.** Cars are still finishing their lap |
| `FINISH` | A race that ran moves to `FINISHED` | Every car is home, the race director ended it, or a timeout did (`LastLapTimeout`, the maximum race window), possibly with cars still out. Lap races only have this one |
| `STOP`, `RESUME` | Stopped and restarted | |
| `ABANDON` | A race that ran is finished as abandoned | Must not look like a finish |

The announcer sounds one horn for the end of a heat: at `TIME_UP`, or at `FINISH` if there was no time up. Signals send both and let each OBS action choose, with "end" meaning that same rule by default.

Core's `RaceStatusChangedEvent` is the starting point, but it carries only the race and its new status, so the module has work to do:

- `START` and `RESUME` are both `RUNNING`. It must know the previous status, including after a restart of the app or a switch-on while a race is stopped.
- `ABANDON` is `FINISHED` with `abandonedAt` set, for a race that ran: `startedAt` is set.
- A race can be abandoned from `PENDING` or `GRID` (skipping a span of the day does this to many at once). Those never ran and raise no `ABANDON`. One that was on the grid raises `CALLED_OFF`; one still `PENDING` raises nothing. Do not copy the announcer's test for this, which looks only at the last status it saw.
- The event is published inside the command's transaction, sometimes from the timing thread (`AutoFinish`). The module acts after the commit (`AfterCommit`) and hands off to its own thread at once.
- **Restarting a race raises `RaceRestartedEvent` instead.** The module must listen for it too. The event carries only the race's id, after the race has been reset, so the module keeps each race's last status, and reads the grid, running and stopped races back after an app restart or a switch-on. A restart raises `CALLED_OFF` only for a race that was on the grid or on track (running or stopped), not for a finished one.
- The state table lets a grid call go back to `PENDING`, but no command does that today. If one is added, it raises `CALLED_OFF`.

`TIME_UP` was only a timer inside `AnnouncerCueService`, and only when the finish horn or countdown was on. Built in #1066: the one timer is always set for a timed race and publishes a `RaceTimeUpEvent`. **The timer could not be lifted as it was, and these are fixed:**

- With a rolling start the race clock is held until the first car crosses (`RaceClockService.startOrHold`), but the timer is set from the start command, so it fires early. It must follow the clock.
- It is not cancelled on a restart, so it can fire for a run that was thrown away.

A stop, restart or abandon drops what is still waiting from that race's own grid call, start and time up. It leaves other races' actions alone, and a finish drops nothing.

**A return to the waiting scene is skipped while another race is on the grid or on track.** This covers the actions on race finished, abandoned and called off, and is checked when the action runs, not when it is set. The next grid can be called while a race is still running, so cancelling on the grid call alone would not be enough.

A module listens to core; core never calls the module.

### The scene and horn flow

The club's intended setup. Each row is an action an official configures; nothing is set up by default.

| Moment | OBS does |
|---|---|
| Grid called | Waiting scene to **live** scene |
| Race starts | Play the start horn |
| Time up (the finish, if time up was never reached) | Play the finish horn |
| Race finished | After about 15 seconds, back to **waiting** |
| Race abandoned or called off | Straight back to **waiting** |
| Race stopped or resumed | Nothing: stays on live |

The return is tied to the finish and not to time up, so the stream does not cut away while cars are still racing to the line.

### Who controls OBS

| | **A. A page uses `window.obsstudio`** | **B. A page uses obs-websocket** | **C. RCTC uses obs-websocket** |
|---|---|---|---|
| Can do | Scenes, replay buffer, record, stream | Nearly everything | Nearly everything |
| On screen | A browser source, possibly invisible | A browser source | Nothing |
| Setup | Page permission on the source | Password in the browser source | Host, port and password in RCTC, once |
| Depends on a page being loaded | Yes | Yes | No |
| Secrets stored | None | Password in the OBS source | Password in the database |
| Fits a switchable module | Partly: the trigger lives in the browser | Partly | Fully |

**Recommendation: C.** It is the only one with nothing on screen, switching the module off stops all of it in one place, and it can do chapters and media sources. It costs more than A.

A remains the cheap alternative if only scene changes and replays are wanted: an invisible controller page reading a new anonymous `race-signals` topic. It needs that topic because the overlay follows only a `RUNNING` or `STOPPED` race, so it would learn of a start up to 5 seconds late. Do not put A's options on the overlay address: with `?look=ID` the overlay ignores every other option except `event`.

B is not worth it: the password would sit in the source's address (never in a saved theme, which anonymous pages can read). OBS 33 also moved to a Chromium that blocks local network requests from pages; WebSockets were exempted ([pull request #538](https://github.com/obsproject/obs-browser/pull/538), [issue #545](https://github.com/obsproject/obs-browser/issues/545)), but later comments report failures on 33.0.0.

### Design for the module

- Its own package (`obs/`), listening to core events. It depends on core and no other module.
- Its own thread, like the live feed (`livefeed/`). A missing or slow OBS must never delay a race command or timing.
- The JDK's WebSocket client and the existing JSON library are enough for the handshake (SHA-256 challenge) and a few requests.
- It acts only on signals raised while connected. Nothing is queued and replayed later.
- Each signal maps to zero or more actions: change scene, add chapter, restart a media source, trigger a hotkey.
- A delay per action, for example to hold the live scene for a while after the finish.
- Replays are later. `SaveReplayBuffer` is one more action type, but the replay buffer must already be running and showing a clip on stream is OBS setup.
- The password is write-only in the API, never logged and never in audit rows. It has to be stored so that it can be read back for the handshake, and it will be in database backups. Changing the host or port asks for it again, so a saved password is never sent to a newly typed address.
- OBS is normally on another computer, so the address is a network one. The streaming PC needs a fixed or reserved address and a firewall rule that lets only the timing laptop reach port 4455, and the port must never be reachable from the internet. (In Docker, "localhost" is the container, so a LAN address is needed even on one machine.)
- It does not involve RaceHub: it works on a standalone club.

### Who may do what

| Action | Roles |
|---|---|
| Switch the module on; host, port, password and **Test connection** | ADMIN |
| Choose actions; **Run**; pause | ADMIN, RACE_DIRECTOR |
| Add, change or **Run** a hotkey action (a hotkey can start or stop the stream) | ADMIN |
| See the status and recent activity | Any official |

Nothing is open to anonymous pages. **Run**, pause and activity are [still to decide](#still-to-decide); the roles above apply if they are built.

## Activating it

| Step | Who | Where | Effect |
|---|---|---|---|
| 1. Switch the module on | ADMIN | Admin > Modules | Off by default. Off means no connection, no work, no menu item and 404 on its API |
| 2. Turn on OBS's WebSocket server | Streamer | OBS, Tools menu | Gives the port and password |
| 3. Connect | ADMIN | The module's settings page | Host, port, password and a **Test** button |
| 4. Choose actions | ADMIN or RACE_DIRECTOR | Same page | Signal to action mapping, all empty to start with |
| 5. Run the day | Race director | Race control | A small connected or not connected status |

An event can turn the module off (a club day that is not streamed) but never on when the club has it off.

### The modules framework

That switch is what the [modules framework](https://github.com/RCRaceHub/RCTimingControl/issues/795) is for, and it is not on `main`. It was built on PR #802 and shelved on 2026-11-29 ([#819](https://github.com/RCRaceHub/RCTimingControl/issues/819)). Its design also says no new peripheral feature until the framework exists, and OBS would be one.

**Decided on 2026-12-14: take the framework core off the shelf, and make OBS the first module written for it.** The five features PR #802 converted stay as they are. PR #802 is a source to copy from, not a branch to rebase; its code is at `refs/pull/802/head`.

### Reviving the core

| Part | On PR #802 | Needed now |
|---|---|---|
| Descriptor, registry, switch, repository, `@RequiresModule` interceptor | Written and tested | Copy across |
| Admin > Modules page, per-event section, `useModules`, `ModuleRoute` | Written and tested | Copy across, redo the wiring into `App.tsx` and the admin and race control menus, which have changed since |
| Boundary test | Written | Copy across |
| Migration `V70__modules.sql` | Taken: `main` has its own V70 and is at V94 | Renumber to the next free version, regenerate the jOOQ classes |
| Default for a new module | **On** unless switched off | **Add off-by-default**, which OBS needs |
| New endpoints | Predate the generated API documents | Check they appear in the official OpenAPI document and are not public |
| Review clean-up ([#822](https://github.com/RCRaceHub/RCTimingControl/issues/822)) | Left open | Take the formatting and boundary-test points with the copy |

Not needed: moving features ([#821](https://github.com/RCRaceHub/RCTimingControl/issues/821)), the RaceHub status question ([#820](https://github.com/RCRaceHub/RCTimingControl/issues/820)), versions and settings links ([#823](https://github.com/RCRaceHub/RCTimingControl/issues/823)) and the stage pipeline and token API ([#800](https://github.com/RCRaceHub/RCTimingControl/issues/800)).

`main` also has an **Experimental** switch list (`experimental/`, #886), off by default, for features on trial. It is not the module switch: it has no per-event setting and no 404 or menu handling. Say in the user manual which is which.

## Later triggers

| Moment | Source today | Extra work for the module |
|---|---|---|
| Replay after a race | The race signals | A save replay action, and OBS set up to show the clip |
| New fastest lap | Worked out in the browser for the overlay's row flash | Core would have to publish an event |
| Battle for the lead | `timing/battle/BattleTracker`, on `/topic/race/{raceId}/battles` | A core event, and a minimum hold time so scenes do not flap |
| Director's featured driver | `FeaturedDriverService`, on `/topic/race/{raceId}/featured` | A core event; a camera per driver is OBS setup |
| "Save replay" button in race control | None | A module endpoint, and a button shown only while the module is on |

Automatic scene changes can fight a human operator, so any of these needs its own switch.

## Order of work and size

| PR | What | Hand-written lines, with tests | Size |
|---|---|---|---|
| Spike | A throwaway client against a real OBS on a second PC: connect, change scene, restart a media source | Not kept | Very small |
| 1 | Modules framework core and Modules page (#796, #797), with off-by-default | About 1,600, mostly copied from PR #802 | Medium |
| 2 | Time-up event in core, with the diagram in `docs/developer/` | About 150 | Small |
| 3 | OBS module: connection, password, **Test** button, status | About 1,500 | Medium to large |
| 4 | OBS actions: signal mapping, delays, admin page, user guide | About 1,500 | Medium to large |

About **4,500 to 5,000 hand-written lines** in four PRs, plus generated jOOQ classes. The PR 1 figure is measured: the core on PR #802 is about 800 lines of code and 600 of tests, plus menu wiring. The others are estimates, using the live feed (about 800 lines of code and 550 of tests, without its pages) as the nearest comparison. None of this is a figure in days.

The biggest unknown is the spike: how real OBS behaves. Do it before PR 3. PRs 1 and 2 do not depend on it.

Testing: the client against a fake obs-websocket server in an integration test, signals with a fixed clock and a test scheduler, and the module switched off doing nothing and answering 404. Real OBS can only be checked by hand.

## Still to decide

These came out of the mock-ups in the [setup guide](setup-guide.md). Each has a suggestion, none is agreed.

| Extra | Suggestion |
|---|---|
| A **Run** button on every action | Keep, with a warning if OBS is streaming |
| An **Activity** tab listing what was sent and what failed | Keep it small: the last few actions, held in memory |
| A pause switch in race control | Keep: pauses scene changes only, and stays paused across an app restart. With OBS on another PC the camera operator has to ask the race director: giving them a login that can pause would also let them run races, unless a narrower permission is added |
