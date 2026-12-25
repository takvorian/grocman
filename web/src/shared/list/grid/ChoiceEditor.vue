<script setup lang="ts" generic="Row">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue';
import { useText } from '@/shared/i18n';
import { containsText } from '../localPage';
import { useCellEditor, type CellEditorEvents, type CellEditorProps } from './cellEditor';
import { inputText } from './cellText';
import type { ColumnOf, GridOption, GridValue } from './columns';
import { showOption, usePopupPlace } from './popupPlace';

/**
 * W06.1: chooses one of many options in a cell: a combo box whose list narrows while its text is typed. Enter and Tab
 * take the marked option; a text no option has stays in the cell as an error.
 */
const props = defineProps<CellEditorProps<Row>>();
const emit = defineEmits<CellEditorEvents>();
const { t } = useText();
/** The kind of completion for assistive technology: a list that narrows. */
const FILTERS_LIST = 'list';
const optionId = (index: number): string => `${props.id}-option-${index}`;
const column = computed(() => props.column as ColumnOf<Row, 'choice'>);
const field = useTemplateRef<HTMLInputElement>('field');
const list = useTemplateRef<HTMLElement>('list');
const loaded = props.state.valueOf(props.column.key);
const text = ref(props.typed ?? inputText(props.column, loaded, props.language, props.state.row));
/** The text was typed here and narrows the list; the name of the current choice does not. */
const search = ref(props.typed ?? '');
const touched = ref(props.typed !== undefined);
/** An option was marked by hand, not by what is typed. */
const picked = ref(false);

const offered = computed<readonly GridOption[]>(() => [
  ...(column.value.none === undefined ? [] : [{ value: '', label: t(column.value.none) }]),
  ...column.value.options(props.state.row, props.state.valueOf),
]);
const matching = computed(() => offered.value.filter(({ label, aliases = [] }) =>
  [label, ...aliases].some((name) => containsText(name, search.value))));
const marked = ref(0);
const markedOption = computed(() => matching.value[marked.value]);

watch(search, () => {
  marked.value = Math.max(0, search.value.trim() === '' ? matching.value.findIndex(({ value }) => value === startingChoice())
    : 0);
}, { immediate: true });

/** The option marked while nothing is typed: the current choice; an emptied field means "none" where there is one. */
function startingChoice(): GridValue {
  return touched.value && column.value.none !== undefined ? '' : loaded;
}

function chosen(): GridValue {
  if (!touched.value) {
    return loaded;
  }
  if (!picked.value && search.value.trim() === '' && matching.value.every(({ value }) => value !== startingChoice())) {
    return loaded;
  }
  return markedOption.value?.value ?? { invalid: text.value.trim() };
}

const editor = useCellEditor(field, chosen, emit);
const { style } = usePopupPlace(() => field.value?.closest('td'));

function onInput(event: Event): void {
  touched.value = true;
  picked.value = false;
  text.value = (event.target as HTMLInputElement).value;
  search.value = text.value;
}

function mark(step: number): void {
  touched.value = picked.value = true;
  marked.value = Math.max(0, Math.min(marked.value + step, matching.value.length - 1));
}

function pick(index: number): void {
  touched.value = picked.value = true;
  marked.value = index;
  editor.commit('stay');
}

watch(marked, async () => {
  await nextTick();
  showOption(list.value, marked.value);
}, { immediate: true, flush: 'post' });
</script>

<template>
  <span class="choice-editor" @keydown="editor.onKeydown" @focusout="editor.onFocusout">
    <input ref="field" class="cell-editor__input" type="text" role="combobox" autocomplete="off" :value="text"
      :aria-autocomplete="FILTERS_LIST" aria-expanded="true" :aria-label="label" :aria-controls="`${id}-list`"
      :aria-activedescendant="markedOption === undefined ? undefined : optionId(marked)"
      @input="onInput" @keydown.down.prevent="mark(1)" @keydown.up.prevent="mark(-1)">
    <ul :id="`${id}-list`" ref="list" class="cell-editor__list" role="listbox" :aria-label="label" :style="style"
      @mousedown.prevent>
      <li v-for="(option, index) in matching" :id="optionId(index)" :key="option.value" role="option"
        class="cell-editor__option" :class="{ 'cell-editor__option--marked': index === marked }"
        :aria-selected="index === marked ? 'true' : 'false'" @click="pick(index)">{{ option.label }}</li>
      <li v-if="matching.length === 0" class="cell-editor__none" role="presentation">{{ t('web.grid.noChoice') }}</li>
    </ul>
  </span>
</template>

<style scoped>
.choice-editor {
  display: contents;
}
</style>
