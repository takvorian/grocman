import { computed, type ComputedRef } from 'vue';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { PRODUCT_KINDS } from '@/shared/i18n/dynamicKeys';
import { booleanFilter, choiceFilter, type FilterValues } from '@/shared/list';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import { loadLocations, loadParentProducts, loadProductGroups, loadStores, loadTags } from './productsApi';

type Named = { id: number; name: string; active: boolean };
type FilterName = 'group' | 'tag' | 'location' | 'store' | 'parent';
type FilterLists = Record<FilterName, ReferenceList<Named>>;

/** The records the filters of the list choose from (W00.6, FM-K-4). */
export interface ProductFilterChoices extends CombinedFailure {
  /** The records of a filter; inactive ones too, as products may still have them. */
  options(filter: FilterName): readonly ChoiceOption[];
}

export interface CombinedFailure {
  /** The lists that could not be loaded, for one `<ReferenceFailure>`: "try again" loads only those. */
  readonly failure: Pick<ReferenceList<unknown>, 'failed' | 'loading' | 'load'>;
  /** The labels of those lists. */
  readonly failedLabels: ComputedRef<string>;
}

export function useCombinedFailure(lists: readonly { label: TextKey; list: ReferenceList<unknown> }[]): CombinedFailure {
  const { t } = useText();
  const failed = computed(() => lists.filter(({ list }) => list.failed.value));
  return {
    failure: {
      failed: computed(() => failed.value.length > 0),
      loading: computed(() => failed.value.some(({ list }) => list.loading.value)),
      load: async () => {
        await Promise.all(failed.value.map(({ list }) => list.load()));
      },
    },
    failedLabels: computed(() => failed.value.map(({ label }) => t(label)).join(', ')),
  };
}

const LABELS: Readonly<Record<FilterName, TextKey>> = {
  group: textKey('web.products.group'), tag: textKey('web.products.tags.filter'),
  location: textKey('web.products.storage.defaultLocation'), store: textKey('web.products.store'),
  parent: textKey('web.products.parent'),
};

/** `given`: lists the page has read already for something else. */
export function useProductFilterChoices(given?: FilterLists): ProductFilterChoices {
  const { t } = useText();
  const lists: FilterLists = given ?? {
    group: useReferenceList(loadProductGroups), tag: useReferenceList(loadTags),
    location: useReferenceList(loadLocations), store: useReferenceList(loadStores),
    parent: useReferenceList(loadParentProducts),
  };

  return {
    options: (filter) => (lists[filter].records.value ?? []).map(({ id, name, active }) => ({ value: String(id),
      label: active ? name : t('web.products.choice.inactive', [name]) })),
    ...useCombinedFailure((Object.keys(LABELS) as FilterName[]).map((name) => ({ label: LABELS[name], list: lists[name] }))),
  };
}

/** W00.6: the filters of `GET /products`, the same for every list of products. */
export function useProductFilters(choices: ProductFilterChoices) {
  const { t } = useText();
  const records = (filter: FilterName) => choiceFilter(LABELS[filter], () => choices.options(filter));
  return {
    active: booleanFilter(textKey('web.products.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
    group: records('group'),
    tag: records('tag'),
    location: records('location'),
    store: records('store'),
    stockTracked: booleanFilter(textKey('web.products.stockTracked'),
      { yes: textKey('web.products.filter.tracked'), no: textKey('web.products.filter.notTracked') }),
    kind: choiceFilter(textKey('web.products.kind'),
      () => PRODUCT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('ProductKind', kind)) }))),
    topLevel: booleanFilter(textKey('web.products.filter.level'),
      { yes: textKey('web.products.filter.topLevel'), no: textKey('web.products.filter.children') }),
    parent: records('parent'),
  };
}

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));

/** The parameters of `GET /products` for the search and the filters of a list. */
export function productFilterParams({ search, filters }: {
  search: string; filters: FilterValues<ReturnType<typeof useProductFilters>>;
}) {
  return {
    q: search || undefined,
    active: filters.active ?? undefined,
    kind: PRODUCT_KINDS.find((kind) => kind === filters.kind),
    productGroupId: idOf(filters.group),
    parentProductId: idOf(filters.parent),
    topLevel: filters.topLevel ?? undefined,
    keyId: idOf(filters.tag),
    locationId: idOf(filters.location),
    storeId: idOf(filters.store),
    stockTracked: filters.stockTracked ?? undefined,
  };
}
