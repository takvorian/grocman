import type {
  StockEntryResponse, StockOverviewResponse, StockOverviewRowResponse, StockedEntryResponse, UnitRef,
} from '@/api';
import { STOCK_STATUSES } from '@/shared/i18n/dynamicKeys';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid } from '@/test/masterData/masterDataServer';

/**
 * Test support only: `GET /api/v1/stock` of the backend (StockOverviewFilter, StockOverviewService, StockOverviewRows) as a
 * stand-in for `FakeServer`: which rows a filter leaves, what the counters and sums are about, order, paging and the 400 of a
 * parameter. What a real server computes about a record (status, second amount, value) is written down with the record.
 */
export const STOCK_PATH = '/api/v1/stock';

type Row = StockOverviewRowResponse;
type Status = Row['statuses'][number];
type Amount = Row['stockAmount'];

/** A product with every entry there is of it, open and by due date. */
export interface StockedProduct extends Pick<Row, 'product' | 'kind' | 'productGroup' | 'tags' | 'active' | 'minimumStock'> {
  barcodes: string[];
  unit: UnitRef;
  /** Of the product: BELOW_MIN, OUT_OF_STOCK. */
  statuses: Status[];
  entries: StockedEntryResponse[];
  /** The second amount of the sum of all entries; the server need not get it by adding those of the entries. */
  second?: Amount['second'];
  /** The last known price of one stock unit; absent when no price is known at all, 0 is a price (FM-PR-5). */
  lastPrice?: number;
}

export interface StockState {
  products: StockedProduct[];
}

const unit = (id: number, abbreviation: string, kind: UnitRef['kind']): UnitRef =>
  ({ id, name: abbreviation, namePlural: abbreviation, abbreviation, decimals: 2, kind });
export const MILLILITRE = unit(3, 'ml', 'VOLUME');
export const GRAM = unit(1, 'g', 'WEIGHT');
export const PIECE = unit(5, 'pcs', 'COUNT');
const PACK = unit(4, 'pack', 'PACKAGE');

const PLACES = {
  Fridge: { id: 1, name: 'Fridge', type: 'COOLING' }, Freezer: { id: 2, name: 'Freezer', type: 'FREEZER' },
  Pantry: { id: 3, name: 'Pantry', type: 'NORMAL' },
} as const;
export const COOKED = { id: 1, name: 'cooked', color: '#7A3E8E' };
export const COOK = { id: 1, name: 'Cook', icon: 'COOK' } as const;
const ALDI = { id: 1, name: 'ALDI' };

export function stockedEntry(id: number, product: { id: number; name: string }, place: keyof typeof PLACES,
  stockAmount: Amount, more: Partial<StockEntryResponse> = {}, assessed: Partial<StockedEntryResponse> = {}):
  StockedEntryResponse {
  const { type, ...location } = PLACES[place];
  return { kind: 'FOOD', locationType: type, dueType: 'BEST_BEFORE', discard: false, statuses: [], stateActions: [],
    stockValue: more.value ?? 0, ...assessed,
    entry: { id, version: 3, product, stockAmount, location, opened: false, createdAt: '2026-12-14T09:00:00Z', ...more } };
}

const product = (id: number, name: string, unitOf: UnitRef, more: Partial<StockedProduct> = {}): StockedProduct =>
  ({ product: { id, name }, kind: 'FOOD', tags: [], active: true, barcodes: [], unit: unitOf, statuses: [], entries: [], ...more });

const MILK = { id: 1, name: 'Milk' };
const FLOUR = { id: 2, name: 'Flour' };
const CHEESE = { id: 3, name: 'Cheese' };
const STEW = { id: 7, name: 'Stew' };

