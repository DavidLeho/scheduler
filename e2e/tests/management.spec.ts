import { expect, test } from '../fixtures/test.js';

test('BR-002 creates an employee with a vacation allocation', async ({ management, testData }) => {
  const name = testData.employeeName();

  await management.open();
  await management.createEmployee(name, 32);

  const employee = management.employee(name);
  await expect(employee).toBeVisible();
  await expect(employee.locator('summary')).toContainText('32');
});

test('saves scheduling fields independently of calendar hours', async ({ management, testData }) => {
  const code = await testData.createShift(24, { standby: true });
  await management.open();
  const shift = management.shift(code);
  const planning = shift.locator('.shift-planning-fields');
  await shift.locator(':scope > summary').click();
  await planning.getByText('Tervezési adatok', { exact: true }).click();
  await planning.getByLabel('Kezdés').fill('08:00');
  await planning.getByLabel('Befejezés', { exact: true }).fill('08:00');
  await planning.getByLabel('A befejezés másnapra esik').selectOption('true');
  await planning.getByLabel('Elszámolt munkaóra').fill('0');
  await planning.getByLabel('Készenléti óra').fill('24');
  await shift.getByRole('button', { name: 'Mentés' }).click();
  await shift.locator(':scope > summary').click();
  await planning.getByText('Tervezési adatok', { exact: true }).click();

  await expect(planning.getByLabel('Elszámolt munkaóra')).toHaveValue(/^0(?:\.0)?$/);
  await expect(planning.getByLabel('Készenléti óra')).toHaveValue(/^24(?:\.0)?$/);
  await expect(planning.getByLabel('A befejezés másnapra esik')).toHaveValue('true');
  await expect(planning.getByLabel('Nappali létszámba számít')).toHaveValue('');
});
