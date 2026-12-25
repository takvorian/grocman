<script setup lang="ts">
import { onBeforeUnmount, ref, shallowRef, useId, watch } from 'vue';
import { confirm } from '@/shared/composables/confirmation';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, trackUnsavedChanges, useStoredMessages, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { containsText, DataTable, listColumns, pageLocally, useListView } from '@/shared/list';
import { SectionHead } from '@/shared/record';
import { UiBadge, UiButton, UiMessage } from '@/shared/ui';
import AddByDialog from './AddByDialog.vue';
import AddProducts from './AddProducts.vue';
import CopiesCell from './CopiesCell.vue';
import LabelTextCell from './LabelTextCell.vue';
import type { LabelTexts } from './labelTexts';
import type { PrintListEntry } from './labelsApi';
import type { PrintList } from './printList';

/**
 * W27.1, W27.6: the print list of the user: products are added above it, their label text and the number of labels are
 * changed in it. It stays until it is emptied.
 */
const props = defineProps<{ list: PrintList; texts: LabelTexts; canWrite: boolean; page: HTMLElement | null }>();
const { t, locale } = useText();
const format = useFormat();
const messages = useStoredMessages();
const headingId = useId();

const columns = listColumns<PrintListEntry>()([
  { key: 'name', label: textKey('web.labels.list.product'), value: ({ product }) => product.name, sortField: 'name',
    hideable: false, width: { min: 7, max: 14 } },
  { key: 'labelText', label: textKey('web.labels.list.text'), value: ({ product }) => product.labelText,
    sortField: 'labelText' },
  { key: 'copies', label: textKey('web.labels.list.copies'), type: 'number', value: ({ copies }) => copies,
    sortField: 'copies' },
]);

const table = useListView({
  viewKey: 'labels.printList',
  title: textKey('web.labels.list.title'),
  columns,
  rowKey: ({ id }) => id,
  compact: true,
  rowActions: (entry) => [{ kind: 'action', id: 'remove', label: t('web.labels.list.remove'), icon: 'delete',
    select: () => void remove(entry) }],
  load: async (query) => pageLocally(await props.list.rows(), query, {
    columns, matches: ({ product }, search) => containsText(product.name, search) }, locale.value),
});
/** Q-UX-1: the button of the row goes with the row, so the focus returns once the table no longer has it. */
function remove({ id }: PrintListEntry): Promise<void> {
  return keepingFocus(async () => {
    if ((await props.list.remove(id)).done) {
      await table.reload();
    }
  });
}
watch(props.list.entries, () => {
  if (table.status.value !== 'starting') {
    void table.reload();
  }
});

/** W00.7: leaving waits for the changes that are being saved. The label texts ask by themselves (`useInlineEditing`). */
onBeforeUnmount(trackUnsavedChanges(() => false, () => props.list.settling()));

/** A listed product was deleted or taken off the list: there is nothing left its changed text could be saved at. */
const dropped = shallowRef<StoredText>();
watch(props.list.entries, (entries) => {
  const listed = new Set(entries.map(({ product }) => String(product.id)));
  for (const [id, edit] of [...props.texts.editing.edits]) {
    if (!listed.has(id) && !edit.busy) {
      props.texts.editing.cancel(id);
      if (edit.draft !== edit.original) {
        dropped.value = { key: textKey('web.labels.text.dropped'), args: [edit.cell.name, edit.draft] };
      }
    }
  }
});

const addingBy = ref(false);
const opening = ref(0);
const addedBy = shallowRef<{ added: number; listed: number }>();
function openAddBy(): void {
  opening.value += 1;
  addedBy.value = undefined;
  addingBy.value = true;
}
function wasAdded(added: number, listed: number): void {
  addingBy.value = false;
  addedBy.value = { added, listed };
}

async function clear(): Promise<void> {
  const shown = props.list.entries.value;
  if (await confirm({ title: textKey('web.labels.clear.title'), message: textKey('web.labels.clear.message'),
    args: [{ number: shown.length }], confirm: textKey('web.labels.clear.confirm'),
    cancel: textKey('web.labels.clear.keep'), destructive: true })) {
    await keepingFocus(() => props.list.clear(shown));
  }
}
</script>

<template>
  <section class="print-list" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <SectionHead :id="headingId" :title="t('web.labels.list.heading', [format.number(list.entries.value.length),
      format.number(list.total.value)])">
      <UiButton variant="secondary" icon="delete" :label="t('web.labels.clear.open')"
        :disabled="list.entries.value.length === 0" @click="clear" />
    </SectionHead>
    <AddProducts :list="list" :page="page">
      <UiButton variant="secondary" icon="add" :label="t('web.labels.addBy.open')" @click="openAddBy" />
    </AddProducts>
    <p v-if="addedBy !== undefined" class="print-list__added" role="status">
      {{ t('web.labels.addBy.added', [format.number(addedBy.added), format.number(addedBy.listed)]) }}
    </p>
    <UiMessage v-if="list.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="list.dismiss()">
      {{ messages.text(list.message.value, TRY_AGAIN) }}
    </UiMessage>
    <UiMessage v-if="dropped !== undefined" :dismiss-label="t('web.list.dismiss')" @dismiss="dropped = undefined">
      {{ messages.text(dropped) }}
    </UiMessage>
    <DataTable :list="table">
      <template #cell-name="{ row }">
        {{ row.product.name }}
        <UiBadge v-if="!row.product.active" tone="muted">{{ t('web.labels.list.inactive') }}</UiBadge>
      </template>
      <template #cell-labelText="{ row }">
        <LabelTextCell :product="row.product" :editing="texts.editing" :can-write="canWrite" />
      </template>
      <template #cell-copies="{ row }">
        <CopiesCell :entry="row" :list="list" />
      </template>
    </DataTable>
    <p class="print-list__hint">{{ canWrite ? t('web.labels.text.explanation') : t('web.labels.text.readOnly') }}</p>
    <AddByDialog v-if="addingBy" :key="opening" :list="list" @close="addingBy = false" @added="wasAdded" />
  </section>
</template>

<style scoped>
.print-list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.print-list__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.print-list__added {
  margin: 0;
}
</style>