/** Ids and names as in the households of products, locations, stores and states. */
export function stockHousehold(): StockState {
  return { products: [
    product(MILK.id, MILK.name, MILLILITRE, { barcodes: ['4001234567893'], productGroup: { id: 3, name: 'Frozen' },
      tags: [{ id: 81, name: 'Organic', color: '#2E8B57' }], statuses: ['BELOW_MIN'], second: { amount: 1.4, unit: PACK },
      minimumStock: { amount: 2000, available: 500, missing: 1500, incomplete: false }, entries: [
        stockedEntry(101, MILK, 'Fridge', { amount: 1000, unit: MILLILITRE, second: { amount: 1, unit: PACK } },
          { dueDate: '2026-12-20', purchasedOn: '2026-12-14', store: ALDI, value: 1.19 },
          { statuses: ['EXPIRED'], discard: true, dueType: 'USE_BY', stateActions: [COOK] }),
        stockedEntry(102, MILK, 'Fridge', { amount: 500, unit: MILLILITRE, second: { amount: 0.5, unit: PACK } },
          { dueDate: '2026-12-29', purchasedOn: '2026-12-15', opened: true, openedOn: '2026-12-26', value: 0.6 },
          { statuses: ['EXPIRING', 'OPENED'], dueType: 'USE_BY' }),
      ] }),
    product(FLOUR.id, FLOUR.name, GRAM, { productGroup: { id: 2, name: 'Bread' }, lastPrice: 0.00088, entries: [
      stockedEntry(104, FLOUR, 'Fridge', { amount: 250, unit: GRAM },
        { dueDate: '2027-01-02', state: COOKED, chillFrom: '2026-12-20', value: 0.25 }),
      stockedEntry(103, FLOUR, 'Pantry', { amount: 1250, unit: GRAM }, { purchasedOn: '2026-12-01' }, { stockValue: 1.1 }),
    ] }),
    product(CHEESE.id, CHEESE.name, GRAM, { active: false, entries: [
      stockedEntry(105, CHEESE, 'Pantry', { amount: 200, unit: GRAM },
        { dueDate: '2027-02-01', chillFrom: '2026-12-26', value: 2 }, { statuses: ['TO_CHILL'], stateActions: [COOK] }),
      stockedEntry(106, CHEESE, 'Fridge', { amount: 300, unit: GRAM }, { dueDate: '2027-02-03', value: 3 }),
    ] }),
    product(5, 'Salt', GRAM, { statuses: ['OUT_OF_STOCK'] }),
    product(STEW.id, STEW.name, PIECE, { kind: 'DISH', entries: [
      stockedEntry(107, STEW, 'Freezer', { amount: 2, unit: PIECE }, { dueDate: '2027-06-01', value: 4.5 }, { kind: 'DISH' }),
    ] }),
  ] };
}

/** The entry of a booking that a test carries out: it is gone (amount 0) or changed. */
export function removeEntry(state: StockState, id: number): void {
  for (const stocked of state.products) {
    stocked.entries = stocked.entries.filter(({ entry }) => entry.id !== id);
  }
}

interface Found {
  of: StockedProduct;
  entries: StockedEntryResponse[];
}

const isOfProduct = (status: Status): boolean => status === 'BELOW_MIN' || status === 'OUT_OF_STOCK';

/**
 * What every filter but the status leaves (StockOverviewFilter: `productId` is one of products, `stockEntryId` one of
 * entries); one of entries leaves out products without stock (D60 f).
 */
function matching(state: StockState, params: URLSearchParams): Found[] {
  const ids = (name: string): number[] => params.getAll(name).map(Number);
  const [q, group, location, type, store] = ['q', 'productGroupId', 'locationId', 'locationType', 'storeId']
    .map((name) => params.get(name));
  const states = ids('stateId');
  const withoutState = params.get('withoutState') === 'true';
  const keys = ids('keyId');
  const [productId, stockEntryId] = ['productId', 'stockEntryId'].map((name) => params.get(name));
  const filtersEntries = [location, type, store, stockEntryId].some((value) => value !== null) || withoutState
    || states.length > 0;
  return state.products
    .filter((of) => ((q ?? '') === '' || comparisonKey(of.product.name).includes(comparisonKey(q ?? '')) || of.barcodes.includes(q ?? ''))
      && (productId === null || of.product.id === Number(productId))
      && (group === null || of.productGroup?.id === Number(group))
      && (keys.length === 0 || of.tags.some(({ id }) => keys.includes(id))))
    .map((of) => ({ of, entries: of.entries.filter(({ entry, locationType }) =>
      (stockEntryId === null || entry.id === Number(stockEntryId))
      && (location === null || entry.location.id === Number(location)) && (type === null || locationType === type)
      && (store === null || entry.store?.id === Number(store))
      && ((!withoutState && states.length === 0) || (entry.state === undefined ? withoutState : states.includes(entry.state.id)))) }))
    .filter(({ entries }) => entries.length > 0 || !filtersEntries);
}

/** D60 (e), (f), W03.5: one of the statuses; a product without stock only if one that is asked for is its own. */
function withStatus(found: Found[], statuses: readonly Status[]): Found[] {
  return found.flatMap(({ of, entries }) => {
    if (statuses.length === 0) {
      return entries.length > 0 ? [{ of, entries }] : [];
    }
    if (of.statuses.some((status) => statuses.includes(status))) {
      return [{ of, entries }];
    }
    const left = entries.filter((entry) => entry.statuses.some((status) => statuses.includes(status)));
    return left.length > 0 ? [{ of, entries: left }] : [];
  });
}

/** D60 (g): for the other filters, as if no status were chosen. */
const countsOf = (found: Found[]): StockOverviewResponse['statusCounts'] => STOCK_STATUSES.map((status) => ({ status,
  count: isOfProduct(status) ? found.filter(({ of }) => of.statuses.includes(status)).length
    : found.flatMap(({ entries }) => entries).filter(({ statuses }) => statuses.includes(status)).length }));

