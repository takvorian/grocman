import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { Ref as RecordRef } from '@/api';

/** W05.6: what the caller already knows of the product. */
export interface ProductCreationStart {
  name?: string;
  barcode?: string;
}

interface OpenCreation {
  readonly start: ProductCreationStart;
  /** `undefined`: the user gave up. */
  readonly answer: (product: RecordRef | undefined) => void;
}

const open = shallowRef<OpenCreation>();

/**
 * W05.6, FM-R-6: creates a product from another page or dialog (a recipe, the list of assignments, booking a purchase) and
 * returns there: the creation opens as a dialog above the caller, which keeps its state and its input, and answers the new
 * product, an existing one the barcode belongs to, or `undefined`. The way back is this promise, never an address, so no
 * address can lead anywhere by it. The caller offers it only to who may change master data (`MASTERDATA_WRITE`); for others
 * nothing opens, and they are answered `undefined`, like a request while one is open.
 */
export function createProductInDialog(start: ProductCreationStart = {}): Promise<RecordRef | undefined> {
  if (open.value !== undefined) {
    return Promise.resolve(undefined);
  }
  return new Promise((resolve) => {
    open.value = { start, answer: (product) => {
      open.value = undefined;
      resolve(product);
    } };
  });
}

/** For the host in the shell: the creation asked for now. */
export function openProductCreation(): Readonly<ShallowRef<OpenCreation | undefined>> {
  return readonly(open);
}
