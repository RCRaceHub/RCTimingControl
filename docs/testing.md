# Testing Guide

## Automated tests

### Backend integration tests

No Docker needed: the tests run on a temporary SQLite database file, created fresh for each test run.

```bash
# Run all tests
./gradlew :app:test

# Run a specific test class
./gradlew :app:test --tests "dev.monkeypatch.rctiming.api.auth.AuthControllerIT"

# Run one package
./gradlew :app:test --tests "dev.monkeypatch.rctiming.api.admin.*"
./gradlew :app:test --tests "dev.monkeypatch.rctiming.api.racecontrol.*"

# Skip jOOQ codegen (faster when schema hasn't changed)
./gradlew :app:test -x generateJooq
```

### Frontend

Vitest and React Testing Library cover the pages, hooks and helpers:

```bash
cd frontend
npm test              # Run Vitest unit tests
npm run build         # Type-check + bundle (tsc -b && vite build)
npm run lint          # ESLint
```

### End-to-end tests

The Playwright tests in `frontend/e2e/` run against the app with the UI built in, the demo club and the simulator, the same way CI runs them:

```bash
./gradlew -PbundleFrontend :app:bootJar -x generateJooq
RCTIMING_DATA_DIR=/tmp/rctiming-e2e java -jar app/build/libs/app.jar --spring.profiles.active=demo --tts.enabled=false
java -jar app/build/libs/app.jar simulate        # in a second terminal
cd frontend && npx playwright install chromium && npm run test:e2e
```

They use `http://localhost:8080` unless `BASE_URL` says otherwise. Delete `/tmp/rctiming-e2e` afterwards for a fresh demo club next time.

#### Meeting-flow tests

`frontend/e2e/flows/` holds whole-meeting flows: each one makes its own event, sets it up, runs races and asserts every stage on the screens, so that finals and run-order bugs that only show across several steps cannot come back. Run them with `npm run test:flows` (`npm run test:e2e` runs only the quick page checks).

- **Setup through the API, checks through the screens.** `e2e/support/api.ts` creates the event, class and entries and runs heats through the same REST API the screens use. The flow then opens the screen that matters and asserts what an official sees.
- **Exact laps, no decoder.** Heats are run with marshal laps, so every run gives the same result. The simulator's live laps vary, so they are never asserted on.
- **Own data.** A flow never uses a demo event and never relies on another flow's data.
- **In CI** they run as a separate step after the page checks and block a merge like any other test, so a change to a screen has to update the flows it breaks. The step's time is written to the job summary. They also run on main each night (`e2e-nightly.yml`).

| Flow | What it guards |
|------|----------------|
| `finals-sizes.spec.ts` | Cars per final fills the finals from the top, the lowest final is smallest, and finals are added when a class has fewer than the cars need |
| `single-class-meeting.spec.ts` | One class from creating the meeting on the admin screens, through the day planner, a qualifier run in the cockpit, the finals line-up, the finals, to the public results. Checks that an unused lowest final is not left in the run order |
| `bump-up-finals.spec.ts` | Bump-up format: A starts with places held, and the B winners fill them, winner first |
| `triple-a-main.spec.ts` | The A final as three legs: leg points, best two counted, final order |
| `format-change.spec.ts` | A format edited after its class was added: the planner lists what differs, a scoring system keeps the rounds of finals, and every final is made twice |
| `two-classes.spec.ts` | Two classes in one meeting keep their own heats and finals |
| `walk-in-and-swap.spec.ts` | A walk-in is put in a heat and a transponder swap keeps the driver in theirs |

Add a flow when a meeting bug is found that only showed across several steps: reproduce it as a flow first, then fix it.

---

## Test conventions

- **Assertions:** AssertJ (`assertThat`), not the JUnit `Assertions` class.
- **Names:** camelCase method names that say the behaviour, such as `aRestoredBackupStartsWithTheEventsIntact`, not `snake_case`.
- **Kind of test:** a class that starts Spring or touches the database is named `...IT` and extends `AbstractIntegrationTest`; a plain unit test is named `...Test`.
- **Waiting:** never `Thread.sleep` to wait for the code under test. Use Awaitility (`await().atMost(...).until(...)`), a latch or an injected `Clock`. `TestConventionsTest` fails the build on a new sleep; a sleep that is part of a simulated slow peer is listed there with its reason.
- **Time:** inject a fixed `Clock` rather than reading the real one. `MutableClock` (in the test root) is a UTC clock a test moves with `advance(Duration)`; use it instead of writing another.
- **Signing in:** an integration test gets a signed-in official from `TestAuth` (`@Autowired TestAuth auth;`): `auth.tokenFor(Role.ADMIN)` makes a user and returns its bearer token, `auth.signIn(roles)` also gives the user's id (a third and fourth argument set the first and last name, for a test that reads an audit actor label back), and `TestAuth.bearer(token)` builds the headers. Do not build a `User` and post to the login endpoint by hand.