const sum = (values: readonly number[]): number => Number(values.reduce((total, value) => total + value, 0).toFixed(4));
const earliest = (dates: readonly (string | undefined)[]): string | undefined =>
  dates.flatMap((date) => date ?? []).sort()[0];

function rowOf({ of, entries }: Found): Row {
  const amountOf = (part: readonly StockedEntryResponse[]): Amount => {
    const second = part.length === 1 ? part[0]?.entry.stockAmount.second : part.length === of.entries.length ? of.second : undefined;
    return { amount: sum(part.map(({ entry }) => entry.stockAmount.amount)), unit: of.unit, ...(second === undefined ? {} : { second }) };
  };
  const states = new Map(entries.map(({ entry }) => [entry.state?.id, entry.state]));
  const dueDate = earliest(entries.map(({ entry }) => entry.dueDate));
  const chillFrom = earliest(entries.map(({ entry, locationType }) => (locationType === 'NORMAL' ? entry.chillFrom : undefined)));
  return {
    product: of.product, kind: of.kind, tags: of.tags, active: of.active, stockTracked: true,
    ...(of.productGroup === undefined ? {} : { productGroup: of.productGroup }),
    ...(of.minimumStock === undefined ? {} : { minimumStock: of.minimumStock }),
    statuses: STOCK_STATUSES.filter((status) => of.statuses.includes(status)
      || entries.some((entry) => entry.statuses.includes(status))),
    stockAmount: amountOf(entries), totalAmount: amountOf(of.entries), entries, value: sum(entries.map(({ stockValue }) => stockValue)),
    amountsByState: [...states].sort(([left], [right]) => (left ?? 0) - (right ?? 0)).map(([id, state]) => ({
      ...(state === undefined ? {} : { state }), stockAmount: amountOf(entries.filter(({ entry }) => entry.state?.id === id)) })),
    ...(dueDate === undefined ? {} : { dueDate }), ...(chillFrom === undefined ? {} : { chillFrom }),
  };
}

const SORT_KEYS: Record<string, (row: Row) => string | number | undefined> = {
  product: (row) => comparisonKey(row.product.name),
  productGroup: (row) => (row.productGroup === undefined ? undefined : comparisonKey(row.productGroup.name)),
  location: (row) => row.entries.map(({ entry }) => comparisonKey(entry.location.name)).sort()[0],
  amount: (row) => row.stockAmount.amount, dueDate: (row) => row.dueDate, chillFrom: (row) => row.chillFrom,
  value: (row) => row.value, id: (row) => row.entries[0]?.entry.id ?? row.product.id,
};

/** By the first criterion, then in the order of the entries (due date); rows without a value come last either way. */
function sorted(rows: Row[], keyOf: (row: Row) => string | number | undefined, descending: boolean): Row[] {
  return [...rows].sort((left, right) => {
    const [a, b] = [keyOf(left), keyOf(right)];
    if (a === undefined || b === undefined || a === b) {
      return Number(a === undefined) - Number(b === undefined);
    }
    return (a < b ? -1 : 1) * (descending ? -1 : 1);
  });
}

export function installStockServer(server: FakeServer, state: StockState): StockState {
  server.on('GET', STOCK_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const [field = 'product', direction] = (params.get('sort') ?? 'product').split(',');
    const keyOf = SORT_KEYS[field];
    if (keyOf === undefined) {
      return invalid({ field: 'sort', code: 'NOT_SORTABLE', args: [field] });
    }
    const statuses = params.getAll('status') as Status[];
    if (statuses.some((status) => !STOCK_STATUSES.includes(status))) {
      return invalid({ field: 'status', code: 'INVALID' });
    }
    const found = matching(state, params);
    const left = withStatus(found, statuses);
    const rows = sorted(left.flatMap(({ of, entries }) => (params.get('grouped') === 'false' && entries.length > 0
      ? entries.map((entry) => rowOf({ of, entries: [entry] })) : [rowOf({ of, entries })])), keyOf, direction === 'desc');
    const page = Number(params.get('page') ?? 0);
    const size = Number(params.get('size') ?? 50);
    const shown = left.flatMap(({ entries }) => entries);
    const unpriced = (known: boolean): number => left.filter(({ of }) => (of.lastPrice !== undefined) === known)
      .flatMap(({ entries }) => entries).filter(({ entry }) => entry.value === undefined).length;
    const answer: StockOverviewResponse = {
      content: rows.slice(page * size, (page + 1) * size), page, size, totalElements: rows.length, statusCounts: countsOf(found),
      totals: { products: left.length, entries: shown.length, value: sum(shown.map(({ stockValue }) => stockValue)),
        entriesAtLastPrice: unpriced(true), entriesWithoutPrice: unpriced(false) },
    };
    return jsonResponse(answer);
  });
  return state;
}
