import createClient, { type Client } from 'openapi-fetch';

import type { paths as PublicPaths } from './generated/public';
import type { paths as ExtPaths } from './generated/ext';

export type { PublicPaths, ExtPaths };
export type { components as PublicComponents } from './generated/public';
export type { components as ExtComponents } from './generated/ext';

/** What both clients take. */
export interface ClientOptions {
  /** Where RCTimingControl is, for example `http://192.168.1.20:8080`, with no trailing path. */
  baseUrl: string;
  /** Replaces the global `fetch`, for tests or a runtime without one. */
  fetch?: typeof globalThis.fetch;
}

/** The extra option of the token client. */
export interface ExtClientOptions extends ClientOptions {
  /** An API token made under Admin → API tokens, starting `rct_`. */
  token: string;
}

/**
 * A client for the public data API, `/api/v1/public/**`. It needs no sign-in. Only the `/api/v1/public` paths are the
 * stable surface; the other paths in the document (the spectator boards) may change with their screens.
 *
 * ```ts
 * const rc = createPublicClient({ baseUrl: 'http://192.168.1.20:8080' });
 * const { data: events } = await rc.GET('/api/v1/public/events');
 * ```
 *
 * The public API is switched off unless the club has set `rctiming.public-api.enabled`; every call then answers 404.
 */
export function createPublicClient(options: ClientOptions): Client<PublicPaths> {
  return createClient<PublicPaths>({ baseUrl: options.baseUrl, fetch: options.fetch });
}

/**
 * A client for the token API, `/api/ext/v1/**`: the `READ` data, screen messages and announcements, each needing its
 * own scope on the token. Calls are limited per token; a 429 carries `Retry-After` in seconds.
 *
 * ```ts
 * const rc = createExtClient({ baseUrl: 'http://192.168.1.20:8080', token: 'rct_…' });
 * await rc.POST('/api/ext/v1/announcements', { body: { raceId: 12, text: 'Lunch is ready' } });
 * ```
 */
export function createExtClient(options: ExtClientOptions): Client<ExtPaths> {
  return createClient<ExtPaths>({
    baseUrl: options.baseUrl,
    fetch: options.fetch,
    headers: { Authorization: `Bearer ${options.token}` },
  });
}
