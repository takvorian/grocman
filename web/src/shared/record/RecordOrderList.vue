<script setup lang="ts" generic="R extends { id: number; name: string }">
import { onScopeDispose, ref, shallowRef, watch } from 'vue';
import { isApiError } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { UiButton, UiOrderableList } from '@/shared/ui';
import RecordMessage from './RecordMessage.vue';
import { useRecordChanges } from './recordChanges';
import { useRecordOrder } from './recordOrder';

/**
 * W08.1, W10.3: all records of a list in their own order, moved by dragging, with the keyboard or the buttons; saved
 * when dropped. The page shows it in place of the table: the order concerns every record, whatever the table filters
 * and sorts. The slot `item` draws what stands beside the name.
 */
const props = defineProps<{
  /** Accessible name of the list ("Locations in their order"). */
  label: string;
  /** All records in their order (`loadAllPages`). */
  load: (signal: AbortSignal) => Promise<R[]>;
  save: (reordered: readonly R[]) => Promise<R[]>;
  /** Counts the changes on the page: the records are read again. */
  revision: number;
}>();
/** After a saved order: `chosen.takeOwnChanges(before, saved)`. */
const emit = defineEmits<{ saved: [before: readonly R[], saved: readonly R[]] }>();
defineSlots<{ item?: (scope: { record: R }) => unknown }>();
const { t } = useText();
const records = shallowRef<R[]>([]);
const status = ref<'loading' | 'ready' | 'failed'>('loading');
const leaving = new AbortController();
onScopeDispose(() => leaving.abort());

const changes = useRecordChanges({ refresh: read });
const order = useRecordOrder({ records, changes, save: (reordered) => props.save(reordered),
  saved: (before, saved) => emit('saved', before, saved) });

/** Only the latest answer is shown. */
let reads = 0;
async function read(): Promise<void> {
  reads += 1;
  const current = reads;
  const loaded = await props.load(leaving.signal);
  if (current === reads) {
    records.value = loaded;
    status.value = 'ready';
  }
}

async function start(): Promise<void> {
  try {
    await read();
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    status.value = 'failed';
  }
}
void start();

/** A change on the page while an order is saved waits for the answer: read before it, the records would be outdated. */
let outdated = false;
watch(() => props.revision, async () => {
  outdated = changes.busy.value;
  if (!outdated) {
    await read();
  }
});
watch(changes.busy, async (busy) => {
  if (!busy && outdated) {
    outdated = false;
    await read();
  }
});
</script>

<template>
  <div class="record-order" tabindex="-1" data-focus-home>
    <p class="record-order__hint">{{ t('web.order.hint') }}</p>
    <RecordMessage :changes="changes" />
    <p v-if="status === 'loading'" class="record-order__hint">{{ t('web.list.loading') }}</p>
    <div v-else-if="status === 'failed'" class="record-order__failure">
      <span role="alert">{{ t('web.list.loadFailed') }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')" @click="keepingFocus(start)" />
    </div>
    <p v-else-if="records.length === 0" class="record-order__hint">{{ t('web.list.empty') }}</p>
    <UiOrderableList v-else :items="records" :item-key="(record) => record.id" :item-name="(record) => record.name"
      :label="label" :texts="order.texts.value" :busy="changes.busy.value" @move="order.move">
      <template #item="{ item }">
        <div class="record-order__row">
          <span class="record-order__name">{{ item.name }}</span>
          <slot name="item" :record="item" />
        </div>
      </template>
    </UiOrderableList>
  </div>
</template>

<style scoped>
.record-order {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.record-order__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.record-order__failure,
.record-order__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.record-order__name {
  overflow-wrap: anywhere;
}
</style>
