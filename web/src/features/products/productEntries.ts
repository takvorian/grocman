import { shallowRef, type ShallowRef } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { countTransitions } from '@/shared/transitions/transitions';
import { countBarcodes } from './barcodesApi';
import { countConversions } from './productConversionsApi';

/** W04.1: how many entries the tabs of a product have; `undefined` while unknown: the tab then shows no number. */
export interface ProductEntries {
  readonly conversions: Readonly<ShallowRef<number | undefined>>;
  readonly barcodes: Readonly<ShallowRef<number | undefined>>;
  readonly transitions: Readonly<ShallowRef<number | undefined>>;
  /**
   * The open entries of the stock: known from the tab "stock" once it has shown them all. The product tells only how many entries
   * there have ever been (`usage.stockEntries`), and a request for it alone at every view of a product is not worth it.
   */
  readonly openEntries: ShallowRef<number | undefined>;
}

/** The product itself does not tell the numbers, so they are read from the lists. That one cannot be read says its tab. */
export function useProductEntries(productId: number): ProductEntries & { load(): Promise<unknown> } {
  const conversions = useReading((signal) => countConversions(productId, signal));
  const barcodes = useReading((signal) => countBarcodes(productId, signal));
  const transitions = useReading((signal) => countTransitions(productId, signal));
  return { openEntries: shallowRef(), conversions: conversions.value, barcodes: barcodes.value, transitions: transitions.value,
    load: () => Promise.all([conversions.load(), barcodes.load(), transitions.load()]) };
}
