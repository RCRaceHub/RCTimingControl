import { test, expect } from '@playwright/test';
import { Api, runTag, signIn } from '../support/api';

/**
 * Flow: the format is edited after the class has been added to the event, as happens the night before a meeting. The
 * class keeps its own copy, so the planner has to say what will really run, offer the format's settings back, never
 * let a scoring system take the rounds of finals away, and make the number of finals the official asked for
 * (issue 1194: a meeting set up for 2 rounds of finals ran 1).
 */
test.describe('Format changed after the class was added', () => {
  test('the planner shows the difference and the meeting gets both rounds of finals', async ({ page, request }) => {
    test.setTimeout(180_000);
    const api = await Api.login(request);
    const tag = runTag();
    const formatName = `Flow rounds ${tag}`;
    await signIn(page);

    // A bump-up format with finals run once, added to a new event with eight drivers
    const formats = await api.get<{ name: string; config: Record<string, unknown> }[]>('admin/formats');
    const base = formats.find((f) => f.name === 'Bump-up Finals, 6 per final')!.config;
    const config = { ...base, gridSize: 4, bumpSpots: 1, finalsRounds: 1, finalsRoundsCounted: 0, finalLegs: 0,
      legsCounted: 0, scoringSystemId: null };
    await api.post('admin/formats', { name: formatName, config });
    const eventId = await api.createOpenEvent('Flow format change');
    const eventClassId = await api.addClass(eventId, '2WD Buggy', formatName);
    await api.addEntries(eventId, eventClassId, 8, `Fc${tag}`);

    // The format is then edited to run the finals twice; the official declines to update the class
    await page.goto('/admin/formats');
    await page.getByRole('row', { name: new RegExp(formatName) }).getByRole('button', { name: /edit/i }).click();
    const editor = page.getByRole('dialog');
    await editor.getByRole('tab', { name: 'Finals' }).click();
    await editor.getByRole('combobox', { name: 'How are finals run?' }).click();
    await page.getByRole('option', { name: /rounds of finals/ }).click();
    await editor.getByRole('button', { name: 'Save' }).click();
    const offer = page.getByRole('dialog').filter({ hasText: 'classes using' });
    await expect(offer).toContainText('2WD Buggy');
    await offer.getByRole('button', { name: 'Cancel' }).click();

    // The planner says what will run and how it differs from the format
    await page.goto(`/admin/events/${eventId}/planner`);
    const summary = page.getByRole('region', { name: 'What will run' });
    await expect(summary).toContainText('Every final runs once.');
    await expect(summary).toContainText('Rounds of finals: 1 (format has 2)');
    await summary.getByRole('button', { name: `Use the settings of ${formatName}` }).click();
    await expect(summary).toContainText('Every final runs 2 times');

    for (const span of ['Qualifying', 'Finals']) {
      await page.getByRole('button', { name: span, exact: true }).last().click();
      const timeline = page.getByRole('group', { name: 'Day timeline' });
      await timeline.getByRole('button', { name: span, exact: true }).click();
      // A new span starts with the class in a group
      await expect(page.getByLabel('2WD Buggy', { exact: true }).first()).toBeChecked();
    }

    // Choosing a scoring system with A final legs keeps the rounds of finals, and says so
    await page.getByRole('combobox', { name: 'Scoring system' }).click();
    await page.getByRole('option', { name: 'BRCA 1/10 off-road' }).click();
    await expect(page.getByRole('alert').filter({ hasText: 'rounds of finals are kept' })).toBeVisible();
    await expect(summary).toContainText('Every final runs 2 times');

    // Saving names the change before making it
    await page.getByRole('button', { name: 'Save day plan' }).click();
    const confirm = page.getByRole('dialog').filter({ hasText: 'Change how these classes run?' });
    await expect(confirm).toContainText('Rounds of finals 1 → 2');
    await confirm.getByRole('button', { name: 'Save changes' }).click();
    await expect(page.getByText('Day plan saved')).toBeVisible();

    // The review says it again, and the run order holds every final twice
    await page.getByRole('button', { name: 'Review and generate' }).click();
    await expect(page.getByRole('list', { name: 'How each class will run' })).toContainText('Every final runs 2 times');
    await page.getByRole('button', { name: 'Generate heats and finals' }).click();
    await expect(page.getByText(/Made \d+ races/)).toBeVisible();

    const finals = (await api.runOrder(eventId)).filter((r) => r.roundType === 'FINAL');
    const perLetter = finals.reduce<Record<string, number>>(
      (count, r) => ({ ...count, [r.finalLetter!]: (count[r.finalLetter!] ?? 0) + 1 }), {});
    expect(Object.keys(perLetter).length, 'more than one final').toBeGreaterThan(1);
    expect(Object.values(perLetter).every((n) => n === 2), `each final twice: ${JSON.stringify(perLetter)}`).toBe(true);
  });
});
