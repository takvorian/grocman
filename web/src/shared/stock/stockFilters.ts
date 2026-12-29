import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { LOCATION_TYPES, STOCK_STATUSES } from '@/shared/i18n/dynamicKeys';
import { choiceFilter, multiChoiceFilter, type FilterDefinitions, type FilterValues } from '@/shared/list';
import { useCombinedFailure, useReferenceList, type CombinedFailure, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import {
  loadLocations, loadProductGroups, loadStates, loadStores, loadTags, type StockOverview,
} from './stockApi';

type Named = { id: number; name: string; active: boolean; color?: string };

/** D60 (c): stock without a state, beside the states; no id. */
const WITHOUT_STATE = 'none';

/** Statuses of a product, not of an entry (D60 e). */
const OF_PRODUCT: readonly string[] = ['BELOW_MIN', 'OUT_OF_STOCK'];

const LABELS = {
  location: textKey('web.stock.location'), group: textKey('web.stock.productGroup'), state: textKey('web.stock.state'),
  store: textKey('web.stock.store'), tags: textKey('web.stock.tags'),
};

/**
 * FM-S-5, W03.1: the filters of the overview. Who may read the stock may read what they choose from (D63).
 *
 * @param counts what the server last counted for each status (D60 g)
 * @param ofOneProduct W04.6: what is the same for all stock of a product is no filter then, and its choices are not
 * read
 */
export function useStockFilters(counts: () => StockOverview['statusCounts'] | undefined, ofOneProduct: boolean) {
  const { t } = useText();
  const format = useFormat();
  const ofProducts = (): boolean => !ofOneProduct;
  const forProducts = <T extends Named>(load: (signal: AbortSignal) => Promise<T[]>): ReferenceList<Named> =>
    useReferenceList<Named>(ofOneProduct ? () => Promise.resolve([]) : load);
  const lists = {
    location: useReferenceList<Named>(loadLocations), group: forProducts(loadProductGroups),
    state: useReferenceList<Named>(loadStates), store: useReferenceList<Named>(loadStores), tags: forProducts(loadTags),
  };

  const optionsOf = (name: keyof typeof lists): readonly ChoiceOption[] => (lists[name].records.value ?? [])
    .map(({ id, name: called, active, color }) => ({ value: String(id),
      label: active ? called : t('web.stock.inactiveChoice', [called]), ...(color === undefined ? {} : { color }) }));
  /** "Without state" needs no state to be read; it is there before them, and also when they cannot be loaded. */
  const stateOptions = (): readonly ChoiceOption[] =>
    [{ value: WITHOUT_STATE, label: t('web.stock.withoutState') }, ...optionsOf('state')];

  function statusOptions(): readonly ChoiceOption[] {
    return STOCK_STATUSES.filter((status) => !ofOneProduct || !OF_PRODUCT.includes(status)).map((status) => {
      const label = t(enumKey('StockStatus', status));
      const count = counts()?.find((entry) => entry.status === status)?.count;
      return { value: status, label: count === undefined ? label : t('web.stock.counted', [label, format.number(count)]) };
    });
  }

  const filters = {
    location: choiceFilter(LABELS.location, () => optionsOf('location')),
    locationType: choiceFilter(textKey('web.stock.locationType'),
      () => LOCATION_TYPES.map((type) => ({ value: type, label: t(enumKey('LocationType', type)) }))),
    group: { ...choiceFilter(LABELS.group, () => optionsOf('group')), offered: ofProducts },
    state: { ...multiChoiceFilter(LABELS.state, stateOptions), complete: () => lists.state.records.value !== undefined },
    store: choiceFilter(LABELS.store, () => optionsOf('store')),
    tags: { ...multiChoiceFilter(LABELS.tags, () => optionsOf('tags')), offered: ofProducts },
    status: multiChoiceFilter(textKey('web.stock.status'), statusOptions, { open: true }),
  } satisfies FilterDefinitions;

  const choices: CombinedFailure = useCombinedFailure((Object.keys(lists) as (keyof typeof lists)[])
    .map((name) => ({ label: LABELS[name], list: lists[name] })));
  return { filters, choices };
}

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));
const anyOf = <T>(values: readonly T[]): T[] | undefined => (values.length === 0 ? undefined : [...values]);

/** The parameters of `GET /stock` for the search and the filters. */
export function stockFilterParams({ search, filters }: {
  search: string; filters: FilterValues<ReturnType<typeof useStockFilters>['filters']>;
}) {
  return {
    q: search || undefined,
    locationId: idOf(filters.location),
    locationType: LOCATION_TYPES.find((type) => type === filters.locationType),
    productGroupId: idOf(filters.group),
    stateId: anyOf(filters.state.filter((state) => state !== WITHOUT_STATE).map(Number)),
    withoutState: filters.state.includes(WITHOUT_STATE) || undefined,
    storeId: idOf(filters.store),
    keyId: anyOf(filters.tags.map(Number)),
    status: anyOf(STOCK_STATUSES.filter((status) => filters.status.includes(status))),
  };
}
