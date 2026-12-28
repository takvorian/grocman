import { watch } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { useAnnouncer, type Announcer } from '@/shared/ui';
import { countTextOf } from './arrangement';
import type { FilterDefinitions } from './filters';
import type { ListView } from './useListView';

/** Announced politely after each completed load (screen readers), not while typing; the same count again too. */
export function useLoadAnnouncer<Row, F extends FilterDefinitions, S extends string, C>(
  list: ListView<Row, F, S, C>): Announcer {
  const { t } = useText();
  const format = useFormat();
  const announcer = useAnnouncer();
  watch(() => list.status.value === 'ready' && !list.loading.value, (loaded) => {
    if (loaded) {
      const count = countTextOf(list.options.arrangements, list.arrangement.value);
      announcer.announce(t(count, [format.number(list.total.value)]));
    } else {
      announcer.clear();
    }
  }, { immediate: true });
  return announcer;
}
