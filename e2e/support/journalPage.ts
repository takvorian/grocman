import type { Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';

export type JournalType = 'PURCHASE' | 'CONSUME' | 'SPOIL' | 'INVENTORY' | 'REVERSAL';

/** The lines of the journal (W21). */
export class JournalPage {
  readonly list: Locator;

  constructor(private readonly app: App) {
    this.list = app.region('web.journal.title');
  }

  /** The bookings of one type about a product. */
  rows(type: JournalType, { name }: NamedRecord): Locator {
    return this.list.getByRole('row').filter({ hasText: name })
      .filter({ has: this.app.page.getByText(this.app.t(`common.enum.BookingType.${type}`), { exact: true }) });
  }
}
