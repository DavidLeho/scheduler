import type { Locator, Page } from '@playwright/test';

export class ManagementPage {
  constructor(private readonly page: Page) {}

  async open(section = 'employees'): Promise<void> {
    await this.page.goto(`/manage?year=2026&month=11&section=${section}`);
  }

  employee(name: string): Locator {
    return this.page.locator('details.employee-details-card').filter({
      has: this.page.locator('summary').getByText(name, { exact: true }),
    });
  }

  shift(code: string): Locator {
    return this.page.locator('button[data-shift-id]').filter({
      has: this.page.getByText(code, { exact: true }),
    });
  }

  async shiftEditor(code: string): Promise<Locator> {
    const item = this.shift(code);
    await item.click();
    return this.page.locator(`#${await item.getAttribute('aria-controls')}`);
  }

  async createEmployee(name: string, vacationHours: number): Promise<void> {
    const form = this.page.locator('form[action="/employees"]');
    await form.getByRole('textbox', { name: 'Név:' }).fill(name);
    await form.getByRole('spinbutton', { name: 'Szabadság órában:' }).fill(String(vacationHours));
    await form.getByRole('button', { name: 'Dolgozó hozzáadása' }).click();
  }

  async recordId(card: Locator, editPath: string): Promise<string> {
    if (editPath === '/shift-types/update') {
      const id = await card.getAttribute('data-shift-id');
      if (!id) throw new Error('Shift has no record ID');
      return id;
    }
    return card.locator(`form[action="${editPath}"] input[name="id"]`).inputValue();
  }
}
