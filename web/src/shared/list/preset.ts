import {
  isEmptyFilterValue, restoreFilterValue, TEXT_FILTER_MAX_LENGTH, type FilterDefinitions, type ListFilter,
} from './filters';

/** The query of an address, as the router gives it (`route.query`). */
export type PresetQuery = Readonly<Record<string, string | null | readonly (string | null)[] | undefined>>;

export interface ListPreset {
  filters: Record<string, unknown>;
  search: string;
}

/**
 * What `preset` of a list gives: the query of the address, or `'unfiltered'` where the address names what the list shows by
 * something that is no filter (one booking): no filter is set then, the user's own ones neither.
 */
export type PresetSource = PresetQuery | 'unfiltered';

/** The names of filters in the address where they differ from their keys (`{ product: 'productId' }`). */
export type PresetNames<F extends FilterDefinitions = FilterDefinitions> = Readonly<Partial<Record<keyof F & string, string>>>;

const KINDS: readonly ListFilter['kind'][] = ['text', 'choice', 'multiChoice', 'record'];

/** The search text beside the filters, which are called by their keys. */
const SEARCH = 'search';

/**
 * W02.1: the filters an address asks a list for (`/stock?status=EXPIRED&status=EXPIRING&search=Milk`): the key of a filter of
 * the kinds text, choice, multi-choice and record (its id), or its name in `names`, with its value, for a multi-choice filter
 * once per value, and `search`. Whatever does not fit the filters is left out, as in a remembered view, but not a record the
 * user cannot choose (`choosable`); `undefined`: the address asks for nothing.
 */
export function presetOf(query: PresetSource, definitions: FilterDefinitions, hasSearch: boolean, names: PresetNames = {},
): ListPreset | undefined {
  if (query === 'unfiltered') {
    return { filters: {}, search: '' };
  }
  const valuesOf = (key: string): string[] => [query[key] ?? []].flat().filter((value) => value !== null);
  const filters = Object.fromEntries(Object.entries(definitions).flatMap(([key, filter]) => {
    const asked = valuesOf(names[key] ?? key);
    if (asked.length === 0 || !KINDS.includes(filter.kind)) {
      return [];
    }
    const value = restoreFilterValue(filter, filter.kind === 'multiChoice' ? asked : asked[0]);
    return value === undefined || isEmptyFilterValue(filter, value) ? [] : [[key, value]];
  }));
  const search = hasSearch ? (valuesOf(SEARCH)[0] ?? '').slice(0, TEXT_FILTER_MAX_LENGTH) : '';
  return Object.keys(filters).length === 0 && search === '' ? undefined : { filters, search };
}
