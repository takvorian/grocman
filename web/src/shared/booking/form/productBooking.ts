import { nextTick } from 'vue';
import type { StockEntryResponse } from '@/api';
import { isFocusLost } from '@/shared/composables/focusReturn';
import type { Reading } from '@/shared/composables/useReading';
import type { BookingStart } from '../requests';
import { requestedProduct, useBookedProduct, type BookedProduct, type ChosenProduct } from './bookedProduct';
import { useBookingForm, type BookingForm, type BookingFormOptions } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import { useProductEntries } from './entries';

/** The form is gone after a booking: the page's heading has the focus then (`rememberFocus`), unless the user moved it. */
const HEADING = 'h1';

/** The product is part of the input, so that a repetition after a lost answer is never taken for a booking of another one. */
export interface ProductBookingValues extends BookingHeadValues {
  productId: string;
}

export interface ProductBookingOptions<V extends ProductBookingValues, Body>
  extends Omit<BookingFormOptions<V, Body>, 'refresh'> {
  /** What the page hands over (W19.1); empty: the form starts with the choice of the product. */
  start: BookingStart;
  /** What the fields hold when the product has just been chosen (its unit, the entry handed over): proposals, no input. */
  begin: (product: ChosenProduct, entry?: StockEntryResponse) => Partial<V>;
}

export interface ProductBooking<V extends ProductBookingValues> {
  readonly booking: BookingForm<V>;
  readonly product: BookedProduct;
  /** The entries of the product in stock. */
  readonly entries: Reading<readonly StockEntryResponse[]>;
  /**
   * Another product, or none: asks first when something was entered, then starts anew. Without a product the search field takes
   * the focus.
   */
  choose: (product: ChosenProduct | undefined) => Promise<void>;
}

/**
 * W19.1: a booking form that is about one product, handed over by a page or chosen in the form with `<ProductChoice>`. After a
 * booking no product is chosen, so that a page is ready for the next one.
 */
export function useProductBooking<V extends ProductBookingValues, Body>({ start, begin, ...options }: ProductBookingOptions<V, Body>):
  ProductBooking<V> {
  const product = useBookedProduct(requestedProduct(start));
  const entries = useProductEntries(() => product.chosen.value?.id);
  const booking = useBookingForm<V, Body>({
    ...options,
    refresh: async () => {
      await Promise.all([entries.load(), ...(product.details.failed.value ? [product.details.load()] : [])]);
      return undefined;
    },
    events: {
      changed: options.events.changed,
      booked(result) {
        product.choose(undefined);
        options.events.booked(result);
        void focusSearch();
      },
    },
  });

  /** The next booking starts with its product. A dialog has left the page by then. */
  async function focusSearch(): Promise<void> {
    await nextTick();
    if (isFocusLost() || document.activeElement?.matches(HEADING) === true) {
      document.getElementById(booking.form.idOf('productId'))?.focus();
    }
  }

  function startWith(chosen: ChosenProduct, entry?: StockEntryResponse): void {
    booking.replace({ productId: String(chosen.id), ...begin(chosen, entry) });
  }
  if (product.chosen.value !== undefined) {
    startWith(product.chosen.value, start.entry?.entry);
  }

  return {
    booking, product, entries,
    async choose(chosen) {
      if (!await booking.confirmDiscard()) {
        return;
      }
      product.choose(chosen);
      if (chosen === undefined) {
        booking.clear();
        await nextTick();
        document.getElementById(booking.form.idOf('productId'))?.focus();
      } else {
        startWith(chosen);
      }
    },
  };
}
