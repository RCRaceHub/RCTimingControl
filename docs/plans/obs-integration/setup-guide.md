# Setting up OBS with RCTC (draft guide)

**The OBS module is not built** (tracker [#1064](https://github.com/RCRaceHub/RCTimingControl/issues/1064)). Every RCTC screen on this page is a mock-up of the proposal in [the plan](README.md). The overlay browser source in [step 6](#6-add-the-timing-overlay-optional) is the only part that works today. The OBS menu names have not been checked against a running copy of OBS; confirm them in the spike before this becomes a user guide.

When it is built, a race starting or ending can change the OBS scene, save a replay, add a recording chapter or sound a horn. RCTC connects to OBS directly, so nothing extra has to be on screen.

## What you need

- OBS Studio 28 or later (30.2 or later for recording chapters).
- RCTC and OBS on the same network, or on the same computer.
- An official with the **ADMIN** role to switch the module on and connect it.

## Part 1: set up OBS

### 1. Turn on the WebSocket server

1. In OBS open **Tools > WebSocket Server Settings**.
2. Tick **Enable WebSocket server**.
3. Keep **Enable Authentication** ticked. Leave the port at **4455**.
4. Press **Show Connect Info** and note the password.

### 2. Find the address RCTC should use

| Where OBS runs | Address to give RCTC |
|---|---|
| The timing laptop | `localhost` (not when RCTC runs in Docker: use the laptop's network address) |
| Another computer | That computer's network address, for example `192.168.1.60` |

On another computer, allow incoming TCP on port 4455 in its firewall, for the private network only. Never forward this port from the internet.

### 3. Make your scenes

RCTC changes between scenes you have made; it does not make any. A simple set:

| Scene | Shows |
|---|---|
| `Racing` | The main track camera, with the overlay |
| `Finish` | The finish line or a wide shot |

### 4. Replays and chapters (only if you want them)

- **Replays:** **Settings > Output**, enable the **Replay Buffer** and set its length, say 20 seconds. Press **Start Replay Buffer** each time you open OBS. RCTC saves the clip; showing it on the stream is up to your OBS setup.
- **Chapters:** set the recording format to **Hybrid MP4** and start recording before the meeting.

### 5. Horns: choose one way

Do not do both, or every horn sounds twice.

**A. Capture the computer's sound** (OBS on the PC that already plays the announcer). Add an **Audio Output Capture** source, or use **Desktop Audio**. Nothing to set up in RCTC.

**B. Let RCTC play a sound held in OBS** (works from a second PC).

1. Make a scene called `Sounds`.
2. In it add a **Media Source** called `Start horn`, choose the sound file, and untick **Restart playback when source becomes active**.
3. Do the same for `Finish horn`.
4. Add the `Sounds` scene as a source inside each of your other scenes, so the horn can be heard whichever is live.

### 6. Add the timing overlay (optional)

This works today and does not depend on the module. Add a **Browser** source with the address `http://<laptop>:8080/boards/overlay`. See [screens and printouts](../../screens-and-printouts.md#the-streaming-overlay-for-obs) for sizes and options.

## Part 2: set up RCTC

### 7. Switch the module on

**Admin > Modules.** New menu entry under **System**. OBS starts off.

```
+------------------+------------------------------------------------------------+
| MEETING          |  [#] Modules                                               |
|   Events         |  Switch off the features this club does not use. A feature |
|   Race control   |  that is off disappears from the menu and stops at once.   |
|   ...            |  Its saved data is kept.                                   |
| PEOPLE           |                                                            |
|   ...            |  +------------------------------------------------------+  |
| SETUP            |  | OBS streaming                               [ O---]  |  |
|   ...            |  | Change scenes, save replays and sound horns in OBS   |  |
| SYSTEM           |  | when a race starts or ends.                    Off   |  |
|   Decoder        |  | Version 1                                            |  |
|   Audio settings |  +------------------------------------------------------+  |
|   Displays       |                                                            |
| > Modules        |                                                            |
+------------------+------------------------------------------------------------+
```

Switch it on and an **OBS** entry appears under **System**.

### 8. Connect

**Admin > OBS**, **Connection** tab (ADMIN only).

```
+------------------+------------------------------------------------------------+
| SYSTEM           |  OBS streaming                                             |
|   Decoder        |  [ Connection ]  Actions   Activity                        |
|   Audio settings |  --------------------------------------------------------  |
|   Displays       |  Status:  ( ) Not connected                                |
| > OBS            |                                                            |
|   Modules        |  Computer running OBS   [ 192.168.1.60                 ]   |
|                  |  Port                   [ 4455 ]                           |
|                  |  Password               [ ************        ] [Change]   |
|                  |  In OBS: Tools > WebSocket Server Settings                 |
|                  |                                                            |
|                  |  [ Test connection ]                          [ Save ]     |
+------------------+------------------------------------------------------------+
```

Press **Test connection** before saving. The result appears under the buttons:

```
 (*) Connected to OBS 33.0.3. Found 4 scenes. Replay buffer: running.

 (!) Could not reach 192.168.1.60:4455. Check OBS is open, the WebSocket
     server is enabled and the firewall allows port 4455.

 (!) OBS refused the password.
```

The password is never shown again after saving.

### 9. Choose what happens

**Actions** tab. It starts empty, so switching the module on changes nothing by itself.

```
+------------------------------------------------------------------------------+
|  OBS streaming                                          (*) Connected        |
|  Connection   [ Actions ]   Activity                                         |
|  --------------------------------------------------------------------------  |
|  Race starts                                                  [+ Add]        |
|     Change scene      [ Racing          v ]   after [ 0 ] s   [Run] [x]      |
|     Play media        [ Start horn      v ]   after [ 0 ] s   [Run] [x]      |
|                                                                              |
|  Race ends (end horn)                                         [+ Add]        |
|     Play media        [ Finish horn     v ]   after [ 0 ] s   [Run] [x]      |
|     Save replay                               after [ 8 ] s   [Run] [x]      |
|                                                                              |
|  Race finished                                                [+ Add]        |
|     Change scene      [ Finish          v ]   after [ 3 ] s   [Run] [x]      |
|                                                                              |
|  Race stopped                                    Nothing      [+ Add]        |
|  Race resumed                                    Nothing      [+ Add]        |
|  Race abandoned                                  Nothing      [+ Add]        |
|                                                                   [ Save ]   |
+------------------------------------------------------------------------------+
```

| Moment | When it happens |
|---|---|
| Race starts | The start, including the first car of a stagger start. Not a resume |
| Race ends (end horn) | A timed race reaches zero. If a race finishes without reaching it (a lap race, or ended early), at the finish |
| Race finished | The race is marked finished: every car home, ended by the race director, or timed out. In a lap race this is the same moment as **Race ends**, so use one of them for scene changes |

Only an ADMIN can add a hotkey action, because a hotkey can start or stop the stream. The scene and media lists are read from OBS, so connect first. **Run** does that one action now, to check it before the meeting.

```
      + Add action -----------------------------+
      |  What should OBS do?                    |
      |  (*) Change scene                       |
      |  ( ) Play media (a horn or a clip)      |
      |  ( ) Save replay                        |
      |  ( ) Add recording chapter              |
      |  ( ) Press a hotkey                     |
      |                                         |
      |  Scene   [ Racing                  v ]  |
      |  Wait    [ 0 ] seconds                  |
      |                    [ Cancel ]  [ Add ]  |
      +-----------------------------------------+
```

A chapter is named after the race, for example `2WD Buggy A Final`.

### 10. Turn it off for one event

On the event's **Features** tab, for a day that is not streamed.

```
+------------------------------------------------------------------------------+
|  Club Meeting, round 4                                                       |
|  Overview   Classes (6)   Entries   Sponsors   [ Features ]                  |
|  --------------------------------------------------------------------------  |
|  +------------------------------------------------------------------------+  |
|  | OBS streaming                                                 [---O]   |  |
|  | Change scenes, save replays and sound horns in OBS.              On    |  |
|  +------------------------------------------------------------------------+  |
+------------------------------------------------------------------------------+
```

### 11. On the day

Race control shows the state in the status row, beside the decoder and RaceHub indicators. Click it to pause, for example while the camera operator takes over.

```
+------------------------------------------------------------------------------+
|  Events   Cockpit  Practice  Walk-in  Transponders  Print  Referee           |
|  --------------------------------------------------------------------------  |
|  Decoder (*)  RaceHub (*)  [ OBS (*) ]                  Event settings       |
+------------------------------------------------------------------------------+
                                    |
     +------------------------------v--+
     |  OBS  (*) Connected             |
     |  192.168.1.60                   |
     |  Last: 14:02:10 Scene "Racing"  |
     |  Replay buffer: running         |
     |                                 |
     |  Automatic actions      [---O]  |
     |  [ Save replay now ]            |
     +---------------------------------+
```

If OBS is closed or unreachable the indicator reads `OBS ( ) Not connected` and racing carries on as normal. RCTC keeps trying to reconnect. Actions missed while disconnected are not played later.

### 12. Check what it did

**Activity** tab: the last actions and any that failed.

```
+------------------------------------------------------------------------------+
|  Time       Moment               Action                     Result           |
|  14:07:31   Race ends            Save replay                Failed: replay   |
|                                                             buffer stopped   |
|  14:07:23   Race ends            Play media "Finish horn"   Done             |
|  14:02:10   Race starts          Change scene "Racing"      Done             |
+------------------------------------------------------------------------------+
```

## Before each meeting

1. Open OBS; start the replay buffer and recording if you use them.
2. In race control, check **OBS** shows connected.
3. Press **Run** on the start horn and listen to the stream's audio.

## If something is wrong

| Problem | Check |
|---|---|
| Not connected | OBS is open; WebSocket server enabled; address right (it can change after a router restart); firewall |
| Password refused | Copy it again from **Show Connect Info** |
| Scene does not change | The scene was renamed in OBS: choose it again in **Actions** |
| No horn on the stream | The `Sounds` scene is inside the live scene; the media source is not muted |
| Horn sounds twice | Both ways in [step 5](#5-horns-choose-one-way) are on |
| Replay not saved | The replay buffer is not running |

## Ideas these mock-ups add to the plan

Agree or drop each before building:

- A **Run** button on every action.
- An **Activity** tab listing what was sent and what failed.
- A pause switch and **Save replay now** in race control.
- Scene and media lists read from OBS rather than typed.
- A **Features** tab on the event. PR #802 had a section for this; where it sits needs checking against today's event page.
