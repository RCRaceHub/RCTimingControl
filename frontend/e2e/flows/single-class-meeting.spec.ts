import { test, expect, type Page } from '@playwright/test';
import { Api, lapsInOrder, runTag, signIn } from '../support/api';

/**
 * Flow: one class, one whole meeting, in the order an official does it. The event is made, the class added and
 * drivers entered on the admin screens, the day planned and the heats generated, then race control runs the first
 * qualifier, sets the finals and runs them. Each stage is asserted before the next starts.
 */

/** The names in a final's card on the finals line-up screen, in grid order. */
async function finalDrivers(page: Page, letter: string): Promise<string[]> {
  const items = page.getByRole('region', { name: `${letter} final`, exact: true }).getByRole('listitem');
  return (await items.allInnerTexts()).map((t) => t.replace(/\(Q\d+\)/, '').replace(/^\s*\d+\s*/, '').split('\n')[0].trim());
}

/** Calls the grid, starts and finishes the race that is selected in race control, giving drivers exact laps. */
async function runSelectedRace(page: Page, api: Api, eventId: number, raceId: number, laps: Record<number, number>) {
  await page.getByRole('button', { name: 'Call Grid' }).click();
  await page.getByRole('button', { name: 'Start Race' }).click();
  // The start has a countdown, then the race is running
  await expect(page.getByRole('button', { name: 'Finish Race' })).toBeVisible({ timeout: 30_000 });
  for (const [entryId, count] of Object.entries(laps)) {
    for (let i = 0; i < count; i++) {
      const ok = await api.marshalLap(raceId, Number(entryId));
      if (!ok) break;
    }
  }
  await page.getByRole('button', { name: 'Finish Race' }).click();
  // Finishing asks first, unless the "finish without a question" experiment is on
  await page.getByRole('alertdialog').or(page.getByRole('dialog')).getByRole('button', { name: 'Finish', exact: true })
    .click({ timeout: 3000 }).catch(() => undefined);
  await expect.poll(() => api.raceStatus(eventId, raceId), { timeout: 15_000 }).toBe('FINISHED');
}

