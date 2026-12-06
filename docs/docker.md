# Running with Docker

Docker runs the same app on Windows, macOS and Linux. It's the quickest way to try the demo club, because it needs no installer and no release.

## What you need

- **Windows or macOS:** [Docker Desktop](https://www.docker.com/products/docker-desktop/), installed and running.
- **Linux:** Docker Engine with the Compose plugin (`docker compose version` should print a version).
- For the published demo, nothing else: Docker downloads the app. To build the app yourself, or to run the club's server, a copy of this repository: `git clone https://github.com/RCRaceHub/RCTimingControl.git`, or **Code → Download ZIP** on GitHub, unzipped.

## Try the demo without building it

Each release is published as a ready-built image for Intel and ARM machines (including Apple Silicon Macs and a Raspberry Pi 4 or 5 with a 64-bit system). Download the demo's compose file into an empty folder and start it:

```bash
curl -fsSLO https://raw.githubusercontent.com/RCRaceHub/RCTimingControl/main/docker-compose.demo-image.yml
docker compose -f docker-compose.demo-image.yml up
```

In Windows PowerShell, type `curl.exe` in place of `curl`. Or open the file on GitHub, choose **Download raw file**, and run the second command in the folder you saved it to.

This starts the same demo as below: the demo club, a simulated decoder and the announcer voice. Sign in at **[http://localhost:8080](http://localhost:8080)** as `admin@example.com` / **`trial123`**. Everything in the next section, from [Starting again from scratch](#starting-again-from-scratch) to [Voice announcements](#voice-announcements), works the same with `docker-compose.demo-image.yml` in place of `docker-compose.demo.yml`, and without `--build`.

By default it runs the newest release, pre-releases included (`edge`). To run the newest stable release (from 1.0, the same releases the installers call stable), or a particular version, set `RCTC_VERSION`:

```bash
RCTC_VERSION=latest docker compose -f docker-compose.demo-image.yml up
RCTC_VERSION=0.2.0-alpha.3 docker compose -f docker-compose.demo-image.yml up
```

In Windows PowerShell, run `$env:RCTC_VERSION="latest"` first, and in Command Prompt `set RCTC_VERSION=latest`. To move to a newer release, run `docker compose -f docker-compose.demo-image.yml pull` before `up`. The demo data is loaded only into a new database, so if the newer version won't start with the old data, run `docker compose -f docker-compose.demo-image.yml down -v` and start again.

## Try the demo

This builds the app from a copy of the repository, so it runs the code you have, including changes not yet released. The first start builds the app inside Docker, which takes several minutes. Later starts reuse the build.

In a terminal, in the repository folder, run:

```bash
docker compose -f docker-compose.demo.yml up --build
```

This starts the app with the demo club (Wyvern RC Club) and a simulated decoder that sends laps for the demo club's twenty-four transponders (101 to 124). When the log shows `Connected to RC-4 decoder at localhost:5100`, open **[http://localhost:8080](http://localhost:8080)** and sign in as `admin@example.com` with the password **`trial123`**. That account is an admin, race director and referee. The demo drivers come with placeholder headshots, car photos and car colours (generated drawings, not real people), so you can try the overlay's **Driver headshots** and **Car colours** options and the colour swatch on the referee screen. The first eight drivers have a headshot. The first four also have a car photo and colours, the next three colours only, and the other drivers none, so their cars show their class colour.

Then follow [Things to try](trial-quickstart.md#things-to-try) in the trial guide to run a race with live timing.

Press `Ctrl+C` to stop the demo. Run the same `up` command (without `--build`) to start it again with the same data.

### Starting again from scratch

To delete the demo's data and start with a fresh demo club:

```bash
docker compose -f docker-compose.demo.yml down -v
```

After pulling a newer version of the repository, add `--build` to the `up` command so Docker rebuilds the app. The demo data is loaded only into a new database, so a demo volume from an older version keeps its old data, and if you can't sign in with `admin@example.com` / `trial123` after an update, run the `down -v` command above and start again.

### Opening it on other devices

Phones, tablets and other computers on the same network can use the demo too, at the address of the computer running Docker, for example `http://192.168.1.50:8080/`. The About page lists the container's own addresses, which other devices can't reach, so use the computer's address instead. On Windows and macOS, allow Docker Desktop through the firewall if a phone can't connect.

### One event for each race type

The demo has seven open events named `Demo: ...`, each with a field sized to show how that kind of race is handled. None has a run order yet, so open the event and generate the rounds yourself.

| Event | Format | Drivers | What to look at |
|---|---|---|---|
| Demo: Timed, rolling start | Timed, rolling start | 8 | Clock starts at the first car across the line |
| Demo: Timed, grid start with finals | Timed, grid start | 12 | Choose a maximum of 6 cars per heat for two heats, then two finals |
| Demo: Bump-up finals | Bump up, 6 per final | 14 | A, B and C finals of 6 with 2 bump-up places |
| Demo: Points finals | Points finals, 4 per final | 12 | Three finals filled from the top |
| Demo: Points finals in legs | Points finals, BRCA rules | 10 | A final in 3 legs with the best 2 counting, round by round qualifying |
| Demo: Shikabane heats and mains | Shikabane, 5 lap heats | 14 | A, B and C mains of 6, promotion and the zombie round |
| Demo: Shikabane timed heats | Shikabane, 3 minute heats | 8 | Heats only, eliminations by hand |

**Two-day meeting for the day planner.** The demo also has **Wyvern Spring Nationals** (5 and 6 December 2026): 2WD and 4WD buggy with twelve drivers each, and a saved two-day plan. Saturday has seeded practice, qualifying, a lunch break and the 2WD finals, and Sunday has the 4WD finals. Open the event, press **Plan the day**, then **Review and generate** and confirm, and run it with the simulator. See [Setting up a day](setting-up-a-day.md).

**Single day with no plan.** **Club Night Practice and Race** (12 December 2026) has 2WD buggy and six drivers entered but no plan, so you can try planning a day from nothing: press **Plan the day**, add Qualifying and Finals, put the class in a group, save and generate. The end-to-end tests do exactly this.

Open practice is not an event: start it from race control. Pat Drift and Max Lap also have a secondary transponder (204 and 207) that the simulator does not play, for trying a swap. Because the simulator plays all twenty-four transponders whichever race is running, cars not in that race show up as unknown transponders; dismiss them, or run `simulate --mode=generative --transponders=...` yourself with just the cars you want.

### If port 8080 is in use

Set a different port when starting:

```bash
HOST_PORT=8081 docker compose -f docker-compose.demo.yml up --build
```

On Windows Command Prompt, run `set HOST_PORT=8081` first. Then open `http://localhost:8081`.

### Voice announcements

The demo includes the announcer voice server (Piper) with one voice, so race control speaks announcements from the server. The first start downloads the voice, so it needs the internet; after that it runs offline. If the voice server is down, race control falls back to the browser's own voice.

For a live meeting where the decoder must be recorded and shared with the club's other timing system, use `docker-compose.raceday.yml`: see [race-day-docker.md](race-day-docker.md).

## Running the club's server with Docker

Docker can run the club's own copy of the app on a laptop or a small server on the club network, in place of the installer. `docker-compose.club.yml` starts the app and the announcer voices (Piper) and restarts them whenever Docker starts.

### Before you start

- Give the machine a fixed address on the club network, either a reserved address in the router or a static IP, so phones and boards can find it again next time. For example `192.168.1.50`.
- **Linux server:** make sure Docker starts at boot (`sudo systemctl enable docker`).
- **Windows or macOS laptop:** in Docker Desktop's settings, turn on **Start Docker Desktop when you sign in**. The app runs only while Docker Desktop is running.
- The first start needs the internet, to download the base images and the voices. After that it runs offline.

### Start it

In the repository folder, create a file called `.env` holding the machine's address:

```properties
CLUB_ADDRESS=192.168.1.50
```

`CLUB_ADDRESS` is the address the About page shows other devices. The app can't see the machine's address from inside the container, so without it the About page lists addresses no other device can reach. Several can be given, separated by commas, for example `192.168.1.50,club-timing`. Docker reads `.env` every time, so the setting stays in place for restarts and upgrades.

Then start it:

```bash
docker compose -f docker-compose.club.yml up -d --build
```

Open **http://localhost:8080** on that machine and follow the setup wizard to create the first official and the club, and set the decoder's address. To skip the wizard, give those answers as environment variables or a settings file instead; see [provisioning.md](provisioning.md). Phones, tablets and boards use `http://192.168.1.50:8080/`. If they can't connect, check the machine's firewall allows port 8080 (on Linux with `ufw`, `sudo ufw allow 8080/tcp`; on Windows and macOS, allow Docker Desktop through the firewall).

To use port 80, so devices can open `http://192.168.1.50/` with no port, add `HOST_PORT=80` to `.env` and give the address as a full URL: `CLUB_ADDRESS=http://192.168.1.50/`.

### From the published image, without the repository

`docker-compose.club-image.yml` runs the same server from the ready-built image, so the machine needs no copy of the repository and nothing is built on it. It also suits a Docker manager such as Portainer or Dockhand: add the file's contents as a stack and set the variables in the manager instead of a `.env` file.

For a new server, download it into a folder of its own, create the same `.env` file beside it, and start it. To move a server already running from `docker-compose.club.yml`, download it into that repository folder instead, so it keeps the data (see below).

```bash
curl -fsSLO https://raw.githubusercontent.com/RCRaceHub/RCTimingControl/main/docker-compose.club-image.yml
docker compose -f docker-compose.club-image.yml up -d
```

`RCTC_VERSION` in `.env` picks the release. `latest` (the default) is the newest stable release, from 1.0 onwards, the same releases the installers call stable. `edge` is the newest release including pre-releases, and a version such as `RCTC_VERSION=0.2.0-alpha.3` pins the server to that release, so it changes only when you change the setting. Until 1.0 is out, set `edge` or a version, because `latest` has nothing to point at yet.

Everything below works the same with `docker-compose.club-image.yml` in place of `docker-compose.club.yml`, except upgrading: see [Upgrading](#upgrading). The data lives in a volume named after the folder (or the stack's name in a Docker manager), so a server already running from `docker-compose.club.yml` keeps its data only if the new file is started from the same folder. Started from another folder, it gets an empty volume and opens the setup wizard: your data is still in the old volume, so stop the new one and start it from the repository folder. Stop the old one first with `docker compose -f docker-compose.club.yml down` (without `-v`), and take a backup under **Admin → Backups**. Pick a release at least as new as the code you built: an older release won't recognise a database a newer build has already changed.

### Secure connection (HTTPS)

The secure connection described in [installing.md](installing.md#secure-connection-https) works in Docker too, but the compose files publish only port 8080. In `docker-compose.club.yml`, add `RCTIMING_HTTPS_ENABLED: "true"` to `environment:` and `- "8443:8443"` to `ports:`, then run `docker compose -f docker-compose.club.yml up -d`. Set `CLUB_ADDRESS` to the machine's real address or name, because the certificate can only cover names the app can see (inside a container it can't see the machine's own). The certificates are kept in the `club_data` volume, so they survive upgrades.

### Where the data is

Everything the app keeps is in the `club_data` volume, mounted at `/data` in the container: the database `rctiming.db`, `backups/`, `uploads/` and the `jwt-secret` sign-in key. It survives stopping, restarting and rebuilding. Only `docker compose -f docker-compose.club.yml down -v` deletes it, so never add `-v` on the club's server.

Settings that [installing.md](installing.md#changing-settings) puts in `application.properties` go in the `environment:` list of `docker-compose.club.yml` instead, in capitals with underscores. For example, to keep the backups on a USB stick mounted at `/media/usb`, add `RCTIMING_BACKUP_DIRECTORY: /backups` to `environment:` and `- /media/usb/rctiming-backups:/backups` to `volumes:`. The folder must be writable by the container's user (uid 10001): `sudo install -d -o 10001 /media/usb/rctiming-backups`.

### Upgrading

Pull the newer version of the repository, then rebuild and restart:

```bash
git pull
docker compose -f docker-compose.club.yml up -d --build
```

The data stays in the volume. Take a backup under **Admin → Backups** first.

From the published image, take the backup, set `RCTC_VERSION` to the new version if you pinned one, then pull and restart:

```bash
docker compose -f docker-compose.club-image.yml pull
docker compose -f docker-compose.club-image.yml up -d
```

A Docker manager does the same with its pull or redeploy button, or its automatic update check.

### Restoring a backup, or a lost admin password

Stop the app, run the command in a one-off container, then start the app again:

```bash
docker compose -f docker-compose.club.yml stop app
docker compose -f docker-compose.club.yml run --rm --no-deps app restore /data/backups/<file>
docker compose -f docker-compose.club.yml start app
```

`reset-admin-password` works the same way (see [installing.md](installing.md#locked-out)).

The app listens on plain HTTP and is meant for the club network. Don't expose it to the internet as it is.