## Decoder protocol parser (`decoder-protocol/`)

No Docker required.

```bash
# Shared protocol parser — used by app/ and decoder-simulator/
./gradlew :decoder-protocol:test
```

---

## Starting the full dev environment

Use the `dev` profile: it keeps the database in `app/data/db` and loads the dev seed data. `make clean-db` deletes that database so the next start begins fresh.

### First run — jOOQ codegen required

The generated jOOQ sources are committed. After changing a migration, regenerate them (no Docker needed; codegen migrates a throwaway SQLite file):

```bash
./gradlew :app:generateJooq
```

Codegen only needs to re-run when the schema changes (new `V*__.sql` migration files). Subsequent `make dev-start` calls skip it automatically via the `-x generateJooq` flag.

```bash
# Recommended — starts the backend, the frontend and (if Docker is available) Piper:
make dev-start

# Stop everything:
make stop

# Or run each service manually in separate terminals:
make up                                                             # Terminal 1: Piper (optional, announcer voices)
./gradlew :app:bootRun --args='--spring.profiles.active=dev'       # Terminal 2: backend
cd frontend && npm run dev                                          # Terminal 3: frontend
```

**Dev seed accounts** (created automatically when `dev` profile is active):

| Email | Password | Role |
|-------|----------|------|
| `director@example.com` | `Racer1Pass!` | RACE_DIRECTOR + REFEREE |
| `admin1@example.com` | `Admin1Pass!` | ADMIN |

Both accounts are officials. The race director's password still says "Racer" because the seed data was written when racers had accounts; racer accounts have since been removed, so the name means nothing now. It is kept so existing development databases and `http/dev-race-control.http` keep working. Only officials have accounts, and the six drivers in the seed event are competitors, not users.

**Seed event** (`db/seed/sqlite/V1002`): "Club Championship Round 1" (IN_PROGRESS) with 6 Mod Buggy competitors (transponders 101–106), run order: P1 → P2 → Q1 → Q2 → Q3 → Final A. Navigate to Race Control via **Admin → Race Control** in the sidebar, or directly: `/race-control/event/1`.

---

## Navigating to Race Control

Race control is accessible from two places in the UI:

1. **Admin sidebar → Race Control** — lists all IN_PROGRESS events; click to launch the cockpit
2. **Admin → Events list** — IN_PROGRESS rows have a "Race Control" button in the actions column

Log in as `director@example.com` or `admin1@example.com` to access these.

---

## Live laps without a decoder

Run `make simulator` and set the decoder host to `localhost` in **Admin → Decoder**: it sends laps for the seed transponders (101–106) on port 5100, the same as a real RC-4 decoder. See [decoder.md](decoder.md).

The live timing panel updates in real time over WebSocket, so no decoder hardware is needed.

---

## Manual UAT checklists

Historical UAT records from v1 development are kept in `docs/plans/archive/v1-planning/phases/` as a reference for
what was tested and how. They are not maintained going forward — use GitHub Issues to track
manual testing for new work.

| Phase | UAT document | Status |
|-------|-------------|--------|
| Phase 1 — Domain Foundation | [01-HUMAN-UAT.md](plans/archive/v1-planning/phases/01-domain-foundation/01-HUMAN-UAT.md) | Complete (4/4) |
| Phase 2 — Racer Portal (removed in #18) | [02-HUMAN-UAT.md](plans/archive/v1-planning/phases/02-racer-portal/02-HUMAN-UAT.md) | Complete (8/8) |
| Phase 3 — Admin Panel | [03-HUMAN-UAT.md](plans/archive/v1-planning/phases/03-admin-panel-event-management/03-HUMAN-UAT.md) | Complete (18/18) |
| Phase 4 — Race Control | [04-UAT.md](plans/archive/v1-planning/phases/04-race-state-machine/04-UAT.md) | Complete |
