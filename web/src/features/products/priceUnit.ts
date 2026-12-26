import { api, call, type UnitResponse } from '@/api';
import { loadAllPages } from '@/shared/list';
import type { PriceHistory } from './pricesApi';

/**
 * W04.9: below this the four decimals of a price hold fewer than three digits that count, so that prices which differ
 * look the same and a chart would show the rounding.
 */
const SMALLEST_TELLING_PRICE = 0.1;
const LARGER_BY = 1000;
/** The kinds of units in which packages of every size compare. */
export const MEASURES: readonly UnitResponse['kind'][] = ['WEIGHT', 'VOLUME'];

/** Whether the prices that count are too small to be told apart in the unit of the history. */
export function arePricesTooSmall({ statistics }: PriceHistory): boolean {
  return statistics !== undefined && statistics.highest > 0 && statistics.highest < SMALLEST_TELLING_PRICE;
}

/** The active measure of the same kind of which one is 1,000 of the given one by a global conversion: kg for g, l for ml. */
export async function findLargerUnit(units: readonly UnitResponse[], unitId: number, signal: AbortSignal):
  Promise<UnitResponse | undefined> {
  const kind = units.find(({ id }) => id === unitId)?.kind;
  if (kind === undefined || !MEASURES.includes(kind)) {
    return undefined;
  }
  const conversions = await loadAllPages((paging) => call(api.listUnitConversions({
    query: { ...paging, scope: 'GLOBAL', unitId }, signal })));
  const larger = new Set(conversions.flatMap(({ fromUnit, toUnit, factor }) => [
    ...(toUnit.id === unitId && factor === LARGER_BY ? [fromUnit.id] : []),
    ...(fromUnit.id === unitId && factor === 1 / LARGER_BY ? [toUnit.id] : []),
  ]));
  return units.find((unit) => unit.active && unit.kind === kind && larger.has(unit.id));
}
