<script setup lang="ts">
import { onBeforeUnmount, ref, shallowRef, watch } from 'vue';
import {
  required, serverFieldMessage, useStoredMessages, wholeNumber, type StoredFieldMessage,
} from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDecimalField } from '@/shared/ui';
import type { PrintListEntry } from './labelsApi';
import { MAX_COPIES } from './limits';
import type { PrintList } from './printList';

/**
 * W27.1: how many labels of a listed product. Saved when the field is left or with Enter; Escape takes the typing back. A
 * number that cannot be saved stays with its message, and the list knows of it (`invalid`), so that nothing is printed
 * with another number than the one on the page.
 */
const props = defineProps<{ entry: PrintListEntry; list: PrintList }>();
const { t } = useText();
const messages = useStoredMessages();
const RULES = [required(), wholeNumber({ min: 1, max: MAX_COPIES })];

const draft = ref(String(props.entry.copies));
const errors = shallowRef<readonly StoredFieldMessage[]>([]);

function show(problems: readonly StoredFieldMessage[]): void {
  errors.value = problems;
  if (problems.length > 0) {
    props.list.invalid.set(props.entry.id, props.entry.product.name);
  } else {
    props.list.invalid.delete(props.entry.id);
  }
}
onBeforeUnmount(() => show([]));

function takeSaved(): void {
  draft.value = String(props.entry.copies);
  show([]);
}
// changed by a scan, in another tab, or by this field itself: what is being typed stays
watch(() => props.entry.copies, (now, before) => {
  if (draft.value === String(before)) {
    draft.value = String(now);
  }
});

async function save(): Promise<void> {
  const typed = draft.value;
  const problem = RULES.map((rule) => rule(typed, { values: { copies: typed } })).find((found) => found !== undefined);
  show(problem === undefined ? [] : [problem]);
  if (problem !== undefined || Number(typed) === props.entry.copies) {
    return;
  }
  const result = await props.list.setCopies(props.entry.id, Number(typed));
  if (result.done || draft.value !== typed) {
    return;
  }
  const atField = result.error.errorsOf('copies').map((error) => serverFieldMessage(error, result.language));
  if (atField.length > 0) {
    show(atField);
  } else {
    takeSaved(); // the list says why, and shows what is saved
  }
}
</script>

<template>
  <div class="copies-cell" @keydown.enter="save" @keydown.esc="takeSaved">
    <UiDecimalField :id="`copies-${entry.id}`" v-model="draft" class="copies-cell__input"
      :label="t('web.labels.list.copiesOf', [entry.product.name])" :fraction-digits="0" :min="1" :max="MAX_COPIES"
      :errors="messages.fieldMessages(errors)" @blur="save" />
  </div>
</template>

<style scoped>
.copies-cell {
  width: 6rem;
}

/* The head of the column names it already; screen readers hear the whole name. */
.copies-cell :deep(label) {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}

.copies-cell :deep(input) {
  text-align: end;
}
</style>
