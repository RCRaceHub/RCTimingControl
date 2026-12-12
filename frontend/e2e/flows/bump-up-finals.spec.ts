import { test, expect } from '@playwright/test';
import { Api, lapsInOrder, runTag, signIn } from '../support/api';

/**
 * Flow: bump-up finals. Ten drivers on "Bump-up Finals, 6 per final": the A final starts with four drivers and two
 * places held for the winners of the B final, which are filled when B finishes, winner first.
 */
test.describe('Bump-up finals', () => {
  test('the winners of the B final move up into the A final', async ({ page, request }) => {
    const api = await Api.login(request);
    const tag = runTag();
    const eventId = await api.createOpenEvent('Flow bump-up');
    const eventClassId = await api.addClass(eventId, '2WD Buggy', 'Bump-up Finals, 6 per final');
    const entries = await api.addEntries(eventId, eventClassId, 10, `Bu${tag}`);
    await api.transition(eventId, 'ENTRIES_CLOSED');
    await api.generateRounds(eventId, { qualifying: 1, maxCars: 10, finals: { [eventClassId]: 2 } });
    await api.transition(eventId, 'IN_PROGRESS');

    // Qualifying in the heats the generator made, with laps in the order of the entry list so the result is exact
    const heats = (await api.runOrder(eventId)).filter((r) => r.roundType === 'QUALIFIER');
    for (const heat of heats) await api.runRace(heat.raceId, lapsInOrder(entries));

    // The finals line-up: A has four of its own and two places to fill, B has the other six
    await signIn(page);
    await page.goto(`/race-control/event/${eventId}`);
    // The format is 6 a final including the two bump-up places; the box is set to match, as an official would
    await page.getByLabel('Cars per final').fill('6');
    await page.getByRole('button', { name: 'Calculate finals for all classes' }).click();
    const a = page.getByRole('region', { name: 'A final', exact: true });
    await expect(a).toContainText('4 drivers + 2 to bump up');
    await expect(page.getByRole('region', { name: 'B final', exact: true })).toContainText('6 drivers');
    await page.getByRole('button', { name: 'Confirm line-up and go to race control' }).click();

    // B runs first. The last qualifier wins it, the next to last is second: they are the two who bump up
    const order = await api.runOrder(eventId);
    const finalB = order.find((r) => r.finalLetter === 'B')!;
    const finalA = order.find((r) => r.finalLetter === 'A')!;
    expect(finalB.sequenceInEvent).toBeLessThan(finalA.sequenceInEvent);
    const bDrivers = entries.slice(4); // qualifying places 5 to 10
    await api.runRace(finalB.raceId, Object.fromEntries(bDrivers.map((e, i) => [e.id, i + 1])));

    // The A final's grid now holds the four, then the two who won B, winner first
    const gridOfA = async () => {
      const lineup = await api.get<{ finals: { letter: string; drivers: { driverName: string; gridPosition: number }[] }[] }[]>(
        `race-control/event/${eventId}/finals-lineup`,
      );
      return lineup[0].finals.find((f) => f.letter === 'A')!.drivers
        .sort((x, y) => x.gridPosition - y.gridPosition)
        .map((d) => d.driverName);
    };
    await expect.poll(gridOfA).toEqual([...entries.slice(0, 4), entries[9], entries[8]].map((e) => e.name));
  });
});
