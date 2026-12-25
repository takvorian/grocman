<script setup lang="ts" generic="Row, F extends FilterDefinitions">
import { computed, nextTick, ref } from 'vue';
import { useText } from '@/shared/i18n';
import { LAYER, UiButton, UiCheckbox, usePopupClosing } from '@/shared/ui';
import type { FilterDefinitions } from './filters';
import type { ListView } from './useListView';

/**
 * W00.6: show and hide columns. A disclosure: the button opens a panel of check boxes below it; Escape, a press
 * beside it or leaving it closes it (`usePopupClosing`). Columns that cannot be hidden are not offered, and the last
 * visible column cannot be hidden. The panel starts at the button's start; where it would leave the content of the page
 * on the right, it ends at the button's end.
 */
const props = defineProps<{ list: ListView<Row, F>; idPrefix: string }>();
const { t } = useText();
const open = ref(false);
const root = ref<HTMLElement | null>(null);
const panelId = computed(() => `${props.idPrefix}-columns`);
const hideable = computed(() => props.list.columns.value.filter((column) => column.hideable !== false));
const lastVisible = computed(() => props.list.visibleColumns.value.length <= 1);
const endAligned = ref(false);

/** Measured with the panel at the button's start. A panel that fits on neither side stays there. */
function leavesContent(panel: HTMLElement): boolean {
  const content = panel.closest('main')?.getBoundingClientRect();
  const { right, width } = panel.getBoundingClientRect();
  const buttonEnd = root.value?.getBoundingClientRect().right ?? 0;
  return right > Math.min(window.innerWidth, content?.right ?? Infinity)
    && buttonEnd - width >= Math.max(0, content?.left ?? 0);
}

async function toggle(): Promise<void> {
  open.value = !open.value;
  if (open.value) {
    endAligned.value = false;
    await nextTick();
    const panel = root.value?.querySelector<HTMLElement>(`#${panelId.value}`);
    endAligned.value = panel instanceof HTMLElement && leavesContent(panel);
    panel?.querySelector<HTMLElement>('input')?.focus();
  }
}

const closing = usePopupClosing({
  root,
  isOpen: () => open.value,
  close: () => {
    open.value = false;
  },
  opener: () => root.value?.querySelector<HTMLElement>('button'),
});
</script>

<template>
  <div v-if="hideable.length > 0" ref="root" class="list-columns" @focusout="closing.onFocusout"
    @keydown="closing.onKeydown">
    <UiButton
      variant="secondary"
      icon="columns"
      :label="t('web.list.columns')"
      :aria-expanded="open ? 'true' : 'false'"
      :aria-controls="panelId"
      @click="toggle"
    />
    <fieldset v-show="open" :id="panelId" class="list-columns__panel"
      :class="{ 'list-columns__panel--end': endAligned }" :style="{ zIndex: LAYER.popups }">
      <legend class="visually-hidden">{{ t('web.list.columns') }}</legend>
      <UiCheckbox
        v-for="column in hideable"
        :id="`${panelId}-${column.key}`"
        :key="column.key"
        :label="t(column.label, column.labelArgs)"
        :model-value="list.isVisible(column.key)"
        :disabled="lastVisible && list.isVisible(column.key)"
        @update:model-value="list.setVisible(column.key, $event)"
      />
    </fieldset>
  </div>
</template>

<style scoped>
.list-columns {
  position: relative;
}

.list-columns__panel {
  position: absolute;
  left: 0;
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  min-width: 14rem;
  max-height: 60vh;
  overflow-y: auto;
  margin: var(--app-space-1) 0 0;
  padding: var(--app-space-3);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  box-shadow: 0 8px 24px rgb(0 0 0 / 18%);
}

.list-columns__panel--end {
  right: 0;
  left: auto;
}
</style>
