// Captures the pictures for the day planner sections of docs/setting-up-a-day.md and docs/user-manual.md, and the
// format template editor. It drives the real app on the demo club, whose "Wyvern Spring Nationals" is a two-day
// meeting with a plan, so run it against a fresh demo database (see docs/development.md, "Screenshots in the docs").
//   node scripts/day-planner-screenshots.mjs
// BASE_URL, SHOTS_DIR, PW_CHROMIUM and EVENT (default 10, the Wyvern meeting) change where it looks and writes.
import { chromium } from '@playwright/test';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const OUT = process.env.SHOTS_DIR ?? path.resolve(here, '../../docs/images');
const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const EVENT = process.env.EVENT ?? '10';
const failures = [];

const browser = await chromium.launch({
  executablePath: process.env.PW_CHROMIUM || undefined,
  args: ['--no-sandbox'],
});
const page = await (await browser.newContext({ viewport: { width: 1360, height: 960 }, deviceScaleFactor: 1 })).newPage();

async function step(name, fn) {
  try {
    await fn();
    console.log(`ok   ${name}`);
  } catch (e) {
    failures.push(name);
    console.log(`FAIL ${name}: ${String(e.message).split('\n')[0]}`);
  }
}
async function shot(name, wait = 800) {
  await page.waitForTimeout(wait);
  await page.screenshot({ path: path.join(OUT, `${name}.png`) });
}

await page.goto(`${BASE}/login`);
await page.getByLabel(/email/i).fill('admin@example.com');
await page.getByLabel('Password', { exact: true }).fill('trial123');
await page.getByRole('button', { name: /sign in/i }).click();
await page.waitForURL(/\/admin\//);

await step('day-planner', async () => {
  await page.goto(`${BASE}/admin/events/${EVENT}/planner`);
  await page.getByRole('group', { name: 'Day timeline' }).first().waitFor();
  await shot('day-planner');
});

await step('day-planner-practice-span', async () => {
  await page.getByRole('group', { name: 'Day timeline' }).getByRole('button').first().click();
  await shot('day-planner-practice-span');
});

await step('format-timeline', async () => {
  await page.goto(`${BASE}/admin/racing-setup?tab=formats`);
  await page.getByRole('row', { name: /points/i }).first().getByRole('button', { name: 'Edit format' }).click();
  await page.getByTestId('format-part-finals').waitFor();
  await shot('format-timeline');
});

await step('run-order-spans', async () => {
  await page.goto(`${BASE}/race-control/event/${EVENT}`);
  const generate = page.getByRole('button', { name: 'Generate Rounds' });
  if (await generate.isVisible({ timeout: 3000 }).catch(() => false)) {
    await generate.click();
    const dialog = page.getByRole('dialog');
    if (await dialog.isVisible({ timeout: 3000 }).catch(() => false)) {
      await dialog.getByRole('button', { name: /generate/i }).last().click();
    }
  }
  await page.getByTestId('run-order-span').first().waitFor();
  await shot('run-order-spans');
});

await step('run-order-day-end', async () => {
  // The bar across the run order where the meeting moves from one day to the next
  const bar = page.getByText(/End of day 1 · Start of day 2/).first();
  await bar.scrollIntoViewIfNeeded();
  await shot('run-order-day-end');
});

await step('review-heats', async () => {
  await page.goto(`${BASE}/admin/events/${EVENT}/planner`);
  await page.getByRole('button', { name: 'Review and generate' }).click();
  await page.getByTestId('review-heat').first().waitFor();
  await shot('day-planner-review');
});

await browser.close();
if (failures.length) {
  console.log(`\n${failures.length} step(s) failed: ${failures.join(', ')}`);
  process.exit(1);
}
