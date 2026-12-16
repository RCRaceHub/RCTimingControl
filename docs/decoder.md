# Connecting the decoder

RCTC reads live laps straight from the AMB/MyLaps decoder over TCP, with nothing else to install or set up. You point RCTC at the decoder once, and it reconnects on its own if the link drops.

In development you use the built-in **fake decoder simulator** in place of hardware.

---

## Never connect two timing programs to one decoder

**Never connect RCTC and another timing program (such as RCResults) to the same decoder, or the same simulator instance, at the same time.** Both dial out to the decoder's TCP port. The RC-4 text protocol's tolerance for several clients at once is unconfirmed, so one may silently stop receiving PASSING records. Neither program can detect the other. This is operator discipline. The one safe way to share a decoder is the recorder's `--listen-port` (the step-by-step setup is [run-alongside.md](run-alongside.md)): it holds the single connection and passes every record to each program ([recording-the-decoder.md](recording-the-decoder.md#share-one-decoder-between-programs)).

---

## How it fits together

```
AMB Decoder (TCP :5100)  or  Fake Decoder Simulator
                   │
                   │  RCTC dials out to the decoder
                   ▼
          Spring Boot app (RCTC)
                   │  STOMP WebSocket
                   ▼
             Browser clients
```

RCTC is the only client that connects to the decoder (unless you use the recorder's `--listen-port`, see below). Nothing connects in to RCTC except browsers.

---

## Step 1 — Start the app

Installed app or Docker: it is already running (see [installing.md](installing.md) or [docker.md](docker.md)). From source, for development only:

```bash
make up     # Piper (optional)
make dev    # Spring Boot on :8080
```

---

## Step 2 — Set the decoder address

In the app, go to **Admin → Decoder** (`/admin/decoder`), or use the setup wizard on first run.

- **Decoder Host:** the decoder's IP address on your venue LAN, or `localhost` for the simulator.
- **Protocol:** `RC4` for firmware below 4.5 (port 5100). Most club decoders use this. `OpenStint` is for the open-source OpenStint decoder (port 5556), see [OpenStint](#openstint-decoder-optional).
- **Port:** fills in from the protocol. Change it only if your decoder uses another port.

Click **Test Connection**. It shows **Connected** once the decoder is streaming.

---

## Step 3 — Start the decoder (simulator or real hardware)

### Using the simulator (development)

The simulator emulates an AMB decoder on `:5100`. Start it before you test the connection.

```bash
# Generative mode: synthetic PASSING records, 24 transponders, ~10–15 s laps with jitter
make simulator

# Playback mode: replays a captured .dump file
make simulator-playback

# Playback from a custom dump file
make simulator-playback DUMP_FILE=path/to/capture.dump
```

Generative mode options (pass them with `--args` if you run the module directly):
- `--transponders=101,102,...`: transponder IDs (default is the demo club's 101–124)
- `--interval-ms=12500`: base lap time in milliseconds
- `--jitter-ms=2500`: spread of the per-lap noise. Each driver also has a fixed pace up to 5% faster or slower than the base lap, laps vary down to the millisecond (bell-curve noise, clamped to ±`jitterMs`), and about one lap in 15 is a slow lap (a spin or marshal stop) adding up to 2.5 × `jitterMs`. `0` gives steady laps at each driver's pace.

Playback mode options: `--file=capture.dump` (default: a bundled sample), `--speed=4` (a multiple of real time, default 1). Both modes take `--port` (default 5100).

`--protocol=openstint` makes the generative and track modes imitate an OpenStint decoder instead: a ZeroMQ publisher on port 5556 (or `--port`) sending the `P` and `S` text messages. Point **Admin → Decoder** at it with the `OpenStint` protocol to try the whole path without hardware. Playback mode replays RC-4 captures, so it has no OpenStint version.

The simulator prints each PASSING record to stdout.

**With the installed app** there is no `make`. Run the program's `simulate` command (the paths are in [trial-quickstart.md](trial-quickstart.md#step-3-start-the-simulated-decoder)) with the same flags, for example `RCTimingControl simulate --mode=generative --transponders=101,102,103 --interval-ms=15000`. With no flags it plays the demo club's transponders 101 to 124. Set **Admin → Decoder** to `localhost` while it runs, and back to the real decoder afterwards.

### Using real hardware

Set the decoder's IP address as the host in **Admin → Decoder**. Port 5100 is the RC-4 text protocol (firmware ≤ 4.4). See `docs/AMB_DECODER_PROTOCOL.md` in the source repository for protocol details.

### Trying split loops with the simulator

Track mode runs a start/finish decoder and fake split decoders that see the same cars, so you can try split loops without a second real decoder:

```bash
# Finish decoder on 5100, two split decoders on 5101 and 5102
RCTimingControl simulate --mode=track --port=5100 --split-ports=5101,5102 \
    --split-positions=0.35,0.7 --split-delay-ms=0,25
```

- `--split-positions` is how far round the lap each split is, from 0 to 1 (default: spread evenly).
- `--split-delay-ms` holds a split decoder's records back, so RCTC anchors its clock late. It fakes the clock offset between two real decoders. Set the matching **clock offset** on that split decoder (a negative number to correct a delay) and see whether the sector times line up.

Point the main decoder at `localhost:5100` under **Admin → Decoder**, and add the split decoders on ports 5101 and 5102.

### Recording a real decoder to a file

To capture real race data as test data, or to share one decoder between several programs, see [recording-the-decoder.md](recording-the-decoder.md). For a checklist covering the first run on a real decoder, from connecting to checking laps against a recording, see [live-testing.md](live-testing.md).

---

## OpenStint decoder (optional)

[OpenStint](https://openstint.org) is a cheap, open-source lap decoder: an RTL-SDR dongle (about $30) or a HackRF on a Raspberry Pi or a laptop reads the transponder's radio signal. RCTC can use it instead of an AMB decoder. **It has not been tried on real hardware yet**; it was built from OpenStint's published protocol and tested against a simulator, so try it at a practice day before relying on it for a race.

**To use it:**

1. Run OpenStint on the Pi or laptop, with its ZeroMQ output on (the default, port 5556).
2. In **Admin → Decoder**, set **Decoder Host** to that machine's address, **Protocol** to `OpenStint` and the port to `5556`.
3. Click **Test Connection**. It shows **Connected** when OpenStint's status messages (about one a second) arrive. The port must be open on that machine's firewall.

**What is different from an AMB decoder:**

- **A missed passing cannot be noticed.** OpenStint sends no sequence numbers and keeps no backlog, so a passing sent while RCTC was restarting or the link was down is lost, and RCTC cannot tell. Check lap counts against what you saw on track, and use marshal lap adjustments as you do today.
- **Only the number is used.** OpenStint says whether a transponder is an OpenStint (`OPN`) or an older AMB one (`AMB`); RCTC ignores that, so a club mixing both with the same number would see a clash.
- **Anyone on the network can listen.** OpenStint's port has no password (the AMB decoder's port is the same), so keep the decoder on the venue network.
- **Restarts:** if OpenStint is restarted its clock starts again from zero. RCTC notices and carries on; lap times across the restart are not mixed up.
- **A Signal card** appears on Admin → Decoder once OpenStint is sending: the decoder's noise level, how many of the transponder messages it decoded, its timing jitter, and for the last car how strongly and how cleanly it was heard (Bad, Meh, Good or Golden, as OpenStint rates it). Use it when setting up the loop and gain. It changes no lap time.
- Split loops still read RC-4 decoders only.

Several programs can listen to one OpenStint decoder at once, because it publishes rather than being dialled into, so the warning above about two programs on one decoder does not apply.

---

## Split loops (several decoders)

The decoder above is the **start/finish loop**: it is the only one that credits laps. You can add decoders at split points round the track under **Admin → Decoder → Split decoders** (an ADMIN task; the same list is the admin API `/api/v1/admin/split-decoders`). The list shows each decoder's address, offset and whether it is connected, refreshed every few seconds; a disabled decoder shows as Disabled, and a club with none sees only "No split decoders". Each has a name, address, port, a **split number** (1 for the first split after the finish loop, up to 9, each used once) and a **clock offset**.

A split decoder never credits a lap. When a car crosses the finish loop and has crossed every enabled split in order, RCTC works out the sector times: finish to split 1, split 1 to split 2, and so on to the finish. A lap with a missing or out-of-order split gets no sector times, never wrong ones. Nothing about lap counting or results changes. Race control's live timing table gets an **S1, S2, ...** column for each sector, showing each car's latest lap, with the fastest of anyone in purple and a car's own best in green. A car with no complete lap yet shows a dash. With no split decoders there are no sector columns at all, so a club with one decoder sees nothing change. While the race runs the sector times are held in memory. When it finishes they are saved with the result, and the printed results page gets a **Best sector times** table (each driver's best in every sector in finishing order, the quickest of anyone in bold). A race with no sector times, which is every race at a one-decoder club, prints exactly as before. Putting a race back to pending deletes its saved sectors. The spectator live timing board (and a custom view's live timing panel) shows the same **S1, S2, ...** columns, with the fastest of anyone in purple and a car's own best in green; a car with no complete lap yet shows a dash, and a club with no split decoders sees no sector columns. The OBS overlay's tower can show them too: tick **Sector times** in the Overlay Designer (`sectors=show` on the overlay address; off unless asked).

RC-4 decoders send seconds since power-on, not a clock time, so RCTC lines each decoder up with the server clock when its first passing arrives. Two decoders can therefore disagree by some milliseconds. The **clock offset** (milliseconds, added to every passing from that decoder) lets you correct a known difference. A lap time is the difference between a car's two timestamps from the same decoder, so that anchoring never changes a lap time. See [Time precision](scoring.md#time-precision) for cutting times to hundredths.

---

## Decoder clock health

RCTC watches the decoder's clock against the computer's while passings come in, and warns race control beside the
**DECODER** light. It is detection only: it changes no lap time, because a lap time is the difference between two of
the decoder's own timestamps. Each passing is compared with when it arrived, which can only be done from passings (a
status record has no time on it), so a warning needs a dozen or so passings first.

| Warning | Meaning | What to do |
|---|---|---|
| **Decoder link jittery** | The delay between the decoder stamping a passing and this computer receiving it varies by 3 seconds or more across recent passings (a healthy club decoder on a laptop varies by up to about 1.5 s, because passings are queued on the way) | Check the network and the decoder's connection; lap times are not affected |
| **Decoder clock drifting** | The decoder's clock is gaining or losing on the computer's by 5 ms a minute or more, and has moved 300 ms or more since the first passings | Lap times stay accurate, but absolute times, the race clock and split decoders drift apart; restart the decoder between races |
| **Decoder restarted** | The decoder's clock started again (a power cut or reset), so times before and after cannot be compared | Check the race; restart or rerun the heat as needed |

The same figures (status, jitter, latency, drift in ms a minute, restarts) are in the decoder status feed (`/topic/system/decoder-status`) and in
`GET /api/v1/race-control/decoder/status`. Standalone: nothing here involves RaceHub.

### What a healthy decoder looks like

These figures come from a recording of a real club decoder (an AMB RC3 on RC-4 text) taken at a proxy across one 4.7 hour meeting, 1,916 passings. They are why the warning limits are as loose as they are.

- **The clock held.** The decoder's clock and the computer's did not drift against each other over the whole meeting; the quickest passings stayed within about 200 ms of each other from hour to hour. Quartz-grade drift would show as a steady creep, so the 5 ms a minute limit is well clear of a healthy decoder.
- **Passings reach the computer 0 to about 1.8 s after the quickest one.** The spread over any 20 passings reached about 1.4 s. The extra delay is not related to the transponder's hit count or signal strength.
- **The link is not the cause.** The decoder's status records, sent on a fixed 5 second timer over the same route, arrived 5,055 ms apart with a standard deviation of 0.5 ms. The delay is added inside the decoder before it sends a passing, so there is nothing on the computer's side to tune.
- **Some passings arrive out of order.** In the recording 21 passings carried an earlier decoder timestamp than the one before. That fits the decoder holding passings and sending them in a different order from when it stamped them.
- **What it costs.** A lap time is the difference between two of the decoder's own timestamps, so none of this changes a lap time. The live boards can show a car up to about 1.5 s after it crossed the loop.
- **Delay can step.** After a 14 minute break in passings the delay floor dropped by about 700 ms and stayed there. RCTC does not warn about this; it affects only when a passing is seen, not what its time is.

The recording is in the test suite (`decoder-protocol/src/test/resources/clock/`) and the monitor is checked to raise no warning on it. It was taken between the decoder and the proxy, so it does not measure the hop from the proxy to RCTC.

## Status

The race-control bar shows **DECODER** in one of three states:

| State | Meaning |
|-------|---------|
| Connected (green) | Streaming PASSING records |
| Reconnecting (amber) | The link dropped. RCTC retries with backoff, 1 s up to 30 s. |
| Disconnected (red) | No decoder configured, or RCTC is not connected |

---

## Troubleshooting

### DECODER stays red after Test Connection

Check that the simulator is running, or that the decoder is powered on and reachable from the timing PC. Confirm the host and port in **Admin → Decoder**. Ping the decoder to confirm the network path.

### DECODER shows reconnecting

The connection dropped, or the decoder is not accepting connections. RCTC retries on its own. If it stays amber, check the decoder and the network.

### Unknown transponder alerts appear in race control

A PASSING record arrived for a transponder number not assigned to any entry in the current race. Use **Link to entry** in race control to assign it. Laps already counted are credited to the entry automatically, and the number is kept on the entry, so it counts in the event's later races without linking again. A driver who has already crossed the line in that race can't be linked to a second number: a transponder isn't changed during a race, so check which car is carrying it, or choose **Keep monitoring**.

### Driver in the wrong heat

A transponder that belongs to a driver who is in the event but not in the running race is flagged as a **driver in the wrong heat**, with their name, car number and the heat they belong in. Its passings do not count. The race director and the referee both see the alert, with two buttons. **Approve** adds the driver to this race at the back of the grid and credits every passing so far, and they are ranked by laps like the rest. **Disapprove** keeps them out of the results and the alert does not come back, though the line stays on screen with **Approve after all** in case it was a mistake. Each decision is recorded in the audit log. If two different competitors hold the same number, it goes to the referee as an unknown transponder as before.

---

## Decoder Makefile targets

| Target | Description |
|--------|-------------|
| `make simulator` | Run the fake decoder in generative mode on :5100 |
| `make simulator-playback` | Replay `sample-passings.dump` through the fake decoder |
| `make simulator-playback DUMP_FILE=…` | Replay a custom dump file |
