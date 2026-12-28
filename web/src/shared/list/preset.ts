import { isEmptyFilterValue, restoreFilterValue, TEXT_FILTER_MAX_LENGTH, type FilterDefinitions } from './filters';

/** The query of an address, as the router gives it (`route.query`). */
export type PresetQuery = Readonly<Record<string, string | null | readonly (string | null)[] | undefined>>;

export interface ListPreset {
  filters: Record<string, unknown>;
  search: string;
}

/** The search text beside the filters, which are called by their keys. */
const SEARCH = 'search';

/**
 * W02.1: the filters an address asks a list for (`/stock?status=EXPIRED&status=EXPIRING&search=Milk`): the key of a filter of
 * the kinds text, choice and multi-choice with its value, for a multi-choice filter once per value, and `search`. Whatever
 * does not fit the filters is left out, as in a remembered view; `undefined`: the address asks for nothing.
 */
export function presetOf(query: PresetQuery, definitions: FilterDefinitions, hasSearch: boolean): ListPreset | undefined {
  const valuesOf = (key: string): string[] => [query[key] ?? []].flat().filter((value) => value !== null);
  const filters = Object.fromEntries(Object.entries(definitions).flatMap(([key, filter]) => {
    const asked = valuesOf(key);
    if (asked.length === 0 || !['text', 'choice', 'multiChoice'].includes(filter.kind)) {
      return [];
    }
    const value = restoreFilterValue(filter, filter.kind === 'multiChoice' ? asked : asked[0]);
    return value === undefined || isEmptyFilterValue(filter, value) ? [] : [[key, value]];
  }));
  const search = hasSearch ? (valuesOf(SEARCH)[0] ?? '').slice(0, TEXT_FILTER_MAX_LENGTH) : '';
  return Object.keys(filters).length === 0 && search === '' ? undefined : { filters, search };
}
