import { randomUUID } from 'node:crypto';

import { expect, test } from '../fixtures/test.js';

test('saves and edits the rules of a team profile', async ({ management, page, testData }) => {
  const teamName = `E2E Team ${randomUUID()}`;
  const profileName = 'Day coverage';
  const employee = await testData.createEmployee();
  const shift = await testData.createShift(12, { standby: true });

  await management.open('profiles');
  await page.getByLabel('Csapatnév').fill(teamName);
  await page.getByRole('button', { name: 'Csapat létrehozása' }).click();
  await page.getByRole('button', { name: 'Új profil' }).click();

  const newProfile = page.locator('#profile-editor-new');
  await newProfile.getByRole('combobox', { name: 'Csapat', exact: true }).selectOption({ label: teamName });
  await newProfile.getByLabel('Profilnév').fill(profileName);
  await newProfile.getByLabel('Hétköznap nappal').fill('2');
  await newProfile.getByLabel('Irodai minimum hétköznap').fill('2');
  await newProfile.getByLabel('Irodai minimum hétvégén').fill('1');
  await newProfile.getByLabel('Irodai minimum ünnepnapon').fill('0');
  await newProfile.getByRole('group', { name: 'Havi készenléti órakorlát' }).getByLabel('Maximum órában').fill('48');
  const hours = newProfile.getByRole('group', { name: 'Havi munkaidőkeret' });
  await hours.getByLabel('Munkanapra jutó célóra').fill('8');
  await hours.getByLabel('Megengedett hiány órában').fill('32');
  await hours.getByLabel('Megengedett többlet órában').fill('24');
  const standby = newProfile.getByRole('group', { name: 'Készenléti minimum hétköznap' });
  await standby.getByLabel('Nappal').fill('1');
  await standby.getByLabel(shift, { exact: true }).check();
  await newProfile.getByLabel('Két egymást követő pihenő minimuma órában').fill('22');
  await newProfile.getByLabel('Műszak maximális névleges hossza órában').fill('12');
  const rest = newProfile.getByRole('group', { name: 'Pihenőnapok kijelölt műszakok után' });
  await rest.getByRole('combobox', { name: 'Mód' }).selectOption('PREFERRED');
  await rest.getByLabel('Pihenőnapok száma').fill('2');
  await rest.getByLabel('Preferencia súlya').fill('5');
  await rest.getByLabel(shift, { exact: true }).check();
  await newProfile.getByRole('button', { name: 'Mentés' }).click();

  const profile = page.getByRole('button', { name: new RegExp(profileName) });
  await profile.click();
  const editor = page.locator(`#${await profile.getAttribute('aria-controls')}`);
  await expect(editor.getByLabel('Irodai minimum hétköznap')).toHaveValue('2');
  await expect(editor.getByLabel('Irodai minimum hétvégén')).toHaveValue('1');
  await expect(editor.getByLabel('Irodai minimum ünnepnapon')).toHaveValue('0');
  await expect(editor.getByRole('group', { name: 'Havi készenléti órakorlát' }).getByLabel('Maximum órában')).toHaveValue('48');
  const savedHours = editor.getByRole('group', { name: 'Havi munkaidőkeret' });
  await expect(savedHours.getByLabel('Munkanapra jutó célóra')).toHaveValue('8');
  await expect(savedHours.getByLabel('Megengedett hiány órában')).toHaveValue('32');
  await expect(savedHours.getByLabel('Megengedett többlet órában')).toHaveValue('24');
  const savedStandby = editor.getByRole('group', { name: 'Készenléti minimum hétköznap' });
  await expect(savedStandby.getByLabel('Nappal')).toHaveValue('1');
  await expect(savedStandby.getByLabel(shift, { exact: true })).toBeChecked();
  await expect(editor.getByLabel('Két egymást követő pihenő minimuma órában')).toHaveValue('22');
  await expect(editor.getByLabel('Műszak maximális névleges hossza órában')).toHaveValue('12');
  const savedRest = editor.getByRole('group', { name: 'Pihenőnapok kijelölt műszakok után' });
  await expect(savedRest.getByRole('combobox', { name: 'Mód' })).toHaveValue('PREFERRED');
  await expect(savedRest.getByLabel(shift, { exact: true })).toBeChecked();
  await expect(savedRest.getByLabel('Preferencia súlya')).toHaveValue('5');
  await editor.getByLabel('Hétköznap nappal').fill('3');
  await editor.getByLabel('Irodai minimum hétvégén').fill('');
  await editor.getByRole('button', { name: 'Mentés' }).click();
  await profile.click();
  await expect(editor.getByLabel('Hétköznap nappal')).toHaveValue('3');
  await expect(editor.getByLabel('Irodai minimum hétvégén')).toHaveValue('');

  await management.open();
  const employeeButton = management.employee(employee.name);
  await employeeButton.click();
  const employeeEditor = page.locator(`#${await employeeButton.getAttribute('aria-controls')}`);
  await employeeEditor.getByRole('combobox', { name: 'Csapat', exact: true }).selectOption({ label: teamName });
  await employeeEditor.getByLabel(shift, { exact: true }).check();
  await employeeEditor.getByRole('button', { name: 'Mentés' }).click();
  await employeeButton.click();
  await expect(employeeEditor.getByRole('combobox', { name: 'Csapat', exact: true }).locator('option:checked')).toHaveText(teamName);
  await expect(employeeEditor.getByLabel(shift, { exact: true })).toBeChecked();
});
