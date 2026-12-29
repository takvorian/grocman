import { computed, type ComputedRef } from 'vue';
import { api, call, type ProductFiguresResponse } from '@/api';
import { useReading, type Reading } from '@/shared/composables/useReading';

export type ProductFigures = ProductFiguresResponse;

/** W04.1, W04.2, D73: the key figures of the product, read once for the tab "stock" and for the section that shows them. */
export interface ProductFiguresReading {
  readonly reading: Reading<ProductFigures>;
  /** The open entries; `undefined` while they are read (again) or cannot be read: no number rather than one that may be wrong. */
  readonly openEntries: ComputedRef<number | undefined>;
}

/** The page reads them with the product: whatever makes it read that again can have changed them, too. */
export function useProductFigures(productId: number): ProductFiguresReading {
  const reading = useReading((signal) => call(api.getProductFigures({ path: { productId }, signal })));
  return { reading,
    openEntries: computed(() => (reading.loading.value ? undefined : reading.value.value?.stockFigures.entries)) };
}
