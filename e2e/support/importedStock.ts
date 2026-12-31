import type { Api } from './api';
import type { NamedRecord } from './masterData';

/** What an entry of the stock says of itself, in Grocy or in GrocMan: names and values, dates as `YYYY-MM-DD`. */
export interface StockValues {
  product: string;
  /** In the stock unit. */
  amount: number;
  location: string;
  /** Without one it never expires. */
  dueDate: string | undefined;
  opened: boolean;
  openedOn: string | undefined;
  purchasedOn: string | undefined;
  /** Of one stock unit, as GrocMan shows it. */
  pricePerUnit: number | undefined;
  store: string | undefined;
  note: string | undefined;
}

/** A row of Grocy's stock, and what GrocMan makes of it. */
export interface SourceStock {
  id: number;
  /** Rows of one purchase have the same. */
  purchase: string;
  /** What Grocy has in place of a readable amount. */
  unreadable?: string;
  unit: string;
  /** The number of its location in Grocy, where that is gone. */
  missingLocation?: number;
  /** Its price in Grocy, before anything is rounded. */
  price: number;
  isStoreMissing: boolean;
  isPriceZero: boolean;
  values: StockValues;
}

/** Entries the user has booked on, by their number in Grocy: what is left, and what the last import brought. */
export type Drawn = Readonly<Record<number, { left: number; imported: number }>>;

/** What an import finds of the stock in GrocMan. */
export interface StockSituation {
  /** What earlier imports brought and is still there, by its number in Grocy. */
  present: ReadonlyMap<number, StockValues>;
  /** What one stock unit of them cost in Grocy, by the same number: GrocMan shows prices only rounded. */
  prices: ReadonlyMap<number, number>;
  drawn?: Drawn;
  /** Before the very first import of stock: the products that have some in GrocMan. */
  alreadyThere?: ReadonlySet<string> | undefined;
}

export interface Saying {
  level: 'INFO' | 'WARNING';
  entity: 'STOCK_ENTRY' | 'PRODUCT';
  code: string;
  about: string[];
}

export type StockOutcome = 'created' | 'updated' | 'unchanged' | 'skipped';

interface StoredEntry {
  externalRef?: string;
  product: NamedRecord;
  stockAmount: { amount: number };
  location: NamedRecord;
  dueDate?: string;
  opened: boolean;
  openedOn?: string;
  purchasedOn?: string;
  pricePerUnit?: number;
  store?: NamedRecord;
  note?: string;
}

/** The currency of a fresh installation. */
const CURRENCY = 'EUR';
/** GrocMan shows prices, and rounds values, to 4 decimals. */
const PRICE_SCALE = 10_000;

export function roundedPrice(value: number): number {
  return Math.round(value * PRICE_SCALE) / PRICE_SCALE;
}

/** What imports have brought and is still in stock. */
export async function importedStock(api: Api): Promise<ReadonlyMap<number, StockValues>> {
  const entries = await api.getAll<StoredEntry>('/stock-entries', { open: true });
  return new Map(entries.filter(({ externalRef }) => externalRef !== undefined).map((entry) => [
    Number(entry.externalRef), { product: entry.product.name, amount: entry.stockAmount.amount,
      location: entry.location.name, dueDate: entry.dueDate, opened: entry.opened, openedOn: entry.openedOn,
      purchasedOn: entry.purchasedOn, pricePerUnit: entry.pricePerUnit, store: entry.store?.name,
      note: entry.note }]));
}

interface Contradiction {
  row: SourceStock;
  present: number;
  missing: number;
}

function firstBelowZero(rows: readonly SourceStock[]): number {
  return Math.min(...rows.filter(({ values }) => values.amount < 0).map(({ id }) => id));
}

/**
 * FM-IMP-3, D86 (f): rows of one purchase at one location of which some are below 0 become one entry with what remains
 * and with everything else of the first row below 0, which is the one that should have stayed. No household has less
 * than nothing left.
 */
function setOff(rows: readonly SourceStock[]): { taken: SourceStock[]; contradictions: Contradiction[] } {
  const taken: SourceStock[] = [];
  const contradictions: Contradiction[] = [];
  for (const row of rows) {
    const together = rows.filter(({ purchase, values }) =>
      purchase === row.purchase && values.location === row.values.location);
    const sumOf = (isBelow: boolean): number => together.map(({ values }) => values.amount)
      .filter((amount) => amount < 0 === isBelow).reduce((sum, amount) => sum + amount, 0);
    const [present, missing] = [sumOf(false), sumOf(true)];
    if (missing === 0) {
      taken.push(row);
    } else if (row.id === firstBelowZero(together)) {
      if (present + missing <= 0) {
        throw new Error(`Nobody has said what an import makes of row ${row.id}, of which nothing is left`);
      }
      taken.push({ ...row, values: { ...row.values, amount: present + missing } });
      contradictions.push({ row, present, missing });
    }
  }
  return { taken, contradictions };
}

