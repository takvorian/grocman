import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';
import { onlyInOrder } from './patterns';

/** The kinds of bookings, as their texts and dialogs are called (`web.booking.<kind>`, W00.9). */
export type BookingKind = 'purchase' | 'consumption' | 'spoilage' | 'opening' | 'transfer' | 'split' | 'merge'
  | 'stateChange' | 'amount';

/** The text of the button that books, where it is not the name of the booking. */
const BOOK: Record<BookingKind, string> = {
  purchase: 'web.bookings.purchase.book',
  consumption: 'web.booking.consumption',
  spoilage: 'web.bookings.spoilage.book',
  opening: 'web.bookings.opening.book',
  transfer: 'web.bookings.transfer.book',
  split: 'web.bookings.split.book',
  merge: 'web.bookings.merge.book',
  stateChange: 'web.bookings.stateChange.book',
  amount: 'web.bookings.correction.book',
};

/** The bookings of the navigation (W00.2) that a test opens there. */
const ENTRIES = { purchase: 'web.nav.bookingPurchase', opening: 'web.nav.bookingOpen',
  stateChange: 'web.nav.bookingStateChange' } as const;

/** The form of a booking, wherever it stands. */
abstract class BookingForm {
  protected constructor(protected readonly app: App, private readonly kind: BookingKind, readonly root: Locator) {}

  /** What the page shows of the form once it has booked. */
  protected abstract expectDone(): Promise<void>;

  /** A control of the form by its label. */
  input(key: string, args: readonly string[] = []): Locator {
    return this.app.field(key, this.root, args);
  }

  /** What the booking will do, in the sentences of the form. */
  effects(key: string, args: readonly string[] = []): Locator {
    return this.root.getByRole('list', { name: this.app.t(key, args), exact: true }).getByRole('listitem');
  }

  /** The choices of the stock entry say this and nothing else, in this order (FM-S-4). */
  async expectChoices(choices: readonly string[]): Promise<void> {
    const label = this.app.t('web.booking.entry.label');
    await expect(this.root.getByRole('radiogroup', { name: label }))
      .toHaveText(onlyInOrder([label, ...choices]));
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
    await this.expectDone();
    const confirmation = this.app.page.getByRole('status')
      .filter({ hasText: this.app.t(`web.booking.done.${this.kind}`, [subject]) });
    await expect(confirmation).toBeVisible();
    return confirmation;
  }
}

/** The dialog of a booking (W19, W20, W03.7). */
export class BookingDialog extends BookingForm {
  constructor(app: App, kind: BookingKind) {
    super(app, kind, app.dialog(`web.booking.${kind}`));
  }

  protected async expectDone(): Promise<void> {
    await expect(this.root).toBeHidden();
  }
}

/** The page of a booking, under "Bookings" in the navigation: the same form without a dialog. */
export class BookingPage extends BookingForm {
  private constructor(app: App, kind: BookingKind) {
    super(app, kind, app.page.getByRole('main'));
  }

  static async open(app: App, kind: keyof typeof ENTRIES): Promise<BookingPage> {
    await app.navigationLink(ENTRIES[kind]).click();
    await expect(app.heading(app.t(ENTRIES[kind]))).toBeVisible();
    return new BookingPage(app, kind);
  }

  /** The form is empty again, ready for the next booking. */
  protected async expectDone(): Promise<void> {
    await expect(this.input('web.booking.product.search')).toHaveValue('');
  }
}
