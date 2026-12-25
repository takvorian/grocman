<script setup lang="ts">
import { computed, nextTick } from 'vue';
import { confirmDiscard, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import type { InlineEditing } from '@/shared/list';
import { UiButton, UiMessage, UiTextField } from '@/shared/ui';
import type { PrintListEntry } from './labelsApi';

/**
 * W27.1: the label text of a listed product, edited in place and saved at the product. Without one the label shows the
 * name. Enter does not save, because a hand scanner sends it (W04.4); Ctrl+Enter does, Escape gives up.
 */
type Product = PrintListEntry['product'];
const props = defineProps<{ product: Product; editing: InlineEditing<Product, Product>; canWrite: boolean }>();
const { t } = useText();
const messages = useStoredMessages();

const key = computed(() => String(props.product.id));
const edit = computed(() => props.editing.edit(key.value));
const idOf = (part: string): string => `label-text-${key.value}-${part}`;

async function focus(part: string): Promise<void> {
  await nextTick();
  document.getElementById(idOf(part))?.focus();
}

async function start(): Promise<void> {
  props.editing.start(key.value, props.product, props.product.labelText ?? '');
  await focus('field');
}

async function cancel(): Promise<void> {
  props.editing.cancel(key.value);
  await focus('edit');
}

async function save(): Promise<void> {
  await props.editing.save(key.value);
  await focus(edit.value === undefined ? 'edit' : edit.value.conflict === undefined ? 'field' : 'take');
}

async function escape(): Promise<void> {
  const open = edit.value;
  if (open !== undefined && !open.busy && (open.draft === open.original || await confirmDiscard())) {
    await cancel();
  }
}

function keydown(event: KeyboardEvent): void {
  if (event.isComposing) {
    return;
  }
  if (event.key === 'Escape') {
    event.stopPropagation();
    void escape();
  } else if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault();
    void save();
  }
}

async function take(): Promise<void> {
  props.editing.takeCurrent(key.value);
  await focus('edit');
}

async function keep(): Promise<void> {
  props.editing.keepMine(key.value);
  await focus('field');
}

function currentText(current: Product | undefined): string {
  return current === undefined ? t('web.labels.text.conflictGone')
    : t('web.labels.text.conflict', [current.labelText ?? t('web.labels.text.none')]);
}
</script>

<template>
  <div v-if="edit === undefined" class="label-text">
    <bdi v-if="product.labelText !== undefined" class="label-text__value">{{ product.labelText }}</bdi>
    <span v-else class="label-text__name">{{ t('web.labels.text.isName', [product.name]) }}</span>
    <UiButton v-if="canWrite" :id="idOf('edit')" variant="quiet" icon="edit"
      :aria-label="t('web.labels.text.edit', [product.name])" @click="start" />
  </div>
  <div v-else class="label-text label-text--edited" @keydown="keydown">
    <UiTextField :id="idOf('field')" dir="auto" :model-value="edit.draft" :label="t('web.labels.text.of', [product.name])"
      :hint="t('web.labels.text.hint')" :errors="messages.fieldMessages(edit.errors)" :readonly="edit.busy"
      autocomplete="off" @update:model-value="editing.input(key, $event)" />
    <UiMessage v-if="edit.conflict !== undefined">
      <span class="label-text__conflict">
        <span>{{ currentText(edit.conflict.current) }}</span>
        <span class="label-text__actions">
          <UiButton :id="idOf('take')" variant="secondary" :label="t('web.labels.text.take')" @click="take" />
          <UiButton v-if="edit.conflict.current !== undefined" variant="secondary" :label="t('web.labels.text.keep')"
            @click="keep" />
        </span>
      </span>
    </UiMessage>
    <span v-else class="label-text__actions">
      <UiButton icon="check" :label="t('web.form.save')" :busy="edit.busy" @click="save" />
      <UiButton variant="secondary" :label="t('web.form.cancel')" :disabled="edit.busy" @click="cancel" />
    </span>
  </div>
</template>

<style scoped>
.label-text {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.label-text--edited {
  flex-direction: column;
  align-items: stretch;
  min-width: 13rem;
}

.label-text__value,
.label-text__name {
  overflow-wrap: anywhere;
}

.label-text__name {
  color: var(--app-text-muted);
  font-style: italic;
}

.label-text__conflict {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.label-text__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
