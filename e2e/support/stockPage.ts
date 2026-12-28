import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { BookingDialog, type BookingKind } from './booking';
import { dateIn, numberIn } from './formats';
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

/** The stock page (W03) with the entries of one product, each in a line of its own. */
export class StockPage {
  private readonly list: Locator;

  constructor(private readonly app: App, private readonly language: Language,
    private readonly product: NamedRecord, private readonly unit: Unit) {
    this.list = app.region('web.stock.title');
  }

  /** Finds the product as a user does, and shows its single entries. */
  async open(): Promise<void> {
    await this.app.navigationLink('web.nav.stock').click();
    await this.search();
    await this.app.page.getByRole('radio', { name: this.app.t('web.stock.byEntry'), exact: true }).check();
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

  /** The product has these entries and no other. */
  async expectEntries(entries: readonly ShownEntry[]): Promise<void> {
    for (const entry of entries) {
      await expect(this.menuOf(this.nameOf(entry))).toBeVisible();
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

  private get rows(): Locator {
    return this.list.getByRole('row').filter({ hasText: this.product.name });
  }

  private menuOf(name: string): Locator {
    return this.app.button('web.list.rowActions', this.list, [name]);
  }

  private async opened(kind: BookingKind): Promise<BookingDialog> {
    const dialog = new BookingDialog(this.app, kind);
    await expect(dialog.root).toBeVisible();
    return dialog;
  }
}
