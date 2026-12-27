import { readonly, ref, watch, type Ref } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { openBooking } from './dialogs';
import type { BookingRequest, BookingResult } from './requests';

const revision = ref(0);

/**
 * W00.8: counts the changes of the stock this browser knows of. A page that shows stock reads again when it rises (most
 * simply with {@link useStockBooking}): a booking can be undone from its confirmation long after `openBooking` has answered.
 */
export function useStockRevision(): Readonly<Ref<number>> {
  return readonly(revision);
}

/**
 * The stock has changed, or may have (a lost answer, a conflict). The host raises it for every dialog that reports `booked`
 * or `changed`; whoever changes stock without a dialog (an undone booking) calls it.
 */
export function stockChanged(): void {
  revision.value += 1;
}

export interface StockBooking {
  /**
   * {@link openBooking} for a control of the page: answers once the page shows what the booking left, and then returns the
   * focus (Q-UX-1), also when the control went with its row. A reading that fails changes nothing about the answer.
   */
  book(request: BookingRequest): Promise<BookingResult | undefined>;
}

/**
 * For the setup of every page that shows stock: `reload` runs once for each change of the stock, whoever made it, so the
 * page never reads again after its own booking. A `reload` that rejects is reported once, by the global handler
 * (`app/errors`), as any failure the page does not handle; `book` still answers what was booked.
 */
export function useStockBooking(reload: () => Promise<unknown>): StockBooking {
  /** Settles with the last reading and never rejects. */
  let reading: Promise<unknown> = Promise.resolve();

  // at once: the reading has begun when the booking that caused it answers
  watch(revision, () => {
    const read = reload();
    reading = read.catch(() => undefined);
    return read; // Vue hands its rejection to the global handler
  }, { flush: 'sync' });

  return {
    book: (request) => keepingFocus(async () => {
      const result = await openBooking(request);
      await reading;
      return result;
    }),
  };
}
