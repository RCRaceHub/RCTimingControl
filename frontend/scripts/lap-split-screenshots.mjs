// Captures the pictures for docs/walkthroughs/13-split-a-lap.md. Like rules-screenshots.mjs it needs no running backend:
// it serves the front end (npm run dev, then BASE_URL) and answers every /api call itself with made-up data.
//   npm run dev -- --port 5199     (in frontend/)
//   BASE_URL=http://localhost:5199 node scripts/lap-split-screenshots.mjs
// Output goes to docs/images/ (override with SHOTS_DIR). Set PW_CHROMIUM to a Chrome/Chromium binary if needed.
import { chromium } from '@playwright/test';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const OUT = process.env.SHOTS_DIR ?? path.resolve(here, '../../docs/images');
const BASE = process.env.BASE_URL ?? 'http://localhost:5199';

const user = { accessToken: 'x.eyJleHAiOjk5OTk5OTk5OTl9.y', id: '1', email: 'dan@wyvern.example', firstName: 'Dan', lastName: 'Director', roles: ['RACE_DIRECTOR'] };
const lap = (n, ms, extra = {}) => ({ displayNumber: n, lapNumber: n, timeMs: ms, estimated: false, part: 0, flagged: false, suggestedFirstPartMs: null, medianMs: null, canSplit: true, ...extra });
const normal = [21400, 20900, 20700, 21000, 20800];
const before = [
  ...normal.map((ms, i) => lap(i + 1, ms)),
  lap(6, 41900, { flagged: true, suggestedFirstPartMs: 20950, medianMs: 20900 }),
  lap(7, 20800), lap(8, 21100),
];
const after = [
  ...normal.map((ms, i) => lap(i + 1, ms)),
  lap(6, 20950, { estimated: true, part: 1, canSplit: false }),
  lap(7, 20950, { estimated: true, part: 2, canSplit: false }),
  lap(8, 20800), lap(9, 21100),
].map((l, i) => ({ ...l, displayNumber: i + 1 }));
const other = (id, name, no, ms) => ({ entryId: id, driverName: name, carNumber: no, lapCount: 8, bestLapMs: ms - 400,
  laps: Array.from({ length: 8 }, (_, i) => lap(i + 1, ms + (i % 3) * 100)) });
let split = false;
const review = () => ({
  raceId: 5, raceLabel: 'Buggy Qualifying 1, Heat 2', roundLocked: false, candidateCount: split ? 0 : 1,
  cars: [other(1, 'Ann Racer', '1', 20500), other(2, 'Bob Racer', '2', 20600),
    { entryId: 4, driverName: 'Mel Hall', carNumber: '4', lapCount: split ? 9 : 8, bestLapMs: 20700, laps: split ? after : before }],
});

const routes = {
  '/api/v1/setup/status': () => ({ bootstrapped: true, setupComplete: true }),
  '/api/v1/admin/club/profile': () => ({ name: 'Wyvern RC Club', timeZone: 'Europe/London' }),
  '/api/v1/auth/refresh': () => user,
  '/api/v1/admin/experimental': () => ({ features: [] }),
  '/api/v1/race-control/race/5/lap-review': () => review(),
};

const browser = await chromium.launch({ executablePath: process.env.PW_CHROMIUM || undefined, args: ['--no-sandbox'] });
const context = await browser.newContext({ viewport: { width: 1200, height: 900 }, deviceScaleFactor: 1 });
const page = await context.newPage();
await page.route('**/api/**', route => {
  const p = new URL(route.request().url()).pathname;
  if (p.endsWith('/lap-split') && route.request().method() === 'POST') { split = true; return route.fulfill({ json: {} }); }
  const handler = routes[p];
  if (!handler) console.log('unmocked', route.request().method(), p);
  return route.fulfill({ json: handler ? handler() : (route.request().method() === 'GET' ? [] : {}) });
});
await page.route('**/ws/**', r => r.abort());

async function shot(name, target = page, wait = 700) {
  await page.waitForTimeout(wait);
  await target.screenshot({ path: path.join(OUT, `${name}.png`) });
  console.log('ok', name);
}

await page.goto(`${BASE}/race-control/event/1/lap-review/5`);
await page.getByText('1 lap may have been missed.').waitFor();
await shot('lap-split-review');
await page.getByRole('row').filter({ hasText: 'Likely missed lap' }).getByRole('button').click();
await page.getByRole('dialog').waitFor();
await shot('lap-split-dialog', page.getByRole('dialog'));
await page.getByRole('button', { name: 'Split lap' }).click();
await page.getByText('Split, part 1: estimated time').waitFor();
await shot('lap-split-done');
await browser.close();
