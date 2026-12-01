import { expect, test } from '../fixtures/test.js';

test('edits a skill in its list row and can cancel the edit', async ({ management, page, request }) => {
  const name = `E2E-${Date.now()}`;
  await management.open('skills');
  const form = page.locator('form[action="/skills"]');
  try {
    await form.getByLabel('Név').fill(name);
    await form.getByLabel('Leírás').fill('Első leírás');
    await form.getByRole('button', { name: 'Mentés' }).click();
    const row = page.getByRole('listitem').filter({ hasText: name });
    const description = row.getByRole('textbox');
    await expect(description).toHaveValue('Első leírás');
    await description.fill('Eldobandó változtatás');
    await row.getByRole('button', { name: 'Mégse' }).click();
    await expect(description).toHaveValue('Első leírás');
    await description.fill('Frissített leírás');
    await row.getByRole('button', { name: 'Mentés' }).click();
    await expect(description).toHaveValue('Frissített leírás');
  } finally {
    await request.post('/skills/delete', { form: { year: '2026', month: '11', skillName: name } });
  }
});

test('BR-002 creates an employee with a vacation allocation', async ({ management, testData }) => {
  const name = testData.employeeName();

  await management.open();
  await management.createEmployee(name, 32);

  const employee = management.employee(name);
  await expect(employee).toBeVisible();
  await expect(employee).toContainText('32');
});

test('saves scheduling fields independently of calendar hours', async ({ management, testData }) => {
  const code = await testData.createShift(24, { standby: true });
  await management.open('shifts');
  const planning = await management.shiftEditor(code);
  await planning.getByLabel('Kezdés').fill('08:00');
  await planning.getByLabel('Befejezés', { exact: true }).fill('08:00');
  await planning.getByLabel('A befejezés másnapra esik').selectOption('true');
  await planning.getByLabel('Elszámolt munkaóra').fill('0');
  await planning.getByLabel('Készenléti óra').fill('24');
  await planning.getByRole('button', { name: 'Mentés' }).click();
  await management.shiftEditor(code);

  await expect(planning.getByLabel('Elszámolt munkaóra')).toHaveValue(/^0(?:\.0)?$/);
  await expect(planning.getByLabel('Készenléti óra')).toHaveValue(/^24(?:\.0)?$/);
  await expect(planning.getByLabel('A befejezés másnapra esik')).toHaveValue('true');
  await expect(planning.getByLabel('Nappali létszámba számít')).toHaveValue('');
});

test('creates a shift from the narrow layout and discards an unsaved edit', async ({ management, page, testData }) => {
  const code = testData.shiftCode();
  await page.setViewportSize({ width: 390, height: 800 });
  await management.open();
  await page.getByRole('link', { name: 'Műszaktípusok' }).click();
  await expect(page.getByRole('link', { name: 'Műszaktípusok' })).toHaveAttribute('aria-current', 'page');
  await page.getByRole('button', { name: 'Új műszaktípus' }).click();
  const editor = page.locator('#shift-editor-new');
  await editor.getByLabel('Kód').fill(code);
  await editor.getByLabel('Leírás').fill('Nappali próba');
  await editor.getByRole('button', { name: 'Műszak hozzáadása' }).click();
  await expect(management.shift(code)).toContainText('Időpont: nincs megadva');

  const saved = await management.shiftEditor(code);
  await saved.getByLabel('Leírás').fill('Eldobandó változtatás');
  await saved.getByRole('button', { name: 'Mégse' }).click();
  await expect(saved).toBeHidden();
  await expect(management.shift(code)).toBeFocused();
  await management.shiftEditor(code);
  await expect(saved.getByLabel('Leírás')).toHaveValue('Nappali próba');
});
