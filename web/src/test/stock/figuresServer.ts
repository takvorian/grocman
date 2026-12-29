import type { ProductFiguresResponse, StockTransactionResponse, UnitRef } from '@/api';
import { dateIn } from '@/shared/format';
import type { BookingState } from '@/test/booking/bookingServer';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import type { StockedProduct } from './stockServer';

/**
 * Test support only: `GET /api/v1/stock/products/{id}` of the backend (ProductFiguresService, LastPurchases,
 * ProductUsages, D73) as a stand-in for `FakeServer`, on the stock, prices and transactions of the booking server.
 */
export const figuresPath = (id: number): string => `/api/v1/stock/products/${id}`;

const ZONE = 'Europe/Berlin';
const USAGE_DAYS = 30;
const PRICE_DAYS = 365;
const DAY_MS = 86_400_000;
const SCALE = 10_000;
const rounded = (value: number): number => Math.round(value * SCALE) / SCALE;
const sum = (values: readonly number[]): number => rounded(values.reduce((total, value) => total + value, 0));
const daysAgo = (days: number): string => dateIn(ZONE, new Date(Date.now() - days * DAY_MS));

type Usage = ProductFiguresResponse['usage']['consumption'];
type Row = StockTransactionResponse['rows'][number];

/** ProductStockService: all of the product, fresh first; empty when there is nothing. */
export function stockOf({ entries, unit, second }: StockedProduct): ProductFiguresResponse['stock'] {
  const inUnit = (part: StockedProduct['entries']) =>
    ({ amount: sum(part.map(({ entry }) => entry.stockAmount.amount)), unit });
  const states = new Map(entries.map(({ entry }) => [entry.state?.id, entry.state]));
  return {
    stockAmount: { ...inUnit(entries), ...(second === undefined ? {} : { second }) },
    amountsByState: [...states].sort(([left], [right]) => (left ?? 0) - (right ?? 0)).map(([id, state]) => ({
      ...(state === undefined ? {} : { state }),
        stockAmount: inUnit(entries.filter(({ entry }) => entry.state?.id === id)) })),
  };
}

/**
 * ProductStockService: what is there, opened and worth. An entry without a price counts with the last one known, else
 * with 0; there is no value while no price is known for anything there.
 */
function stockFiguresOf(stocked: StockedProduct | undefined, unit: UnitRef): ProductFiguresResponse['stockFigures'] {
  const entries = stocked?.entries ?? [];
  const unpriced = entries.filter(({ entry }) => entry.value === undefined).length;
  const [entriesAtLastPrice, entriesWithoutPrice] = stocked?.lastPrice === undefined ? [0, unpriced] : [unpriced, 0];
  return {
    entries: entries.length, entriesAtLastPrice, entriesWithoutPrice,
    openedAmount: { amount: sum(entries.filter(({ entry }) => entry.opened)
      .map(({ entry }) => entry.stockAmount.amount)), unit },
    ...(entries.length > 0 && entriesWithoutPrice === entries.length ? {}
      : { value: sum(entries.map(({ stockValue }) => stockValue)) }),
  };
}

const counts = ({ reversedByTransactionId, type }: StockTransactionResponse): boolean =>
  reversedByTransactionId === undefined && type !== 'REVERSAL';

/**
 * The latest day (that of the booking when a line names none), then the one recorded last; without price if one line
 * has none.
 */
function lastPurchase(state: BookingState, productId: number): ProductFiguresResponse['lastPurchase'] {
  const purchases = state.transactions.filter((one) => one.type === 'PURCHASE' && counts(one)).flatMap((one) => one.rows
    .filter(({ product }) => product.id === productId)
      .map((row) => ({ transactionId: one.id, row, ...boughtOn(state, one, row) })));
  const last = purchases.reduce<(typeof purchases)[number] | undefined>((best, one) => (best === undefined
    || one.date > best.date || (one.date === best.date && one.transactionId >= best.transactionId) ? one : best),
      undefined);
  if (last === undefined) {
    return undefined;
  }
  const { transactionId, date, store } = last;
  const lines = purchases.filter((one) => one.transactionId === transactionId && one.date === date
    && one.store?.id === store?.id)
    .map(({ row }) => row);
  const values = lines.map(({ value }) => value);
  return { transactionId, date, amount: { amount: sum(lines.map(({ amount }) => amount)), unit: last.row.unit },
    ...(values.some((value) => value === undefined) ? {} : { price: sum(values.map((value) => value ?? 0)) }),
    ...(store === undefined ? {} : { store }) };
}

