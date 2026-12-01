import type { APIRequestContext } from '@playwright/test';

import { expect, test } from '../fixtures/test.js';

type Suggestion = { date: string; employeeId: number; shiftTypeId: number; shiftCode: string };
type Assignment = Suggestion & { id: number; assignmentLayer: string };

async function assignments(request: APIRequestContext): Promise<Assignment[]> {
  const response = await request.get('/assignments');
  expect(response.ok()).toBe(true);
  const records: Assignment[] = await response.json();
  return records.sort((left, right) => left.id - right.id);
}

test('BR-026 previews the displayed month and discards without saving', async ({ calendar, page, request }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  await calendar.open(2033, 2);
  const before = await assignments(request);

  await page.getByRole('button', { name: 'Automatikus beosztás', exact: true }).click();
  const preview = page.getByRole('dialog', { name: 'Automatikus beosztás előnézete' });
  await expect(preview.getByRole('row')).toHaveCount(29);
  await expect(preview.getByRole('cell', { name: '2033-02-01' })).toBeVisible();
  await expect(preview.getByRole('cell', { name: '2033-02-28' })).toBeAttached();
  expect(await assignments(request)).toEqual(before);

  await preview.getByRole('button', { name: 'Elvetés' }).click();
  await expect(preview).toBeHidden();
  expect(await assignments(request)).toEqual(before);
});

test('BR-026 accepts the preview and displays the saved assignments', async ({ calendar, page, request }) => {
  await calendar.open(2033, 3);
  const before = await assignments(request);
  const [previewResponse] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === '/schedule-planning/preview'),
    page.getByRole('button', { name: 'Automatikus beosztás', exact: true }).click(),
  ]);
  expect(previewResponse.ok()).toBe(true);
  const { suggestions }: { suggestions: Suggestion[] } = await previewResponse.json();
  expect(suggestions).toHaveLength(31);

  try {
    const [saved] = await Promise.all([
      page.waitForResponse(response => new URL(response.url()).pathname === '/schedule-planning/apply'),
      page.getByRole('dialog').getByRole('button', { name: 'Elfogadás' }).click(),
    ]);
    expect(saved.status()).toBe(204);
    const first = suggestions[0];
    await expect(calendar.cell(String(first.employeeId), first.date, 'NORMAL'))
      .toHaveAttribute('data-shift-code', first.shiftCode);

    const after = await assignments(request);
    expect(after).toHaveLength(before.length + suggestions.length);
    expect(after).toEqual(expect.arrayContaining(before));
    for (const suggestion of suggestions) {
      expect(after).toContainEqual(expect.objectContaining({ ...suggestion, assignmentLayer: 'NORMAL' }));
    }
  } finally {
    for (const { employeeId, date } of suggestions) {
      const response = await request.delete('/assignments', { params: { employeeId, date, assignmentLayer: 'NORMAL' } });
      expect(['OK', 'NOT_FOUND']).toContain(await response.text());
    }
  }
});
