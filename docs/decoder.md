# Choosing and setting up a decoder

The decoder is the box that hears each car's transponder as it crosses the loop. RCTC reads it straight over the venue network: there is nothing to install in between, and it reconnects on its own if the link drops. It works the same with or without RaceHub.

## Which decoder?

| | AMB / MyLaps (RC-4 text) | OpenStint |
|---|---|---|
| **What it is** | The commercial decoder most clubs already own, such as an AMB RC3 or a MyLaps RC4 decoder | Open-source software that turns a low-cost radio receiver and a home-made loop into a decoder |
| **With RCTC** | The main, proven choice | **Untried on real hardware.** Built from its published protocol and tested against a simulator only |
| **Needs** | Firmware **below 4.5** and a network connection | A receiver, a loop, and a Windows laptop or Raspberry Pi |
| **Port** | 5100 | 5556 |
| **A missed passing** | A gap in the decoder's sequence numbers is noted in the log only | Cannot be noticed |
| **Split loops for sector times** | Yes | No |

**If your club already has an AMB decoder, use it.** Consider OpenStint if you have no decoder and are prepared to build and test one, or to try it beside your current system on practice days.

### Check the firmware before you buy or update an AMB decoder

RCTC reads the **RC-4 text** protocol, which decoders with firmware below 4.5 send on port 5100. Firmware 4.5 changes the protocol, and RCTC cannot read it. It also stops the decoder reading MRT rechargeable transponders, the older AMBrc DP transponder and house handout transponders. **If your decoder is on 4.4 or earlier, leave it there.** Check the version of a second-hand decoder before you pay for it.

---

## Set up an AMB decoder

1. Connect the loop to the decoder, and the decoder to the same network as the timing laptop. A wired connection is the safest. If another timing program uses the decoder, read [this first](#never-connect-two-timing-programs-to-one-decoder).
2. Find the decoder's IP address (your router's list of connected devices is one place to look). Give it a fixed address in the router, so it is the same next race day.
3. In RCTC, open **Admin → Decoder** (or the **Decoder** step of the setup wizard).
4. Enter the address in **Decoder Host**, leave **Protocol** on `RC4` and **Port** on `5100`.
5. Press **Test Connection**. It shows **Connected** once a record arrives.
6. Press **Save**. The **DECODER** badge in race control turns green.

![The Decoder page after a successful connection test](images/decoder-amb-connected.png)

