# What RCTC expects from RaceHub

This page records what RCTimingControl (RCTC) reads from a RaceHub **Entry Export v1** file and from the RC-Timing driver CSV, and what it does with each field. It is written from RCTC's side only: it says what RCTC accepts and how it behaves, not what RaceHub must build. Every field below that is marked optional can be left out, and a file without them imports exactly as before.

**Status.** The fields in [Pictures and car colours](#pictures-and-car-colours) (#699) are RCTC's proposal for RaceHub. RCTC reads them from this release; RaceHub has built `headshot_url` and `car_photo_url` (opt-in: the driver's Photo visibility is Event media or Public; signed links valid for 12 hours; PR #399, awaiting testing as of 2026-11-24) and, since 2026-11-26 (RaceHub #415), sends `car_colours` too: up to four colours the driver sets in their Garage, for opted-in drivers whose car wears their own paint scheme, with no photo needed. RaceHub never sends an empty list; when a driver clears their colours the field is left out, so RCTC keeps what it holds and an official clears colours there if needed. A file without a field imports as before. Everything else on this page is the existing Entry Export v1.

- The JSON Schema (draft 2020-12) is `app/src/main/resources/racehub/entry-export-v1.schema.json`, and a test checks every import test file against it. The same file format can be produced by any booking system (set `source`); see `docs/api.md`, "The file format for any booking system".
- The Java model is `domain/racehub/RaceHubEntryExport`, and the import is `RaceHubImportService`.
- RCTC ignores any field it does not know, so contact, date of birth, guardian and payment data sent by mistake is never read or stored.

## How the file reaches RCTC

An official either chooses the file on the event's Entries tab (**Import entries from RaceHub**), or RCTC fetches it from the event's entry feed (a web address that serves the file, optionally with a token). Either way the official sees a preview of what will change before anything is saved. RaceHub never calls RCTC: RCTC runs on a laptop at the venue that other systems usually cannot reach. The list of events ready for timing is fetched the same way, see [Finding events ready for timing](#finding-events-ready-for-timing).

## The club's classes

An official links each of the club's classes to an RCTC racing class once, on the **Classes and formats** tab of the **RaceHub** page, so a newly attached instance with no history starts there. RCTC sends `GET /api/rctc/v1/classes` (the same address as the events list with `events` replaced by `classes`, the same bearer key, ability `entries:read`) and expects the club's classes ordered by name, either as a bare JSON array or as an object holding the array under `classes`:

```json
[ { "id": "12", "name": "2WD Buggy", "rc_class_name": "2WD Buggy", "active": true },
  { "id": "9", "name": "Old Modified", "rc_class_name": "Modified", "active": false } ]
```

`id` is the same value the export carries as `club_class_id`. Inactive classes (`active: false`) are shown distinctly but can still be linked, because old meetings refer to them. When an import is held on a `club_class_id` that has no link, the official can fetch the list again (the club may have added a class since the links were made) and link the new one. Results go back to RaceHub by the same id, see [Results Export v1](results-export-v1.md).

## Race format of the meeting

The organiser picks **one race format for the whole meeting** in RaceHub (every class of a meeting runs to the same format). RaceHub names the format; RCTC runs it, so RaceHub never describes rules.

- The entry export's `event` carries `race_format_id` (a stable club-level id, as a string) and `race_format_name`, both null or absent when the organiser chose none.
- RCTC sends `GET /api/rctc/v1/formats` (beside the events list like `classes`, same key, ability `entries:read`) and expects `{ "formats": [ { "id": "3", "name": "BRCA bump-up 5 min", "active": true } ] }`, as a bare array or under `formats`. Inactive formats stay listed because old meetings use them.
- An official links each format to one of RCTC's format templates once, on the **Classes and formats** tab of the **RaceHub** page. When an import holds a class and offers to add it to the event, the format defaults to the template linked to the meeting's format. An unknown or unlinked format, or none at all, falls back to the format the class last used, so RCTC works without RaceHub.

## Finding events ready for timing

An official can ask RaceHub which events are ready (Events page, **Find RaceHub events**) instead of pasting each event's feed address. RCTC sends `GET <RaceHub address>/api/rctc/v1/events?state=ready` with `Authorization: Bearer <the club's key>` and expects JSON:

```json
{ "events": [ { "id": "E-7", "name": "Club Champs", "event_local_date": "2026-11-14", "venue": "Test Track",
                "entry_count": 42, "entries_url": "https://racehub.example/api/rctc/v1/events/E-7/entries" } ] }
```

`id` is the same id the entry export carries as `event.id`. RaceHub decides which events are listed; RCTC suggests only those the club has released to timing and that are not completed. `entries_url` is where that event's Entry Export v1 is fetched, and must be on the same host as the events address, because the club's key is sent to it. When an official takes an event, RCTC creates it (name and date from here) if it has no event with that `id` yet, and sets its entry feed to `entries_url` with auto-fetch on. A `401` or `403` is shown as a refused key. RCTC ignores fields it doesn't know, so RaceHub may add more.

### Events open for sign-up

The picker has three views, sent as `state`: `ready` (above), `open` (the club's published events whose sign-up is open now) and `all` (every published event dated today or later). The events address also takes `from` and `to` (`yyyy-MM-dd`, inclusive, on `event_local_date`); RCTC filters by date itself too, so a RaceHub that ignores them still works. Each event may also carry `booking_open_at`, `booking_close_at` (ISO 8601), `booking_state` (`not_open`, `open` or `closed`) and `released_at`; RCTC shows them as a badge on the row. Every event in `open` and `all` needs an `entries_url`, and the entries address must serve it **before** the event is released, so an official can take it while people are still signing up. "Release to timing" stays the club's race-day signal and the default view, but is not needed to fetch entries.

RCTC fetches an automatic feed with `?since_revision=N` (the newest revision it holds), and expects `304 Not Modified` when nothing is newer; a feed that ignores the parameter just sends the whole file. An event more than a week away is fetched hourly, a closer one every five minutes, and a feed that was overdue because the laptop was off is fetched shortly after start-up. Once the run order is built, a revision with new or changed entries is held for an official instead of applying itself (withdrawals still apply); before that a clean revision applies on its own and the Entries tab says what changed, such as "2 new, 1 withdrawn (revision 7)".

If RaceHub is behind Cloudflare Access, RCTC also sends the club's service token (`CF-Access-Client-Id` and `CF-Access-Client-Secret`, set in `application.properties`, see [installing.md](installing.md)) on every call to RaceHub's host: this list, the entry feed and results. It is never sent to another host, and RaceHub itself still checks the bearer key.

## What the file carries

One entry is one driver in one class. Required fields are `entry_id`, `entry_version`, `entry_status` (`CONFIRMED` or `WITHDRAWN`), `driver_profile_id` and `club_class_id`.

| Field | Used for |
|-------|----------|
| `entry_id` | The entry's identity in RCTC. An entry is matched by it, so it must stay the same for the life of the booking. |
| `entry_version` | Goes up each time the entry changes. A row is applied only when its version is higher than the one already imported; the same version is a replay (no change) and a lower one is ignored. |
| `entry_status` | `WITHDRAWN` marks the RCTC entry withdrawn. Entries are never deleted, so their race history stays. |
| `driver_profile_id` | The driver's identity. Becomes one RCTC **competitor**, matched by this id (and the `source`), so results and championship points follow the driver across events. |
| `driver_display_name` | The name shown. Whether it shows in full is the driver's setting in RCTC. |
| `club_class_id` | The class. The club-level id: it is the same at every meeting and for the club's lifetime (a class that has been used is made inactive, never deleted). RCTC links it to one of its own racing classes **once**, and every imported meeting finds the class through that link. A `club_class_id` with no link holds the whole import (file or fetched revision) for an official; the entry is never dropped and a class is never guessed by name. `event_class_id`, the per-meeting class id RaceHub used to send, is no longer read. |
| `rc_class_name`, `class_name` | Labels only: shown beside a held class so the official knows what it is, and used to suggest a racing class on the Classes and formats tab. They never place an entry. |
| `primary_transponder`, `secondary_transponder` | The two transponder numbers for the event. |
| `brca_number`, `brca_source`, `home_club` | The competitor's BRCA number and home club. |
| `race_day_status` | `NOT_ARRIVED` or `ARRIVED`, kept for information. |
| `age_category`, `grade`, `club_car_requested`, `club_car_name` | Read, not used for scoring. |

## Pictures and car colours

Three optional fields on an entry let RaceHub supply the pictures the boards and the streaming overlay can show (#520, #686, #688). RCTC reads them in the same import as the rest of the entry.

| Field | Meaning | Belongs to |
|-------|---------|------------|
| `headshot_url` | An `https` address of the driver's headshot. | The driver (competitor) |
| `car_photo_url` | An `https` address of a photo of this entry's car. | The entry |
| `car_colours` | Up to four colours of the car, as `#rrggbb`, main colour first. | The entry |

```json
{
  "entry_id": "a1", "entry_version": 4, "entry_status": "CONFIRMED",
  "driver_profile_id": "drv-ada", "club_class_id": "12",
  "driver_display_name": "Ada Lovelace",
  "headshot_url": "https://media.example.org/drivers/drv-ada.png",
  "car_photo_url": "https://media.example.org/entries/a1/car.jpg",
  "car_colours": ["#e11d48", "#ffffff"]
}
```

### The picture addresses

RCTC downloads each picture itself, from the laptop, and keeps its own copy. What it needs from an address:

| Rule | Why |
|------|-----|
| `https` only, with a host, no user name or password in it, at most 500 characters | Anything else is ignored with a warning in the import preview. |
| The host must resolve to **public** addresses | RCTC sits on the venue network and refuses loopback, private (10.x, 172.16-31.x, 192.168.x), link-local, carrier-grade NAT (100.64.x), reserved and IPv6 unique-local, 6to4 and NAT64 addresses, so a file cannot point it at something inside the venue. |
| Answer `200` with the picture itself; **redirects are not followed** | A redirect could lead somewhere private. Give the final address. |
| No login, cookie or header is sent | The address must work for anyone who has it. A signed or expiring address is fine, but it must still work when an official asks for the pictures, usually minutes after the import and possibly the evening before the meeting: allow at least 24 hours. |
| **PNG or JPEG**, up to **2 MB** and 25 million pixels, answered within 20 seconds in total | RCTC decides the type from the first bytes of the file, not from the extension or `Content-Type`. SVG, WebP, GIF and HTML are refused. |
| Any pixel size | RCTC decodes and re-encodes every picture, which drops metadata such as a phone's GPS position. About 800 to 1600 pixels on the long side is plenty for the boards; a bigger picture only risks the 2 MB limit. A PNG keeps its transparency. |

A picture that cannot be fetched or is not a usable image is reported to the official as failed and the rest carry on. It never blocks the entries.

### When pictures are fetched

Pictures are never fetched while the import runs. After the entries are saved the import dialog tells the official how many headshots and car photos the file named and offers **Fetch the pictures**, with two options: replace pictures already held, and remove each picture's background (done in the official's browser with the same tool as an upload, #698; the cut-out is saved as a PNG). **Skip the pictures** leaves them for later.

Consequences for RaceHub:

- Links are read from rows the import creates, updates or finds unchanged (a confirmed entry sent again at the same version), so a skipped or failed fetch can be retried by importing the file again; pictures already held are kept. A changed picture should still come with a **higher `entry_version`**, and an older row names nothing.
- A driver's headshot is attached to the driver, not the entry. Send the **same `headshot_url` on every entry of that driver**; if two entries disagree the last one fetched wins.
- A picture already held is kept unless the official ticks **Replace**, so an official's own upload is never overwritten by accident.
- An entry that the entry feed applies automatically (no official is there to ask for the pictures) has its car colours saved but its pictures are not fetched; an official can import the file by hand to fetch them. Fetching them from the feed is recorded as a follow-up on #699.

### Whose picture RCTC will show

A headshot is personal data. RCTC fetches and shows pictures only for a driver whose name it shows in full: for a driver set to initials only or hidden (#265) the headshot and car photo are skipped, and a public screen never shows them. RaceHub should send a headshot only for a driver who has agreed to it being shown at the venue. RCTC does not keep the address, only its own downloaded copy, and the copy is deleted when it is replaced, removed or the competitor is anonymised. The audit log records the competitor or entry by id, never the address.

### Car colours

- `car_colours` is up to four values, each exactly `#` and six hexadecimal digits (any case; RCTC stores them in lower case). Blanks and repeats are dropped.
- **Absent or `null` leaves RCTC's colours alone.** A list replaces them, and an empty list clears them. So an official's colours are only changed by a file that gives colours. **RaceHub is the master:** colours an official set by hand are replaced by the next list RaceHub sends for that entry.
- More than four, or a value that is not `#rrggbb`, ignores the whole list for that entry and shows a warning in the preview.
- Colours are not personal data, so they are saved by the import itself (no fetch step) and also show for a driver whose name is hidden.

### What the preview and result say

The preview (a dry run) shows a warning for each unusable address or colour list, worded "entry *id*: the headshot address must be an https address…". The real import's answer carries `photoLinks`: one `{ kind, competitorId, entryId, url }` per picture to fetch, which the page sends to `POST /admin/events/{eventId}/photo-import` (ADMIN only). See `docs/api.md`.

## The RC-Timing CSV

RCTC reads the same three things from three optional columns of the driver CSV, for clubs that keep their pictures in a spreadsheet instead of RaceHub:

| Column | Meaning |
|--------|---------|
| `Headshot URL` | As `headshot_url`. |
| `Car Photo URL` | As `car_photo_url`. |
| `Car Colours` | `#rrggbb` values separated by spaces, semicolons or bars (not commas, which RC-Timing files cannot contain), up to four. A blank cell leaves the colours alone. |

The CSV has no versions, so the links and colours are read from every row that is new, every changed row the official picked, and every unchanged row. An address must not contain a comma or a double quote. The rules for the addresses, the fetch step and whose picture is shown are the same as above. The other way to supply photos as files is the bulk import on the Competitors and Entries screens (#698).

## Summary of what RCTC will not do

- It will not call RaceHub to ask for a picture, or send RaceHub's address or token to the host of a picture.
- It will not fetch from a private address, follow a redirect, accept an SVG, or keep an address.
- It will not fetch a picture for a driver whose name is not shown in full.
- It will not clear a picture or colours because a file leaves them out.
- It will not let a picture problem block an import of entries.
