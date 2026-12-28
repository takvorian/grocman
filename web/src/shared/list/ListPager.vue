<script setup lang="ts" generic="Row, F extends FilterDefinitions">
import { computed } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiSelectField } from '@/shared/ui';
import { countTextOf } from './arrangement';
import type { FilterDefinitions } from './filters';
import type { ListView } from './useListView';

/** W00.6: the number of entries, the page size and the way through the pages. */
const props = defineProps<{ list: ListView<Row, F>; idPrefix: string }>();
const { t } = useText();
const format = useFormat();
const countText = computed(() => countTextOf(props.list.options.arrangements, props.list.arrangement.value));
const page = computed(() => props.list.page.value);
const last = computed(() => props.list.pageCount.value - 1);
const sizes = computed(() => props.list.pageSizes.map((size) => ({ value: String(size), label: format.number(size) })));

/** Q-UX-1: on the first and last page the pressed button is disabled: the focus stays in the pager. */
function goTo(target: number): void {
  void keepingFocus(() => props.list.setPage(target));
}
</script>

<template>
  <div class="list-pager">
    <span class="list-pager__count">{{ t(countText, [format.number(list.total.value)]) }}</span>
    <UiSelectField
      :id="`${idPrefix}-size`"
      class="list-pager__size"
      :label="t('web.list.pageSize')"
      :options="sizes"
      :model-value="String(list.size.value)"
      @update:model-value="list.setSize(Number($event))"
    />
    <nav class="list-pager__pages" :aria-label="t('web.list.pages')" tabindex="-1" data-focus-home>
      <UiButton variant="quiet" icon="firstPage" :aria-label="t('web.list.firstPage')" :disabled="page === 0"
        @click="goTo(0)" />
      <UiButton variant="quiet" icon="previousPage" :aria-label="t('web.list.previousPage')" :disabled="page === 0"
        @click="goTo(page - 1)" />
      <span class="list-pager__position">
        {{ t('web.list.pageOf', [format.number(page + 1), format.number(list.pageCount.value)]) }}
      </span>
      <UiButton variant="quiet" icon="nextPage" :aria-label="t('web.list.nextPage')" :disabled="page >= last"
        @click="goTo(page + 1)" />
      <UiButton variant="quiet" icon="lastPage" :aria-label="t('web.list.lastPage')" :disabled="page >= last"
        @click="goTo(last)" />
    </nav>
  </div>
</template>

<style scoped>
.list-pager {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--app-space-3);
  margin-top: var(--app-space-3);
}

.list-pager__count {
  color: var(--app-text-muted);
  align-self: center;
}

.list-pager__size {
  flex-direction: row;
  align-items: center;
  gap: var(--app-space-2);
  width: auto;
}

.list-pager__pages {
  display: flex;
  align-items: center;
  gap: var(--app-space-1);
}

.list-pager__position {
  padding: 0 var(--app-space-2);
  white-space: nowrap;
}
</style>
