import { expect, test } from '../fixtures/test.js';

test('BR-034 shows the monthly office share using credited work only', async ({
  calendar, management, page, request, testData,
}) => {
  const worker = await testData.createEmployee();
  const office = await testData.createShift(12);
  const remote = await testData.createShift(12);
  const standby = await testData.createShift(8, { standby: true });
  const unconfigured = await testData.createShift(8);
  for (const [code, creditedWorkHours, home] of [[office, '8', false], [remote, '4', true]] as const) {
    await management.open('shifts');
    const id = await management.recordId(management.shift(code), '/shift-types/update');
    const response = await request.post('/shift-types/update', {
      maxRedirects: 0,
      form: { id, code, hours: '12', year: '2034', month: '4', planningFieldsSubmitted: 'true',
        creditedWorkHours, ...(home ? { homeOffice: 'on' } : {}) },
    });
    expect(response.status()).toBe(302);
  }

  await calendar.open(2034, 3);
  await calendar.assign(calendar.cell(worker.id, '2034-03-31', 'NORMAL'), office);
  await calendar.open(2034, 4);
  const summary = page.locator(`[data-row-employee-id="${worker.id}"] .row-office-hours`);
  await expect(summary).toHaveText('–');
  await calendar.assign(calendar.cell(worker.id, '2034-04-04', 'NORMAL'), office);
  await expect(summary).toHaveText('8 ó / 100%');
  await calendar.assign(calendar.cell(worker.id, '2034-04-05', 'NORMAL'), remote);
  await calendar.assign(calendar.cell(worker.id, '2034-04-06', 'NORMAL'), 'SZ');
  await calendar.assign(calendar.cell(worker.id, '2034-04-07', 'STANDBY'), standby);
  await expect(summary).toHaveText('8 ó / 67%');
  const unknownCell = calendar.cell(worker.id, '2034-04-08', 'NORMAL');
  await calendar.assign(unknownCell, unconfigured);
  await expect(summary).toHaveText('–');
  await calendar.clear(unknownCell);
  await expect(summary).toHaveText('8 ó / 67%');

  await page.getByRole('button', { name: 'Iroda oszlop elrejtése' }).click();
  await expect(summary).toBeHidden();
  await page.getByRole('button', { name: 'Iroda', exact: true }).click();
  await expect(summary).toBeVisible();
  await calendar.open(2034, 4);
  await expect(summary).toHaveText('8 ó / 67%');
});
