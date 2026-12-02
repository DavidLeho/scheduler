import { randomUUID } from 'node:crypto';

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
  await preview.getByRole('combobox', { name: 'Csapat' }).selectOption('demo');
  await preview.getByRole('button', { name: 'Előnézet készítése' }).click();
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
  await page.getByRole('button', { name: 'Automatikus beosztás', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('combobox', { name: 'Csapat' }).selectOption('demo');
  const [previewResponse] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === '/schedule-planning/preview'),
    dialog.getByRole('button', { name: 'Előnézet készítése' }).click(),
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


test('BR-028/029 plans for the selected team, preserves manual entries and reports infeasible office staffing', async ({
  calendar, management, page, request, testData,
}) => {
  const teamName = `E2E Team ${randomUUID()}`;
  const worker = await testData.createEmployee();
  const outsider = await testData.createEmployee();
  const code = await testData.createShift(12);
  await management.open('shifts');
  const type = await management.shiftEditor(code);
  const shiftId = await management.recordId(management.shift(code), '/shift-types/update');
  await type.getByLabel('Kezdés').fill('08:00');
  await type.getByLabel('Befejezés', { exact: true }).fill('20:00');
  await type.getByLabel('Elszámolt munkaóra').fill('12');
  await type.getByRole('combobox', { name: 'Nappali létszámba számít' }).selectOption('true');
  await type.getByRole('button', { name: 'Mentés' }).click();

  await management.open('profiles');
  await page.getByLabel('Csapatnév').fill(teamName);
  await page.getByRole('button', { name: 'Csapat létrehozása' }).click();
  await page.getByRole('button', { name: 'Új profil' }).click();
  const profile = page.locator('#profile-editor-new');
  const team = profile.getByRole('combobox', { name: 'Csapat' });
  await team.selectOption({ label: teamName });
  const teamId = await team.inputValue();
  await profile.getByLabel('Profilnév').fill('Coverage');
  for (const label of ['Hétköznap nappal', 'Hétvégén nappal', 'Ünnepnap nappal']) {
    await profile.getByLabel(label).fill('1');
  }
  await profile.getByRole('button', { name: 'Mentés' }).click();
  await expect(page.getByText('A szabályprofil mentve.')).toBeVisible();

  const employeeUpdate = await request.post('/employees/update', {
    form: { id: worker.id, name: worker.name, vacationHours: '32', teamId, eligibleShiftIds: shiftId,
      year: '2034', month: '2' },
    maxRedirects: 0,
  });
  expect(employeeUpdate.status()).toBe(302);

  const firstDay = '2034-02-01';
  const manual = await request.post('/assignments', {
    data: { employeeId: Number(worker.id), date: firstDay, shiftTypeId: Number(shiftId), assignmentLayer: 'NORMAL' },
  });
  expect(await manual.text()).toBe('CREATED');
  const before = await assignments(request);
  await calendar.open(2034, 2);
  const dialog = page.getByRole('dialog');
  const open = async () => {
    await page.getByRole('button', { name: 'Automatikus beosztás', exact: true }).click();
    await expect(dialog).toContainText('2034. Február');
    await dialog.getByRole('combobox', { name: 'Csapat' }).selectOption({ label: teamName });
    await dialog.getByRole('combobox', { name: 'Szabályprofil' }).selectOption({ label: 'Coverage' });
  };
  const generate = dialog.getByRole('button', { name: 'Előnézet készítése' });
  const accept = dialog.getByRole('button', { name: 'Elfogadás' });
  await open();
  await generate.click();
  await expect(dialog.getByRole('status')).toHaveText('1 változatlan beosztás, 27 új javaslat.');
  await expect(dialog.getByRole('row')).toHaveCount(28);
  await expect(dialog.getByRole('cell', { name: outsider.name })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Elvetés' }).click();
  expect(await assignments(request)).toEqual(before);

  await open();
  await generate.click();
  await expect(accept).toBeEnabled();
  const intervening = await request.post('/assignments', {
    data: { employeeId: Number(worker.id), date: '2034-02-02', shiftTypeId: Number(shiftId), assignmentLayer: 'NORMAL' },
  });
  expect(await intervening.text()).toBe('CREATED');
  const afterEdit = await assignments(request);
  await accept.click();
  await expect(dialog.getByRole('status')).toContainText('Az előnézet már nem aktuális.');
  expect(await assignments(request)).toEqual(afterEdit);

  await generate.click();
  await expect(dialog.getByRole('status')).toHaveText('2 változatlan beosztás, 26 új javaslat.');
  await accept.click();
  await expect(dialog).toBeHidden();
  await expect(calendar.cell(worker.id, '2034-02-28', 'NORMAL')).toHaveAttribute('data-shift-code', code);
  const saved = await assignments(request);
  expect(saved).toHaveLength(before.length + 27);
  expect(saved).toEqual(expect.arrayContaining(afterEdit));

  await management.open('profiles');
  await page.getByRole('button', { name: /Coverage/ }).filter({ hasText: teamName }).click();
  const selectedProfile = page.locator('.manage-workspace-editor:visible');
  await selectedProfile.getByLabel('Irodai minimum hétköznap').fill('2');
  await selectedProfile.getByRole('button', { name: 'Mentés' }).click();
  await calendar.open(2034, 2);
  await open();
  await generate.click();
  await expect(dialog.getByRole('status')).toContainText('nincs megoldás');
  await expect(dialog.getByRole('status')).toContainText(
    '2034-02-01 – irodai létszám: legalább 2 fő szükséges, legfeljebb 1 fő áll rendelkezésre.',
  );
  await expect(accept).toBeDisabled();
  expect(await assignments(request)).toEqual(saved);

  await management.open('profiles');
  await page.getByRole('button', { name: /Coverage/ }).filter({ hasText: teamName }).click();
  await selectedProfile.getByLabel('Irodai minimum hétköznap').fill('');
  await selectedProfile.getByRole('spinbutton', { name: `Havi maximum – ${code}` }).fill('27');
  await selectedProfile.getByRole('button', { name: 'Mentés' }).click();
  await expect(page.getByText('A szabályprofil mentve.')).toBeVisible();
  await calendar.open(2034, 2);
  await open();
  await generate.click();
  await expect(dialog.getByRole('status')).toContainText('nincs megoldás');
  await expect(accept).toBeDisabled();
  expect(await assignments(request)).toEqual(saved);
  await expect(dialog.getByRole('status')).toContainText(
    `${worker.name} – ${code} műszak: 28 rögzített, a havi maximum 27.`,
  );

  await management.open('profiles');
  await page.getByRole('button', { name: /Coverage/ }).filter({ hasText: teamName }).click();
  await selectedProfile.getByRole('spinbutton', { name: `Havi maximum – ${code}` }).fill('');
  await selectedProfile.getByRole('combobox', { name: 'Pihenő elszámolási módja' }).selectOption('DAYS');
  await selectedProfile.getByLabel('Havi pihenőnapok minimuma').fill('1');
  await selectedProfile.getByRole('button', { name: 'Mentés' }).click();
  await expect(page.getByText('A szabályprofil mentve.')).toBeVisible();
  await calendar.open(2034, 2);
  await open();
  await generate.click();
  await expect(dialog.getByRole('status')).toContainText('nincs megoldás');
  await expect(accept).toBeDisabled();
  expect(await assignments(request)).toEqual(saved);
  await expect(dialog.getByRole('status')).toContainText('Érintett kötelező szabályok: havi pihenőnapminimum.');
});
