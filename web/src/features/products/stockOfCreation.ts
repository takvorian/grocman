import { api, call, isApiError, type ProductCreateRequest, type StockEntryResponse } from '@/api';
import { loadAllPages } from '@/shared/list';
import { textKey } from '@/shared/i18n';
import type { Product } from './productsApi';

/** FM-P-6: what is known of the stock sent with a product: booked, not there, or not to be found out. */
export type StockOutcome = 'booked' | 'missing' | 'unknown';

/** What the notice area says; `{0}` is the product. */
export const STOCK_OUTCOME_TEXTS = {
  booked: textKey('web.lookup.stock.booked'), missing: textKey('web.lookup.stock.missing'), unknown: textKey('web.lookup.stock.unknown'),
} as const;
/** The same of a product an attempt before created, beside the notice about it. */
export const EARLIER_STOCK_TEXTS = {
  booked: textKey('web.lookup.stock.earlier.booked'), missing: textKey('web.lookup.stock.earlier.missing'),
  unknown: textKey('web.lookup.stock.earlier.unknown'),
} as const;

export const hasStock = ({ initialStock = [] }: ProductCreateRequest): boolean => initialStock.length > 0;

/** Every line has an entry of its own at its location; amounts are compared where they need no conversion. */
function isThere(lines: NonNullable<ProductCreateRequest['initialStock']>, entries: readonly StockEntryResponse[], stockUnitId: number): boolean {
  const left = [...entries];
  const isExact = ({ unit }: (typeof lines)[number]): boolean => unit === String(stockUnitId);
  return [...lines].sort((one, other) => Number(isExact(other)) - Number(isExact(one))).every((line) => {
    const index = left.findIndex(({ location, stockAmount }) => location.id === line.locationId
      && (!isExact(line) || stockAmount.amount === line.amount));
    return index >= 0 && left.splice(index, 1).length > 0;
  });
}

/**
 * W05.5: a creation has no `Idempotency-Key`, so after a lost answer only the stock itself says whether it was booked. It is
 * never booked again from here, and what cannot be found out is said as such.
 */
export async function findStock(product: Product, { initialStock = [] }: ProductCreateRequest): Promise<StockOutcome> {
  try {
    const entries = await loadAllPages((paging) => call(api.listStockEntries({ query: { ...paging, productId: product.id } })));
    return entries.length === 0 ? 'missing' : isThere(initialStock, entries, product.stockUnit.id) ? 'booked' : 'unknown';
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    return 'unknown';
  }
}
