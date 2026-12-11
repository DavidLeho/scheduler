import { randomUUID } from 'node:crypto';
import type { Locator, Page } from '@playwright/test';

import { expect, test } from '../fixtures/test.js';

test('saves and edits the rules of a team profile', async ({ management, page, testData }) => {
  const teamName = `E2E Team ${randomUUID()}`;
  const profileName = 'Day coverage';
  const employee = await testData.createEmployee();
  const shift = await testData.createShift(12, { standby: true });
  const cappedShift = await testData.createShift(8);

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
  await newProfile.getByRole('group', { name: 'Műszakok közötti pihenő' })
    .getByLabel('Minimum órában').fill('11.5');
  await newProfile.getByLabel('Két egymást követő pihenő minimuma órában').fill('22');
  await newProfile.getByLabel('Műszak maximális névleges hossza órában').fill('12');
  await newProfile.getByLabel('Irodai cél százalékban').fill('60');
  await newProfile.getByLabel('Megengedett eltérés lefelé százalékpontban').fill('5');
  await newProfile.getByLabel('Munkaórák súlya', { exact: true }).fill('2');
  await newProfile.getByLabel('Műszakdarabszám súlya', { exact: true }).fill('3');
  await newProfile.getByLabel('Vizsgált hónapok száma').fill('6');
  await newProfile.getByLabel('Hétvégi munkaórák súlya').fill('2');
  await newProfile.getByLabel('Hétvégi műszakdarabszám súlya').fill('3');
  await newProfile.getByLabel('Elszámolási időszak kezdőhónapja').fill('2026-01');
  await newProfile.getByLabel('Heti átlagolási időszak hónapokban').fill('3');
  await newProfile.getByLabel('Átlagos heti munkaidő maximuma órában').fill('48');
  await newProfile.getByLabel('Emelt átlagos heti órakeret').fill('72');
  await newProfile.getByLabel('Heti egybefüggő pihenő minimuma órában').fill('40');
  await newProfile.getByLabel('Heti pihenő átlagos minimuma órában').fill('48');
  await newProfile.getByLabel('Készenlét megszakítja a heti pihenőt').check();
  await newProfile.getByRole('spinbutton', { name: `Havi maximum – ${cappedShift}` }).fill('0');
  await newProfile.getByLabel('Készenléti órák súlya').fill('4');
  const skill = newProfile.getByRole('group', { name: 'A', exact: true });
  await skill.getByLabel('Napi minimum', { exact: true }).fill('2');
  await skill.getByLabel('Nappali minimum', { exact: true }).fill('1');
  await skill.getByLabel('Éjszakai minimum', { exact: true }).fill('3');
  await newProfile.getByRole('combobox', { name: 'Pihenő elszámolási módja' }).selectOption('DAYS');
  await newProfile.getByLabel('Heti pihenőnapok minimuma').fill('2');
  await newProfile.getByLabel('Havi pihenőnapok minimuma').fill('3');
  await newProfile.getByLabel('Szabadság beszámít pihenőnapnak').check();
  const rest = newProfile.getByRole('group', { name: 'Pihenőnapok kijelölt műszakok után' });
  await rest.getByRole('combobox', { name: 'Mód' }).selectOption('PREFERRED');
  await rest.getByLabel('Pihenőnapok száma').fill('2');
  await rest.getByLabel('Preferencia súlya').fill('5');
  await rest.getByLabel(shift, { exact: true }).check();
  await saveAndReload(page, newProfile);

  const profile = page.getByRole('button', { name: new RegExp(profileName) });
  await profile.click();
  const editor = page.locator(`#${await profile.getAttribute('aria-controls')}`);
  await expect(editor.getByRole('group', { name: 'Műszakok közötti pihenő' })
    .getByLabel('Minimum órában')).toHaveValue('11.5');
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
  await expect(editor.getByLabel('Irodai cél százalékban')).toHaveValue('60');
  await expect(editor.getByLabel('Megengedett eltérés lefelé százalékpontban')).toHaveValue('5');
  await expect(editor.getByLabel('Munkaórák súlya', { exact: true })).toHaveValue('2');
  await expect(editor.getByLabel('Műszakdarabszám súlya', { exact: true })).toHaveValue('3');
  await expect(editor.getByLabel('Vizsgált hónapok száma')).toHaveValue('6');
  await expect(editor.getByLabel('Hétvégi munkaórák súlya')).toHaveValue('2');
  await expect(editor.getByLabel('Hétvégi műszakdarabszám súlya')).toHaveValue('3');
  await expect(editor.getByLabel('Elszámolási időszak kezdőhónapja')).toHaveValue('2026-01');
  await expect(editor.getByLabel('Heti átlagolási időszak hónapokban')).toHaveValue('3');
  await expect(editor.getByLabel('Átlagos heti munkaidő maximuma órában')).toHaveValue('48');
  await expect(editor.getByLabel('Emelt átlagos heti órakeret')).toHaveValue('72');
  await expect(editor.getByLabel('Heti egybefüggő pihenő minimuma órában')).toHaveValue('40');
  await expect(editor.getByLabel('Heti pihenő átlagos minimuma órában')).toHaveValue('48');
  await expect(editor.getByLabel('Készenlét megszakítja a heti pihenőt')).toBeChecked();
  const monthlyCap = editor.getByRole('spinbutton', { name: `Havi maximum – ${cappedShift}` });
  await expect(monthlyCap).toHaveValue('0');
  await monthlyCap.fill('');
  const standbyWeight = editor.getByLabel('Készenléti órák súlya');
  await expect(standbyWeight).toHaveValue('4');
  await standbyWeight.fill('');
  const savedSkill = editor.getByRole('group', { name: 'A', exact: true });
  await expect(savedSkill.getByLabel('Napi minimum', { exact: true })).toHaveValue('2');
  await expect(savedSkill.getByLabel('Nappali minimum', { exact: true })).toHaveValue('1');
  await expect(savedSkill.getByLabel('Éjszakai minimum', { exact: true })).toHaveValue('3');
  await savedSkill.getByLabel('Napi minimum', { exact: true }).fill('');
  await expect(editor.getByRole('combobox', { name: 'Pihenő elszámolási módja' })).toHaveValue('DAYS');
  await expect(editor.getByLabel('Heti pihenőnapok minimuma')).toHaveValue('2');
  await expect(editor.getByLabel('Havi pihenőnapok minimuma')).toHaveValue('3');
  await expect(editor.getByLabel('Szabadság beszámít pihenőnapnak')).toBeChecked();
  const savedRest = editor.getByRole('group', { name: 'Pihenőnapok kijelölt műszakok után' });
  await expect(savedRest.getByRole('combobox', { name: 'Mód' })).toHaveValue('PREFERRED');
  await expect(savedRest.getByLabel(shift, { exact: true })).toBeChecked();
  await expect(savedRest.getByLabel('Preferencia súlya')).toHaveValue('5');
  await editor.getByLabel('Hétköznap nappal').fill('3');
  await editor.getByLabel('Irodai minimum hétvégén').fill('');
  await saveAndReload(page, editor);
  await profile.click();
  await expect(editor.getByLabel('Hétköznap nappal')).toHaveValue('3');
  await expect(editor.getByLabel('Irodai minimum hétvégén')).toHaveValue('');
  await expect(monthlyCap).toHaveValue('');
  await expect(standbyWeight).toHaveValue('');
  await expect(savedSkill.getByLabel('Napi minimum', { exact: true })).toHaveValue('');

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

test('persists rule switches and restores disabled draft values and selections', async ({ management, page, testData }) => {
  const shift = await testData.createShift(12, { standby: true });
  await management.open('profiles');
  const draft = await newProfile(page, 'Switch persistence');
  await expect(draft.getByRole('checkbox', { name: 'Szabály alkalmazása' })).toHaveCount(20);
  const basic = draft.getByRole('group', { name: 'Alapadatok', exact: true });
  await expect(basic.getByRole('checkbox', { name: 'Szabály alkalmazása' })).toHaveCount(0);

  const group = draft.getByRole('group', { name: 'Készenléti minimum hétköznap', exact: true });
  const applies = group.getByRole('checkbox', { name: 'Szabály alkalmazása' });
  const day = group.getByRole('spinbutton', { name: 'Nappal' });
  const type = group.getByRole('checkbox', { name: shift });
  await day.fill('1001');
  await type.check();
  await applies.uncheck();
  await expect(day).toBeDisabled();
  await expect(type).toBeDisabled();
  await expect(day.locator('..')).toHaveCSS('opacity', '0.55');
  await applies.check();
  await expect(day).toBeEnabled();
  await expect(day).toHaveValue('1001');
  await expect(type).toBeChecked();
  await applies.uncheck();
  await saveAndReload(page, draft);

  const editor = await openProfile(page, 'Switch persistence');
  const saved = editor.getByRole('group', { name: 'Készenléti minimum hétköznap', exact: true });
  const savedApplies = saved.getByRole('checkbox', { name: 'Szabály alkalmazása' });
  await expect(savedApplies).not.toBeChecked();
  await expect(saved.getByRole('spinbutton', { name: 'Nappal' })).toHaveValue('1001');
  await expect(saved.getByRole('checkbox', { name: shift })).toBeChecked();
  await savedApplies.check();
  await saved.getByRole('spinbutton', { name: 'Nappal' }).fill('2');
  await saveAndReload(page, editor);
  const reopened = await openProfile(page, 'Switch persistence');
  const reenabled = reopened.getByRole('group', { name: 'Készenléti minimum hétköznap', exact: true });
  await expect(reenabled.getByRole('checkbox', { name: 'Szabály alkalmazása' })).toBeChecked();
  await expect(reenabled.getByRole('spinbutton', { name: 'Nappal' })).toHaveValue('2');
});

test('shows simultaneous field errors in the new profile and retains the complete draft', async ({ calendar, management, page, testData }) => {
  const shift = await testData.createShift(12, { standby: true });
  await calendar.open(2026, 11);
  await calendar.themeToggle.click();
  await page.setViewportSize({ width: 540, height: 900 });
  await management.open('profiles');
  const draft = await newProfile(page, 'Multiple profile errors');
  const standby = draft.getByRole('group', { name: 'Készenléti minimum hétköznap', exact: true });
  await standby.getByRole('checkbox', { name: shift }).check();
  await standby.getByRole('checkbox', { name: 'Szabály alkalmazása' }).uncheck();
  const holidayStandby = draft.getByRole('group', { name: 'Készenléti minimum ünnepnapon', exact: true });
  await holidayStandby.getByRole('spinbutton', { name: 'Nappal' }).fill('2');
  const target = draft.getByLabel('Irodai cél százalékban');
  const tolerance = draft.getByLabel('Megengedett eltérés lefelé százalékpontban');
  const skill = draft.getByRole('group', { name: 'A', exact: true })
    .getByRole('spinbutton', { name: 'Napi minimum', exact: true });
  await skill.fill('1001');
  await target.fill('50');
  await tolerance.fill('60');
  await draft.getByRole('button', { name: 'Mentés' }).click();

  const summary = draft.getByRole('region', { name: 'A szabályprofil nem menthető' });
  await expect(summary).toBeVisible();
  await expect(summary).toHaveCSS('background-color', 'rgb(48, 30, 51)');
  await expect(summary.getByRole('status')).toHaveText('3 konfigurációs hiba található.');
  await expect(summary.getByRole('listitem').filter({ hasText: 'Havi irodai arány' })).toContainText('60');
  await expect(summary.getByRole('listitem').filter({ hasText: 'Készenléti minimum ünnepnapon' })).toContainText('2');
  const skillError = summary.getByRole('listitem').filter({ hasText: 'Készséglefedettség' });
  await expect(skillError.getByRole('button', { name: 'A – Napi készségminimum' })).toBeVisible();
  await expect(skillError).toContainText('1001');
  await expect(target).toHaveAttribute('aria-invalid', 'true');
  await expect(holidayStandby).toHaveAttribute('data-profile-invalid', '');
  await expect(holidayStandby).toHaveCSS('border-top-color', 'rgb(255, 177, 203)');
  await summary.getByRole('button', { name: 'Irodai cél százalékban' }).click();
  await expect(target).toBeFocused();
  await expect(tolerance).toHaveValue('60');
  await expect(skill).toHaveValue('1001');
  await expect(draft.getByLabel('Profilnév')).toHaveValue('Multiple profile errors');
  await expect(draft.getByRole('combobox', { name: 'Csapat', exact: true })).not.toHaveValue('');
  await expect(standby.getByRole('checkbox', { name: shift })).toBeChecked();
  await expect(standby.getByRole('checkbox', { name: 'Szabály alkalmazása' })).not.toBeChecked();
  await expect(page.getByRole('button', { name: 'Multiple profile errors' })).toHaveCount(0);

  await tolerance.fill('10');
  await skill.fill('1');
  await holidayStandby.getByRole('checkbox', { name: shift }).check();
  await saveAndReload(page, draft);
  await expect(page.getByRole('button', { name: 'Multiple profile errors' })).toBeVisible();
});

test('keeps an existing profile open with unsaved edits after validation and network failures', async ({ management, page }) => {
  await management.open('profiles');
  const draft = await newProfile(page, 'Original profile');
  await saveAndReload(page, draft);
  const editor = await openProfile(page, 'Original profile');

  const profileName = editor.getByLabel('Profilnév');
  const weekday = editor.getByLabel('Hétköznap nappal');
  const group = editor.getByRole('group', { name: 'Havi munkaidőkeret', exact: true });
  const applies = group.getByRole('checkbox', { name: 'Szabály alkalmazása' });
  await profileName.fill('Unsaved profile name');
  await weekday.fill('1001');
  await group.getByLabel('Munkanapra jutó célóra').fill('8');
  await applies.uncheck();
  await editor.getByRole('button', { name: 'Mentés' }).click();

  const summary = editor.getByRole('region', { name: 'A szabályprofil nem menthető' });
  await expect(summary.getByRole('status')).toHaveText('1 konfigurációs hiba található.');
  await expect(summary).toHaveCSS('background-color', 'rgb(40, 30, 32)');
  await expect(weekday).toHaveValue('1001');
  await expect(profileName).toHaveValue('Unsaved profile name');
  await expect(applies).not.toBeChecked();
  await expect(group.getByLabel('Munkanapra jutó célóra')).toHaveValue('8');

  await page.route('**/planning-profiles', route => route.abort(), { times: 1 });
  await weekday.fill('1');
  await editor.getByRole('button', { name: 'Mentés' }).click();
  await expect(summary.getByRole('status')).toContainText('A mentés eredménye nem ellenőrizhető');
  await expect(profileName).toHaveValue('Unsaved profile name');
  await expect(weekday).toHaveValue('1');
  await expect(applies).not.toBeChecked();

  await page.route('**/planning-profiles', route => route.fulfill({ status: 503, json: {} }), { times: 1 });
  await editor.getByRole('button', { name: 'Mentés' }).click();
  await expect(summary.getByRole('status')).toHaveText('A szerver nem tudta menteni a profilt.');
  await expect(profileName).toHaveValue('Unsaved profile name');
  await expect(applies).not.toBeChecked();

  await page.reload();
  const saved = await openProfile(page, 'Original profile');
  await expect(saved.getByLabel('Hétköznap nappal')).toHaveValue('');
  await expect(saved.getByRole('group', { name: 'Havi munkaidőkeret', exact: true })
    .getByRole('checkbox', { name: 'Szabály alkalmazása' })).toBeChecked();
});

async function newProfile(page: Page, name: string): Promise<Locator> {
  const teamName = `E2E Team ${randomUUID()}`;
  await page.getByLabel('Csapatnév').fill(teamName);
  await page.getByRole('button', { name: 'Csapat létrehozása' }).click();
  await page.getByRole('button', { name: 'Új profil' }).click();
  const editor = page.locator('#profile-editor-new');
  await editor.getByRole('combobox', { name: 'Csapat', exact: true }).selectOption({ label: teamName });
  await editor.getByLabel('Profilnév').fill(name);
  return editor;
}

async function openProfile(page: Page, name: string): Promise<Locator> {
  const button = page.getByRole('button', { name: new RegExp(name) });
  await button.click();
  return page.locator(`#${await button.getAttribute('aria-controls')}`);
}

async function saveAndReload(page: Page, editor: Locator): Promise<void> {
  await Promise.all([
    page.waitForEvent('framenavigated', frame => frame === page.mainFrame()),
    editor.getByRole('button', { name: 'Mentés' }).click(),
  ]);
}
