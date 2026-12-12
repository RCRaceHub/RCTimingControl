import { expect, type APIRequestContext, type Page } from '@playwright/test';

/**
 * Helpers for the meeting-flow tests (`e2e/flows/`). A flow sets a meeting up through the same REST API the screens
 * use, so setup is quick and stable, then drives the screens that matter to the flow and asserts each stage.
 * Every flow makes its own event, so flows never depend on one another or on the demo events.
 */

export const ADMIN_EMAIL = 'admin@example.com';
export const PASSWORD = 'trial123';

/** Signs in through the login page, as an official would. */
export async function signIn(page: Page) {
  await page.goto('/login');
  await page.getByLabel(/email/i).fill(ADMIN_EMAIL);
  await page.getByLabel(/password/i).fill(PASSWORD);
  await page.getByRole('button', { name: /sign in/i }).click();
  await page.waitForURL(/\/admin\//);
}

/** A short tag that is different on every run, for names that must not clash with drivers from earlier runs. */
export function runTag(): string {
  return Date.now().toString(36).slice(-5).toUpperCase();
}

export type Entry = { id: number; name: string; transponder: string };

/** A thin client for the officials' REST API, signed in as the demo admin. */
export class Api {
  private constructor(private readonly request: APIRequestContext, private readonly token: string) {}

  static async login(request: APIRequestContext): Promise<Api> {
    const res = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: PASSWORD } });
    expect(res.ok(), 'sign in to the API').toBeTruthy();
    return new Api(request, (await res.json()).accessToken);
  }

  private get headers() {
    return { Authorization: `Bearer ${this.token}` };
  }

  async get<T = unknown>(path: string): Promise<T> {
    const res = await this.request.get(`/api/v1/${path}`, { headers: this.headers });
    expect(res.ok(), `GET ${path}: ${res.status()}`).toBeTruthy();
    return res.json();
  }

  /** POSTs and returns the body, or null for an empty answer. A failure fails the test unless `allowFail` is set. */
  async post<T = unknown>(path: string, data?: unknown, allowFail = false): Promise<T | null> {
    const res = await this.request.post(`/api/v1/${path}`, { headers: this.headers, data });
    if (!allowFail) expect(res.ok(), `POST ${path}: ${res.status()} ${await res.text()}`).toBeTruthy();
    if (!res.ok()) return null;
    const text = await res.text();
    return text ? JSON.parse(text) : null;
  }

  /** A new event, with a name that is unique to the run, taken to the state where entries can be added. */
  async createOpenEvent(name: string): Promise<number> {
    const event = await this.post<{ id: number }>('admin/events', {
      name: `${name} ${Date.now()}`,
      eventDate: new Date().toISOString().slice(0, 10),
    });
    for (const targetStatus of ['PUBLISHED', 'OPEN']) {
      await this.post(`admin/events/${event!.id}/transition`, { targetStatus });
    }
    return event!.id;
  }

  async classId(name: string): Promise<{ racingClassId: number; templateId: number }> {
    const classes = await this.get<{ id: number; name: string; lastTemplateId: number }[]>('admin/classes');
    const found = classes.find((c) => c.name === name);
    expect(found, `the demo club has a class called ${name}`).toBeTruthy();
    return { racingClassId: found!.id, templateId: found!.lastTemplateId };
  }

  /** The id of a race format template, such as "Bump-up Finals, 6 per final". */
  async templateId(name: string): Promise<number> {
    const templates = await this.get<{ id: number; name: string }[]>('admin/formats');
    const found = templates.find((t) => t.name === name);
    expect(found, `the demo club has a format called ${name}`).toBeTruthy();
    return found!.id;
  }

  /** Adds a racing class to the event and answers the event class id. */
  async addClass(eventId: number, className: string, templateName?: string): Promise<number> {
    const ids = await this.classId(className);
    if (templateName) ids.templateId = await this.templateId(templateName);
    const ec = await this.post<{ id: number }>(`admin/events/${eventId}/classes`, ids);
    return ec!.id;
  }

  /**
   * Enters drivers numbered `from` to `count`, named "<prefix> 1" and so on, with transponders 900 + their number.
   * The prefix should be unique to the run (see `runTag`), because drivers are kept for good and a repeated name
   * would make the walk-in screen ask whether it is the same person.
   */
  async addEntries(eventId: number, eventClassId: number, count: number, prefix: string, from = 1): Promise<Entry[]> {
    const entries: Entry[] = [];
    for (let i = from; i <= count; i++) {
      const transponder = String(900 + i);
      const created = await this.post<{ entry: { id: number } }>('admin/entries', {
        eventId,
        eventClassId,
        competitorName: `${prefix} ${i}`,
        primaryTransponder: transponder,
        confirmNewCompetitor: true,
      });
      entries.push({ id: created!.entry.id, name: `${prefix} ${i}`, transponder });
    }
    return entries;
  }

  /** One marshal lap for an entry; false when the entry is not in that race (it is in another heat). */
  async marshalLap(raceId: number, entryId: number): Promise<boolean> {
    const res = await this.request.post(`/api/v1/race-control/race/${raceId}/marshal-adjustment`, {
      headers: this.headers,
      data: { entryId, lapDelta: 1 },
    });
    if (res.status() === 404) return false;
    expect(res.ok(), `marshal lap for entry ${entryId}`).toBeTruthy();
    return true;
  }

  /** The class's entries, in the order they were entered, with driver names. */
  async entries(eventId: number, eventClassId: number): Promise<Entry[]> {
    const rows = await this.get<{ id: number; displayName: string; transponderNumber: string }[]>(
      `admin/entries/events/${eventId}/classes/${eventClassId}`,
    );
    return rows
      .map((r) => ({ id: r.id, name: r.displayName, transponder: r.transponderNumber }))
      .sort((a, b) => a.id - b.id);
  }

  async transition(eventId: number, targetStatus: string) {
    await this.post(`admin/events/${eventId}/transition`, { targetStatus });
  }

  async generateRounds(eventId: number, opts: { qualifying: number; maxCars: number; minCars?: number; finals: Record<number, number> }) {
    await this.post(`admin/events/${eventId}/generate-rounds`, {
      practiceRoundsCount: 0,
      qualifyingRoundsCount: opts.qualifying,
      maxCarsPerHeat: opts.maxCars,
      minCarsPerHeat: opts.minCars ?? 2,
      classFinalsConfigs: Object.entries(opts.finals).map(([eventClassId, finalsCount]) => ({
        eventClassId: Number(eventClassId),
        finalsCount,
      })),
    });
  }

  async raceStatus(eventId: number, raceId: number): Promise<string | undefined> {
    return (await this.runOrder(eventId)).find((r) => r.raceId === raceId)?.status;
  }

  async runOrder(eventId: number) {
    return this.get<{ raceId: number; sequenceInEvent: number; roundType: string; finalLetter: string | null; heatNumber: number; roundNumber: number; status: string }[]>(
      `race-control/event/${eventId}/run-order`,
    );
  }

  /**
   * Runs a heat with no decoder: calls the grid, starts, gives each driver the number of marshal laps in `laps`
   * (a driver who is not in this heat is skipped) and finishes. Marshal laps are exact, so the result is the same on
   * every run, which the simulator's live laps are not.
   */
  async runRace(raceId: number, laps: Record<number, number>) {
    await this.post(`race-control/race/${raceId}/call-grid`);
    await this.post(`race-control/race/${raceId}/start`);
    for (const [entryId, count] of Object.entries(laps)) {
      for (let i = 0; i < count; i++) {
        const res = await this.request.post(`/api/v1/race-control/race/${raceId}/marshal-adjustment`, {
          headers: this.headers,
          data: { entryId: Number(entryId), lapDelta: 1 },
        });
        // 404 means the driver is in another heat
        if (res.status() === 404) break;
        expect(res.ok(), `marshal lap for entry ${entryId}`).toBeTruthy();
      }
    }
    await this.post(`race-control/race/${raceId}/finish`);
  }
}

/** The drivers' marshal laps for a heat: the first entry does the most laps, so the order is the same every time. */
export function lapsInOrder(entries: Entry[]): Record<number, number> {
  return Object.fromEntries(entries.map((e, i) => [e.id, entries.length - i]));
}
