import {
  api, call, isApiError, requestTimeout, type InitialStockLineRequest, type JournalRowResponse, type ProductCreateRequest,
  type StockTransactionResponse,
} from '@/api';
import { sameValues } from '@/shared/form/equality';
import { textKey } from '@/shared/i18n';
import type { Product } from './productsApi';

/**
 * FM-P-6: what is known of the stock sent with a product: booked with it, by the transaction of this number, certainly not booked, or
 * not to be found out (`unseen`: by a user who cannot look at the stock either).
 */
export type StockOutcome = { readonly is: 'booked'; readonly transactionId: number } | { readonly is: 'missing' | 'unknown' | 'unseen' };

/** What the notice area says where nothing is known to be booked; `{0}` is the product. A booking has its confirmation (W00.8). */
export const STOCK_OUTCOME_TEXTS = {
  missing: textKey('web.lookup.stock.missing'),
  unknown: textKey('web.lookup.stock.unknown'), unseen: textKey('web.lookup.stock.unseen'),
} as const;
/** The same of a product an attempt before created, beside the notice about it. */
export const EARLIER_STOCK_TEXTS = {
  booked: textKey('web.lookup.stock.earlier.booked'), missing: textKey('web.lookup.stock.earlier.missing'),
  unknown: textKey('web.lookup.stock.earlier.unknown'), unseen: textKey('web.lookup.stock.earlier.unseen'),
} as const;

const ORDERED: ReadonlySet<string> = new Set();
export const hasStock = ({ initialStock = [] }: ProductCreateRequest): boolean => initialStock.length > 0;
export const hasSameStock = (one: ProductCreateRequest, other: ProductCreateRequest): boolean =>
  sameValues([one.initialStock, one.initialStockBooking], [other.initialStock, other.initialStockBooking], ORDERED);

/** How much older than the press, by the clock of the browser, what it created may look: the tolerance bookings allow (D52). */
const CLOCK_TOLERANCE_MS = 5 * 60 * 1000;
/** Whether something the server recorded at `createdAt` can come from a request sent at `sentAt`. */
export const isNotBefore = (createdAt: string, sentAt: number): boolean => Date.parse(createdAt) >= sentAt - CLOCK_TOLERANCE_MS;

/** The request whose stock is looked for: who sent it, and when by the clock of the browser. */
export interface StockSent {
  readonly body: ProductCreateRequest;
  readonly userId: number | undefined;
  readonly sentAt: number;
}

/** The rows the product began with, in the order they were booked; none if the user may not read them, or they cannot be read now. */
async function firstRowsOf(productId: number, size: number): Promise<readonly JournalRowResponse[]> {
  try {
    return (await call(api.listStockJournal({ query: { productId, sort: ['createdAt,asc'], size } }))).content;
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    return [];
  }
}

/** A value left out was filled in by the server, or not: that says nothing about the request. */
const isAsGiven = (given: number | string | undefined, booked: number | string | undefined): boolean => given === undefined || given === booked;

function isLine({ amount, unit, locationId, dueDate, chillFrom, opened = false, price }: InitialStockLineRequest,
  { booking }: JournalRowResponse): boolean {
  return booking.enteredAmount === amount && booking.openedNew === opened
    && booking.value === price // of a new entry: what was paid for the whole amount
    && isAsGiven(unit, String(booking.enteredUnit?.id)) && isAsGiven(locationId, booking.locationTo.id)
    && isAsGiven(dueDate, booking.dueDateNew) && isAsGiven(chillFrom, booking.chillFromNew);
}

/** Whether the rows are the one booking the request asked for: its lines are booked in their order, all in one transaction. */
function isBookingOf(rows: readonly JournalRowResponse[], { body: { initialStock = [], initialStockBooking: head }, userId, sentAt }: StockSent): boolean {
  return rows.length === initialStock.length && rows.every((row, index) => row.transactionRows === rows.length
    && row.userId === userId && row.type === (head?.type ?? 'INVENTORY')
    && row.note === head?.note && isAsGiven(head?.keyId, row.key?.id)
    && isNotBefore(row.createdAt, sentAt)
    && isLine(initialStock[index] as InitialStockLineRequest, row));
}

/**
 * W05.5: a creation has no `Idempotency-Key`, and somebody else can have created the same product moments before the press. No booking ever
 * leaves the journal, so a product without any certainly has no stock of this request, and the rows it began with prove the booking
 * of this request if they are all that was sent, by the same user and not before the press. Anything else, a journal that cannot
 * be read included, proves nothing.
 */
export async function findStock({ id, usage }: Product, sent: StockSent): Promise<StockOutcome> {
  if (usage.bookings === 0) {
    return { is: 'missing' };
  }
  const rows = await firstRowsOf(id, sent.body.initialStock?.length ?? 0);
  const [first] = rows;
  return first !== undefined && isBookingOf(rows, sent) ? { is: 'booked', transactionId: first.transactionId } : { is: 'unknown' };
}

/** How long the confirmation waits for what it names: it is only there to be read right after the press. */
export const CONFIRMATION_TIMEOUT_MS = 3_000;
/** W00.8: the first stock as it was booked, for its confirmation; `undefined` when it cannot be read soon: then only the product is named. */
export async function findTransaction(id: number): Promise<StockTransactionResponse | undefined> {
  try {
    return await call(api.getStockTransaction({ path: { id }, headers: requestTimeout(CONFIRMATION_TIMEOUT_MS) }));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    return undefined;
  }
}
