import { computed, type ComputedRef } from 'vue';
import { useText, type TextKey } from '@/shared/i18n';
import type { ReferenceList } from './referenceList';

/** What can fail to load: a `useReferenceList` or a `useReading`. */
type Loadable = Pick<ReferenceList<unknown>, 'failed' | 'loading' | 'load'>;

export interface CombinedFailure {
  /** The lists that could not be loaded, for one `<ReferenceFailure>`: "try again" loads only those. */
  readonly failure: Loadable;
  /** The labels of those lists. */
  readonly failedLabels: ComputedRef<string>;
}

/** Several lists of choices whose failure is said once. */
export function useCombinedFailure(lists: readonly { label: TextKey; list: Loadable }[]): CombinedFailure {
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
