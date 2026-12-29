import { onScopeDispose, readonly, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type ProductResponse } from '@/api';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import type { ChosenProduct } from './bookedProduct';

/** The most products one search by name shows. */
const SEARCH_SIZE = 20;
const NOT_FOUND = 404;
const BAD_REQUEST = 400;
const UNKNOWN_BARCODE = 'BARCODE_NOT_FOUND';
/** A typed text of so many digits is meant as a barcode, not as a name. */
const BARCODE_DIGITS = /^\d{8,14}$/;

/** A code or name without a product; a new product can start with it (W00.4). */
export interface UnknownProduct {
  readonly text: string;
  readonly isBarcode: boolean;
}

export interface ProductSearch {
  readonly busy: Readonly<Ref<boolean>>;
  /** Several products have the name: the user chooses. */
  readonly found: Readonly<ShallowRef<{ readonly products: readonly ProductResponse[]; readonly total: number } | undefined>>;
  readonly unknown: Readonly<ShallowRef<UnknownProduct | undefined>>;
  /** Why the last text led to no product. */
  readonly message: Readonly<ShallowRef<StoredText | undefined>>;
  /** A name, a barcode or the code of a label, typed. */
  search(text: string): Promise<void>;
  /** The whole code of a hand scanner or the camera: never a name. */
  scan(code: string): Promise<void>;
  /** A product known by its id (just created). */
  take(id: number): Promise<void>;
  clear(): void;
}

const notTracked = (name: string): StoredText => ({ key: textKey('web.booking.product.notTracked'), args: [name] });
const refusal = (error: ApiError, language: string): StoredText =>
  ({ text: error.fieldErrors[0]?.message ?? error.detail, language });
const productOf = ({ id, name, stockUnit }: ProductResponse): ChosenProduct => ({ id, name, stockUnit });

/** What a scanned or typed code stands for among the own products: a product with stock, no barcode of ours, or why it is of no use. */
export type ResolvedCode = { readonly product: ChosenProduct } | { readonly isUnknown: true } | { readonly refused: StoredText; readonly isBadCode: boolean };

/** FM-QR-2, W00.4: asks the server for a code; `language`: that of the request. Throws when it could not be asked. */
export async function resolveCode(code: string, language: string, signal?: AbortSignal): Promise<ResolvedCode> {
  try {
    const { product, packageContent } = await call(api.resolveScan({ query: { code }, ...(signal === undefined ? {} : { signal }) }));
    if (product === undefined) {
      return { refused: { key: textKey('web.booking.product.otherCode'), args: [code] }, isBadCode: false };
    }
    return product.stockTracked ? { product: { id: product.id, name: product.name, stockUnit: product.stockUnit,
      ...(packageContent === undefined ? {} : { scanned: { ...packageContent, code } }),
      ...(product.stock === undefined ? {} : { stock: product.stock }) } }
        : { refused: notTracked(product.name), isBadCode: false };
  } catch (error) {
    if (!isApiError(error) || (error.status !== NOT_FOUND && error.status !== BAD_REQUEST)) {
      throw error;
    }
    return error.code === UNKNOWN_BARCODE ? { isUnknown: true }
      : { refused: refusal(error, language), isBadCode: error.status === BAD_REQUEST };
  }
}

/**
 * W00.4, FM-QR-2: finds the product of a barcode, of the code of a label or of a name, among the own products only: no other
 * service is ever asked. A text that names exactly one product chooses it. Only the latest text counts.
 */
export function useProductSearch(choose: (product: ChosenProduct) => void): ProductSearch {
  const { locale } = useText();
  const busy = ref(false);
  const found = shallowRef<{ products: readonly ProductResponse[]; total: number }>();
  const unknown = shallowRef<UnknownProduct>();
  const message = shallowRef<StoredText>();
  let latest = new AbortController();
  onScopeDispose(() => latest.abort());

  function clear(): void {
    latest.abort();
    found.value = undefined;
    unknown.value = undefined;
    message.value = undefined;
    busy.value = false;
  }

  /** Whether the code named a product, or something else that ends the search. */
  async function byCode(code: string, isTyped: boolean, signal: AbortSignal): Promise<boolean> {
    const resolved = await resolveCode(code, locale.value, signal);
    if ('product' in resolved) {
      choose(resolved.product);
    } else if ('isUnknown' in resolved) {
      if (isTyped) {
        return false; // it may be a name
      }
      unknown.value = { text: code, isBarcode: true };
    } else {
      if (isTyped && resolved.isBadCode) {
        return false;
      }
      message.value = resolved.refused;
    }
    return true;
  }

  async function byName(name: string, signal: AbortSignal): Promise<void> {
    const { content, totalElements } = await call(api.listProducts({
      query: { q: name, stockTracked: true, size: SEARCH_SIZE, sort: ['name,asc'] }, signal }));
    const [only] = content;
    if (only === undefined) {
      unknown.value = { text: name, isBarcode: BARCODE_DIGITS.test(name) };
    } else if (totalElements === 1) {
      choose(productOf(only));
    } else {
      found.value = { products: content, total: totalElements };
    }
  }

  async function run(find: (signal: AbortSignal) => Promise<unknown>): Promise<void> {
    clear();
    const current = new AbortController();
    latest = current;
    busy.value = true;
    try {
      await find(current.signal);
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (latest === current && error.code !== ErrorCode.ABORTED && !isSessionAnswer(error)) {
        message.value = { key: textKey('web.booking.product.failed') };
      }
    } finally {
      if (latest === current) {
        busy.value = false;
      }
    }
  }

  return {
    busy: readonly(busy), found, unknown, message, clear,
    search: (text) => run(async (signal) => {
      if (!await byCode(text, true, signal)) {
        await byName(text, signal);
      }
    }),
    scan: (code) => run((signal) => byCode(code, false, signal)),
    take: (id) => run(async (signal) => {
      const product = await call(api.getProduct({ path: { id }, signal }));
      if (product.stockTracked) {
        choose(productOf(product));
      } else {
        message.value = notTracked(product.name);
      }
    }),
  };
}
