import { test, expect, type Page } from '@playwright/test';

const ADMIN_EMAIL = 'admin@example.com';
const PASSWORD = 'trial123';

async function signIn(page: Page) {
  await page.goto('/login');
  await page.getByLabel(/email/i).fill(ADMIN_EMAIL);
  await page.getByLabel(/password/i).fill(PASSWORD);
  await page.getByRole('button', { name: /sign in/i }).click();
  await page.waitForURL(/\/admin\//);
}

/** Opens an event's day planner from the events list, as an official would. */
async function openPlanner(page: Page, eventName: string) {
  await page.goto('/admin/events');
  await page.getByText(eventName, { exact: true }).first().click();
  await page.getByRole('button', { name: 'Plan the day' }).click();
  await expect(page.getByRole('heading', { name: 'Day planner' })).toBeVisible();
}

// The demo data has the day planner switched on, a two-day meeting with a saved plan, and a single-day event
// with its drivers entered and no plan
test.describe('Day planner', () => {
  test.beforeEach(async ({ page }) => {
    await signIn(page);
  });

  test('shows a two-day meeting as an overview and a timeline, and opens a span to show its slice of the class format', async ({ page }) => {
    await openPlanner(page, 'Wyvern Spring Nationals');

    // Two days: the overview is there and the day buttons
    await expect(page.getByRole('region', { name: 'Meeting overview' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Day 2', exact: true })).toBeVisible();

    // The timeline names each span; opening qualifying shows only its qualifying settings
    const timeline = page.getByRole('group', { name: 'Day timeline' });
    await timeline.getByRole('button', { name: 'Qualifying' }).click();
    await expect(page.getByText('Qualifying Heats', { exact: true })).toBeVisible();
    await expect(page.getByText('Final Duration (min)', { exact: true })).toHaveCount(0);
  });

  test('plans a single day from nothing, and makes its heats and finals', async ({ page }) => {
    await openPlanner(page, 'Club Night Practice and Race');
    await expect(page.getByText('No spans yet')).toBeVisible();

    // Qualifying then finals, each with the class in a group
    for (const span of ['Qualifying', 'Finals']) {
      await page.getByRole('button', { name: span, exact: true }).last().click();
      const timeline = page.getByRole('group', { name: 'Day timeline' });
      await timeline.getByRole('button', { name: span, exact: true }).click();
      await page.getByRole('button', { name: 'Add class group' }).click();
      await page.getByLabel('2WD Buggy', { exact: true }).first().check();
    }

    await page.getByRole('button', { name: 'Save day plan' }).click();
    await expect(page.getByText('Day plan saved')).toBeVisible();
    await expect(page.getByText('Still to do')).toHaveCount(0);

    await page.getByRole('button', { name: 'Review and generate' }).click();
    await expect(page.getByText('Review the heats')).toBeVisible();
    await page.getByRole('button', { name: 'Generate heats and finals' }).click();
    await expect(page.getByText(/Made \d+ races/)).toBeVisible();
  });
});
