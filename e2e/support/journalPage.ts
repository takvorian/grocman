import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import { numberIn, priceIn } from './formats';
import type { NamedRecord, Unit } from './masterData';
import { beginningWith } from './patterns';
import type { Language } from './texts';

export type JournalType = 'PURCHASE' | 'CONSUME' | 'SPOIL' | 'INVENTORY' | 'REVERSAL';

/** The sums, in the order of the page. */
const SUMS = ['receipts', 'consumption', 'spoilage', 'increase', 'decrease'] as const;

/** What a line says about its booking (W21.2). */
export interface ShownBooking {
  /** With its sign, in the unit it was entered in. */
  amount: number;
  /** What the entry held before, in the same unit; a new entry held nothing. */
  before?: number | undefined;
  unit: Unit;
  location: NamedRecord;
  /** What the stock is worth more, or less, by it. */
  value: number;
  /** The time, or how it begins where the test knows only the day. */
  time: string;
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
    const { t } = this.app;
    const amountOf = (value: number): string => `${numberIn(this.language, value)} ${booking.unit.abbreviation}`;
    const { amount, before } = booking;
    const change = before === undefined ? []
      : [t('web.journal.change', [amountOf(before), amountOf(before + amount)])];
    const row = this.rows(type, product);
    await expect(row).toHaveCount(1);
    // Not anywhere in it: a booking of another day also names the time it was recorded.
    await expect(row.getByRole('rowheader', { name: beginningWith(booking.time) })).toBeVisible();
    for (const shown of [[amountOf(amount), ...change].join(' '), booking.location.name,
      t('web.journal.value', [priceIn(this.language, booking.value)])]) {
      await expect(row.getByRole('cell', { name: shown, exact: true })).toBeVisible();
    }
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
