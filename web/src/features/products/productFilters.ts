import { computed, type ComputedRef } from 'vue';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import type { ChoiceOption } from '@/shared/ui';
import { loadLocations, loadParentProducts, loadProductGroups, loadStores, loadTags } from './productsApi';

type Named = { id: number; name: string; active: boolean };
type FilterName = 'group' | 'tag' | 'location' | 'store' | 'parent';

/** The records the filters of the list choose from (W00.6, FM-K-4). */
export interface ProductFilterChoices {
  /** The records of a filter; inactive ones too, as products may still have them. */
  options(filter: FilterName): readonly ChoiceOption[];
  /** The filters whose records could not be loaded, for one `<ReferenceFailure>`: "try again" loads only those. */
  readonly failure: Pick<ReferenceList<unknown>, 'failed' | 'loading' | 'load'>;
  /** The labels of those filters. */
  readonly failedLabels: ComputedRef<string>;
}

export function useProductFilterChoices(): ProductFilterChoices {
  const { t } = useText();
  const lists: Record<FilterName, { label: TextKey; list: ReferenceList<Named> }> = {
    group: { label: textKey('web.products.group'), list: useReferenceList(loadProductGroups) },
    tag: { label: textKey('web.products.tags.filter'), list: useReferenceList(loadTags) },
    location: { label: textKey('web.products.storage.defaultLocation'), list: useReferenceList(loadLocations) },
    store: { label: textKey('web.products.store'), list: useReferenceList(loadStores) },
    parent: { label: textKey('web.products.parent'), list: useReferenceList(loadParentProducts) },
  };
  const failed = computed(() => Object.values(lists).filter(({ list }) => list.failed.value));

  return {
    options: (filter) => (lists[filter].list.records.value ?? []).map(({ id, name, active }) => ({ value: String(id),
      label: active ? name : t('web.products.choice.inactive', [name]) })),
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