test.describe('Single class meeting', () => {
  test('from creating the meeting to the finals results', async ({ page, request }) => {
    test.setTimeout(240_000);
    const api = await Api.login(request);
    const tag = runTag();
    const name = `Flow single class ${tag}`;
    const driver = (n: number) => `Sc${tag} ${n}`;
    await signIn(page);

    // 1. Create the meeting
    await page.goto('/admin/events');
    await page.getByRole('button', { name: 'Create Event' }).first().click();
    const create = page.getByRole('dialog');
    await create.getByLabel('Event Name').fill(name);
    await create.getByLabel('Date').fill(new Date().toISOString().slice(0, 10));
    await create.getByRole('button', { name: 'Create Event' }).click();
    await page.getByText(name, { exact: true }).first().click();
    await expect(page.getByText('Draft', { exact: true })).toBeVisible();

    // 2. Publish and open entries, then add the class
    await page.getByRole('button', { name: 'Publish Event' }).click();
    await page.getByRole('button', { name: 'Open Entries' }).click();
    await expect(page.getByRole('button', { name: 'Close Entries' })).toBeVisible();
    await page.getByRole('tab', { name: /Classes/ }).click();
    await page.getByRole('button', { name: 'Add Class' }).click();
    const addClass = page.getByRole('dialog');
    await addClass.getByRole('combobox').first().click();
    await page.getByRole('option', { name: '2WD Buggy' }).click();
    await addClass.getByRole('combobox').nth(1).click();
    await page.getByRole('option', { name: 'Points Finals, 4 per final' }).click();
    await addClass.getByRole('button', { name: 'Add Class' }).click();
    await expect(page.getByRole('tab', { name: 'Classes (1)' })).toBeVisible();

    // 3. Two drivers are entered on the screen, the other five through the API
    const eventId = Number(new URL(page.url()).pathname.split('/').pop());
    await page.getByRole('tab', { name: /Entries/ }).click();
    for (const [n, transponder] of [[1, '901'], [2, '902']] as const) {
      await page.getByRole('button', { name: 'Add entry' }).first().click();
      const dlg = page.getByRole('dialog');
      await dlg.getByLabel('Driver').fill(driver(n));
      await dlg.getByLabel('Primary transponder').fill(transponder);
      await dlg.getByRole('button', { name: 'Add entry' }).click();
      await expect(dlg).toBeHidden();
      await expect(page.getByText(driver(n), { exact: true }).first()).toBeVisible();
    }
    const eventClassId = (await api.get<{ classes: { id: number }[] }>(`admin/events/${eventId}`)).classes[0].id;
    await api.addEntries(eventId, eventClassId, 7, `Sc${tag}`, 3);
    await page.reload();
    await page.getByRole('tab', { name: /Entries/ }).click();
    for (let n = 1; n <= 7; n++) await expect(page.getByText(driver(n), { exact: true }).first()).toBeVisible();
    const entries = await api.entries(eventId, eventClassId);
    expect(entries.map((e) => e.name)).toEqual(Array.from({ length: 7 }, (_, i) => driver(i + 1)));

    // 4. Plan the day: qualifying then finals for the class, and make the heats and finals
    await page.getByRole('button', { name: 'Plan the day' }).click();
    await expect(page.getByRole('heading', { name: 'Day planner' })).toBeVisible();
    for (const span of ['Qualifying', 'Finals']) {
      await page.getByRole('button', { name: span, exact: true }).last().click();
      const timeline = page.getByRole('group', { name: 'Day timeline' });
      await timeline.getByRole('button', { name: span, exact: true }).click();
      await page.getByRole('button', { name: 'Add class group' }).click();
      await page.getByLabel('2WD Buggy', { exact: true }).first().check();
    }
    await page.getByRole('button', { name: 'Save day plan' }).click();
    await expect(page.getByText('Day plan saved')).toBeVisible();
    await page.getByRole('button', { name: 'Review and generate' }).click();
    await page.getByRole('button', { name: 'Generate heats and finals' }).click();
    await expect(page.getByText(/Made \d+ races/)).toBeVisible();

    // The run order has qualifying heats of 3 and 4 cars and finals still to be seeded
    const order = await api.runOrder(eventId);
    const heats = order.filter((r) => r.roundType === 'QUALIFIER');
    expect(heats.length).toBeGreaterThanOrEqual(2);
    expect(order.some((r) => r.roundType === 'FINAL')).toBeTruthy();

    // 5. Start the meeting and run the first qualifier from race control
    await page.goto(`/admin/events/${eventId}`);
    await page.getByRole('button', { name: 'Close Entries' }).click();
    await page.getByRole('alertdialog').or(page.getByRole('dialog')).getByRole('button', { name: 'Close Entries' }).click();
    await expect(page.getByText('Entries Closed', { exact: true })).toBeVisible();
    await page.getByRole('button', { name: /^Start/ }).click();
    const confirmStart = page.getByRole('alertdialog').or(page.getByRole('dialog'));
    if (await confirmStart.isVisible().catch(() => false)) await confirmStart.getByRole('button', { name: /^Start/ }).click();
    await expect(page.getByText('In Progress', { exact: true })).toBeVisible();

    const laps = lapsInOrder(entries);
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByRole('button', { name: 'Call Grid' })).toBeVisible();
    await runSelectedRace(page, api, eventId, heats[0].raceId, laps);

    // The other heats and rounds are run through the API, each with the same exact laps
    for (const heat of heats.slice(1)) await api.runRace(heat.raceId, laps);

    // 6. Qualifying is over: race control asks for the finals, 4 cars per final gives A 4 and B 3
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByRole('heading', { name: 'Qualifying is over: set the finals' })).toBeVisible();
    await page.getByRole('button', { name: 'Calculate finals for all classes' }).click();
    await expect(page.getByRole('region', { name: 'A final', exact: true })).toBeVisible();
    await expect.poll(() => finalDrivers(page, 'A')).toEqual([1, 2, 3, 4].map(driver));
    await expect.poll(() => finalDrivers(page, 'B')).toEqual([5, 6, 7].map(driver));
    await page.getByRole('button', { name: 'Confirm line-up and go to race control' }).click();
    await expect(page.getByRole('button', { name: 'Call Grid' })).toBeVisible();

    // 7. Run the finals, the lowest (B) first, as race control does
    const finals = (await api.runOrder(eventId)).filter((r) => r.roundType === 'FINAL');
    // Seven drivers at four a final need only A and B: a lower final with nobody in it must not be left in the run order  (issue 1023)
    expect(finals.map((f) => f.finalLetter).sort(), 'finals left in the run order').toEqual(['A', 'B']);
    const b = finals.find((r) => r.finalLetter === 'B')!;
    const a = finals.find((r) => r.finalLetter === 'A')!;
    expect(b.sequenceInEvent).toBeLessThan(a.sequenceInEvent);
    await page.getByRole('button', { name: /Final B/ }).click();
    await runSelectedRace(page, api, eventId, b.raceId, laps);
    await api.runRace(a.raceId, laps);

    // 8. Results: the A final is won by Driver 1 and is shown to the public
    await page.goto(`/results/${a.raceId}`);
    await expect(page.getByText(driver(1)).first()).toBeVisible();
    const text = await page.locator('body').innerText();
    expect(text.indexOf(driver(1))).toBeLessThan(text.indexOf(driver(2)));
    expect(text.indexOf(driver(2))).toBeLessThan(text.indexOf(driver(4)));
  });
});