function boughtOn(state: BookingState, { occurredAt }: StockTransactionResponse, { stockEntryId }: Row) {
  const entry = state.stock.products.flatMap(({ entries }) => entries)
    .find((one) => one.entry.id === stockEntryId)?.entry
    ?? state.closed.get(stockEntryId)?.entry.entry;
  return { date: entry?.purchasedOn ?? dateIn(ZONE, new Date(occurredAt)), store: entry?.store };
}

/**
 * ProductUsages: today and the 29 days before; what is in a unit other than the stock unit stands apart, 0 is nothing
 * booked.
 */
function usageOf(state: BookingState, productId: number, stockUnit: UnitRef, type: 'CONSUME' | 'SPOIL'): Usage {
  const rows = state.transactions.filter((one) => one.type === type && counts(one)
    && dateIn(ZONE, new Date(one.occurredAt)) >= daysAgo(USAGE_DAYS - 1)).flatMap(({ rows: of }) => of)
    .filter(({ product }) => product.id === productId);
  const inUnit = (unit: UnitRef): number =>
    0 - sum(rows.filter((row) => row.unit.id === unit.id).map(({ amount }) => amount));
  const others = [...new Map(rows.map(({ unit }) => [unit.id, unit])).values()].filter(({ id }) => id !== stockUnit.id);
  const own = rows.some(({ unit }) => unit.id === stockUnit.id);
  return { ...(own || others.length === 0
    ? { amount: { amount: rows.length === 0 ? 0 : inUnit(stockUnit), unit: stockUnit } } : {}),
    notConverted: others.map((unit) => ({ amount: inUnit(unit), unit })) };
}

/** Installed after the products and the bookings; a product without stock has an amount of 0. */
export function installFiguresServer(server: FakeServer, state: BookingState): void {
  server.on('GET', /^\/api\/v1\/stock\/products\/(\d+)$/, async (_request, match) => {
    const holds = (permission: string): boolean => server.user?.permissions.some((one) => one === permission) === true;
    if (!holds('STOCK_READ')) {
      return problem(403, 'FORBIDDEN');
    }
    const id = Number(match[1]);
    const read = await server.handlerFor('GET',
      `/api/v1/products/${id}`)(new Request(`http://localhost/api/v1/products/${id}`));
    if (!read.ok) {
      return problem(404, 'NOT_FOUND');
    }
    const { name, stockUnit, kind } = await read.json() as { name: string; stockUnit: UnitRef; kind: string };
    const stocked = state.stock.products.find(({ product }) => product.id === id);
    const prices = kind === 'DISH' ? []
      : state.prices.filter(({ productId, date }) => productId === id && date >= daysAgo(PRICE_DAYS));
    return jsonResponse({
      product: { id, name },
        stock: stocked === undefined ? { stockAmount: { amount: 0, unit: stockUnit }, amountsByState: [] }
        : stockOf(stocked),
      stockFigures: stockFiguresOf(stocked, stockUnit),
      ...(holds('MASTERDATA_READ')
        ? { averagePrice: { from: daysAgo(PRICE_DAYS), to: daysAgo(0), unit: stockUnit, count: prices.length,
        notComparable: 0, ...(prices.length === 0 ? {}
          : { price: rounded(prices.reduce((total, { perUnit }) => total + perUnit, 0) / prices.length) }) } } : {}),
      lastPurchase: lastPurchase(state, id),
      usage: { from: daysAgo(USAGE_DAYS - 1), to: daysAgo(0), consumption: usageOf(state, id, stockUnit, 'CONSUME'),
        spoilage: usageOf(state, id, stockUnit, 'SPOIL') },
    } satisfies ProductFiguresResponse);
  });
}
