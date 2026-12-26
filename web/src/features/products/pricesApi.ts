import {
  api, call, type PriceHistoryEntryResponse, type PriceHistoryResponse, type ProductPriceCreateRequest,
  type ProductPriceResponse,
} from '@/api';

/** W04.9, FM-PR: the prices of a product. */
export type Price = ProductPriceResponse;
export type PriceHistory = PriceHistoryResponse;
/** A price in the unit of the history, or without `price` when it does not convert into it. */
export type PriceHistoryEntry = PriceHistoryEntryResponse;

/** 422 (FM-PR-8): the product is a dish. */
export const DISH_HAS_NO_PRICES = 'DISH_HAS_NO_PRICES';

export interface PriceQuery {
  from?: string | undefined;
  to?: string | undefined;
  storeId?: number | undefined;
  /** The id of the unit; absent: the stock unit. */
  unit?: string | undefined;
}

export function loadPriceHistory(productId: number, query: PriceQuery, signal: AbortSignal): Promise<PriceHistory> {
  return call(api.getProductPriceHistory({ path: { productId }, query, signal }));
}

export function loadPrice(productId: number, id: number, signal?: AbortSignal): Promise<Price> {
  return call(api.getProductPrice({ path: { productId, id }, signal }));
}

export function createPrice(productId: number, body: ProductPriceCreateRequest): Promise<Price> {
  return call(api.createProductPrice({ path: { productId }, body }));
}

/** FM-PR-3: every field; what is absent in `values` is cleared. Fields sent unchanged change nothing (D44 (e)). */
export function changePrice(productId: number, id: number, values: ProductPriceCreateRequest, version: number | undefined):
  Promise<Price> {
  const { storeId = null, productBarcodeId = null, note = null, ...rest } = values;
  return call(api.patchProductPrice({ path: { productId, id }, body: { ...rest, storeId, productBarcodeId, note, version } }));
}

/** FM-PR-4: an outlier is shown, but does not count. */
export function setPriceExcluded(productId: number, { id, version }: Price, excluded: boolean): Promise<Price> {
  return call(api.patchProductPrice({ path: { productId, id }, body: { excluded, version } }));
}

export function deletePrice(productId: number, id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteProductPrice({ path: { productId, id }, headers }));
}
