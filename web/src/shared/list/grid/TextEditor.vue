<script setup lang="ts" generic="Row">
import { onMounted, ref, useTemplateRef } from 'vue';
import { noteOf, useCellEditor, type CellEditorEvents, type CellEditorProps } from './cellEditor';
import { inputText, parseCell } from './cellText';
import { usePopupPlace } from './popupPlace';

/**
 * W06.2: edits a text, a decimal or a date in its cell. A text of several lines gets a field larger than the cell, over the
 * cells below; Alt+Enter breaks the line there.
 */
const props = defineProps<CellEditorProps<Row>>();
const emit = defineEmits<CellEditorEvents>();
const field = useTemplateRef<HTMLInputElement | HTMLTextAreaElement>('field');
const multiline = props.column.type === 'text' && props.column.multiline === true;
const loaded = props.state.valueOf(props.column.key);
const before = inputText(props.column, loaded, props.language);
const text = ref(props.typed ?? before);

const editor = useCellEditor(field, () => (text.value === before ? loaded
  : parseCell(props.column, text.value, props.language)), emit, noteOf(text));
const { style, place } = usePopupPlace(() => field.value?.closest('td'), () => props.place);

function breakLine(event: KeyboardEvent): void {
  const area = field.value;
  if (multiline && event.altKey && area !== null) {
    event.preventDefault();
    area.setRangeText('\n', area.selectionStart ?? 0, area.selectionEnd ?? 0, 'end');
    text.value = area.value;
  }
}

onMounted(() => {
  place();
  field.value?.setSelectionRange(text.value.length, text.value.length);
});
</script>

<template>
  <span class="text-editor" @keydown="editor.onKeydown" @focusout="editor.onFocusout">
    <textarea v-if="multiline" ref="field" v-model="text" class="cell-editor__input text-editor__area" rows="5"
      :style="style" :aria-label="label" @keydown.enter="breakLine"></textarea>
    <input v-else ref="field" v-model="text" class="cell-editor__input"
      :class="{ 'text-editor__input--end': column.type === 'decimal' }" type="text" autocomplete="off"
      :inputmode="column.type === 'decimal' ? 'decimal' : undefined" :aria-label="label">
  </span>
</template>

<style scoped>
.text-editor {
  display: contents;
}

.text-editor__input--end {
  text-align: end;
}

.text-editor__area {
  width: min(24rem, 90vw);
  height: auto;
  resize: vertical;
}
</style>
