import type { JournalRowResponse, StockTransactionResponse } from '@/api';
import type { BookingState } from '@/test/booking/bookingServer';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { page } from '@/test/masterData/masterDataServer';

/**
 * Test support only: the lists and counters beside the overview (StockStatusService: `/stock/summary`, `/stock/leftovers`) and
 * the rows of the bookings (JournalService: `/stock-transactions`) on the stock and the transactions of the booking server.
 */
export const SUMMARY = '/api/v1/stock/summary';
export const LEFTOVERS = '/api/v1/stock/leftovers';
export const TRANSACTIONS = '/api/v1/stock-transactions';

const rowsOf = (transaction: StockTransactionResponse): JournalRowResponse[] => transaction.rows.map((booking, index) => ({
  id: transaction.id * 10 + index, transactionId: transaction.id, transactionRows: transaction.rows.length, type: transaction.type,
  source: transaction.source, occurredAt: transaction.occurredAt, createdAt: transaction.createdAt, booking,
  reversible: transaction.type !== 'REVERSAL' && transaction.reversedByTransactionId === undefined,
  ...(transaction.reversedByTransactionId === undefined ? {} : { reversedByTransactionId: transaction.reversedByTransactionId,
    reversedAt: transaction.createdAt }),
  ...(transaction.reversesTransactionId === undefined ? {} : { reversesTransactionId: transaction.reversesTransactionId }) }));

export function installStockListsServer(server: FakeServer, state: BookingState): void {
  const entries = () => state.stock.products.flatMap((product) => product.entries);
  server.on('GET', SUMMARY, () => {
    const count = (status: string): number => entries().filter(({ statuses }) => (statuses as string[]).includes(status)).length;
    return jsonResponse({ expired: count('EXPIRED'), expiring: count('EXPIRING'), toChill: count('TO_CHILL'),
      belowMinimum: state.stock.products.filter(({ statuses }) => statuses.includes('BELOW_MIN')).length });
  });
  server.on('GET', LEFTOVERS, (request) => page(entries().filter(({ locationType }) => locationType === 'COOLING')
    .map((stocked) => ({ ...stocked, id: stocked.entry.id })), new URL(request.url).searchParams, {
    dueDate: ({ entry }) => entry.dueDate ?? '9999', product: ({ entry }) => entry.product.name,
    location: ({ entry }) => entry.location.name }, (stocked) => entries().find(({ entry }) => entry.id === stocked.id), 'dueDate'));
  // without a sort parameter: the latest first, rows of the same moment in the opposite order of their booking
  server.on('GET', TRANSACTIONS, (request) => {
    const params = new URL(request.url).searchParams;
    const [number, size] = [Number(params.get('page') ?? 0), Number(params.get('size') ?? 50)];
    const rows = state.transactions.flatMap(rowsOf).sort((left, right) =>
      right.occurredAt.localeCompare(left.occurredAt) || right.id - left.id);
    return jsonResponse({ content: rows.slice(number * size, (number + 1) * size), page: number, size, totalElements: rows.length });
  });
}