Then [check it with a car](#check-it-before-race-day).

---

## OpenStint decoder (optional)

[OpenStint](https://openstint.org) ([source](https://github.com/zsellera/openstint)) is a separate open-source project. **RCTC has not been tried with it on real hardware**, so run it beside your current timing on practice days before you rely on it. What follows about the hardware and software is from OpenStint's own pages; check them before buying, as they change.

### What to get

- **A receiver:** an RTL-SDR dongle or a HackRF One. OpenStint's build guide lists the RTL-SDR Blog v4 (about $40), but its [supported hardware](https://openstint.org/decoder/docs/supported-hardware.html) page says the v4 is no longer made and names the V4 Lite (V4L) as supported.
- **A loop:** two wires across the track, 30 cm apart for RC, with a few small parts (balun, coax, USB extension, resistor). Its [build guide](https://openstint.org/decoder/docs/setup-simple-rtlsdr.html) has the parts list (about $65 with the receiver, without the laptop) and its [loop page](https://openstint.org/decoder/docs/setup-tutorial.html) covers the loop.
- **A computer to run it:** a Windows laptop or a Raspberry Pi 3 B+ or newer. It can be the timing laptop.
- **Transponders:** OpenStint lists its own open transponder, AMB RC3 and clones such as MRT and Waldo, MyLaps RC4 and RC4 Hybrid, Vostok and RCHourGlass. Test the ones your drivers actually use.
- **MyLaps RC4 needs care.** Both kinds need OpenStint's [learning step](https://openstint.org/decoder/docs/rc4.html), and OpenStint says it is not actively working on RC4. A 3-wire RC4 has no number it can read, so OpenStint gives it one from 1000 upward, which **will not match** the number in your entries. Rename it to the real number as that page describes, or put OpenStint's number on the entry. A Hybrid keeps its real number.

### Install it

- **Windows:** download the build from the project's releases page and follow its [Windows guide](https://openstint.org/decoder/docs/setup-tutorial-windows.html). With an RTL-SDR you install the dongle driver with Zadig and run `openstint_rtlsdr.exe`; with a HackRF, run `openstint_hackrf.exe`.
- **Raspberry Pi:** follow the [Raspberry Pi guide](https://openstint.org/decoder/docs/setup-tutorial-raspberry.html), which needs a 64-bit Raspberry Pi OS.

OpenStint publishes passings on port **5556** while it runs.

### Connect RCTC to it

1. In **Admin → Decoder**, set **Decoder Host** to the computer running OpenStint (`localhost` if it is the timing laptop, unless RCTC runs in Docker, where you need that laptop's network address).
2. Set **Protocol** to `OpenStint`. The port changes to `5556`.
3. Press **Test Connection**. It shows **Connected** when OpenStint's status messages (about one a second) arrive. If it does not, allow port 5556 through that computer's firewall.
4. Press **Save**.

![The Decoder page connected to OpenStint](images/decoder-openstint-connected.png)

### Set up the loop with the Signal card

Once OpenStint is sending, a **Signal** card appears on the Decoder page: the noise level, how many transponder messages were decoded, the timing jitter, and how strongly and cleanly the last car was heard. Drive a car over the loop in several places and adjust the loop, gain and transponder position until the quality stays above 3 dB; higher is better. A strength above -3 dB means the signal is clipping, so lower the gain. The card changes no lap time.

![The Signal card for an OpenStint decoder, here fed by the simulator](images/decoder-openstint-signal.png)

### What is different from an AMB decoder

- **A missed passing cannot be noticed.** OpenStint sends no sequence numbers and keeps no backlog, so a passing sent while RCTC was restarting or the link was down is lost. Check lap counts against what you saw, and use marshal lap adjustments as you do today.
- **Only the number is used.** OpenStint says whether a transponder is its own (`OPN`) or an AMB one (`AMB`); RCTC ignores that, so two cars with the same number would clash.
- **Anyone on the network can listen.** The port has no password (nor does an AMB decoder's), so keep it on the venue network.
- **Restarts:** if OpenStint is restarted its clock starts again from zero. RCTC notices and carries on; lap times across the restart are not mixed up.
- **Split loops read RC-4 decoders only.**

---

## Check it before race day

1. Press **Test Connection**, then **Save**, and see the **DECODER** badge green in race control.
2. Start an [open practice session](walkthroughs/6-open-practice.md) and drive one car round. Each lap should appear within a second or two. Count a few by hand.
3. Try the transponders your drivers use, two cars crossing together, and a car stopping on the loop.
4. Pull the decoder's network cable for half a minute and put it back (or, with OpenStint on the timing laptop, stop it and start it again). The badge should go amber, then green, by itself.

For an AMB decoder, [live-testing.md](live-testing.md) is the full checklist, including how to record the decoder and check that every passing was credited. To try RCTC beside the timing system you use now, see [run-alongside.md](run-alongside.md).

---

## Troubleshooting

### Test Connection fails

| Message | What to do |
|---|---|
| Could not find a host called … | Check the spelling, or use the IP address |
| Could not connect to … | Check the address and port, that the decoder is on, and that it is on the same network |
| Connected, but no valid decoder records arrived | Something answered, but not with RC-4 text. Check the port and the protocol, and that the firmware is below 4.5 |
| The decoder closed the connection without sending a valid record | Another program may hold the decoder's connection. Close it, or share the decoder through the recorder ([recording-the-decoder.md](recording-the-decoder.md#share-one-decoder-between-programs)) |
| No OpenStint messages arrived from … | Check that OpenStint is running, the address, the port (5556) and the firewall |

### DECODER stays red or amber

Red means no decoder is set or RCTC is not connected. Amber means the link dropped and RCTC is retrying on its own. Check the decoder's power and network, then **Test Connection** again.

### Unknown transponder alerts appear in race control

A PASSING record arrived for a transponder number not assigned to any entry in the current race. Use **Link to entry** in race control to assign it. Laps already counted are credited to the entry automatically, and the number is kept on the entry, so it counts in the event's later races without linking again. A driver who has already crossed the line in that race can't be linked to a second number: a transponder isn't changed during a race, so check which car is carrying it, or choose **Keep monitoring**.

### Driver in the wrong heat

A transponder that belongs to a driver who is in the event but not in the running race is flagged as a **driver in the wrong heat**, with their name, car number and the heat they belong in. Its passings do not count. The race director and the referee both see the alert, with two buttons. **Approve** adds the driver to this race at the back of the grid and credits every passing so far, and they are ranked by laps like the rest. **Disapprove** keeps them out of the results and the alert does not come back, though the line stays on screen with **Approve after all** in case it was a mistake. Each decision is recorded in the audit log.

**⚠️ If someone else is really driving that car, never press Unlink: approve, then use Change…** ([the steps](user-manual.md#-shared-or-borrowed-transponder-never-press-unlink)).

If two different competitors hold the same number, it goes to the referee as an unknown transponder as before.

---

## Never connect two timing programs to one decoder

**Never connect RCTC and another timing program (such as RCResults) to the same decoder, or the same simulator instance, at the same time.** Both dial out to the decoder's TCP port. The RC-4 text protocol's tolerance for several clients at once is unconfirmed, so one may silently stop receiving PASSING records. Neither program can detect the other. This is operator discipline. The one safe way to share a decoder is the recorder's `--listen-port` (the step-by-step setup is [run-alongside.md](run-alongside.md)): it holds the single connection and passes every record to each program ([recording-the-decoder.md](recording-the-decoder.md#share-one-decoder-between-programs)).

This is about AMB decoders. Several programs can listen to one OpenStint decoder at once, because it publishes rather than being dialled into.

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

## Trying it without hardware

The **simulator** plays the part of a decoder, so you can try RCTC at home. [trial-quickstart.md](trial-quickstart.md) runs it with a demo club. The rest of this section is for running it from the source code.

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

### Trying it with realistic behaviour

`--mode=realistic` sends what a real track's decoder does, based on recordings of club races: each car has its own signal strength and hit count, some reads are weak, a crossing is now and then followed by a ghost read two to five seconds later, laps have a long tail of slow ones, cars leave the track for a few minutes and come back, and the status line's noise figure drifts. Use it to see how race control, the unknown-transponder and short-lap flags and the boards cope with untidy data.

```
RCTimingControl simulate --mode=realistic --transponders=101,102,103 --interval-ms=12000
```

`--interval-ms` is a typical lap time. Add `--seed=42` to repeat a run exactly. It sends RC-4 text only.

### Following the heat RCTC is running

`--mode=follow` loads the simulator with the cars of whichever heat is on the track, so a simulated meeting behaves like a real one. It needs RCTC's integration API turned on and a **read** API token (Admin, API tokens). It only reads from RCTC.

```
RCTC_TOKEN=rct_... RCTimingControl simulate --mode=follow --rctc=http://localhost:8080
```

When a heat goes to the grid its cars load, most cross once on a warm-up lap, and once the heat runs they set off in grid order and lap as `--mode=realistic` does. A car now and then goes early (about one in thirty; `--jump-start-chance=0.2` makes it far more often, for testing), and a few run on their secondary transponder. When the heat finishes and the next goes to the grid, the simulator switches to that heat's cars. The design and its limits are in the repository under `docs/plans/simulator-follow`.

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

## Decoder Makefile targets

| Target | Description |
|--------|-------------|
| `make simulator` | Run the fake decoder in generative mode on :5100 |
| `make simulator-playback` | Replay `sample-passings.dump` through the fake decoder |
| `make simulator-playback DUMP_FILE=…` | Replay a custom dump file |
