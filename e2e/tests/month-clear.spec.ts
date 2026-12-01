import { expect, test } from '../fixtures/test.js';

test('BR-027 asks for confirmation and clears only the displayed month', async ({ calendar, page, request, testData }) => {
  const first = await testData.createEmployee();
  const second = await testData.createEmployee();
  const normal = await testData.createShift(8);
  const standby = await testData.createShift(6, { standby: true });
  const employeeIds = [Number(first.id), Number(second.id)];
  async function storedAssignments() {
    const response = await request.get('/assignments');
    expect(response.ok()).toBe(true);
    const rows = await response.json() as { employeeId: number; date: string; shiftCode: string }[];
    return rows.filter(row => employeeIds.includes(row.employeeId));
  }

  const nextMonth = calendar.cell(second.id, '2036-03-01', 'NORMAL');
  const normalCell = calendar.cell(first.id, '2036-02-01', 'NORMAL');
  const standbyCell = calendar.cell(first.id, '2036-02-01', 'STANDBY');
  const vacationCell = calendar.cell(second.id, '2036-02-29', 'NORMAL');

  await calendar.open(2036, 3);
  expect(await (await calendar.assign(nextMonth, normal)).text()).toBe('CREATED');
  await calendar.open(2036, 2);
  expect(await (await calendar.assign(normalCell, normal)).text()).toBe('CREATED');
  expect(await (await calendar.assign(standbyCell, standby)).text()).toBe('CREATED');
  expect(await (await calendar.assign(vacationCell, 'SZ')).text()).toBe('CREATED');

  const clearMonth = page.getByRole('button', { name: 'Havi beosztás törlése' });
  const [prompt] = await Promise.all([
    page.waitForEvent('dialog').then(async dialog => {
      const message = dialog.message();
      await dialog.dismiss();
      return message;
    }),
    clearMonth.click(),
  ]);
  expect(prompt).toMatch(/2036\. február/i);
  expect(prompt).toContain('SZ és a -');
  await expect(normalCell).toHaveAttribute('data-shift-code', normal);
  await expect(standbyCell).toHaveAttribute('data-shift-code', standby);
  await expect(vacationCell).toHaveAttribute('data-shift-code', 'SZ');
  expect(await storedAssignments()).toHaveLength(4);

  const [response] = await Promise.all([
    page.waitForResponse(result => new URL(result.url()).pathname === '/assignments/month'
      && result.request().method() === 'DELETE'),
    page.waitForEvent('dialog').then(dialog => dialog.accept()),
    clearMonth.click(),
  ]);
  expect(response.ok()).toBe(true);
  await expect(calendar.monthPicker).toHaveText(/2036 február/i);

  expect(await storedAssignments()).toEqual([expect.objectContaining({ date: '2036-03-01', shiftCode: normal })]);
  await expect(normalCell).not.toHaveAttribute('data-shift-code', /.+/);
  await expect(standbyCell).not.toHaveAttribute('data-shift-code', /.+/);
  await expect(vacationCell).not.toHaveAttribute('data-shift-code', /.+/);
});
