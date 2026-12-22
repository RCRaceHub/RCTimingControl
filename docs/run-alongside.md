# Run beside your current timing system

This guide sets up a **test club** of RCTC that runs at a real meeting next to the timing system the club uses now (RCResults, for example). The club's results stay with the current system. RCTC reads the same laps, so you can compare the two afterwards and find out whether it is ready to take over.

It is for RC-4 text decoders (firmware below 4.5, port 5100, such as the AMB RC3). Nothing here needs RaceHub or the internet on the day.

## The idea

A decoder may accept only one connection, so RCTC and the other system can't both dial it. A small program, the **recorder**, takes the decoder's single connection and passes every record on to both systems. It also writes everything to a file, which is your proof of what the decoder sent.

```
decoder (192.168.1.50:5100)
        |
   [ recorder ]  --> day.dump
    port 5100 on this laptop
     /          \
 RCTC        current system
```

Neither system connects to the decoder itself. Both connect to the recorder's laptop.

## Before the day

1. **A laptop at the track** on the same network as the decoder, with a fixed address for both (for example the decoder at `192.168.1.50`, the laptop at `192.168.1.20`). Turn off sleep.
2. **Firewall:** allow the web port (8080) and the recorder's port (5100, below) in.
3. **Where the dump goes:** a different disk or machine from RCTC's data, so one failure can't lose both.
4. **Check the build.** Open `/about` and make sure it shows the version you expect. An old local build has caused false alarms before.
5. **A separate database.** The test club must not share data with anything else, so give RCTC its own data folder (below).

## Option A: Docker (recommended)

[race-day-docker.md](race-day-docker.md) is this setup in one command: the recorder, a fresh RCTC with its own `raceday/data` folder, and the dump in `raceday/captures`. On Windows run it from a WSL terminal, with the repository cloned into the WSL home folder.

1. In the repository folder, create `.env`:

   ```properties
   DECODER_HOST=192.168.1.50
   CLUB_ADDRESS=192.168.1.20
   ```

2. Start it:

   ```bash
   docker compose -f docker-compose.raceday.yml up -d --build
   ```

3. In RCTC (**http://localhost:8080**), set **Admin → Decoder** to host **`recorder`**, port **5100**, then **Test Connection** and **Save**. The DECODER badge turns green.
4. Point the current system at **the laptop's address (`192.168.1.20`), port 5100**, where it used to say the decoder's address.

The recorder shares on port 5100, the decoder's own port, so the current system keeps its usual port. That does not clash with the decoder: they are different machines. To use another port, set `PROXY_PORT` in `.env` and use that port in both systems.

## Option B: installed app

Run the recorder as the decoder's only client, and give it a port to share on. The port is up to you; 5100 is the easiest, because some programs only accept the decoder's own port, but it must be free on the laptop (stop the simulator or anything else using it). The commands are shown short; the full path for each system is in [recording-the-decoder.md](recording-the-decoder.md#record-to-a-file).

```
RCTimingControl record --host=192.168.1.50 --listen-port=5100 --out=day.dump
```

Without `--listen-port` the recorder keeps the connection to itself and shares nothing. In [recording-the-decoder.md](recording-the-decoder.md) and the test plan, 5101 is used as an example so it can run on a laptop that already has something on 5100.

Then set **Admin → Decoder** in RCTC to host `localhost` (the same laptop) or the laptop's address, and the port you gave `--listen-port`. Point the current system at the same address and port.

Keep `day.dump` and `day.dump.times` together.

## Set up the test club

Skip this if you are keeping the club you already have. Otherwise:

1. Follow the setup wizard, or [provisioning.md](provisioning.md) to skip it, to create the first official and the club.
2. Under **Admin**, set up the track, classes and a race format for each class (the day planner uses them as templates; see [setting-up-a-day.md](setting-up-a-day.md)).
3. Bring in the day's entries with an RC-Timing style CSV or a RaceHub export, and add walk-ins on the day ([user-manual.md](user-manual.md#5-create-the-event-and-bring-in-the-entries)). The CSV preview lets you tick what to apply and never withdraws walk-ins.
4. Check transponders under **Race Control → Transponders**. A number used twice in an event gets a warning.
5. Turn on scheduled backups and take one before the doors open (**Admin → Backups**).

RCTC runs fully without RaceHub, so none of this needs a connection to it.

## On the day

- Test first: pass a transponder over the loop and check **both** systems show the lap and the `.dump` grows. If the second one shows nothing, the decoder or that program won't share; leave RCTC on the recorder and stop using the other, or ask for help.
- Run the meeting in the current system as normal. In RCTC, run practice as open practice, then the heats, so you test the real thing. Each system only sees laps from the moment it connects.
- Watch the DECODER badge. If the link drops it goes amber, then green by itself. Note the time of any drop.
- Things worth trying along the way: the warm-up column on the grid, a marshal lap, a transponder swap, an unknown transponder, a restart of RCTC between races.

### Worth a look

- **Announcer queue:** spoken calls never talk over each other, race calls always win, and stale practice calls are dropped (see the [user manual](user-manual.md#8-run-the-races)).
- **Practice times on drivers' phones:** drivers open `/practice` and see the live practice table.

## After the day

1. Stop the recorder (`Ctrl+C`, or `docker compose -f docker-compose.raceday.yml stop recorder`).
2. Run `RCTimingControl dump-summary --file=day.dump` and compare the passings per transponder with RCTC's lap counts, and with the current system's. A gap in the decoder's sequence numbers means the recorder lost a record; a passing in the dump that RCTC didn't credit is worth reporting. Details are in [recording-the-decoder.md](recording-the-decoder.md#check-what-a-recording-holds); for race-by-race counts use `--windows=races.csv`.
3. Take a backup and copy it, the dump files and `logs/rctiming.log` off the laptop.
4. Write down what was slow, confusing or missing while it is fresh.

[live-testing.md](live-testing.md) has the full checklist for checking RCTC against a real decoder.

## Troubleshooting

- **RCTC can't connect:** check the host and port in **Admin → Decoder** match the recorder's, and the recorder is running (`docker compose -f docker-compose.raceday.yml ps`).
- **Port already in use:** another program has that port on the laptop. Stop it or pick another `--listen-port` (`PROXY_PORT` in Docker).
- **The other system can't connect:** it needs the laptop's address, not `localhost`, and the port open in the laptop's firewall.
- **RCTC on another laptop can't reach the recorder:** see [decoder-proxy-troubleshooting.md](decoder-proxy-troubleshooting.md).
- **Laps missing in one system:** compare with the dump. If the dump has them, report it with the dump, its `.times` file and a backup.
