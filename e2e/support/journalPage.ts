import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { dateIn, numberIn, priceIn } from './formats';
import type { NamedRecord, Unit } from './masterData';
import { beginningWith } from './patterns';
import type { Language } from './texts';

export type JournalType = 'PURCHASE' | 'CONSUME' | 'SPOIL' | 'INVENTORY' | 'TRANSFER' | 'REVERSAL';

/** The sums, in the order of the page. */
const SUMS = ['receipts', 'consumption', 'spoilage', 'increase', 'decrease'] as const;

/** What a line says about its booking (W21.2). */
export interface ShownBooking {
  /** With its sign, in the unit it was entered in; what the entry holds, where none of it was added or taken. */
  amount: number;
  /** What the entry held before, in the same unit; a new entry held nothing. */
  before?: number | undefined;
  unit: Unit;
  location: NamedRecord;
  /** Where it was moved to. */
  movedTo?: NamedRecord;
  /** The due date before and afterwards, where the booking changed it. */
  dueDates?: readonly [string, string];
  /** The name of its key (FM-K). */
  key?: string;
  /** It is the reversal of another booking, and says so. */
  isReversal?: boolean;
  /** What the stock is worth more, or less, by it; nothing is said of stock without a price. */
  value?: number;
  /** The time, or how it begins where the test knows only the day; not looked at where it is no matter of the test. */
  time?: string;
}

/** The lines of the journal (W21). */
export class JournalPage {
  readonly list: Locator;

  constructor(private readonly app: App, private readonly language: Language) {
    this.list = app.region('web.journal.title');
  }

  /**
   * The sums below the list (FM-BK-18) say this, one after the other: receipts, consumption, spoilage, corrections up
   * and down, each with value and amount, or with one text when there is nothing to add up.
   */
  async expectSums(values: readonly string[]): Promise<void> {
    const main = this.app.page.getByRole('main');
    const names = SUMS.map((sum) => this.app.t(`web.journal.totals.${sum}`));
    await expect(main.getByRole('term')).toHaveText(names);
    await expect(main.getByRole('definition')).toHaveText(values);
  }

  /** The bookings of one type about a product. */
  rows(type: JournalType, { name }: NamedRecord): Locator {
    return this.list.getByRole('row').filter({ hasText: name })
      .filter({ has: this.app.page.getByText(this.app.t(`common.enum.BookingType.${type}`), { exact: true }) });
  }

  /** There is one booking of this type about the product, and its line says this. */
  async expectRow(type: JournalType, product: NamedRecord, booking: ShownBooking): Promise<void> {
    await this.expectRows(type, product, [booking]);
  }

  /** There are these bookings of this type about the product and no other; each has an amount of its own. */
  async expectRows(type: JournalType, product: NamedRecord, bookings: readonly ShownBooking[]): Promise<void> {
    const rows = this.rows(type, product);
    await expect(rows).toHaveCount(bookings.length);
    for (const booking of bookings) {
      await this.expectBooking(rows, booking);
    }
  }

  private async expectBooking(rows: Locator, booking: ShownBooking): Promise<void> {
    const { page, t } = this.app;
    const amountOf = (value: number): string => `${numberIn(this.language, value)} ${booking.unit.abbreviation}`;
    const { amount, before, location, movedTo, dueDates } = booking;
    const change = before === undefined ? []
      : [t('web.journal.change', [amountOf(before), amountOf(before + amount)])];
    const moved = [amountOf(amount), ...change].join(' ');
    const row = rows.filter({ has: page.getByRole('cell', { name: moved, exact: true }) });
    await expect(row).toHaveCount(1);
    // Not anywhere in it: a booking of another day also names the time it was recorded.
    await expect(row.getByRole('rowheader', { name: beginningWith(booking.time ?? '') })).toBeVisible();
    const [dueBefore, dueAfter] = (dueDates ?? []).map((date) => dateIn(this.language, date));
    const details = [
      ...(booking.isReversal === true ? [t('web.journal.reverses')] : []),
      ...(dueBefore === undefined || dueAfter === undefined ? [] : [t('web.journal.dueDate', [dueBefore, dueAfter])]),
      ...(booking.value === undefined ? [] : [t('web.journal.value', [priceIn(this.language, booking.value)])])];
    for (const shown of [...(details.length === 0 ? [] : [details.join(' ')]),
      ...(booking.key === undefined ? [] : [booking.key]),
      movedTo === undefined ? location.name : t('web.journal.change', [location.name, movedTo.name])]) {
      await expect(row.getByRole('cell', { name: shown, exact: true })).toBeVisible();
    }
  }

  /** W21.3: the one booking of this type about the product is marked as reversed, and leads to its reversal. */
  async expectReversed(type: JournalType, product: NamedRecord): Promise<void> {
    const { page, t } = this.app;
    const row = this.rows(type, product);
    await expect(row.getByRole('cell').filter({ has: page.getByText(t('web.journal.reversed'), { exact: true }) }))
      .toHaveCount(1);
    await expect(row.getByRole('link', { name: beginningWith(t('web.journal.reversedAt', [''])) })).toBeVisible();
  }

  /** So many bookings are listed, of whatever type and product. */
  async expectNumber(bookings: number): Promise<void> {
    await expect(this.list.getByRole('row').filter({ has: this.app.page.getByRole('rowheader') }))
      .toHaveCount(bookings);
  }

  /** W21.1: with the filter for the types, as a user sets it: list and sums are about these alone. */
  async showOnly(...types: readonly JournalType[]): Promise<void> {
    const { page, t } = this.app;
    const filters = page.getByRole('search');
    await filters.getByText(`${t('web.journal.type')}: ${t('web.list.all')}`, { exact: true }).click();
    for (const type of types) {
      await this.app.field(`common.enum.BookingType.${type}`, filters).check();
    }
    await page.keyboard.press('Escape');
  }
}
