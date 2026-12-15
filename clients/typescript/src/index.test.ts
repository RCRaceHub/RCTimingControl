import { describe, expect, it } from 'vitest';

import { createExtClient, createPublicClient } from './index';

/** A fetch that records the request and answers with JSON. */
function fakeFetch(body: unknown, status = 200) {
  const seen: Request[] = [];
  const fetch = async (input: Request | string | URL, init?: RequestInit) => {
    seen.push(input instanceof Request ? input : new Request(input, init));
    return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });
  };
  return { fetch: fetch as typeof globalThis.fetch, seen };
}

describe('createPublicClient', () => {
  it('reads the events without credentials', async () => {
    const { fetch, seen } = fakeFetch([{ id: 1, name: 'Round 1' }]);
    const rc = createPublicClient({ baseUrl: 'http://club.local:8080', fetch });

    const { data } = await rc.GET('/api/v1/public/events');

    expect(seen[0].url).toBe('http://club.local:8080/api/v1/public/events');
    expect(seen[0].headers.get('authorization')).toBeNull();
    expect(data).toHaveLength(1);
  });
});

describe('createExtClient', () => {
  it('sends the token as a bearer on every call', async () => {
    const { fetch, seen } = fakeFetch({ id: 'abc', raceId: 12 }, 202);
    const rc = createExtClient({ baseUrl: 'http://club.local:8080', token: 'rct_secret', fetch });

    const { response } = await rc.POST('/api/ext/v1/announcements', { body: { raceId: 12, text: 'Lunch is ready' } });

    expect(response.status).toBe(202);
    expect(seen[0].headers.get('authorization')).toBe('Bearer rct_secret');
    expect(await seen[0].json()).toEqual({ raceId: 12, text: 'Lunch is ready' });
  });

  it('hands back a refusal as an error, not a throw', async () => {
    const { fetch } = fakeFetch({ title: 'Too Many Requests', status: 429 }, 429);
    const rc = createExtClient({ baseUrl: 'http://club.local:8080/', token: 'rct_x', fetch });

    const { data, error, response } = await rc.GET('/api/ext/v1/whoami');

    expect(response.status).toBe(429);
    expect(data).toBeUndefined();
    expect(error).toBeDefined();
  });

  it('puts path parameters in the address', async () => {
    const { fetch, seen } = fakeFetch([]);
    const rc = createExtClient({ baseUrl: 'http://club.local:8080', token: 'rct_x', fetch });

    await rc.GET('/api/ext/v1/races/{raceId}/live', { params: { path: { raceId: 7 } } });

    expect(seen[0].url).toBe('http://club.local:8080/api/ext/v1/races/7/live');
  });
});
