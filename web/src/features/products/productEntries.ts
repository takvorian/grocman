import type { ShallowRef } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { countBarcodes } from './barcodesApi';
import { countConversions } from './productConversionsApi';

/** W04.1: how many entries the tabs of a product have; `undefined` while unknown: the tab then shows no number. */
export interface ProductEntries {
  readonly conversions: Readonly<ShallowRef<number | undefined>>;
  readonly barcodes: Readonly<ShallowRef<number | undefined>>;
}

/** The product itself does not tell the numbers, so they are read from the lists. That one cannot be read says its tab. */
export function useProductEntries(productId: number): ProductEntries & { load(): Promise<unknown> } {
  const conversions = useReading((signal) => countConversions(productId, signal));
  const barcodes = useReading((signal) => countBarcodes(productId, signal));
  return { conversions: conversions.value, barcodes: barcodes.value,
    load: () => Promise.all([conversions.load(), barcodes.load()]) };
}
