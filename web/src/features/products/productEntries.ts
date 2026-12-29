import { shallowRef, watch, type ShallowRef } from 'vue';
import { useStockRevision } from '@/shared/booking';
import { useReading } from '@/shared/composables/useReading';
import { countTransitions } from '@/shared/transitions/transitions';
import { countBarcodes } from './barcodesApi';
import { countConversions } from './productConversionsApi';
import type { Product } from './productsApi';

/** W04.1: how many entries the tabs of a product have; `undefined` while unknown: the tab then shows no number. */
export interface ProductEntries {
  readonly conversions: Readonly<ShallowRef<number | undefined>>;
  readonly barcodes: Readonly<ShallowRef<number | undefined>>;
  readonly transitions: Readonly<ShallowRef<number | undefined>>;
  /** The open entries of the stock (`useOpenEntries`). */
  readonly openEntries: Readonly<ShallowRef<number | undefined>>;
}

/** The product itself does not tell the numbers, so they are read from the lists. That one cannot be read says its tab. */
export function useProductEntries(productId: number):
  Omit<ProductEntries, 'openEntries'> & { load(): Promise<unknown> } {
  const conversions = useReading((signal) => countConversions(productId, signal));
  const barcodes = useReading((signal) => countBarcodes(productId, signal));
  const transitions = useReading((signal) => countTransitions(productId, signal));
  return { conversions: conversions.value, barcodes: barcodes.value, transitions: transitions.value,
    load: () => Promise.all([conversions.load(), barcodes.load(), transitions.load()]) };
}

export interface OpenEntries {
  /** `undefined` while not known: the tab then shows no number rather than one that may be wrong. */
  readonly number: Readonly<ShallowRef<number | undefined>>;
  /** What an answer says that was asked for after the last change of the stock, and without filters. */
  counted: (entries: number) => void;
  /** To be called when a reading of the product begins; the function answered takes what was read. */
  reading(): (product: Product) => void;
}

/**
 * W04.1: how many open entries the product has. The tab "stock" tells it once it has shown them all; a request for it
 * alone at every view of a product is not worth it. The product tells only how many there have ever been
 * (`usage.stockEntries`): with none, there is none now. Every change of the stock, whoever made it, ends what was
 * known, until an answer to a later question.
 */
export function useOpenEntries(): OpenEntries {
  const number = shallowRef<number>();
  const revision = useStockRevision();
  /** The bookings of the product when it was read last, and after which change of the stock that was asked. */
  let before: { bookings: number; revision: number } | undefined;
  watch(revision, () => {
    number.value = undefined;
  }, { flush: 'sync' });
  return {
    number,
    counted(entries) {
      number.value = entries;
    },
    reading() {
      const asked = revision.value;
      return ({ usage }) => {
        if (asked !== revision.value) {
          return; // the stock has changed since
        }
        const isChangedElsewhere = before?.revision === asked && before.bookings !== usage.bookings;
        before = { bookings: usage.bookings, revision: asked };
        if (usage.stockEntries === 0) {
          number.value = 0;
        } else if (isChangedElsewhere) {
          number.value = undefined;
        }
      };
    },
  };
}
