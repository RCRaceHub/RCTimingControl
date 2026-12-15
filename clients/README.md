# RCTimingControl clients

Small clients for the integration API, generated from the OpenAPI documents the app publishes:

| Document | What it describes |
|---|---|
| [`docs/openapi/public.json`](../docs/openapi/public.json) | The public data API (`/api/v1/public/**`, the stable part) and the other anonymous endpoints |
| [`docs/openapi/ext.json`](../docs/openapi/ext.json) | The token API (`/api/ext/v1/**`): reads, screen messages, announcements |

Both need the club to switch the integration on (`rctiming.public-api.enabled`, off by default). The token API
also needs a token from **Admin → API tokens**. See [`docs/api.md`](../docs/api.md).

- [`typescript/`](typescript): types and a thin `fetch` wrapper (`openapi-typescript` and `openapi-fetch`). The generated
  types are committed under `src/generated`, and CI fails if they differ from the specs.
- [`java/`](java): a Java 21 client on `java.net.http` and Jackson (OpenAPI Generator, `native` library). The code is
  generated at build time into `build/`, not committed.

## Moving them to their own repository

Each client is a project of its own and does not use any of the application's code. The only link is the two spec files:

1. Copy `typescript/` and `java/` out, and copy `public.json` and `ext.json` next to them (for example into a `spec/` folder).
2. Add a `.gitignore` with `node_modules/`, `build/`, `.gradle/` (the repository's root one does this today), and copy
   `gradlew`, `gradlew.bat` and `gradle/wrapper/` from the repository root into `java/` (the build uses the root wrapper
   here). The Java build needs a JDK 21 installed; it does not download one.
3. TypeScript: change the two paths in the `generate` script of `typescript/package.json`.
4. Java: pass `-Prctiming.specDir=<folder>` or change the default `specDir` in `java/build.gradle.kts`.
5. Copy `.github/workflows/clients.yml`, change its `paths` filters, the `working-directory: clients/typescript` and
   the `-p clients/java` to the new layout.
6. Copy the `clients/` entries of `.github/dependabot.yaml` so the dependencies keep being updated.

The TypeScript generated code is pinned by `package-lock.json`: updating `openapi-typescript` can change it, which
`npm run check-generated` then reports; regenerate and commit.

The app side stays as it is: the contract test (`PublicOpenApiContractIT`, `ExtOpenApiContractIT`) rewrites the two
spec files when an endpoint changes (`-Dopenapi.update=true`). Run `npm run generate` in `typescript/` and commit the
result in the same change.

## Using them

TypeScript:

```ts
// from clients/typescript
import { createExtClient, createPublicClient } from './src';

const pub = createPublicClient({ baseUrl: 'http://192.168.1.20:8080' });
const { data: events } = await pub.GET('/api/v1/public/events');

const rc = createExtClient({ baseUrl: 'http://192.168.1.20:8080', token: 'rct_…' });
await rc.POST('/api/ext/v1/announcements', { body: { raceId: 12, text: 'Lunch is ready' } });
```

Java:

```java
var events = RcTimingClient.publicData("http://192.168.1.20:8080").publicDataEvents();

var rc = RcTimingClient.withToken("http://192.168.1.20:8080", "rct_…");
rc.announcements().extAnnouncementAnnounce(new ExtAnnouncementRequest().raceId(12L).text("Lunch is ready"));
```

Token calls are limited per token; a 429 carries `Retry-After` in seconds. For live data, subscribe to the STOMP topics
in [`docs/stomp-contract.md`](../docs/stomp-contract.md) instead of polling.
