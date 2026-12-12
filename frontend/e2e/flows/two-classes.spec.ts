import { test, expect } from '@playwright/test';
import { Api, lapsInOrder, runTag, signIn } from '../support/api';

/**
 * Flow: two classes in one meeting. Each class gets its own heats and its own finals, nobody is in the other
 * class's races, and each class's finals are filled from its own qualifying.
 */
test.describe('Two classes in one meeting', () => {
  test('each class has its own heats and finals', async ({ page, request }) => {
    const api = await Api.login(request);
    const tag = runTag();
    const eventId = await api.createOpenEvent('Flow two classes');
    const twoWd = await api.addClass(eventId, '2WD Buggy', 'Points Finals, 4 per final');
    const fourWd = await api.addClass(eventId, '4WD Buggy', 'Points Finals, 4 per final');
    const twoEntries = await api.addEntries(eventId, twoWd, 5, `Tw${tag}`);
    const fourEntries = await api.addEntries(eventId, fourWd, 4, `Fo${tag}`, 1);
    await api.transition(eventId, 'ENTRIES_CLOSED');
    await api.generateRounds(eventId, { qualifying: 1, maxCars: 10, finals: { [twoWd]: 2, [fourWd]: 1 } });
    await api.transition(eventId, 'IN_PROGRESS');

    // The run order keeps the classes apart
    const order = await api.runOrder(eventId) as ((Awaited<ReturnType<Api['runOrder']>>)[number] & { eventClassId: number })[];
    const heatsOf = (classId: number) => order.filter((r) => r.eventClassId === classId && r.roundType === 'QUALIFIER');
    expect(heatsOf(twoWd).length).toBeGreaterThanOrEqual(1);
    expect(heatsOf(fourWd).length).toBeGreaterThanOrEqual(1);
    for (const heat of heatsOf(twoWd)) await api.runRace(heat.raceId, lapsInOrder(twoEntries));
    for (const heat of heatsOf(fourWd)) await api.runRace(heat.raceId, lapsInOrder(fourEntries));

    // Race control sets both classes' finals on one screen, one card each
    await signIn(page);
    await page.goto(`/race-control/event/${eventId}`);
    await expect(page.getByRole('heading', { name: 'Qualifying is over: set the finals' })).toBeVisible();
    const card = (cls: string) => page.getByRole('heading', { name: `Finals line-up: ${cls}` })
      .locator('xpath=ancestor::*[@aria-label="Finals line-up"][1]');
    const twoCard = card('2WD Buggy');
    const fourCard = card('4WD Buggy');
    // Both formats are "4 per final": the number is set on each class's card, then everything is calculated at once
    await twoCard.getByLabel('Cars per final').fill('4');
    await fourCard.getByLabel('Cars per final').fill('4');
    await page.getByRole('button', { name: 'Calculate finals for all classes' }).click();
    await expect(twoCard.getByRole('region', { name: 'A final', exact: true })).toContainText('4 drivers');
    await expect(twoCard.getByRole('region', { name: 'B final', exact: true })).toContainText('1 driver');
    await expect(fourCard.getByRole('region', { name: 'A final', exact: true })).toContainText('4 drivers');
    await expect(fourCard.getByRole('region', { name: 'B final' })).toHaveCount(0);

    // No driver of one class is in the other class's finals
    const lineups = await api.get<{ className: string; finals: { drivers: { driverName: string }[] }[] }[]>(
      `race-control/event/${eventId}/finals-lineup`,
    );
    for (const l of lineups) {
      const prefix = l.className === '2WD Buggy' ? `Tw${tag}` : `Fo${tag}`;
      for (const f of l.finals) for (const d of f.drivers) expect(d.driverName.startsWith(prefix)).toBeTruthy();
    }
  });
});
