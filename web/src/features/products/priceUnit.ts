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

/**
 * Whether a price the history shows, counted or excluded, is too small to be told from others in its unit. A single
 * larger one, such as a typing error, does not make the small ones readable; a price of 0 is the same in every unit.
 */
export function arePricesTooSmall({ entries }: PriceHistory): boolean {
  return entries.some(({ price = 0 }) => price > 0 && price < SMALLEST_TELLING_PRICE);
}

/** The active measures of the same kind that a global conversion makes larger than a unit, with how many times. */
export async function loadLargerUnits(units: readonly UnitResponse[], unitId: number, signal: AbortSignal):
  Promise<Map<UnitResponse, number>> {
  const kind = units.find(({ id }) => id === unitId)?.kind;
  if (kind === undefined || !MEASURES.includes(kind)) {
    return new Map();
  }
  const conversions = await loadAllPages((paging) => call(api.listUnitConversions({
    query: { ...paging, scope: 'GLOBAL', unitId }, signal })));
  const times = new Map(conversions.map(({ fromUnit, toUnit, factor }) => (toUnit.id === unitId ? [fromUnit.id, factor]
    : [toUnit.id, 1 / factor])));
  return new Map(units.filter((unit) => unit.active && unit.kind === kind)
    .map((unit) => [unit, times.get(unit.id) ?? 0] as const).filter(([, factor]) => factor > 1));
}

/**
 * The one of which 1 is 1,000 of the smaller unit: kg for g, l for ml; the first by name when there are several, the
 * order of `loadAllUnits`. The backend chooses alike for the average price of a product (`ReadablePriceUnits`): change
 * both together.
 */
export function thousandfold(larger: ReadonlyMap<UnitResponse, number>): UnitResponse | undefined {
  return [...larger].find(([, factor]) => factor === LARGER_BY)?.[0];
}
