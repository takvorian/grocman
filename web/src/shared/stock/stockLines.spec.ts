import { describe, expect, it } from 'vitest';
import { COOKED, GRAM, stockedEntry } from '@/test/stock/stockServer';
import type { StockedEntry, StockRow } from './stockApi';
import { Arranged, chillFromOf, isUnmergeable, linesOf, locationsOf, mergeableOf, partsOf, productsOf, type StockLine } from './stockLines';

const RICE = { id: 21, name: 'Rice' };
const OATS = { id: 22, name: 'Oats' };
const amount = { amount: 100, unit: GRAM };

const row = (product: { id: number; name: string }, ...entries: StockedEntry[]): StockRow => ({ product, kind: 'FOOD',
  tags: [], active: true, stockTracked: true, statuses: [], stockAmount: amount, totalAmount: amount, amountsByState: [],
  value: 0, entries });
const entry = (id: number, of = RICE, more = {}): StockedEntry => stockedEntry(id, of, 'Pantry', amount, more);
const marked = (of: StockRow): StockLine[] => linesOf([of], Arranged.BY_PRODUCT).flatMap((line) => [line, ...partsOf(line)]);

describe('the lines of the overview (W03.2)', () => {
  it('W03.2: a product and its entries have keys of their own, also when their numbers are the same', () => {
    const lines = marked(row(RICE, entry(21), entry(22)));
    expect(lines.map(({ key }) => key)).toEqual(['product-21', 'entry-21', 'entry-22']);
    expect(linesOf([row(RICE, entry(21)), row(OATS)], Arranged.BY_ENTRY).map(({ key }) => key))
      .toEqual(['entry-21', 'product-22']); // a product without stock has no entry
  });

  it('W03.2: a place that holds several entries is named once', () => {
    const [line] = linesOf([row(RICE, entry(1), entry(2), stockedEntry(3, RICE, 'Fridge', amount))], Arranged.BY_PRODUCT);
    expect(locationsOf(line as StockLine)).toBe('Pantry, Fridge');
  });

  it('FM-CH-3: an entry that is chilled already has no date to chill it from', () => {
    const chillFrom = '2026-12-20';
    const parts = partsOf(linesOf([row(RICE, entry(1, RICE, { chillFrom }),
      stockedEntry(2, RICE, 'Fridge', amount, { chillFrom }))], Arranged.BY_PRODUCT)[0] as StockLine);
    expect(parts.map(chillFromOf)).toEqual([chillFrom, undefined]);
  });
});

describe('what marked lines can be used for', () => {
  it('W03.4, W20.3: marked entries of which no two go together are told from too few', () => {
    expect(isUnmergeable(marked(row(RICE, entry(1))))).toBe(false);
    expect(isUnmergeable(marked(row(RICE, entry(1), entry(2, RICE, { state: COOKED }))))).toBe(true);
    expect(isUnmergeable(marked(row(RICE, entry(1), entry(2), entry(3, RICE, { state: COOKED }))))).toBe(false);
    expect(isUnmergeable(linesOf([row(RICE), row(OATS)], Arranged.BY_PRODUCT))).toBe(false); // products, not entries
  });

  it('W03.4: at least two marked entries of one product in one state can be merged', () => {
    const cooked = { state: COOKED };
    const groups = mergeableOf([...marked(row(RICE, entry(1), entry(2, RICE, cooked), entry(3), entry(4, RICE, cooked))),
      ...marked(row(OATS, entry(5, OATS)))]);
    expect(groups.map(({ entries }) => entries.map((of) => of.entry.id))).toEqual([[1, 3], [2, 4]]);
    expect(mergeableOf(marked(row(RICE, entry(1), entry(2, RICE, cooked))))).toEqual([]); // different states
    expect(mergeableOf([...marked(row(RICE, entry(1))), ...marked(row(OATS, entry(5, OATS)))])).toEqual([]);
  });

  it('W03.8: a product is printed once, however many of its lines are marked', () => {
    expect(productsOf([...marked(row(RICE, entry(1), entry(2))), ...marked(row(OATS))])).toEqual([RICE, OATS]);
  });
});
