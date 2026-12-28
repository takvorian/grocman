import type { StockAmount, StockedEntry, StockRow, StockStatus } from './stockApi';

/** W03.2: how the overview is arranged; the values are remembered. */
export const Arranged = { BY_PRODUCT: 'products', BY_ENTRY: 'entries' } as const;

/**
 * A line of the overview: a product with its entries, one entry (or a product without any) when the list is not grouped, or
 * an entry unfolded below its product (`isPart`). What it shows is what the server says of exactly that; nothing is added up.
 */
export interface StockLine {
  key: string;
  row: StockRow;
  entry?: StockedEntry;
  isPart: boolean;
}

const entryKey = ({ entry }: StockedEntry): string => `entry-${entry.id}`;

export function linesOf(rows: readonly StockRow[], arrangement: string | undefined): StockLine[] {
  return rows.map((row) => {
    const entry = arrangement === Arranged.BY_ENTRY ? row.entries[0] : undefined;
    return entry === undefined ? { key: `product-${row.product.id}`, row, isPart: false }
      : { key: entryKey(entry), row, entry, isPart: false };
  });
}

/** The entries of a product, in the order of the server: by due date (D60 h). */
export function partsOf({ row, entry }: StockLine): StockLine[] {
  return entry === undefined ? row.entries.map((part) => ({ key: entryKey(part), row, entry: part, isPart: true })) : [];
}

/** The entry of a part, whose row is about more than it. */
const partOf = ({ entry, isPart }: StockLine): StockedEntry | undefined => (isPart ? entry : undefined);

export const amountOf = (line: StockLine): StockAmount => partOf(line)?.entry.stockAmount ?? line.row.stockAmount;
export const valueOf = (line: StockLine): number => partOf(line)?.stockValue ?? line.row.value;
export const statusesOf = (line: StockLine): readonly StockStatus[] => partOf(line)?.statuses ?? line.row.statuses;
export function dueDateOf(line: StockLine): string | undefined {
  const part = partOf(line);
  return part === undefined ? line.row.dueDate : part.entry.dueDate;
}

/** The entries a line shows. */
export const entriesOf = ({ row, entry }: StockLine): readonly StockedEntry[] => (entry === undefined ? row.entries : [entry]);

/** FM-CH-3: a place that chills; the date from which the stock is to be chilled has no meaning there. */
export const isChilled = ({ entry, locationType }: StockedEntry): boolean => entry.chillFrom !== undefined
  && locationType !== 'NORMAL';

/** As the server gives it for a row: only of stock that is not chilled yet. */
export function chillFromOf(line: StockLine): string | undefined {
  const part = partOf(line);
  if (part === undefined) {
    return line.row.chillFrom;
  }
  return isChilled(part) ? undefined : part.entry.chillFrom;
}

/** The places of a line, each once. */
export function locationsOf(line: StockLine): string {
  return namesOf(entriesOf(line).map(({ entry: { location } }) => location));
}

/** The states of a line, each once; nothing for stock without a state. */
export function statesOf(line: StockLine): string {
  return namesOf(entriesOf(line).map(({ entry: { state } }) => state));
}

export function storesOf(line: StockLine): string {
  return namesOf(entriesOf(line).map(({ entry: { store } }) => store));
}

function namesOf(records: readonly ({ id: number; name: string } | undefined)[]): string {
  return [...new Map(records.flatMap((record) => (record === undefined ? [] : [[record.id, record.name]])))
    .values()].join(', ');
}

/** W03.4: marked entries that can be merged: at least two of one product in one state. */
export interface MergeableEntries {
  row: StockRow;
  entries: readonly StockedEntry[];
}

const MERGE_AT_LEAST = 2;

export function mergeableOf(marked: readonly StockLine[]): MergeableEntries[] {
  const groups = new Map<string, { row: StockRow; entries: StockedEntry[] }>();
  for (const { row, entry } of marked) {
    if (entry !== undefined) {
      const key = `${row.product.id}/${entry.entry.state?.id ?? ''}`;
      const group = groups.get(key) ?? { row, entries: [] };
      group.entries.push(entry);
      groups.set(key, group);
    }
  }
  return [...groups.values()].filter(({ entries }) => entries.length >= MERGE_AT_LEAST);
}

/** W03.4: several entries are marked, but no two of them go together. */
export const isUnmergeable = (marked: readonly StockLine[]): boolean => mergeableOf(marked).length === 0
  && marked.filter(({ entry }) => entry !== undefined).length >= MERGE_AT_LEAST;

/** W03.8: the products of the marked lines, each once. */
export function productsOf(marked: readonly StockLine[]): StockRow['product'][] {
  return [...new Map(marked.map(({ row: { product } }) => [product.id, product])).values()];
}
