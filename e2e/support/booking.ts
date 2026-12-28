import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';

/** The kinds of bookings, as their texts and dialogs are called (`web.booking.<kind>`, W00.9). */
export type BookingKind = 'purchase' | 'consumption' | 'spoilage' | 'opening' | 'transfer' | 'split' | 'amount';

/** The text of the button that books, where it is not the name of the booking. */
const BOOK: Record<BookingKind, string> = {
  purchase: 'web.bookings.purchase.book',
  consumption: 'web.booking.consumption',
  spoilage: 'web.bookings.spoilage.book',
  opening: 'web.bookings.opening.book',
  transfer: 'web.bookings.transfer.book',
  split: 'web.bookings.split.book',
  amount: 'web.bookings.correction.book',
};

const SPECIAL = /[.*+?^${}()|[\]\\]/g;

/** The dialog of a booking (W19, W20, W03.7). */
export class BookingDialog {
  readonly root: Locator;

  constructor(private readonly app: App, private readonly kind: BookingKind) {
    this.root = app.dialog(`web.booking.${kind}`);
  }

  /** A control of the dialog by its label. */
  input(key: string, args: readonly string[] = []): Locator {
    return this.app.field(key, this.root, args);
  }

  /** What the booking will do, in the sentences of the dialog. */
  effects(key: string, args: readonly string[] = []): Locator {
    return this.root.getByRole('list', { name: this.app.t(key, args), exact: true }).getByRole('listitem');
  }

  /** The choices of the stock entry say this, in this order (FM-S-4). */
  async expectChoices(choices: readonly string[]): Promise<void> {
    const patterns = choices.map((choice) => choice.replace(SPECIAL, '\\$&').replaceAll(' ', '\\s+'));
    const inOrder = `${patterns.join('\\s*')}\\s*$`;
    await expect(this.root.getByRole('radiogroup', { name: this.app.t('web.booking.entry.label') }))
      .toHaveText(new RegExp(inOrder));
  }

  /** A product by its unique name is chosen at once. */
  async chooseProduct({ name }: NamedRecord): Promise<void> {
    await this.input('web.booking.product.search').fill(name);
    await this.app.button('web.booking.product.find', this.root).click();
    await expect(this.root.getByText(name, { exact: true })).toBeVisible();
  }

  /** Books, and waits for the confirmation (W00.8): `subject` is what it names, amount and product. */
  async book(subject: string): Promise<Locator> {
    await this.app.button(BOOK[this.kind], this.root).click();
    await expect(this.root).toBeHidden();
    const confirmation = this.app.page.getByRole('status')
      .filter({ hasText: this.app.t(`web.booking.done.${this.kind}`, [subject]) });
    await expect(confirmation).toBeVisible();
    return confirmation;
  }
}
