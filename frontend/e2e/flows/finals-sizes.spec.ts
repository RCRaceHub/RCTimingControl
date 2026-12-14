import { test, expect, type Page } from '@playwright/test';
import { Api, runTag, signIn } from '../support/api';

/**
 * Flow: qualifying is done, the race director sets how many cars run in each final, and the finals are filled from
 * the top with the lowest final the smallest (PR #470). Guards the bug where cars-per-final 4 put all seven drivers
 * in the A final.
 */

/** The names in a final's card, in grid order, as the screen shows them. */
async function finalDrivers(page: Page, letter: string): Promise<string[]> {
  const items = page.getByRole('region', { name: `${letter} final`, exact: true }).getByRole('listitem');
  return (await items.allInnerTexts()).map((t) => t.replace(/\(Q\d+\)/, '').replace(/^\s*\d+\s*/, '').split('\n')[0].trim());
}

test.describe('Finals sizes', () => {
  test('cars per final fills the finals from the top, and the lowest final is the smallest', async ({ page, request }) => {
    const api = await Api.login(request);

    // Seven drivers in one class, two qualifying heats, two finals
    const eventId = await api.createOpenEvent('Flow finals sizes');
    const eventClassId = await api.addClass(eventId, '2WD Buggy');
    const entries = await api.addEntries(eventId, eventClassId, 7, `Fs${runTag()}`);
    await api.transition(eventId, 'ENTRIES_CLOSED');
    await api.generateRounds(eventId, { qualifying: 1, maxCars: 10, finals: { [eventClassId]: 1 } });
    await api.transition(eventId, 'IN_PROGRESS');

    const names = (from: number, to: number) => entries.slice(from - 1, to).map((e) => e.name);

    // Qualifying: Driver 1 does the most laps and Driver 7 the fewest, so the order is exact
    const laps = Object.fromEntries(entries.map((e, i) => [e.id, entries.length - i]));
    const heats = (await api.runOrder(eventId)).filter((r) => r.roundType === 'QUALIFIER');
    expect(heats).toHaveLength(2);
    for (const heat of heats) await api.runRace(heat.raceId, laps);

    // Race control now asks for the finals to be set
    await signIn(page);
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByRole('heading', { name: 'Qualifying is over: set the finals' })).toBeVisible();

    const cars = page.getByLabel('Cars per final');
    const calculate = page.getByRole('button', { name: /^(Calculate|Recalculate) finals$/ });

    let calculated = false;
    async function calculateWith(n: number) {
      await cars.fill(String(n));
      await calculate.click();
      // Recalculating asks first, since it throws hand changes away; the first calculation does not
      if (calculated) await page.getByRole('button', { name: 'Calculate again' }).click();
      calculated = true;
    }

    await calculateWith(4);
    await expect(page.getByRole('region', { name: 'A final', exact: true })).toBeVisible();
    await expect.poll(() => finalDrivers(page, 'A')).toEqual(names(1, 4));
    await expect.poll(() => finalDrivers(page, 'B')).toEqual(names(5, 7));

    await calculateWith(5);
    await expect(page.getByRole('region', { name: 'A final', exact: true }).getByRole('listitem')).toHaveCount(5);
    await expect.poll(() => finalDrivers(page, 'B')).toEqual(names(6, 7));

    await calculateWith(6);
    await expect(page.getByRole('region', { name: 'A final', exact: true }).getByRole('listitem')).toHaveCount(6);
    await expect.poll(() => finalDrivers(page, 'B')).toEqual(names(7, 7));
  });
});
