import { test, expect } from '@playwright/test';
import { Api, runTag, signIn } from '../support/api';

/**
 * Flow: changes on the day, after the heats were made. A walk-in is entered on race control's Walk-in page and put
 * at the back of a heat, then another driver's transponder is swapped. The run order and the heat line-ups must
 * follow, and the driver who was swapped must still be in their heat.
 */
test.describe('Walk-in and transponder swap', () => {
  test('a walk-in joins a heat and a swap keeps the driver where they were', async ({ page, request }) => {
    const api = await Api.login(request);
    const tag = runTag();
    const eventId = await api.createOpenEvent('Flow walk-in and swap');
    const eventClassId = await api.addClass(eventId, '2WD Buggy', 'Points Finals, 4 per final');
    const entries = await api.addEntries(eventId, eventClassId, 6, `Ws${tag}`);
    await api.transition(eventId, 'ENTRIES_CLOSED');
    await api.generateRounds(eventId, { qualifying: 1, maxCars: 10, finals: { [eventClassId]: 2 } });
    await api.transition(eventId, 'IN_PROGRESS');

    // 1. Walk-in: choose the class, enter the driver, then put them in the first heat that has not run
    await signIn(page);
    await page.goto(`/race-control/event/${eventId}/walk-in`);
    await page.getByRole('button', { name: '2WD Buggy' }).click();
    const dlg = page.getByRole('dialog');
    await dlg.getByLabel('Driver').fill(`Ws${tag} Walk`);
    await dlg.getByLabel('Primary transponder').fill('990');
    await dlg.getByRole('button', { name: 'Add entry' }).click();
    await expect(page.getByRole('heading', { name: /Put them in a heat/ })).toBeVisible();
    await page.getByRole('button', { name: 'Add to heat' }).click();
    await expect(page.getByText('Driver added to the heat')).toBeVisible();

    const all = await api.entries(eventId, eventClassId);
    expect(all.map((e) => e.name)).toContain(`Ws${tag} Walk`);
    expect(all).toHaveLength(7);

    // 2. Swap a transponder: Driver 2 borrows a new one
    await page.goto(`/race-control/event/${eventId}/transponders`);
    await page.getByPlaceholder('Competitor name…').fill(entries[1].name);
    await page.getByText(entries[1].name, { exact: false }).first().click();
    await page.getByRole('button', { name: 'Change number 1' }).click();
    await page.getByLabel('New number for place 1').fill('991');
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    await expect(page.getByText(/991/).first()).toBeVisible();
    const after = await api.entries(eventId, eventClassId);
    expect(after.find((e) => e.name === entries[1].name)!.transponder).toBe('991');

    // 3. Every one of the seven, the walk-in and the swapped driver included, is in exactly one heat of the round
    const heats = (await api.runOrder(eventId)).filter((r) => r.roundType === 'QUALIFIER');
    const inHeats = new Map<number, number>(after.map((e) => [e.id, 0]));
    for (const heat of heats) {
      await api.post(`race-control/race/${heat.raceId}/call-grid`);
      await api.post(`race-control/race/${heat.raceId}/start`);
      for (const e of after) if (await api.marshalLap(heat.raceId, e.id)) inHeats.set(e.id, inHeats.get(e.id)! + 1);
      await api.post(`race-control/race/${heat.raceId}/finish`);
    }
    expect([...inHeats.values()]).toEqual(Array(7).fill(1));
  });
});