/** What the import of the stock leaves in GrocMan of these rows, apart from what the user has booked on. */
export function stockAfterwards(rows: readonly SourceStock[]): Map<number, StockValues> {
  const readable = rows.filter(({ unreadable }) => unreadable === undefined);
  return new Map(setOff(readable).taken.map(({ id, values }) => [id, values]));
}

const isSame = (one: StockValues, other: StockValues): boolean =>
  (Object.keys(one) as (keyof StockValues)[]).every((name) => one[name] === other[name]);

const about = (level: Saying['level'], code: string, ...words: string[]): Saying =>
  ({ level, entity: 'STOCK_ENTRY', code, about: words });

/** What an import that updates does with the stock, and says of it, one after the other (D86). */
export function planStock(rows: readonly SourceStock[], situation: StockSituation,
  moment: 'preview' | 'run'): { outcomes: StockOutcome[]; said: Saying[] } {
  const { present, prices, drawn = {}, alreadyThere } = situation;
  const said: Saying[] = [];
  const unreadable = rows.filter((row) => row.unreadable !== undefined);
  const { taken, contradictions } = setOff(rows.filter((row) => row.unreadable === undefined));
  const outcomes: StockOutcome[] = rows.slice(taken.length).map(() => 'skipped');
  const worth = { created: 0, updated: 0, closed: 0 };
  const number = { created: 0, updated: 0, closed: 0 };
  const count = (what: keyof typeof worth, value: number): void => {
    worth[what] += value;
    number[what] += 1;
  };
  const worthBefore = (id: number, { product, amount, pricePerUnit }: StockValues): number => {
    const price = pricePerUnit === undefined ? 0 : prices.get(id);
    if (price === undefined) {
      throw new Error(`Nobody has said what entry ${id} of "${product}" cost before it was rounded`);
    }
    return price * amount;
  };

  said.push(...unreadable.map(({ values, unreadable: sent = '' }) =>
    about('WARNING', 'STOCK_AMOUNT_NOT_READABLE', values.product, sent)));
  if (moment === 'run') {
    said.push(...contradictions.map(({ row: { values, unit }, present: there, missing }) => about('WARNING',
      'STOCK_NEGATIVE', values.product, values.location, String(there), String(missing), unit,
      String(there + missing))));
  } else if (contradictions.length > 0) {
    said.push(about('WARNING', 'STOCK_NEGATIVE_COUNT', String(contradictions.length)));
  }
  for (const { id, unit, values } of taken) {
    const [booked, before] = [drawn[id], present.get(id)];
    if (booked !== undefined) {
      outcomes.push('skipped');
      const isAsBefore = booked.imported === values.amount;
      said.push(about(isAsBefore ? 'INFO' : 'WARNING', isAsBefore ? 'STOCK_KEPT' : 'STOCK_KEPT_CHANGED',
        values.product, String(booked.left), unit, String(values.amount), unit));
    } else if (before === undefined) {
      outcomes.push('created');
    } else {
      outcomes.push(isSame(values, before) ? 'unchanged' : 'updated');
    }
  }
  const following = taken.filter(({ id }) => drawn[id] === undefined);
  for (const { id, price, values, missingLocation } of following) {
    const before = present.get(id);
    if (before === undefined) {
      count('created', price * values.amount);
    } else if (!isSame(values, before)) {
      count('updated', price * values.amount - worthBefore(id, before));
    }
    if (missingLocation !== undefined) {
      said.push(about('WARNING', 'STOCK_LOCATION_REPLACED', values.product, String(missingLocation), values.location));
    }
  }

  const numbers = new Set(rows.map(({ id }) => id));
  const unsure = new Set(unreadable.map(({ values }) => values.product));
  const kept = new Map<string, number>();
  for (const [id, before] of [...present].filter(([known]) => !numbers.has(known))) {
    const { product } = before;
    if (unsure.has(product)) { // D86 (m)
      kept.set(product, (kept.get(product) ?? 0) + 1);
    } else {
      outcomes.push('updated');
      count('closed', worthBefore(id, before));
    }
  }
  said.push(...[...kept].map(([product, entries]): Saying =>
    ({ level: 'WARNING', entity: 'PRODUCT', code: 'STOCK_KEPT_UNSURE', about: [product, String(entries)] })));

  const counts: [Saying['level'], string, number][] = [
    ['INFO', 'STOCK_PRICE_ZERO', following.filter(({ isPriceZero }) => isPriceZero).length],
    ['INFO', 'STOCK_STORE_MISSING', following.filter(({ isStoreMissing }) => isStoreMissing).length],
    ['WARNING', 'STOCK_THERE_ALREADY', new Set(following.filter(({ id }) => !present.has(id))
      .map(({ values }) => values.product).filter((product) => alreadyThere?.has(product))).size]];
  said.push(...counts.filter(([, , times]) => times > 0).map(([level, code, times]) =>
    about(level, code, String(times))));
  for (const [what, code] of [['created', 'STOCK_CREATED'], ['updated', 'STOCK_CHANGED'],
    ['closed', 'STOCK_CLOSED']] as const) {
    if (number[what] > 0) {
      said.push(about('INFO', code, String(number[what]), String(roundedPrice(worth[what])), CURRENCY));
    }
  }
  return { outcomes, said };
}
