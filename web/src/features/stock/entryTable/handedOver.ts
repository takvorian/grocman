/** W06.6: what the stock page has in its filters, as far as the table of entries knows them. */
interface StockFilters {
  readonly location: string;
  readonly state: readonly string[];
}

/**
 * The address filters the stock page hands over: the location, and the state if exactly one is chosen. The endpoint of the table takes one
 * state and none that means "without state" (`none`, no id); it knows no other filter of the overview.
 */
export function entryTableFilters({ location, state }: StockFilters): Record<string, string> {
  const [only = ''] = state.length === 1 ? state : [];
  return { ...(location === '' ? {} : { location }), ...(/^\d+$/.test(only) ? { state: only } : {}) };
}
