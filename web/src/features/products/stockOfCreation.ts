import { api, call, isApiError, type JournalRowResponse, type ProductCreateRequest } from '@/api';
import { sameValues } from '@/shared/form/equality';
import { textKey } from '@/shared/i18n';
import type { Product } from './productsApi';

/** FM-P-6: what is known of the stock sent with a product: booked with it, certainly not booked, or not to be found out. */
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

const ORDERED: ReadonlySet<string> = new Set();
export const hasStock = ({ initialStock = [] }: ProductCreateRequest): boolean => initialStock.length > 0;
export const hasSameStock = (one: ProductCreateRequest, other: ProductCreateRequest): boolean =>
  sameValues([one.initialStock, one.initialStockBooking], [other.initialStock, other.initialStockBooking], ORDERED);

/** The row of the journal the product began with; `undefined` if the user may not read it, or it cannot be read now. */
async function firstRowOf(productId: number): Promise<JournalRowResponse | undefined> {
  try {
    return (await call(api.listStockJournal({ query: { productId, sort: ['createdAt,asc'], size: 1 } }))).content[0];
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    return undefined;
  }
}

/**
 * W05.5: a creation has no `Idempotency-Key`. The server creates the product and books its stock in one transaction, and no
 * booking ever leaves the journal: a product that is, in every value, the one sent (`product`) was booked with its stock if
 * there are bookings, however much of it has been used since, and without any it certainly was not. Only a journal that began
 * otherwise, by another user or with another booking than the one sent, says that the product may be somebody else's.
 */
export async function findStock({ id, usage }: Product, { initialStock = [], initialStockBooking }: ProductCreateRequest,
  userId: number | undefined): Promise<StockOutcome> {
  if (usage.bookings === 0) {
    return 'missing';
  }
  const first = await firstRowOf(id);
  return first === undefined || (first.userId === userId && first.type === (initialStockBooking?.type ?? 'INVENTORY')
    && first.transactionRows === initialStock.length) ? 'booked' : 'unknown';
}
