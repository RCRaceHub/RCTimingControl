// Captures the pictures for docs/walkthroughs/12-rule-sets.md. Like racehub-screenshots.mjs it needs no running backend:
// it serves the front end (npm run dev, then BASE_URL) and answers every /api call itself with made-up data.
//   npm run dev -- --port 5199     (in frontend/)
//   BASE_URL=http://localhost:5199 node scripts/rules-screenshots.mjs
// Output goes to docs/images/ (override with SHOTS_DIR). Set PW_CHROMIUM to a Chrome/Chromium binary if needed.
import { chromium } from '@playwright/test';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const OUT = process.env.SHOTS_DIR ?? path.resolve(here, '../../docs/images');
const BASE = process.env.BASE_URL ?? 'http://localhost:5199';

const user = { accessToken: 'x.eyJleHAiOjk5OTk5OTk5OTl9.y', id: '1', email: 'ann@wyvern.example', firstName: 'Ann', lastName: 'Admin', roles: ['ADMIN'] };
const race = (id, name, config) => ({ id, kind: 'RACE', name, builtIn: true, createdAt: '2026-11-30T00:00:00Z', updatedAt: '2026-11-30T00:00:00Z', config });
const base = { splitTiedPlaces: false, maxRaceWindowSeconds: 0, carsPerFinal: 10, fillTopFirst: true, winnerScoresZeroInQualifying: true, winnerScoresZeroInLegs: false, doubleWinnerSitsOut: false };
const systems = [
  race(1, 'Club default', { type: 'CLASSIC', bestHeatsCount: 0, finalLegs: 1, legsCounted: 0, ...base, carsPerFinal: 0, fillTopFirst: false, winnerScoresZeroInQualifying: false }),
  race(2, 'BRCA 1/10 off-road', { type: 'BRCA', bestHeatsCount: 2, finalLegs: 3, legsCounted: 2, ...base, splitTiedPlaces: true, maxRaceWindowSeconds: 390 }),
  race(3, 'ROAR electric', { type: 'ROAR', bestHeatsCount: 2, finalLegs: 3, legsCounted: 2, ...base, winnerScoresZeroInLegs: true, doubleWinnerSitsOut: true }),
  race(4, 'EFRA electric (from spec)', { type: 'EFRA', bestHeatsCount: 3, finalLegs: 3, legsCounted: 2, ...base }),
  { id: 5, kind: 'CHAMPIONSHIP', name: 'BRCA 1/10 off-road', builtIn: true, createdAt: '2026-11-30T00:00:00Z', updatedAt: '2026-11-30T00:00:00Z',
    config: { type: 'PLACE_POINTS', bestX: 4, bestY: 6, tqBonusPoints: 1, aFinalWinnerBonusPoints: 0, showOverallTable: false, pointsScale: [{ position: 1, points: 130 }] } },
];
const pacing = { maxCarsPerHeat: 10, qualifyingGapSeconds: 120, finalsGapSeconds: 120 };
const common = { qualifyingHeats: 4, heatDurationMinutes: 5, qualifyingStartType: 'STAGGER', finalsStartType: 'STAGGER', qualifyingType: 'ROUND_BY_ROUND', racePaddingMinutes: 2, staggerIntervalSeconds: 5, ...pacing };
const templates = [
  { id: 1, name: 'ROAR electric, bump-ups and triple A', config: { type: 'BUMP_UP', ...common, bestHeatsCount: 2, gridSize: 10, bumpSpots: 2, finalsRounds: 1, finalsRoundsCounted: 0,
      finalLegs: 3, legsCounted: 2, splitTiedPlaces: false, brcaQualifying: true, winnerScoresZeroInQualifying: true, winnerScoresZeroInLegs: true, doubleWinnerSitsOut: true, scoringSystemId: 3 } },
  { id: 2, name: 'EFRA electric', config: { type: 'POINTS_FINALS', ...common, qualifyingHeats: 5, finalsCount: 3, finalDurationMinutes: 5, bestHeatsCount: 3, splitTiedPlaces: false,
      brcaQualifying: true, maxRaceWindowSeconds: 0, carsPerFinal: 10, fillTopFirst: true, finalLegs: 3, legsCounted: 2, winnerScoresZeroInQualifying: true, winnerScoresZeroInLegs: false, doubleWinnerSitsOut: false, scoringSystemId: 4 } },
].map(t => ({ ...t, createdAt: '2026-11-30T00:00:00Z' }));

const routes = {
  '/api/v1/setup/status': () => ({ bootstrapped: true, setupComplete: true }),
  '/api/v1/admin/club/profile': () => ({ name: 'Wyvern RC Club', timeZone: 'Europe/London' }),
  '/api/v1/auth/refresh': () => user,
  '/api/v1/admin/scoring-systems': () => systems,
  '/api/v1/admin/formats': () => templates,
  '/api/v1/admin/classes': () => [],
  '/api/v1/admin/experimental': () => ({ features: [] }),
};

const browser = await chromium.launch({ executablePath: process.env.PW_CHROMIUM || undefined, args: ['--no-sandbox'] });
const context = await browser.newContext({ viewport: { width: 1360, height: 900 }, deviceScaleFactor: 1 });
const page = await context.newPage();
await page.route('**/api/**', route => {
  const p = new URL(route.request().url()).pathname;
  const handler = routes[p];
  if (!handler) console.log('unmocked', route.request().method(), p);
  return route.fulfill({ json: handler ? handler() : (route.request().method() === 'GET' ? [] : {}) });
});
await page.route('**/ws/**', r => r.abort());

async function shot(name, wait = 700) {
  await page.waitForTimeout(wait);
  await page.screenshot({ path: path.join(OUT, `${name}.png`) });
  console.log('ok', name);
}

// 1. The built-in scoring systems
await page.goto(`${BASE}/admin/racing-setup?tab=scoring`);
await page.getByText('EFRA electric (from spec)').first().waitFor();
await shot('rules-scoring-systems');
// 2. A Bump Up format set from the ROAR system, then a Points Finals one set from EFRA: each part of the format editor
async function openFormat(name) {
  await page.goto(`${BASE}/admin/racing-setup?tab=formats`);
  await page.getByText(name).first().waitFor();
  await page.getByRole('row', { name: new RegExp(name) }).getByLabel('Edit format').click();
  await page.getByRole('dialog').waitFor();
}
async function dialogShot(name, tab) {
  await page.getByRole('dialog').getByText(new RegExp('^' + tab)).first().click();
  await page.waitForTimeout(800);
  await page.getByRole('dialog').screenshot({ path: path.join(OUT, `${name}.png`) });
  console.log('ok', name);
}
await page.setViewportSize({ width: 1360, height: 1500 });
await openFormat('ROAR electric, bump-ups and triple A');
await dialogShot('rules-format-roar-class', 'Class');
await dialogShot('rules-format-roar-finals', 'Finals');
await openFormat('EFRA electric');
await dialogShot('rules-format-efra-class', 'Class');
await dialogShot('rules-format-efra-finals', 'Finals');
await browser.close();
