import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { EditableTable } from './editableTable';
import { dateIn } from './formats';
import { onlyInOrder } from './patterns';
import type { ShownEntry, StockPage } from './stockPage';
import type { Language } from './texts';

/** The columns a test edits or reads, as their texts are called (`web.stockEntries.<column>`). */
export type EntryColumn = 'dueDate' | 'location' | 'containerType' | 'tareWeight' | 'note';
/** What an entry is booked as (`web.stockEntries.save.kind.<kind>`). */
export type SaveKind = 'transfer' | 'correction' | 'none';

/** The table of stock entries (W06.6). */
export class EntryTable {
  private readonly table: EditableTable;

  constructor(private readonly app: App, private readonly language: Language, private readonly stockPage: StockPage) {
    this.table = new EditableTable(app, 'web.stockEntries.title');
  }

  /** From the stock page, whose filter for the location comes along. */
  async open(): Promise<void> {
    await this.app.button('web.stockEntries.open').click();
    await expect(this.app.heading(this.app.t('web.stockEntries.title'))).toBeVisible();
  }

  /** These entries and no other are in the table, each told apart by the short line under its name (D78). */
  async expectEntries(entries: readonly ShownEntry[]): Promise<void> {
    for (const entry of entries) {
      await expect(this.app.row(this.nameOf(entry), this.table.grid)).toBeVisible();
    }
    await expect(this.table.grid.getByRole('rowheader')).toHaveCount(entries.length);
  }

  cell(entry: ShownEntry, column: EntryColumn): Promise<Locator> {
    return this.table.cell(this.nameOf(entry), `web.stockEntries.${column}`);
  }

  async edit(entry: ShownEntry, column: EntryColumn, text: string): Promise<void> {
    await this.table.edit(this.nameOf(entry), `web.stockEntries.${column}`, text);
  }

  /** How many cells of how many entries are changed and not saved. */
  async expectChanges(cells: number, entries: number): Promise<void> {
    await expect(this.app.page.getByText(this.app.t('web.stockEntries.count', [cells, entries]), { exact: true }))
      .toBeVisible();
  }

  /** The view that shows what a save books, before it does. */
  async review(): Promise<SaveView> {
    await this.app.button('web.stockEntries.review').click();
    const view = new SaveView(this.app, this.language, this.stockPage);
    await expect(view.root).toBeVisible();
    return view;
  }

  private nameOf({ amount, location, dueDate }: ShownEntry): string {
    const line = [this.stockPage.amount(amount), location.name,
      ...(dueDate === undefined ? [] : [dateIn(this.language, dueDate)])].join(' · ');
    return `${this.stockPage.product.name} ${line}`;
  }
}

/** W06.6, D78: what a save would book, and the button that books it. */
export class SaveView {
  readonly root: Locator;

  constructor(private readonly app: App, private readonly language: Language, private readonly stockPage: StockPage) {
    this.root = app.dialog('web.stockEntries.save.title');
  }

  /** What is said of an entry: how it is booked, and every sentence about it. */
  async expectPlanned(entry: ShownEntry, kind: SaveKind, sentences: readonly string[]): Promise<void> {
    await expect(this.lineOf(entry)).toHaveText(onlyInOrder(
      [`${this.nameOf(entry)} · ${this.app.t(`web.stockEntries.save.kind.${kind}`)}`, ...sentences]));
  }

  /** The changed entries, each with what happens to it. */
  get entries(): Locator {
    const { page, t } = this.app;
    return this.root.getByRole('list', { name: t('web.stockEntries.save.list'), exact: true })
      .getByRole('listitem').filter({ has: page.getByRole('strong') });
  }

  async press(): Promise<void> {
    await this.app.button('web.stockEntries.save.book', this.root).click();
  }

  /** Books, and waits for the confirmation (W00.8), which says this. */
  async book(done: string): Promise<Locator> {
    await this.press();
    await expect(this.root).toBeHidden();
    const confirmation = this.app.page.getByRole('status').filter({ hasText: done });
    await expect(confirmation).toBeVisible();
    return confirmation;
  }

  private lineOf(entry: ShownEntry): Locator {
    return this.entries.filter({ hasText: this.nameOf(entry) });
  }

  private nameOf({ amount, location, purchasedOn, dueDate }: ShownEntry): string {
    const { t } = this.app;
    const place = [location.name, ...(purchasedOn === undefined ? []
      : [t('web.booking.stock.purchased', [dateIn(this.language, purchasedOn)])])].join(' · ');
    return [this.stockPage.product.name, this.stockPage.amount(amount), place,
      dueDate === undefined ? t('web.booking.stock.neverExpires')
        : t('web.booking.stock.due', [dateIn(this.language, dueDate)])].join(', ');
  }
}
