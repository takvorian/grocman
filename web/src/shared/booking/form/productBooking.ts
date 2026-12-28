import { computed, nextTick, onMounted, readonly, ref, watch, type ComputedRef, type Ref } from 'vue';
import type { StockEntryResponse } from '@/api';
import { isFocusLost } from '@/shared/composables/focusReturn';
import type { Reading } from '@/shared/composables/useReading';
import type { FormRules } from '@/shared/form';
import type { BookingStart } from '../requests';
import { requestedProduct, useBookedProduct, type BookedProduct, type ChosenProduct } from './bookedProduct';
import { useBookingForm, type BookingForm, type BookingFormOptions } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import { stillInStock, useProductEntries, type UsableEntries } from './entries';

/** The product is part of the input, so that a repetition after a lost answer is never taken for a booking of another one. */
export interface ProductBookingValues extends BookingHeadValues {
  productId: string;
}

export interface ProductBookingOptions<V extends ProductBookingValues, Body>
  extends Omit<BookingFormOptions<V, Body>, 'refresh'> {
  /**
   * The path of the field of an entry in the rules (`lines[].stockEntryId`): an entry that is no longer in stock is refused
   * there, after the rules of the form itself.
   */
  entryField?: string;
  /** Which entries it can be about; absent: every one in stock. */
  usable?: UsableEntries;
  /** The booking is not about what is in stock (a purchase): the entries are not read. */
  withoutEntries?: boolean;
  /**
   * Q-UX-1: the field the user fills in first once there is a product, which then takes the focus; `known`: the entries of the
   * product, as far as they are known. `undefined`: it is not there yet.
   */
  firstField: (known: readonly StockEntryResponse[] | undefined) => string | undefined;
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
   * Those the booking can be about (`usable`), as far as they are known: until they have been read, the entry the page handed over, if
   * it is one of this product.
   */
  readonly known: ComputedRef<readonly StockEntryResponse[] | undefined>;
  /** The product is the one the page handed over: a scan does not replace it (`<BookingFields :given>`). */
  readonly given: Readonly<Ref<boolean>>;
  /**
   * Another product, or none: asks first when something was entered, then starts anew. The focus goes to the first field of the
   * form, without a product to the search field.
   */
  choose: (product: ChosenProduct | undefined) => Promise<void>;
}

/**
 * W19.1: a booking form that is about one product, handed over by a page or chosen in the form with `<ProductChoice>`. After a
 * booking no product is chosen, so that a page is ready for the next one.
 */
export function useProductBooking<V extends ProductBookingValues, Body>({ start, begin, entryField, usable, withoutEntries = false, firstField, ...options }:
  ProductBookingOptions<V, Body>): ProductBooking<V> {
  const requested = requestedProduct(start);
  const given = ref(requested !== undefined);
  const product = useBookedProduct(requested);
  const entries = useProductEntries(() => (withoutEntries ? undefined : product.chosen.value?.id));
  const inStock = computed(() => {
    const handedOver = start.entry?.entry;
    return entries.value.value ?? (handedOver !== undefined && handedOver.product.id === product.chosen.value?.id ? [handedOver] : undefined);
  });
  const known = computed(() => (usable === undefined ? inStock.value : inStock.value?.filter(usable.is)));
  const rules: FormRules = entryField === undefined ? {} : { [entryField]: [...options.rules?.[entryField] ?? [],
    stillInStock(() => inStock.value, () => booking.isRepeat(), usable)] };
  const booking: BookingForm<V> = useBookingForm<V, Body>({
    ...options, rules: { ...options.rules, ...rules },
    refresh: async () => {
      await Promise.all([entries.load(), ...(product.details.failed.value ? [product.details.load()] : [])]);
      return undefined;
    },
    events: {
      changed: options.events.changed,
      booked(result) {
        given.value = false; // that was this booking; the next one may be about any product
        product.choose(undefined);
        options.events.booked(result);
        void focusSearch();
      },
    },
  });

  const elementOf = (path: string): HTMLElement | null => document.getElementById(booking.form.idOf(path));

  /** The next booking starts with its product, unless the user is elsewhere. A dialog has left the page by then. */
  async function focusSearch(): Promise<void> {
    await nextTick();
    if (isFocusLost() || document.activeElement?.id === booking.frameId) {
      elementOf('productId')?.focus();
    }
  }

  /** The first field is not there yet; the frame has the focus until it comes, or until the user goes on. */
  let isAwaited = false;

  function leadToFirstField(): boolean {
    const path = firstField(known.value);
    const field = path === undefined ? null : elementOf(path);
    field?.focus();
    return field !== null;
  }

  /** Q-UX-1: whatever chose the product (a search, a scan, the page) is gone or done; what comes next is the form. */
  async function focusFirstField(): Promise<void> {
    await nextTick();
    isAwaited = !leadToFirstField();
    if (isAwaited) {
      document.getElementById(booking.frameId)?.focus();
    }
  }
  watch(() => firstField(known.value), () => {
    if (isAwaited) {
      isAwaited = document.activeElement?.id === booking.frameId && !leadToFirstField();
    }
  }, { flush: 'post' });

  /** Q-UX-1: an entry that is gone by now takes the focus with it, also one a refusal has just led to; the form keeps it. */
  watch(known, async () => {
    const frame = document.getElementById(booking.frameId);
    if (frame?.contains(document.activeElement) === true) {
      await nextTick();
      if (isFocusLost()) {
        frame.focus();
      }
    }
  });
  onMounted(() => {
    if (requested !== undefined) {
      void focusFirstField();
    }
  });

  function startWith(chosen: ChosenProduct, entry?: StockEntryResponse): void {
    booking.replace({ productId: String(chosen.id), ...begin(chosen, entry) });
  }
  if (product.chosen.value !== undefined) {
    startWith(product.chosen.value, start.entry?.entry);
  }

  return {
    booking, product, entries, known, given: readonly(given),
    async choose(chosen) {
      if (!await booking.confirmDiscard()) {
        return;
      }
      given.value = false;
      product.choose(chosen);
      if (chosen === undefined) {
        booking.clear();
        await nextTick();
        elementOf('productId')?.focus();
      } else {
        startWith(chosen);
        await focusFirstField();
      }
    },
  };
}
