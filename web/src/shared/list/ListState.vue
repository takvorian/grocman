<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string, C">
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { FilterDefinitions } from './filters';
import type { ListView } from './useListView';

/**
 * W00.6: what stands in place of the rows of a list: loading, the failure with "try again", no match, no
 * entries. It is read where the region that scrolls stands, however wide the heads of the columns are: that region carries the class
 * `list-state-region` while this is shown.
 */
defineProps<{ list: ListView<Row, F, S, C> }>();
const { t } = useText();
</script>

<template>
  <div class="list-state">
    <span v-if="list.status.value === 'starting'">{{ t('web.list.loading') }}</span>
    <span v-else-if="list.status.value === 'error'" class="list-state__line">
      <span role="alert">{{ list.failure.value ?? t('web.list.loadFailed') }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')"
        @click="keepingFocus(() => list.reload())" />
    </span>
    <span v-else-if="list.narrowed.value" class="list-state__line">
      {{ list.options.search === undefined ? t('web.list.noMatchFilters') : t('web.list.noMatch') }}
      <UiButton variant="secondary" icon="resetFilters" :label="t('web.list.resetFilters')"
        @click="keepingFocus(() => list.resetFilters())" />
    </span>
    <span v-else>{{ t('web.list.empty') }}</span>
  </div>
</template>

<style>
/* Not scoped: the region belongs to the table around this. */
.list-state-region {
  container-type: inline-size;
}

.list-state {
  position: sticky;
  left: var(--app-space-3);
  box-sizing: border-box;
  width: calc(100cqi - 2 * var(--app-space-3));
}

.list-state__line {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-3);
}
</style>
