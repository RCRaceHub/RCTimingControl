import { test, expect } from '@playwright/test';
import { Api, lapsInOrder, runTag, signIn } from '../support/api';

/**
 * Flow: a triple A main. "Points Finals, BRCA legs" runs the A final as three legs, and the best two of the three
 * count. Ten drivers, five a final; the legs are given results that make the points and the counted legs exact.
 */
test.describe('Triple A main', () => {
  test('three legs of the A final score the best two', async ({ page, request }) => {
    const api = await Api.login(request);
    const tag = runTag();
    const eventId = await api.createOpenEvent('Flow triple A');
    const eventClassId = await api.addClass(eventId, '2WD Buggy', 'Points Finals, BRCA legs');
    const entries = await api.addEntries(eventId, eventClassId, 10, `Ta${tag}`);
    await api.transition(eventId, 'ENTRIES_CLOSED');
    await api.generateRounds(eventId, { qualifying: 1, maxCars: 10, finals: { [eventClassId]: 2 } });
    await api.transition(eventId, 'IN_PROGRESS');

    // The generated run order: two qualifying heats, one B final and the A final as three legs
    const order = await api.runOrder(eventId);
    const heats = order.filter((r) => r.roundType === 'QUALIFIER');
    const legs = order.filter((r) => r.finalLetter === 'A').sort((x, y) => x.heatNumber - y.heatNumber);
    const finalB = order.find((r) => r.finalLetter === 'B')!;
    expect(legs.map((l) => l.heatNumber)).toEqual([1, 2, 3]);
    for (const heat of heats) await api.runRace(heat.raceId, lapsInOrder(entries));

    // The line-up screen shows five in each final
    await signIn(page);
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByLabel('Cars per final')).toHaveValue('5');
    await page.getByRole('button', { name: 'Calculate finals for all classes' }).click();
    await expect(page.getByRole('region', { name: 'A final', exact: true })).toContainText('5 drivers');
    await expect(page.getByRole('region', { name: 'B final', exact: true })).toContainText('5 drivers');
    await page.getByRole('button', { name: 'Confirm line-up and go to race control' }).click();

    // B, then the legs. Leg 1: the qualifying order. Leg 2: reversed. Leg 3: the third qualifier wins.
    await api.runRace(finalB.raceId, lapsInOrder(entries.slice(5)));
    const [d1, d2, d3, d4, d5] = entries;
    await api.runRace(legs[0].raceId, { [d1.id]: 5, [d2.id]: 4, [d3.id]: 3, [d4.id]: 2, [d5.id]: 1 });
    await api.runRace(legs[1].raceId, { [d1.id]: 1, [d2.id]: 2, [d3.id]: 3, [d4.id]: 4, [d5.id]: 5 });
    await api.runRace(legs[2].raceId, { [d3.id]: 5, [d1.id]: 4, [d2.id]: 3, [d4.id]: 2, [d5.id]: 1 });

    // Leg points are positions: 1+5+2 = 8 for Driver 1 but only the best two count, so 3. Driver 3: 3, 3, 1 gives 4.
    const [a] = await api.get<{ finalLetter: string; legsFinished: number; complete: boolean;
      rows: { driverName: string; points: number; legPoints: number[]; counted: boolean[] }[] }[]>(
      `race-control/event/${eventId}/final-legs`,
    );
    expect(a.finalLetter).toBe('A');
    expect(a.legsFinished).toBe(3);
    expect(a.complete).toBe(true);
    const byName = Object.fromEntries(a.rows.map((r) => [r.driverName, r]));
    expect(byName[d1.name].legPoints).toEqual([1, 5, 2]);
    expect(byName[d1.name].points).toBe(3);
    expect(byName[d1.name].counted).toEqual([true, false, true]);
    expect(byName[d3.name].points).toBe(4);
    expect(byName[d2.name].points).toBe(5);
    expect(a.rows.map((r) => r.driverName).slice(0, 3)).toEqual([d1.name, d3.name, d2.name]);

    // The cockpit shows the finished legs
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByText(/Final A/).first()).toBeVisible();
  });
});
