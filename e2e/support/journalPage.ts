import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';

export type JournalType = 'PURCHASE' | 'CONSUME' | 'SPOIL' | 'INVENTORY' | 'REVERSAL';

const SUMS = ['receipts', 'consumption', 'spoilage', 'increase', 'decrease'] as const;
type Sum = typeof SUMS[number];

/** The lines of the journal (W21). */
export class JournalPage {
  readonly list: Locator;

  constructor(private readonly app: App) {
    this.list = app.region('web.journal.title');
  }

  /** The sums below the list (FM-BK-18), each with value and amount; one that is not named has nothing to add up. */
  async expectSums(sums: Partial<Record<Sum, readonly string[]>>): Promise<void> {
    const main = this.app.page.getByRole('main');
    const { t } = this.app;
    const names = SUMS.map((sum) => t(`web.journal.totals.${sum}`));
    const values = SUMS.flatMap((sum) => sums[sum] ?? [t('web.journal.totals.none')]);
    await expect(main.getByRole('term')).toHaveText(names);
    await expect(main.getByRole('definition')).toHaveText(values);
  }

  /** The bookings of one type about a product. */
  rows(type: JournalType, { name }: NamedRecord): Locator {
    return this.list.getByRole('row').filter({ hasText: name })
      .filter({ has: this.app.page.getByText(this.app.t(`common.enum.BookingType.${type}`), { exact: true }) });
  }
}
