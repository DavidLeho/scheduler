import { expect, test } from '../fixtures/test.js';

test('records independent permissions and retains the revoked agreement', async ({ management, page, testData }) => {
  const worker = await testData.createEmployee();
  await management.open();

  const openAgreements = async () => {
    const row = management.employee(worker.name);
    await row.click();
    const editor = page.locator(`#${await row.getAttribute('aria-controls')}`);
    await editor.getByText('Írásbeli megállapodások', { exact: true }).click();
    return editor;
  };
  const editor = await openAgreements();
  await editor.getByLabel('Dokumentumazonosító').fill('SYNTHETIC-AGREEMENT-1');
  await editor.getByLabel('Hatály kezdete').fill('2036-01-01');
  await editor.getByLabel('Hatály utolsó napja').fill('2036-03-31');
  await editor.getByRole('button', { name: 'Megállapodás rögzítése', exact: true }).click();
  await expect(page.getByText('Ellenőrizd a dokumentumazonosítót, a dátumokat és a jogosultságokat.')).toBeVisible();

  await openAgreements();
  await editor.getByLabel('Dokumentumazonosító').fill('SYNTHETIC-AGREEMENT-1');
  await editor.getByLabel('Hatály kezdete').fill('2036-01-01');
  await editor.getByLabel('Hatály utolsó napja').fill('2036-03-31');
  await editor.getByLabel('24 órás normál műszak engedélyezése').check();
  await editor.getByRole('button', { name: 'Megállapodás rögzítése', exact: true }).click();
  await expect(page.getByText('A megállapodás rögzítve.')).toBeVisible();

  await openAgreements();
  const agreement = editor.getByRole('listitem').filter({ hasText: 'SYNTHETIC-AGREEMENT-1' });
  await expect(agreement).toContainText('24 órás normál műszak');
  await expect(agreement.getByText('Emelt heti órakeret', { exact: false })).toHaveCount(0);
  await agreement.getByLabel('Visszavonás napja').fill('2036-02-01');
  await agreement.getByRole('button', { name: 'Visszavonás rögzítése' }).click();
  await expect(page.getByText('A megállapodás visszavonása rögzítve.')).toBeVisible();
  await openAgreements();
  await expect(agreement).toContainText('Visszavonás hatálya: 2036-02-01');
  await expect(agreement.getByRole('button', { name: 'Visszavonás rögzítése' })).toHaveCount(0);
});
