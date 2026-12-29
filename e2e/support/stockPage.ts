import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { BookingDialog, type BookingKind } from './booking';
import { dateIn, numberIn, priceIn } from './formats';
import type { NamedRecord, Unit } from './masterData';
import type { Language } from './texts';

/** What tells a stock entry apart on the stock page (W03). Dates are `YYYY-MM-DD`. */
export interface ShownEntry {
  amount: number;
  location: NamedRecord;
  opened?: boolean;
  purchasedOn?: string;
  store?: NamedRecord;
  dueDate?: string;
  /** It has a day to chill from and is in a fridge. */
  isChilled?: boolean;
}

/** What the page shows of the product besides its entries. */
export interface ShownProduct {
  /** What one stock unit costs; without a price nothing has a value. */
  priceOfOne?: number;
  /** In the tab of its own page (W04.1) no line names the product. */
  isInTab?: boolean;
  /** The amount in the second unit (FM-U-8), if it has one. */
  secondOf?: (amount: number) => string;
}

/** The stock page (W03) with the entries of one product, each in a line of its own. */
export class StockPage {
  private readonly list: Locator;

  constructor(private readonly app: App, private readonly language: Language,
    readonly product: NamedRecord, private readonly unit: Unit, private readonly shown: ShownProduct = {}) {
    this.list = app.region('web.stock.title');
  }

  /** Finds the product as a user does, and shows its single entries. */
  async open(): Promise<void> {
    await this.app.navigationLink('web.nav.stock').click();
    await this.search();
    await this.showEntries();
  }

  /** By an address that narrows the page to the product (W02): the filters of the user wait meanwhile. */
  async openByAddress(): Promise<void> {
    await this.app.page.goto(`/stock?search=${encodeURIComponent(this.product.name)}`);
    await this.showEntries();
  }

  /** W03.1: what is in this place alone. */
  async filterByLocation({ name }: NamedRecord): Promise<void> {
    await this.app.field('web.stock.location', this.app.page.getByRole('search')).selectOption({ label: name });
  }

  async search(): Promise<void> {
    await expect(this.app.heading(this.app.t('web.stock.title'))).toBeVisible();
    await this.app.field('web.stock.search').fill(this.product.name);
  }

  readonly amount = (value: number): string => `${numberIn(this.language, value)} ${this.unit.abbreviation}`;

  /** An amount of the product, as the confirmation of a booking names it. */
  readonly subject = (value: number): string =>
    this.app.t('web.booking.done.row', [this.amount(value), this.product.name]);

  /** What the buttons of the line of an entry call it. */
  nameOf({ amount, location, opened, purchasedOn, store, dueDate, isChilled }: ShownEntry): string {
    const { t } = this.app;
    return [this.product.name, this.amount(amount), location.name,
      ...(opened === true ? [t('common.enum.StockStatus.OPENED')] : []),
      ...(purchasedOn === undefined ? [] : [t('web.stock.named.purchasedOn', [dateIn(this.language, purchasedOn)])]),
      ...(store === undefined ? [] : [store.name]),
      ...(dueDate === undefined ? [] : [t('web.stock.named.dueDate', [dateIn(this.language, dueDate)])]),
      ...(isChilled === true ? [t('web.stock.chilled')] : []),
    ].join(', ');
  }

  /** What the dialogs of the bookings say about the entry: place, amount, date and, from a preview, what is taken. */
  choiceOf({ amount, location, purchasedOn, dueDate }: ShownEntry, taken?: number): string {
    const { t } = this.app;
    const dateOf = (key: string, date: string | undefined): string[] =>
      (date === undefined ? [] : [t(key, [dateIn(this.language, date)])]);
    return [[location.name, ...dateOf('web.booking.stock.purchased', purchasedOn)].join(' · '), this.amount(amount),
      ...dateOf('web.booking.stock.due', dueDate),
      ...(taken === undefined ? []
        : [t('web.booking.entry.taken', [this.amount(taken), this.amount(amount - taken)])])].join(' ');
  }

  /** The product has these entries and no other, and their cells say what is true of them. */
  async expectEntries(entries: readonly ShownEntry[]): Promise<void> {
    for (const entry of entries) {
      const row = this.rows.filter({ has: this.menuOf(this.nameOf(entry)) });
      for (const shown of this.cellsOf(entry)) {
        await expect(row.getByRole('cell', { name: shown, exact: true })).toBeVisible();
      }
    }
    await expect(this.rows).toHaveCount(entries.length);
  }

  async expectNothing(): Promise<void> {
    await expect(this.list.getByText(this.app.t('web.list.noMatch'))).toBeVisible();
    await expect(this.rows).toHaveCount(0);
  }

  /** Opens the dialog of a booking about an entry with the button in its line. */
  async start(kind: BookingKind, entry: ShownEntry): Promise<BookingDialog> {
    const label = this.app.t(`web.booking.${kind}`);
    await this.app.button('web.list.rowButton', this.list, [label, this.nameOf(entry)]).click();
    return await this.opened(kind);
  }

  /** Opens it with the menu of the line. */
  async startFromMenu(kind: BookingKind, entry: ShownEntry): Promise<BookingDialog> {
    await this.app.chooseRowAction(this.nameOf(entry), `web.booking.${kind}`, this.list);
    return await this.opened(kind);
  }

  private async showEntries(): Promise<void> {
    await this.app.page.getByRole('radio', { name: this.app.t('web.stock.byEntry'), exact: true }).check();
  }

  private get rows(): Locator {
    const rows = this.list.getByRole('row');
    return this.shown.isInTab === true ? rows.filter({ has: this.app.page.getByRole('rowheader') })
      : rows.filter({ hasText: this.product.name });
  }

  /** Amount, place, due date and value (W03.2). */
  private cellsOf({ amount, location, dueDate }: ShownEntry): string[] {
    const { priceOfOne = 0, secondOf } = this.shown;
    return [
      secondOf === undefined ? this.amount(amount)
        : `${this.amount(amount)} ${this.app.t('web.stock.secondAmount', [secondOf(amount)])}`,
      location.name, ...(dueDate === undefined ? [] : [dateIn(this.language, dueDate)]),
      priceIn(this.language, amount * priceOfOne)];
  }

  private menuOf(name: string): Locator {
    return this.app.button('web.list.rowActions', this.app.page, [name]);
  }

  private async opened(kind: BookingKind): Promise<BookingDialog> {
    const dialog = new BookingDialog(this.app, kind);
    await expect(dialog.root).toBeVisible();
    return dialog;
  }
}
