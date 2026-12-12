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

  /** Adds a racing class to the event and answers the event class id. */
  async addClass(eventId: number, className: string): Promise<number> {
    const ids = await this.classId(className);
    const ec = await this.post<{ id: number }>(`admin/events/${eventId}/classes`, ids);
    return ec!.id;
  }

  /** Enters `count` drivers called "Driver 1" and so on, with transponders from `firstTransponder`. */
  async addEntries(eventId: number, eventClassId: number, count: number, firstTransponder = 900): Promise<Entry[]> {
    const entries: Entry[] = [];
    for (let i = 1; i <= count; i++) {
      const transponder = String(firstTransponder + i);
      const created = await this.post<{ entry: { id: number } }>('admin/entries', {
        eventId,
        eventClassId,
        competitorName: `Driver ${i}`,
        primaryTransponder: transponder,
        confirmNewCompetitor: true,
      });
      entries.push({ id: created!.entry.id, name: `Driver ${i}`, transponder });
    }
    return entries;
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

  async runOrder(eventId: number) {
    return this.get<{ raceId: number; roundType: string; finalLetter: string | null; heatNumber: number; roundNumber: number; status: string }[]>(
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
