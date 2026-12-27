import { watch } from 'vue';
import { useSessionStore } from '@/app/stores/session';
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

const LABELS = {
  location: textKey('web.stock.location'), group: textKey('web.stock.productGroup'), state: textKey('web.stock.state'),
  store: textKey('web.stock.store'), tags: textKey('web.stock.tags'),
};

/**
 * FM-S-5, W03.1: the filters of the overview. Locations, product groups, states and stores are readable only with
 * MASTERDATA_READ: who lacks it gets the filters that need none of them.
 *
 * @param counts what the server last counted for each status (D60 g)
 */
export function useStockFilters(counts: () => StockOverview['statusCounts'] | undefined) {
  const { t } = useText();
  const format = useFormat();
  const session = useSessionStore();
  const mayReadRecords = (): boolean => session.holdsAny(['MASTERDATA_READ']);
  /** Follows the permission: read again when it comes or goes while the page is open. */
  function records(load: (signal: AbortSignal) => Promise<Named[]>): ReferenceList<Named> {
    const list = useReferenceList<Named>((signal) => (mayReadRecords() ? load(signal) : Promise.resolve([])));
    watch(mayReadRecords, () => void list.refresh());
    return list;
  }
  const lists = {
    location: records(loadLocations), group: records(loadProductGroups), state: records(loadStates),
    store: records(loadStores), tags: useReferenceList<Named>(loadTags),
  };

  const optionsOf = (name: keyof typeof lists): readonly ChoiceOption[] => (lists[name].records.value ?? [])
    .map(({ id, name: called, active, color }) => ({ value: String(id),
      label: active ? called : t('web.stock.inactiveChoice', [called]), ...(color === undefined ? {} : { color }) }));
  /** "Without state" needs no state to be read; it is there before them, and also when they cannot be loaded. */
  const stateOptions = (): readonly ChoiceOption[] =>
    [{ value: WITHOUT_STATE, label: t('web.stock.withoutState') }, ...optionsOf('state')];

  function statusOptions(): readonly ChoiceOption[] {
    return STOCK_STATUSES.map((status) => {
      const label = t(enumKey('StockStatus', status));
      const count = counts()?.find((entry) => entry.status === status)?.count;
      return { value: status, label: count === undefined ? label : t('web.stock.counted', [label, format.number(count)]) };
    });
  }

  const filters = {
    location: { ...choiceFilter(LABELS.location, () => optionsOf('location')), offered: mayReadRecords },
    locationType: choiceFilter(textKey('web.stock.locationType'),
      () => LOCATION_TYPES.map((type) => ({ value: type, label: t(enumKey('LocationType', type)) }))),
    group: { ...choiceFilter(LABELS.group, () => optionsOf('group')), offered: mayReadRecords },
    state: { ...multiChoiceFilter(LABELS.state, stateOptions), complete: () => lists.state.records.value !== undefined },
    store: { ...choiceFilter(LABELS.store, () => optionsOf('store')), offered: mayReadRecords },
    tags: multiChoiceFilter(LABELS.tags, () => optionsOf('tags')),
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
