<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, nextTick, watch } from 'vue';
import { useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import type { FilterDefinitions } from '../filters';
import { inputText } from './cellText';
import { HEADER_ROW, SELECT_COLUMN, type EditableTable } from './editableTable';
import { useLostInputText } from './lostInput';
import { usePopupPlace } from './popupPlace';

/**
 * W06.4: what is to say about the active cell: its errors, a value someone else has changed, why it cannot be edited,
 * and the loaded value of a changed one. It describes the cell for screen readers; what needs an action, and a blocked
 * cell, is shown beside it as well.
 */
const props = defineProps<{ id: string; grid: EditableTable<Row, F, S>; focused: boolean }>();
const { t } = useText();
const messages = useStoredMessages();
const lostText = useLostInputText(() => props.grid);

const cell = computed(() => {
  const { row: index, column: place } = props.grid.active.value;
  const row = props.grid.rows.value[index];
  const column = place === SELECT_COLUMN || index === HEADER_ROW ? undefined : props.grid.columns.value[place - 1];
  return row === undefined || column === undefined ? undefined : { column, state: props.grid.edits.stateOf(row) };
});
const lines = computed(() => {
  if (cell.value === undefined) {
    return { shown: [], heard: [] };
  }
  const { column, state } = cell.value;
  const { key } = column;
  const loaded = inputText(column, column.read(state.row), props.grid.language.value, state.row) || t('web.grid.empty');
  const block = state.blocks.get(key);
  return {
    shown: [
      ...messages.fieldMessages(state.errors.get(key) ?? []).map(({ message }) => message),
      ...(state.conflicts.has(key) ? [state.doubts.has(key) ? t('web.grid.unsure', [loaded]) : t('web.grid.conflict', [loaded])] : []),
      ...lostText(state, column),
      ...(state.gone ? [t(props.grid.goneTexts.cell)] : []),
      ...(block === undefined || column.readonly === true ? [] : [t(block.reason)]),
    ],
    // that a column can only be read is seen; said at every step beside the cell it would cover the others
    heard: column.readonly === true && block !== undefined ? [t(block.reason)] : state.changes.has(key) ? [t('web.grid.changedFrom', [loaded])] : [],
  };
});
const visible = computed(() => props.focused && props.grid.editing.value === undefined && lines.value.shown.length > 0);

function activeCell(): HTMLElement | null | undefined {
  return props.grid.element.value?.querySelector<HTMLElement>('tbody > tr > [tabindex="0"]');
}
const { style, place } = usePopupPlace(activeCell);
watch([props.grid.active, visible], async () => {
  await nextTick();
  place();
}, { flush: 'post' });
</script>

<template>
  <div :id="id" class="cell-hint" :class="{ 'visually-hidden': !visible }" :style="visible ? style : undefined">
    <p v-for="line in lines.shown" :key="line">{{ line }}</p>
    <p v-for="line in lines.heard" :key="line" class="visually-hidden">{{ line }}</p>
  </div>
</template>

<style scoped>
.cell-hint:not(.visually-hidden) {
  max-width: 24rem;
  padding: var(--app-space-2) var(--app-space-3);
  font-size: 0.875rem;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius);
  box-shadow: 0 4px 12px rgb(0 0 0 / 18%);
  pointer-events: none;
}

.cell-hint p {
  margin: 0;
}
</style>
