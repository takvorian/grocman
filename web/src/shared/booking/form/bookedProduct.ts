import { computed, shallowRef, watch, type ComputedRef, type ShallowRef } from 'vue';
import { api, call, type ProductResponse, type Ref as RecordRef, type ScanResponse, type UnitRef } from '@/api';
import { useReading, type Reading } from '@/shared/composables/useReading';
import type { BookedEntry, BookingProduct } from '../requests';

/** The package a scanned barcode stands for, with the code as it was scanned; the code of a label has none (FM-QR-2). */
export type ScannedPackage = NonNullable<ScanResponse['packageContent']> & { readonly code: string };

/** The product a booking is for, as far as the place it was chosen at knows it. */
export interface ChosenProduct extends RecordRef {
  stockUnit: UnitRef;
  scanned?: ScannedPackage;
}

/** What a page hands over with its request: the product, or that of the entry. */
export function requestedProduct({ product, entry }: { product?: BookingProduct; entry?: BookedEntry }): ChosenProduct | undefined {
  if (product !== undefined) {
    return { id: product.id, name: product.name, stockUnit: product.stockUnit };
  }
  return entry === undefined ? undefined
    : { id: entry.entry.product.id, name: entry.entry.product.name, stockUnit: entry.entry.stockAmount.unit };
}

export interface BookedProduct {
  readonly chosen: Readonly<ShallowRef<ChosenProduct | undefined>>;
  /** Everything else about it (units, quick amount, kind of its due date); `<ReferenceFailure>` when it cannot be read. */
  readonly details: Reading<ProductResponse>;
  /**
   * The units an amount can be entered in, the stock unit first: those the server names for the product and its package. The
   * contract has no list of all units that convert; one that does not is refused by the server at the field of the unit.
   */
  readonly units: ComputedRef<readonly UnitRef[]>;
  choose(product: ChosenProduct | undefined): void;
}

/** W19.1: the product of a booking form, given by the request or chosen with `<ProductChoice>`. */
export function useBookedProduct(requested?: ChosenProduct): BookedProduct {
  const chosen = shallowRef(requested);
  const read = useReading((signal) => call(api.getProduct({ path: { id: chosen.value?.id ?? 0 }, signal })));
  watch(() => chosen.value?.id, (id) => {
    if (id !== undefined) {
      void read.load();
    }
  }, { immediate: true });
  /** While another product is being read, what was read before says nothing about this one. */
  const value = computed(() => (read.value.value?.id === chosen.value?.id ? read.value.value : undefined));
  return {
    chosen,
    details: { ...read, value },
    units: computed(() => {
      const known = [chosen.value?.stockUnit, value.value?.consumeUnit, value.value?.purchaseUnit, chosen.value?.scanned?.unit]
        .filter((unit) => unit !== undefined);
      return [...new Map(known.map((unit) => [unit.id, unit])).values()];
    }),
    choose(product) {
      chosen.value = product;
    },
  };
}
