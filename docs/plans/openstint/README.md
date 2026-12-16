# OpenStint decoder support

Status: **PRs 1 to 5 are built and merged (without PR 5's optional per-car quality flag); PR 6 (split timing, #1098) is deferred until there is hardware.** Not yet tested on real hardware (no decoder to hand). Apart from the deferred note on PR 6, the sections below are the plan as written before the build, so "What is already in RCTC" describes the code before it and the build may differ; check `main`.

[OpenStint](https://openstint.org) ([source](https://github.com/zsellera/openstint), GPL-3.0) is a cheap, open source lap timing decoder: an RTL-SDR v4 (about $30) or HackRF One reads the transponder's radio signal on a Raspberry Pi 3 or a laptop. It reads its own open transponder and AMB/RC3 clones (MRT, Waldo, Vostok). The goal is to let a club choose it as the decoder, beside the AMB/RC-4 decoder, without changing anything that works today.

Tracking issue: #1099 (one issue per PR is linked from it).

## What OpenStint gives us

The decoder process publishes one-way, text messages over a **ZeroMQ pub-sub** socket (port 5556 by default). Subscribers connect to it; nothing is sent back. Full reference: its `docs/decoder-protocol.md`. Message types, first character:

| Type | Fields | Meaning |
|---|---|---|
| `P` passing | `P <timestamp_ms> <OPN or AMB> <transponder_id> <rssi_dB> <hit_count> <pass_duration_us> <mer_dB>` | One crossing of the loop. |
| `S` status | `S <timestamp_ms> <noise_dBFS> <dc_offset> <frames_received> <frames_processed> <jitter_p95_ms>` | About once a second, even with no passings. |
| `T` time sync | `T <timestamp_ms> <type> <id> <transponder_timecode>` | From OpenStint transponders about once a second; lines up several decoders for sector times. |
| `L` learning | `L <timestamp_ms> START/INTERRUPTED/DONE/RESET ...` | RC4 trainer only. |

Facts that shape the design:

- **Time** is milliseconds on a steady clock counting from the start of the decoder *process*; it restarts at zero when the process restarts. Same shape as the AMB decoder's seconds since power-on, so `EpochAnchor` (anchor to the server clock at the first passing, add the decoder's own offsets) fits. Passing-to-passing differences come from the decoder's clock, so network delay never reaches a lap time.
- **Accuracy** is the host's scheduler jitter, measured by the project at about 0.5 to 3 ms (RTL-SDR on a Pi 3: 0.5 ms; HackRF on Windows: 10.9 ms). Millisecond resolution, the same as RC-4.
- **Transponder id** is a non-negative number (up to 7 digits today, may widen), with a type `OPN` (OpenStint) or `AMB`. The two ranges can overlap. A single digit id such as `0` is valid.
- **A car parked on the loop** is reported when it drives off, with `pass_duration` 0.
- **No sequence numbers and no buffering.** Pub-sub drops messages sent while nobody is subscribed, and a missed passing cannot be detected. This is weaker than the RC-4 text stream (which has sequence numbers; RCTC's `SeqGapDetector` uses them).
- **Extras the AMB decoder does not give:** signal strength (RSSI), signal quality (MER), hit count, pass duration (speed), and a health reading in `S` (noise, dropped frames, jitter).
- OpenStint also ships its own bridges to RCGTiming, LapBeeps and ZRound. We do not need them: RCTC subscribes directly.

## What is already in RCTC

- `TimingSource` (`decoder-protocol` module) is the seam: `start()`, `stop()`, passings delivered to a callback from the source's own thread. `AmbRc4TimingSource` is the only implementation.
- `EpochAnchor` converts a decoder's own time to UTC microseconds, detects a restart, and cuts to 1 ms or 10 ms.
- `EpochCorrectedPassing` (transponder number as **text**, time, sequence number, decoder id, strength, hits) is what the app publishes as `LapPassingEvent`. The transponder number is already text, so `0` and wider ids need no model change.
- `DecoderListener` (a `SmartLifecycle`) owns the source, builds it from the club profile (`decoder_host`, `decoder_port`, `decoder_protocol`), swaps it when the settings change (with a generation number so a retired source's late callbacks are ignored), and publishes decoder connected or not.
- `decoder_protocol` is a free `VARCHAR(10)`; the API validates `RC4|P3` (P3 is accepted but not implemented, so the listener sits idle). The Decoder settings form has a Protocol list with a default port per protocol.
- `DecoderProbe` backs "Test connection" (opens TCP, waits for one valid RC-4 record).
- `decoder-simulator/` is a fake RC-4 decoder (generative, playback and track modes).
- `SplitLoopListener` runs extra decoders for sector times, today RC-4 only.

## Decisions (from the maintainer)

| Topic | Decision |
|---|---|
| Transport | **JeroMQ** (pure Java ZeroMQ, MPL-2.0, on Maven Central) inside RCTC, as a subscriber. No bridge process. |
| Transponder id | **Number only, type ignored**, as an entry's transponder is a number today. A club that mixes OPN and AMB transponders with overlapping numbers would clash; documented, not solved now. |
| Scope | Everything, as separate planned PRs (below). |
| Hardware | None yet: built and tested against a simulator and the documented protocol; docs say "untried on real hardware" until someone runs it. |
| Existing behaviour | **Additive only.** RC-4 stays the default, and its parser, source, topics, payloads and audio do not change. Choosing OpenStint is a new value in the existing Protocol list. |

## Planned PRs

Each carries its own Javadoc, docs and tests (CLAUDE.md rule 5) and gets the usual review. Order matters; each is shippable alone.

1. **Parser.** `OpenStintParser` in `decoder-protocol` (pure, no Spring, no ZeroMQ): `P`, `S`, `T` and `L` lines into records, tolerant of extra trailing fields ("reserved for future use") and of malformed lines (skipped and counted, never thrown). Tests pin every example in OpenStint's protocol page. Decide how a backwards step in the decoder's clock is treated: it is a steady clock, so *any* regression means a restart, and the source re-anchors (the RC-4 rule of "more than 10 seconds back" is too loose for a 1 s heartbeat).
2. **Source.** `OpenStintTimingSource implements TimingSource` in `decoder-protocol`, adding JeroMQ. A SUB socket with an empty subscription, one thread, ZeroMQ's own reconnect. **Connected** means a message (any type) arrived in the last ~5 s, since `S` comes about every second; silence reports reconnecting, the same states as `AmbRc4TimingSource.ConnectionState`. Tests use an in-process JeroMQ publisher. Register the JeroMQ licence wherever the project lists third-party licences.
3. **Simulator.** `simulate --protocol=openstint` in `decoder-simulator` publishing `P` and `S` (and `T`) over JeroMQ with the same generative, playback and track modes, so the demo, the Docker demo and the end-to-end tests can use it. Adds a test that the same recorded race gives the same lap times through the RC-4 and the OpenStint path.
4. **Wire it in.** Accept `OPENSTINT` in the decoder settings (API validation, the Protocol list, default port 5556), `DecoderListener` picks the source from the protocol through its existing factory, `DecoderProbe` waits for one valid `P` or `S`, "Test connection" says so, the status light follows the source. `docs/decoder.md` gets a section (what to buy, how to run OpenStint on the Pi or the same laptop, the host and port to enter, the firewall port, the clash caveat and the "no missed passing detection" caveat); `REQUIREMENTS.md`, the Decoder walkthrough and the developer diagrams updated. Nothing changes for a club on RC4.
5. **Signal quality and health.** Carry RSSI, MER, hit count and pass duration on the passing, and show the decoder's health (noise, dropped frames, jitter) on the Decoder page and in the existing clock-health reading, on a **new** system topic so no current payload changes (`docs/stomp-contract.md` and its test updated). Optional per-car quality flag for the referee.
6. **Split timing with OpenStint.** Let `SplitLoopListener` use an OpenStint source, and use `T` messages to line several decoders up for sector times. This one needs real hardware to prove the sector accuracy, and stays marked untried until then. **Deferred:** split loops still read RC-4 decoders only, and #1098 stays open.

## Risks and things to check

- **Missed passings are invisible.** Restarting RCTC (or a dropped link) mid-race loses passings with no sequence gap to flag it. Say so in the docs, rely on the status heartbeat for "connected", and do not claim the RC-4 level of loss detection. Marshal lap adjustments are the recovery, as today.
- **Slow joiner:** a ZeroMQ subscriber can miss the first messages after connecting. Harmless for a continuous stream; worth a test.
- **Where OpenStint runs.** It must be reachable from RCTC: the same laptop (`localhost`) or a Pi on the venue network. Its publisher binds all interfaces on 5556 with no authentication, so anyone on the network can read the timing. Same trust level as the AMB decoder's open TCP port; mention it in the docs.
- **Transponder validation.** Check entries, walk-ins and imports accept an id of `0` and ids wider than 7 digits.
- **Re-anchor mid-race.** If OpenStint restarts during a race, the clock restarts and laps spanning the restart are wrong, as with an AMB power cycle today. Same handling, documented.
- **Licence.** OpenStint is GPL-3.0. RCTC only speaks its documented network protocol and copies none of its code, so RCTC's own licence is unaffected. Write the parser from the protocol page, not from their source.
- **Nothing else is touched.** No existing endpoint, STOMP topic, payload or audio cue changes; the contract tests (`PublicOpenApiContractIT`, `ExtOpenApiContractIT`, the STOMP payload test) must stay green with no regenerated snapshots in PRs 1 to 4.

## Not in scope

OpenStint's RC4 learning mode (`L`; the project itself says RC4 is not actively pursued), controlling the decoder (gain, device) from RCTC, running OpenStint from inside RCTC, and the type-aware transponder identity (it would change the entry model and the RaceHub contract).
