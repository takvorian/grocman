<script setup lang="ts">
import { computed, onBeforeUnmount, shallowRef } from 'vue';
import {
  required, serverFieldMessage, useStoredMessages, wholeNumber, type StoredFieldMessage,
} from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDecimalField } from '@/shared/ui';
import type { PrintListEntry } from './labelsApi';
import { MAX_COPIES } from './limits';
import type { PrintList } from './printList';

/**
 * W27.1: how many labels of a listed product. Saved when the field is left or with Enter; Escape takes the typing back.
 * The field shows the number the server has, or what is being typed; the list knows of it (`drafts`), so that nothing is
 * printed with another number than the one on the page. A number that cannot be saved stays with its message; after a
 * save that was refused for another reason, or whose answer was lost, the field shows the saved number again.
 */
const props = defineProps<{ entry: PrintListEntry; list: PrintList }>();
const { t } = useText();
const messages = useStoredMessages();
const RULES = [required(), wholeNumber({ min: 1, max: MAX_COPIES })];

/** What the list has now: the row follows a moment later. */
const saved = computed(() => String((props.list.entries.value.find(({ id }) => id === props.entry.id)
  ?? props.entry).copies));
const draft = computed({
  get: () => props.list.drafts.get(props.entry.id) ?? saved.value,
  set: (typed) => props.list.drafts.set(props.entry.id, typed),
});
const errors = shallowRef<readonly StoredFieldMessage[]>([]);

/** The number of the save that was asked for last, while it runs. */
let sending: string | undefined;

function takeSaved(): void {
  props.list.drafts.delete(props.entry.id);
  errors.value = [];
}
onBeforeUnmount(takeSaved);

async function save(): Promise<void> {
  const typed = draft.value;
  if (typed === sending) {
    return; // by Enter, before the field was left
  }
  const problem = RULES.map((rule) => rule(typed, { values: { copies: typed } })).find((found) => found !== undefined);
  errors.value = problem === undefined ? [] : [problem];
  if (problem !== undefined) {
    return;
  }
  if (sending === undefined && Number(typed) === Number(saved.value)) {
    takeSaved();
    return;
  }
  sending = typed;
  let refused: readonly StoredFieldMessage[] = [];
  try {
    refused = await send(Number(typed));
  } finally {
    if (sending === typed) {
      sending = undefined;
    }
    if (draft.value === typed) {
      errors.value = refused;
      if (refused.length === 0) {
        takeSaved(); // saved, or the list says why not
      }
    }
  }
}

/** The messages of a refusal that belong at the field. */
async function send(copies: number): Promise<StoredFieldMessage[]> {
  const result = await props.list.setCopies(props.entry.id, copies);
  return result.done ? []
    : result.error.errorsOf('copies').map((error) => serverFieldMessage(error, result.language));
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
