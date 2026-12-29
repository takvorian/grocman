import { expect, type Locator } from '@playwright/test';
import type { App } from './app';

/** A table edited like a spreadsheet (W06), by what its rows and columns are called. */
export class EditableTable {
  readonly grid: Locator;

  constructor(private readonly app: App, title: string) {
    this.grid = app.page.getByRole('grid', { name: app.t(title), exact: true });
  }

  /** The cell of a row under the head of a column; a cell carries no name of its own. */
  async cell(row: string, column: string): Promise<Locator> {
    const heads = (await this.grid.getByRole('columnheader').allTextContents()).map((head) => head.trim());
    const index = heads.indexOf(this.app.t(column));
    expect(index, `column "${this.app.t(column)}" of ${heads.join(', ')}`).toBeGreaterThan(-1);
    return this.app.row(row, this.grid).getByRole('gridcell')
      .or(this.grid.getByRole('rowheader', { name: row, exact: true })).nth(index);
  }

  /** W06.2: opens the editor of a cell with F2, replaces what it holds and goes on with Enter. */
  async edit(row: string, column: string, text: string): Promise<void> {
    const cell = await this.cell(row, column);
    await cell.click();
    await cell.press('F2');
    const editor = cell.getByRole('textbox').or(cell.getByRole('combobox'));
    await editor.fill(text);
    await editor.press('Enter');
    await expect(cell).toHaveText(text);
  }
}
