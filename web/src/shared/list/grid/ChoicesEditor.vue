<script setup lang="ts" generic="Row">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue';
import { useText } from '@/shared/i18n';
import { UiColorMarker, UiIcon } from '@/shared/ui';
import { comparisonKey } from '../comparisonKey';
import { noteOf, useCellEditor, type CellEditorEvents, type CellEditorProps } from './cellEditor';
import type { ColumnOf } from './columns';
import { showOption, usePopupPlace } from './popupPlace';

/**
 * W06.1: chooses several options in a cell: a list in which Space adds and removes the marked option, a letter goes to
 * the next one that begins with it, and Enter and Tab keep the choice.
 */
const props = defineProps<CellEditorProps<Row>>();
const emit = defineEmits<CellEditorEvents>();
const { t } = useText();
const optionId = (index: number): string => `${props.id}-option-${index}`;
const field = useTemplateRef<HTMLElement>('field');
const options = computed(() => (props.column as ColumnOf<Row, 'choices'>).options(props.state.row, props.state.valueOf));
const loaded = props.state.valueOf(props.column.key);
/** `undefined` until something is chosen: a text that named no option stays as it is. */
const chosen = ref<readonly string[]>();
const now = computed(() => chosen.value ?? (Array.isArray(loaded) ? loaded as readonly string[] : []));
const marked = ref(0);
if (props.typed !== undefined) {
  find(props.typed);
}

const editor = useCellEditor(field, () => chosen.value ?? loaded, emit, noteOf(chosen, marked));
const { style } = usePopupPlace(() => field.value?.closest('td'), () => props.place);

function toggle(index: number): void {
  const id = options.value[index]?.value;
  marked.value = index;
  if (id !== undefined) {
    chosen.value = now.value.includes(id) ? now.value.filter((other) => other !== id) : [...now.value, id];
  }
}

function mark(index: number): void {
  marked.value = Math.max(0, Math.min(index, options.value.length - 1));
}

function find(letter: string): void {
  const matches = options.value.map(({ label }, index) => ({ label, index }))
    .filter(({ label }) => comparisonKey(label).startsWith(comparisonKey(letter)));
  mark((matches.find(({ index }) => index > marked.value) ?? matches[0])?.index ?? marked.value);
}

function onKeydown(event: KeyboardEvent): void {
  const actions: Partial<Record<string, () => void>> = {
    ' ': () => toggle(marked.value), ArrowDown: () => mark(marked.value + 1), ArrowUp: () => mark(marked.value - 1),
    Home: () => mark(0), End: () => mark(options.value.length - 1),
  };
  const action = actions[event.key];
  if (action !== undefined) {
    event.preventDefault();
    action();
  } else if (event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
    find(event.key);
  }
  editor.onKeydown(event);
}

watch(marked, async () => {
  await nextTick();
  showOption(field.value, marked.value);
}, { immediate: true, flush: 'post' });
</script>

<template>
  <ul ref="field" class="cell-editor__list" role="listbox" tabindex="0" :aria-multiselectable="true" :aria-label="label"
    :style="style" :aria-activedescendant="options.length === 0 ? undefined : optionId(marked)"
    @keydown="onKeydown" @focusout="editor.onFocusout" @mousedown.stop>
    <li v-for="(option, index) in options" :id="optionId(index)" :key="option.value" role="option"
      class="cell-editor__option" :class="{ 'cell-editor__option--marked': index === marked }"
      :aria-selected="now.includes(option.value) ? 'true' : 'false'" @click="toggle(index)">
      <UiIcon name="check" :class="{ 'choices-editor__check--off': !now.includes(option.value) }" />
      <UiColorMarker v-if="option.color !== undefined" :color="option.color" :label="option.label" />
      <template v-else>{{ option.label }}</template>
    </li>
    <li v-if="options.length === 0" class="cell-editor__none" role="presentation">{{ t('web.grid.noChoice') }}</li>
  </ul>
</template>

<style scoped>
.choices-editor__check--off {
  visibility: hidden;
}
</style>
