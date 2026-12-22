<script setup lang="ts">
import { computed, nextTick } from 'vue';
import type { TextResponse } from '@/api';
import { confirmDiscard, useStoredMessages } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { UiBadge, UiButton, UiMessage, UiTextArea, type BadgeTone } from '@/shared/ui';
import { describePlaceholders, referencePlaceholders } from './textRules';
import type { InlineEditing } from './useInlineEditing';

/**
 * W25.1, W25.2: one cell of the text table – a key in a language. Shown: the text (always as plain text, D20) and its
 * status; a missing text shows the English text that applies instead, marked as not translated. "Edit" opens the
 * text in place: a multi-line field named with key and language, the key's placeholders as hint; Ctrl+Enter or "Save"
 * saves, Escape or "Cancel" drops the edit (Escape asks first when the text was changed, W00.7); leaving the field does
 * nothing. While the save runs the field is read-only, so nothing typed meanwhile can get lost. A conflict shows the
 * current text with the choice, and the focus moves to it. Texts carry their language (`lang`) for screen readers.
 */
const props = defineProps<{
  cellId: string;
  domId: string;
  entry: TextResponse;
  english: TextResponse | undefined;
  languageName: string;
  editing: InlineEditing<TextResponse, TextResponse>;
  /** A message about this cell from outside the edit (a failed reset). */
  message?: string;
}>();
const emit = defineEmits<{ saved: [entry: TextResponse]; reset: [entry: TextResponse]; dismiss: [] }>();
const { t } = useText();
const messages = useStoredMessages();

const TONES: Record<TextResponse['status'], BadgeTone> = { DEFAULT: 'neutral', MODIFIED: 'accent', MISSING: 'warning' };
const edit = computed(() => props.editing.edit(props.cellId));
const fieldId = computed(() => `${props.domId}-field`);
const editButtonId = computed(() => `${props.domId}-edit`);
const conflictActionId = computed(() => `${props.domId}-take`);
const placeholders = computed(() => referencePlaceholders(props.english) ?? []);
const hint = computed(() => (placeholders.value.length === 0 ? undefined
  : t('web.texts.placeholderHint', [describePlaceholders(placeholders.value)])));
const fallback = computed(() => props.english?.text ?? '');

async function focus(id: string): Promise<void> {
  await nextTick();
  document.getElementById(id)?.focus();
}

async function start(): Promise<void> {
  props.editing.start(props.cellId, props.entry, props.entry.text ?? '');
  await focus(fieldId.value);
}

async function cancel(): Promise<void> {
  props.editing.cancel(props.cellId);
  await focus(editButtonId.value);
}

async function save(): Promise<void> {
  const saved = await props.editing.save(props.cellId);
  if (saved !== undefined) {
    emit('saved', saved);
  }
  if (edit.value === undefined) {
    await focus(editButtonId.value);
  } else if (edit.value.conflict !== undefined) {
    await focus(conflictActionId.value);
  } else {
    await focus(fieldId.value);
  }
}

/** Escape: unchanged text closes at once, a changed one only after "discard changes?" (W00.7). */
async function escape(): Promise<void> {
  const open = edit.value;
  if (open === undefined || open.busy) {
    return;
  }
  if (open.draft === open.original || await confirmDiscard()) {
    await cancel();
  }
}

function keydown(event: KeyboardEvent): void {
  if (event.isComposing) {
    return; // the key belongs to the input method (choosing a character), not to the cell
  }
  if (event.key === 'Escape') {
    event.stopPropagation();
    void escape();
  } else if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault();
    void save();
  }
}

async function takeCurrent(): Promise<void> {
  const current = edit.value?.conflict?.current;
  props.editing.takeCurrent(props.cellId);
  if (current !== undefined) {
    emit('saved', current);
  }
  await focus(editButtonId.value);
}

async function keepMine(): Promise<void> {
  props.editing.keepMine(props.cellId);
  await focus(fieldId.value);
}
</script>

<template>
  <div class="text-cell">
    <template v-if="edit === undefined">
      <div class="text-cell__view">
        <span v-if="entry.status !== 'MISSING'" class="text-cell__text" :lang="entry.language">{{ entry.text }}</span>
        <span v-else class="text-cell__missing">{{ t('web.texts.fallback', [fallback]) }}</span>
        <span class="text-cell__tools">
          <UiBadge :tone="TONES[entry.status]">{{ t(enumKey('TextStatus', entry.status)) }}</UiBadge>
          <UiButton :id="editButtonId" variant="quiet" icon="edit"
            :aria-label="t('web.texts.edit', [entry.key, languageName])" @click="start" />
          <UiButton v-if="entry.status === 'MODIFIED'" variant="quiet" icon="undo"
            :aria-label="t('web.texts.reset', [entry.key, languageName])" @click="emit('reset', entry)" />
        </span>
      </div>
      <UiMessage v-if="message !== undefined" :dismiss-label="t('web.list.dismiss')" @dismiss="emit('dismiss')">
        {{ message }}
      </UiMessage>
    </template>
    <div v-else class="text-cell__edit" @keydown="keydown">
      <UiTextArea
        :id="fieldId"
        :model-value="edit.draft"
        :label="t('web.texts.textIn', [entry.key, languageName])"
        :lang="entry.language"
        :hint="hint"
        :errors="messages.fieldMessages(edit.errors)"
        :readonly="edit.busy"
        :aria-busy="edit.busy ? 'true' : undefined"
        :rows="2"
        @update:model-value="editing.input(cellId, $event)"
      />
      <UiMessage v-if="edit.conflict !== undefined">
        <span class="text-cell__conflict">
          <span class="text-cell__conflict-text">
          {{ edit.conflict.current?.text === undefined ? t('web.texts.conflictGone')
            : t('web.texts.conflict', [edit.conflict.current.text]) }}
          </span>
          <span class="text-cell__actions">
            <UiButton :id="conflictActionId" variant="secondary" :label="t('web.texts.takeCurrent')"
              @click="takeCurrent" />
            <UiButton variant="secondary" :label="t('web.texts.keepMine')" @click="keepMine" />
          </span>
        </span>
      </UiMessage>
      <span v-else class="text-cell__actions">
        <UiButton icon="check" :label="t('web.form.save')" :busy="edit.busy" @click="save" />
        <UiButton variant="secondary" :label="t('web.form.cancel')" :disabled="edit.busy" @click="cancel" />
      </span>
    </div>
  </div>
</template>

<style scoped>
.text-cell {
  min-width: 14rem;
  max-width: 32rem;
}

.text-cell__view {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-2);
}

/* Long texts and keys wrap anywhere instead of widening the table (Q-UX-1, 768 px). */
.text-cell__text,
.text-cell__missing,
.text-cell__conflict-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.text-cell__missing {
  color: var(--app-text-muted);
  font-style: italic;
}

.text-cell__tools {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  gap: var(--app-space-1);
}

.text-cell__edit {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.text-cell__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.text-cell__conflict {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}
</style>
