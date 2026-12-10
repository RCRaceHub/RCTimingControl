# Installing on a venue laptop

RC Timing Control installs as one package on the laptop that sits by the decoder. The package carries its own Java runtime, so the laptop needs no Java and no Docker. The app runs as a background service with no window and starts when the laptop boots. Officials' phones and tablets and the spectator boards open it in a browser over the venue network.

## What you need

- A laptop running Windows 10 or 11 (64-bit), macOS 12 or later, or a Debian-based Linux such as Ubuntu.
- The installer for that system:

| System | File |
|--------|------|
| Windows | `RCTimingControl-<version>.msi` |
| macOS | `RCTimingControl-<version>.pkg` |
| Linux | `rctimingcontrol_<version>_amd64.deb`, or `_arm64.deb` on ARM |

To build an installer yourself, see [Building the installers](#building-the-installers).

## Install

**Windows.** Double-click the `.msi` file and follow the prompts. Windows may say it protected your PC, because the installer is not signed yet. Choose **More info**, then **Run anyway**. The installer also adds a Windows Firewall rule so other devices can connect on private networks. When the laptop joins the venue network, set that network to **Private** (**Settings → Network & internet → Wi-Fi** or **Ethernet → the network → Private network**). Windows treats new networks as public, and blocks phones from reaching the app on a public network.

**macOS.** The package is not signed yet, so double-clicking it shows a warning. Right-click the `.pkg` file, choose **Open**, then **Open** again. Or open **System Settings → Privacy & Security** and choose **Open Anyway**.

**Linux.** On Ubuntu, Debian or another Debian-based system (64-bit Intel or AMD, or 64-bit ARM such as a Raspberry Pi 4 or 5), download the `.deb` for your processor (`_amd64.deb`, or `_arm64.deb` on ARM) from the releases page and install it:

```bash
sudo apt install ./rctimingcontrol_<version>_amd64.deb
```

The service starts as soon as the install finishes. To update, download the newer `.deb` and run the same command; the service restarts and keeps its data. Alphas built after `v0.2.0-alpha.1` carry a build number, so apt treats each newer one as an upgrade.

**An apt repository is planned but not published yet.** Until the first stable release, install and update from the `.deb` files as above. When it is live, the club's repository will let later releases arrive with the laptop's normal updates:

```bash
sudo install -d -m 0755 /etc/apt/keyrings
sudo curl -fsSL -o /etc/apt/keyrings/rctc-archive-keyring.gpg https://rcracehub.github.io/RCTimingControl/apt/rctc-archive-keyring.gpg
sudo curl -fsSL -o /etc/apt/sources.list.d/rctimingcontrol.sources https://rcracehub.github.io/RCTimingControl/apt/rctimingcontrol.sources
sudo apt update
sudo apt install rctimingcontrol
```

The packages are signed, and apt checks the signature against that key. The service starts as soon as the install finishes. To update later, run `sudo apt update && sudo apt upgrade`; the service restarts and keeps its data. The repository has two channels. **stable**, which the commands above use, carries the newest final release. **testing** also carries alpha and other pre-releases, for trying a new version before race day; to follow it, download `rctimingcontrol-testing.sources` instead of `rctimingcontrol.sources` (use only one of the two, and delete the other file from `/etc/apt/sources.list.d/` to switch). Until the first final release (1.0), stable is empty, so use testing: download `rctimingcontrol-testing.sources` in the second command above. Each channel holds one release; older ones stay on the GitHub releases page. The laptop needs the internet only to install and update, not for racing.

## First run

1. On the laptop, open **http://localhost:8080** in a browser. The setup wizard asks for the club profile, a track, a race format, the first official's account and the decoder, then offers an optional network name and, for clubs that book through RaceHub, an optional step that links RaceHub's classes to yours. To skip the wizard on a new install, give the account, club and decoder answers in the settings file instead; see [provisioning.md](provisioning.md).
2. Open **http://localhost:8080/about** to see the addresses other devices should use, for example `http://192.168.1.50:8080/`. The same addresses are written to the log each time the app starts.
3. On a phone connected to the same Wi-Fi or network, open one of those addresses and sign in.

These guides are also served by the app at `/docs` on the same address (for example `http://localhost:8080/docs`), with a menu and search, so they can be read on the laptop or a phone without the internet.

The address by the laptop's name, such as `http://timing-laptop:8080/`, works on most phones and keeps working if the laptop gets a different IP address. If it does not work on a phone, use the IP address instead.

If a phone cannot connect, check that it is on the same network as the laptop and not on mobile data. Then check the laptop's firewall. On Windows, check the venue network is set to Private. On macOS with the firewall turned on, allow incoming connections for RC Timing Control in **System Settings → Network → Firewall → Options**. On Linux with `ufw` enabled, run `sudo ufw allow 8080/tcp`.

## Where things are kept

The data lives outside the install folder, so installing a newer version keeps it.

| System | Data folder |
|--------|-------------|
| Windows | `C:\ProgramData\RCTimingControl` |
| macOS | `/Library/Application Support/RCTimingControl` |
| Linux | `/var/lib/rctimingcontrol` |

On Linux the service runs as its own unprivileged user, `rctiming`, so use `sudo` to look in the folder. The folder holds:

- `rctiming.db`, the database;
- `backups/`, the automatic backups;
- `uploads/`, the club logo and announcer clips;
- `logs/rctiming.log`, the app's log;
- `jwt-secret`, the key that signs officials' sign-ins, created on first start. Keep it private;
- `racehub-key`, only if an admin has pasted a RaceHub key into the app (see [Sending results to RaceHub](#sending-results-to-racehub)). It is encrypted and not part of backups, so keep it private too;
- `tls/`, only if the secure connection is on (see [Secure connection](#secure-connection-https));
- `application.properties`, only if you have created one (see [Changing settings](#changing-settings)).

## Changing settings

To change a setting such as the port, create a file called `application.properties` in the data folder, then restart the service. For example:

```properties
# Use port 80, so devices can open http://timing-laptop/ with no port number
server.port=80
# Keep backups on a USB stick
rctiming.backup.directory=E:/rctiming-backups
# Announce the laptop on the venue network as timing.local
rctiming.network.mdns-name=timing
```

With `rctiming.network.mdns-name` set, the app announces itself by that name over mDNS, so devices can open `http://timing.local:8080/` without knowing the laptop's address. Windows 10 and later, macOS, iOS and Android look up `.local` names themselves; the About page lists the name first. The name is announced on IPv4 only, and the app looks at the laptop's network every 30 seconds, so a laptop that boots before its network is up, or moves to another network, is picked up without a restart. If another device already uses the name, the app logs the name it got instead. The setup wizard's optional **Network Name** step suggests `rctiming`, writes this setting for you, and after a restart checks that the device you are using can reach the name and shows its address as a QR code; the wizard can be reopened at `/setup`. It is off unless you set it, and it does not work from inside Docker, because multicast cannot cross Docker's network (use host networking, or leave it off and set `CLUB_ADDRESS`). Because `http://timing.local` is plain HTTP, browsers treat it as not secure, so the sound card list on the audio output page works only at `http://localhost:8080` on the laptop itself, unless you turn on the secure connection below.

## Secure connection (HTTPS)

Browsers only offer the sound card list on the audio output page, and some other device features, on a secure page. A public authority cannot sign `.local` names or private addresses, so the app acts as the club's own certificate authority instead. HTTPS is **on by default** and runs beside plain HTTP, so existing bookmarks, boards and OBS sources keep working. To change the port or switch it off:

```properties
# On by default; set to false to serve plain HTTP only
rctiming.https.enabled=true
# The default; change it if 8443 is taken
rctiming.https.port=8443
```

If port 8443 is already used by something else, or the certificate files named below cannot be read, the app logs an error and starts with HTTP only rather than failing; set another port to get HTTPS. When upgrading an install from before this was the default, the app opens port 8443 on first start; allow it in the laptop's firewall if devices cannot connect, or set `rctiming.https.enabled=false` to keep the old behaviour. You can also switch it on or off from **Club profile → Secure connection**, which writes these lines for you; it still takes a restart. Devices open `https://timing.local:8443/` (the About page lists every secure address). The app creates a club certificate authority valid for 10 years and a server certificate valid for 1 year that covers the laptop's names and addresses. The server certificate is renewed automatically within 30 days of expiry, and re-issued when the laptop gains a new address or name; the app checks every 10 minutes and picks the change up without a restart. The certificates live in the `tls` folder of the data folder. Back that folder up with the rest of the data folder, and keep it private, because whoever holds the authority's key can issue certificates the club's devices trust.

### Using your own certificate

To serve a certificate you bought, or one from your club's or a free public authority, give the app the PEM files in `application.properties`. The certificate file holds the server certificate first, then any intermediate certificates; the key file is the matching private key.

```properties
rctiming.https.certificate=/etc/rctiming/fullchain.pem
rctiming.https.private-key=/etc/rctiming/privkey.pem
# Only if the key is encrypted
rctiming.https.key-password=secret
```

Restart the app. The app then makes no certificates of its own, the club certificate download is switched off, and devices need nothing installed, as long as they open the address the certificate was issued for (a bought certificate covers a real domain name, not an IP address or `.local` name). The app does not renew it: when you get a new one, replace the files and restart. Remove the two lines to go back to the app's own certificate.

Each device warns about the certificate until it trusts the club authority. On the About page, download the club certificate and follow the steps shown there for Windows, macOS, iOS, Android or Linux. This is needed once per device, and the 10-year lifetime means it will not need repeating soon.

If something goes wrong on the day, an administrator can open **Club profile → Secure connection** and press **Make a new server certificate** (devices keep trusting it) or **Make a new club certificate** (a new authority and a new server certificate; every device must download and trust the new certificate again, so the app asks first). Both are recorded in the audit log.

On Linux the backup folder must be one the `rctiming` user can write to. For a folder on the laptop's own disk, create it with `sudo install -d -o rctiming -g rctiming /srv/rctiming-backups`. A USB stick or network share has to be mounted so that user can write to it, for example with `uid=rctiming,gid=rctiming` in its mount options. The desktop's automatic mount under `/media/<your name>` is private to you, so the service can't use it.

## Copying backups off the laptop

A backup on the laptop's own disk does not survive the laptop being lost, stolen or broken, so keep a copy somewhere else. The simplest way needs no code: point `rctiming.backup.directory` (see "Changing settings" above) at a folder that a sync tool keeps in the cloud, then restart the service.

- **Windows and macOS:** install the Dropbox or Google Drive desktop app, then set `rctiming.backup.directory` to a folder inside its sync folder, for example `C:/Users/club/Dropbox/rctiming-backups`. Each backup is uploaded when the app finishes writing it.
- **Linux:** Google has no Linux desktop client. Use a folder synced by another tool (Dropbox has a Linux client, or `rclone`/Syncthing can mirror the folder to a drive or another machine), or a mounted network share. The `rctiming` user must be able to write to the folder (see the Linux note on backup folders above).
- **A USB stick** also works and needs no account: swap it for a second stick after each race day.

Backups hold names, BRCA numbers and transponder numbers, so the sync account and folder must belong to the club and be shared only with officials who need it. Restoring from a downloaded copy uses the same command as any other backup, in "Restoring a backup" below.

Uploading straight from the app to Dropbox or Google Drive, with encryption, is not built; it will be added if clubs ask for it.

## Backing up the settings on their own

**Club profile → Settings file** downloads the club's configuration as one small JSON file: the club's details, announcer settings and default voice, live timing thresholds, decoder address, where results are published, the privacy notice and the governing bodies. It leaves out race history, officials and passwords, the sign-in key, the logo, uploaded horn sounds and the RaceHub address (which can carry a secret), so it is safe to keep with the club's papers. It does hold the club's contact details (email, phone, website), which you may not want to share widely. On a new install, or after a reset, choose the file under **Use a settings file**; the page lists what it holds and which parts would change anything, and nothing is changed until you press Import. Governing bodies are added or updated by code and never removed. This does not replace backups: the full data folder and the scheduled backups still hold everything else, and every setting changed in the app is already kept in the database and survives a restart.

## Sending results to RaceHub

For events whose entries were imported from RaceHub, the app sends the results back as each race finishes, when a finished race is corrected, and when the event is completed, which closes the race day (see [results-export-v1.md](results-export-v1.md)). Give it RaceHub's address and the club's key. You set RaceHub's address once, and results, **Find RaceHub events**, the class and format lists and imports all use it. Both can be entered on the **Connection** tab of **RaceHub** in the admin panel; or the key can go in `application.properties`, and so can the address, which is then the default used while the admin panel's is empty:

```properties
rctiming.racehub.url=https://racehub.example
rctiming.racehub.token=the-key-from-racehub
```

The address is RaceHub's own, with no path after it (`https://racehub.example`); the app adds the paths it needs. If you paste a full address such as `https://racehub.example/api/rctc/v1/events`, only the part before `/api/` is kept. It must start with `https://`, since the key goes with every request. A club that set a results address (`rctiming.racehub.results-url`) and an events address separately before this keeps working: those are used only while no RaceHub address is set, and saving the one address on the **RaceHub** page replaces them.

To change the key later without a restart, paste the new one into **RaceHub key** on the **RaceHub** page. It applies at once, is kept encrypted in the data folder, is never shown again, and also goes to the entry feeds of events taken from RaceHub. **Clear** puts the key in the settings file back in use. A safe rotation is: make the new key in RaceHub, paste it here, check **Find RaceHub events** still lists your meetings, then revoke the old key in RaceHub. Without both an address and a key the results wait in the app, and are sent once both are set. Entering them in the admin panel applies at once; changes to `application.properties` need the service restarted. A club with no key and no results site runs standalone; **RaceHub** is still in the admin menu so you can open it and connect. The laptop doesn't need to be online while racing: results queue while the network is down and go when it is back. **RaceHub** in the admin panel shows what has been sent, and each event's page has a **Download results** button for taking the file across by hand, and each event's row in **Events** has a **Re-upload** button that queues its results for RaceHub again (after a reinstall it also sends them above the revision RaceHub already holds, replacing the old results).

### If RaceHub is behind Cloudflare Access

Some RaceHub servers sit behind Cloudflare Access, which turns away any request that doesn't carry a service token before RaceHub sees it. If yours does, RaceHub's administrator gives the club a **client id** and a **client secret** for it, and you add them next to the key:

```properties
rctiming.racehub.access-client-id=the-client-id.access
rctiming.racehub.access-client-secret=the-client-secret
```

They are sent as the `CF-Access-Client-Id` and `CF-Access-Client-Secret` headers, **only to RaceHub's own address** (the RaceHub address), never to any other feed address. The club's key is still sent as well. Set both or neither: the app refuses to start with only one. A club whose RaceHub isn't behind Cloudflare Access leaves them out and nothing changes. The secret lives only in this file; the admin panel never shows it and the settings file download leaves it out. If RaceHub answers `403` with a Cloudflare page rather than its own message, the service token is missing, wrong or expired.

## Publishing a results site

A club without RaceHub can still put its results on the web. Choose **A results site** (or both) under **Publish results to** in **RaceHub**, then press **Download results site (zip)** and upload the files to the club's web space; they are plain pages with no scripts. To have the app keep a folder up to date by itself after each race, correction and day close, set the folder in `application.properties` and point a sync tool at it:

```
rctiming.results-site.directory=C:/Users/club/results-site
```

The folder is also rewritten every 5 minutes (`rctiming.results-site.refresh-minutes`), which picks up changes that raise no signal of their own, such as a restarted race or a competitor's public name setting.

The pages show the same names as the public screens (each competitor's public name setting) and no lap-by-lap times or penalty reasons.

## Sending a live feed

The app can send each race as it runs to a relay on the internet, so people away from the track can follow it (see [live-feed-v1.md](live-feed-v1.md)). The laptop connects out to the relay; nothing connects in to it. Give it the relay's address and the club's key in `application.properties`:

```properties
rctiming.livefeed.relay-url=wss://relay.example/publish
rctiming.livefeed.token=the-key-from-the-relay
```

The address must start with `wss://`, since the key goes with the connection. Restart the service after setting them. Race control then shows the live feed's state in its status bar, with a **Send this event** switch that the race director turns on for each event to be sent. If the network or the relay drops out, racing carries on and the feed picks up again when it is back.

## Starting and stopping the service

| System | Stop | Start |
|--------|------|-------|
| Windows | `sc stop RCTimingControl` (or the Services app) | `sc start RCTimingControl` |
| macOS | `sudo launchctl bootout system/dev.monkeypatch.rctiming-RCTimingControl` | `sudo launchctl bootstrap system /Library/LaunchDaemons/dev.monkeypatch.rctiming-RCTimingControl.plist` |
| Linux | `sudo systemctl stop rctimingcontrol-RCTimingControl` | `sudo systemctl start rctimingcontrol-RCTimingControl` |

Run Windows commands from an administrator Command Prompt.

## Restoring a backup

Stop the service, then run the restore command as an administrator (Windows) or with `sudo` (macOS, Linux):

| System | Command |
|--------|---------|
| Windows | `"C:\Program Files\RCTimingControl\RCTimingControl.exe" restore "C:\ProgramData\RCTimingControl\backups\<file>"` |
| macOS | `sudo /Applications/RCTimingControl.app/Contents/MacOS/RCTimingControl restore "/Library/Application Support/RCTimingControl/backups/<file>"` |
| Linux | `sudo /opt/rctimingcontrol/bin/RCTimingControl restore /var/lib/rctimingcontrol/backups/<file>` |

Then start the service again. The restored database is given the data folder's owner, so on Linux the service can still write to it after a restore run with `sudo`.

## Locked out

If no admin can sign in (the only admin forgot their password, or was disabled), reset an admin's password from the laptop itself. Stop the service, then run the command as an administrator (Windows) or with `sudo` (macOS, Linux), giving the admin's email:

| System | Command |
|--------|---------|
| Windows | `"C:\Program Files\RCTimingControl\RCTimingControl.exe" reset-admin-password admin@club.example` |
| macOS | `sudo /Applications/RCTimingControl.app/Contents/MacOS/RCTimingControl reset-admin-password admin@club.example` |
| Linux | `sudo /opt/rctimingcontrol/bin/RCTimingControl reset-admin-password admin@club.example` |

It asks for the new password twice (at least 8 characters). Run it with no email to list the admins. The command also enables the account if it was disabled, gives it the Admin role if it had lost it, and signs it out everywhere. The change shows in **Admin → Officials** under recent changes, as made from the command line. Then start the service again.

Anyone who can run commands as an administrator on the laptop can do this, so keep the laptop's own login safe.

## Other ways to run it

The installer is the way to run a real meeting. To try the app without installing it, or to run it from Docker on a laptop or small server on the club network, see [docker.md](docker.md). [race-day-docker.md](race-day-docker.md) sets up Docker for a live meeting, with a recorder that shares the decoder feed with another timing system and keeps a copy of everything the decoder sends.

## Upgrading

Install the newer package over the old one, the same way as the first install. The service stops, the new version is put in place, and the service starts again. The new version updates the database to its format when it starts.

## Uninstalling

Uninstall it the usual way for the system: **Settings → Apps** on Windows, or `sudo apt remove rctimingcontrol` on Linux. On macOS, run `sudo launchctl bootout system/dev.monkeypatch.rctiming-RCTimingControl`, then delete `/Library/LaunchDaemons/dev.monkeypatch.rctiming-RCTimingControl.plist` and `/Applications/RCTimingControl.app`. Uninstalling leaves the data folder in place. Delete it as well to remove everything.

## Building the installers

Each installer is built on the system it is for. You need JDK 21 and Node 26 or newer, and:

- **Windows:** the WiX Toolset 3, and the 64-bit `nssm.exe` from [NSSM 2.24](https://nssm.cc/download), which registers the service.
- **macOS:** the Xcode command line tools.
- **Linux:** `fakeroot` (`sudo apt install fakeroot`).

Then run:

```bash
./gradlew -PbundleFrontend :app:installer
# Windows also needs the path to nssm.exe:
#   gradlew -PbundleFrontend -PwindowsServiceInstaller=C:\tools\nssm\win64\nssm.exe :app:installer
```

The installer is written to `app/build/installer/out/`. Add `-x generateJooq` to any of these Gradle commands: the generated database code is committed, and skipping it stops a local build rewriting tracked files (CI does the same). On a Windows laptop, build the Linux `.deb` from WSL and the `.msi` from Windows itself. The installer's version is the numeric part of `VERSION` (`0.1.0-alpha.1` builds `0.1.0`); pass `-PinstallerVersion=0.1.1` to set it. A `.deb` keeps the pre-release part, so apt can tell alphas apart: `0.2.0-alpha.1` builds `0.2.0~alpha.1`, which apt sorts before the final `0.2.0`, and `-PbuildNumber=42` adds `+build.42` so a rebuild still counts as an upgrade (the release workflow passes its run number). macOS does not accept versions starting with 0, so pre-1.0 macOS packages show a leading 1 (`0.1.0` shows as `1.1.0`). The About page always shows the real version.

`-PbundleFrontend` on its own builds a jar with the UI inside: `./gradlew -PbundleFrontend :app:bootJar`, then `java -jar app/build/libs/app.jar` serves everything on port 8080.
