import type { Permission, ProductResponse } from '@/api';
import { bookingHousehold, entriesOf, installBookingServer, type BookingState } from '@/test/booking/bookingServer';
import { installEntryServer } from '@/test/booking/entryServer';
import { installMergeServer } from '@/test/booking/mergeServer';
import { installStateChangeServer } from '@/test/booking/stateChangeServer';
import { installStockInServer } from '@/test/booking/stockInServer';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold, installLabelsServer } from '@/test/labels/labelsServer';
import { installJournalServer, journalHousehold, type JournalState } from '@/test/journal/journalServer';
import { installFiguresServer } from '@/test/stock/figuresServer';
import { installStockServer, stockHousehold } from '@/test/stock/stockServer';
import { installTransitionsServer } from '@/test/states/transitionsServer';
import { household as statesHousehold } from '@/test/states/statesServer';
import { renderProduct, type ProductPageOptions } from './productPages';
import { PRODUCTS_PATH } from './productsServer';

/**
 * Test support only: the page of a product with the stock, the bookings, the journal and the key figures, all on the
 * same bookings: what is booked on the page is in the journal, in the stock and in `usage`.
 */
export const STOCK_READER: Permission[] = ['STOCK_READ', 'MASTERDATA_READ'];
export const STOCK_KEEPER: Permission[] =
  [...STOCK_READER, 'JOURNAL_READ', 'STOCK_BOOK', 'STOCK_REVERSE', 'MASTERDATA_WRITE'];

export interface StockedPageOptions extends Omit<ProductPageOptions, 'arrange'> {
  arrange?: (booking: BookingState, server: FakeServer, journal: JournalState) => void;
}

/** `ProductUsageResponse`: every entry there has been, and every row of the journal. */
function installUsage(server: FakeServer, state: BookingState): void {
  const pattern = new RegExp(`^${PRODUCTS_PATH}/(\\d+)$`);
  const answers = [1, 2, 3, 4, 5, 6, 7].map((id) => server.handlerFor('GET', `${PRODUCTS_PATH}/${id}`));
  server.on('GET', pattern, async (request, match) => {
    const id = Number(match[1]);
    const answer = await answers[id - 1]?.(request);
    if (answer?.ok !== true) {
      return answer ?? jsonResponse({ status: 404, code: 'NOT_FOUND' }, { status: 404 });
    }
    const product = await answer.json() as ProductResponse;
    const stockEntries = entriesOf(state).filter((entry) => entry.product.id === id).length
      + [...state.closed.values()].filter(({ of }) => of.product.id === id).length;
    const bookings = state.transactions.flatMap(({ rows }) => rows).filter((row) => row.product.id === id).length;
    const { children } = product.usage;
    return jsonResponse({ ...product,
      usage: { ...product.usage, stockEntries, bookings, total: stockEntries + bookings + children } });
  });
}

export async function renderStocked(path: string, name: string, options: StockedPageOptions = {}) {
  const booking = bookingHousehold(stockHousehold());
  const journal = journalHousehold();
  booking.transactions = journal.transactions;
  const { arrange, ...others } = options;
  const app = await renderProduct(path, name, { permissions: STOCK_KEEPER, ...others, arrange: (state, server) => {
    const labels = labelsHousehold();
    labels.products = state;
    installLabelsServer(server, labels);
    installTransitionsServer(server, statesHousehold(), state, []);
    installStockServer(server, booking.stock);
    installJournalServer(server, journal);
    installBookingServer(server, booking);
    installStockInServer(server, booking);
    installEntryServer(server, booking);
    installMergeServer(server, booking);
    installStateChangeServer(server, booking);
    installUsage(server, booking);
    installFiguresServer(server, booking);
    arrange?.(booking, server, journal);
  } });
  return { ...app, booking, journal };
}
