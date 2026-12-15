// Captures the pictures for docs/walkthroughs/15-outside-tools.md. Like lap-split-screenshots.mjs it needs no running
// backend: it serves the front end (npm run dev, then BASE_URL) and answers every /api call itself with made-up data.
//   npm run dev -- --port 5199     (in frontend/)
//   BASE_URL=http://localhost:5199 node scripts/api-tokens-screenshots.mjs
// Output goes to docs/images/ (override with SHOTS_DIR). Set PW_CHROMIUM to a Chrome/Chromium binary if needed.
import { chromium } from '@playwright/test';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const OUT = process.env.SHOTS_DIR ?? path.resolve(here, '../../docs/images');
const BASE = process.env.BASE_URL ?? 'http://localhost:5199';

const user = { accessToken: 'x.eyJleHAiOjk5OTk5OTk5OTl9.y', id: '1', email: 'admin@wyvern.example', firstName: 'Alex', lastName: 'Admin', roles: ['ADMIN'] };
const day = (offset) => new Date(Date.now() + offset * 86_400_000).toISOString();
const tokens = [
  { id: 1, name: 'Club website', prefix: 'rct_Qm4x9Tz', scopes: ['READ'], createdAt: day(-30), expiresAt: null, lastUsedAt: day(0), revokedAt: null },
  { id: 2, name: 'Pit display box', prefix: 'rct_b7LpV2c', scopes: ['SCREEN_MESSAGE', 'AUDIO_ANNOUNCE'], createdAt: day(-12), expiresAt: day(60), lastUsedAt: day(-1), revokedAt: null },
  { id: 3, name: 'Old stats tool', prefix: 'rct_Hd05sWk', scopes: ['READ'], createdAt: day(-200), expiresAt: null, lastUsedAt: day(-90), revokedAt: day(-80) },
];

const routes = {
  '/api/v1/setup/status': () => ({ bootstrapped: true, setupComplete: true }),
  '/api/v1/admin/club/profile': () => ({ name: 'Wyvern RC Club', timeZone: 'Europe/London' }),
  '/api/v1/auth/refresh': () => user,
  '/api/v1/admin/experimental': () => ({ features: [] }),
  '/api/v1/admin/api-tokens': () => tokens,
};

const browser = await chromium.launch({ executablePath: process.env.PW_CHROMIUM || undefined, args: ['--no-sandbox'] });
const context = await browser.newContext({ viewport: { width: 1200, height: 1100 }, deviceScaleFactor: 1 });
const page = await context.newPage();
await page.route('**/api/**', route => {
  const p = new URL(route.request().url()).pathname;
  if (p === '/api/v1/admin/api-tokens' && route.request().method() === 'POST') {
    const body = route.request().postDataJSON();
    const made = { id: 4, name: body.name, prefix: 'rct_Zk83nQa', scopes: body.scopes, createdAt: day(0), expiresAt: null, lastUsedAt: null, revokedAt: null };
    tokens.unshift(made);
    // Not a real token: a made-up value so the picture shows the shape without a secret
    return route.fulfill({ json: { token: made, value: 'rct_Zk83nQa-EXAMPLE-ONLY-not-a-real-token-0000000000' } });
  }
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

await page.goto(`${BASE}/admin/api-tokens`);
await page.getByText('Pit display box').waitFor();
await shot('api-tokens-list');
await page.locator('#token-name').fill('Results board');
await page.locator('#scope-READ').check();
await shot('api-tokens-make');
await page.getByRole('button', { name: 'Make token' }).click();
await page.getByRole('dialog').waitFor();
await shot('api-tokens-made', page.getByRole('dialog'));
await browser.close();
