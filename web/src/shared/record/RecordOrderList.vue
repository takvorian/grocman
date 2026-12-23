<script setup lang="ts" generic="R extends { id: number; name: string }">
import { computed, nextTick, onScopeDispose, ref, watch } from 'vue';
import { isApiError } from '@/api';
import { isFocusLost, keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { UiButton, UiOrderableList } from '@/shared/ui';
import type { RecordChanges } from './recordChanges';
import { useRecordOrder, type OrderListHandle } from './recordOrder';

/**
 * W08.1, W10.3: all records of a list in their own order, moved by dragging, with the keyboard or the buttons; saved
 * when dropped. The page shows it in place of the table (`OrderToggle`) or all the time: the order concerns every
 * record, whatever a table filters and sorts. The slot `item` draws a row (`index` counts from 0; `busy`: a change runs
 * or the records are being read, so block the row's own controls, too); without it a row is the record's name.
 *
 * A page without a table lets its `RecordSection` wait for this list instead: `reload: () => order.value?.settled() ??
 * Promise.resolve()` (`OrderListHandle`). The menus of the rows then stay blocked until their versions are up to date,
 * and the focus finds them enabled again.
 *
 * `changes` are those of the page (`RecordSection.changes`): a refused order is said in the page's `RecordMessage` and
 * runs the page's `refresh`, whose `revision` makes this list read again, too; so does one whose answer was lost, also
 * when the page shows another list by then. Other changes of the same records (back
 * to the default order) run through the same `changes`, so that both block each other and share the message.
 *
 * `load` belongs to one source for the life of the list. For another source (the order of another store) give the list
 * a `:key` of the source: a new list, which no late answer of the previous one can reach.
 */
const props = withDefaults(defineProps<{
  /** Accessible name of the list ("Locations in their order"). */
  label: string;
  /** All records in their order (`loadAllPages`); `undefined`: the page itself said what is wrong and acts on it. */
  load: (signal: AbortSignal) => Promise<R[] | undefined>;
  save: (reordered: readonly R[]) => Promise<R[]>;
  /**
   * After a saved order, also when the list is gone by then ("done" pressed while it was saved); therefore no event.
   * Records whose own versions are sent: `RecordSection.orderSaved`, which hands the new versions to the panel. A list
   * whose entries have versions of their own (the positions in the order of a store) does not change the records:
   * leave it out, or read what shows the order. `orderSaved` takes only whole records, so entries do not type-check.
   */
  saved?: (before: readonly R[], saved: readonly R[]) => void;
  changes: RecordChanges;
  /** Counts the changes on the page: the records are read again. */
  revision: number;
  /** `false`: the order is only shown (without the permission to change it). */
  editable?: boolean;
}>(), { saved: undefined, editable: true });
defineSlots<{ item?: (scope: { record: R; index: number; busy: boolean }) => unknown }>();
const { t } = useText();
const failed = ref(false);
const leaving = new AbortController();
onScopeDispose(() => leaving.abort());

const order = useRecordOrder<R>({ changes: props.changes, load: () => props.load(leaving.signal),
  save: (reordered) => props.save(reordered), saved: (before, saved) => props.saved?.(before, saved),
  answerLost: () => {
    void (isFocusLost() ? props.changes.readAgain() : keepingFocus(() => props.changes.readAgain()));
  } });
const { records } = order;
const status = computed(() => (order.loaded.value ? 'ready' : failed.value ? 'failed' : 'loading'));

/** The latest reading, for `settled`; whoever started it handles its failure. */
let reading: Promise<unknown> = Promise.resolve();

function read(): Promise<void> {
  const started = order.read();
  reading = started.catch(() => undefined);
  return started;
}

async function start(): Promise<void> {
  try {
    await read();
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    failed.value = true;
  }
}
void start();

/**
 * The row that has the focus may be gone afterwards (someone else deleted the record). A focus lost before belongs to
 * the action that blocked its own control (the menu of a row) and gives it back once this reading is done, too.
 */
watch(() => props.revision, () => (isFocusLost() ? read() : keepingFocus(read)));

defineExpose<OrderListHandle>({
  async settled() {
    await nextTick(); // the new revision reaches the list with the next update
    await reading;
  },
});
</script>

<template>
  <div class="record-order" tabindex="-1" data-focus-home>
    <p v-if="editable" class="record-order__hint">{{ t('web.order.hint') }}</p>
    <p v-if="status === 'loading'" class="record-order__hint">{{ t('web.list.loading') }}</p>
    <div v-else-if="status === 'failed'" class="record-order__failure">
      <span role="alert">{{ t('web.list.loadFailed') }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')" @click="keepingFocus(start)" />
    </div>
    <p v-else-if="records.length === 0" class="record-order__hint">{{ t('web.list.empty') }}</p>
    <UiOrderableList v-else :items="records" :item-key="(record) => record.id" :item-name="(record) => record.name"
      :label="label" :texts="order.texts.value" :busy="order.busy.value" :editable="editable"
      @move="order.move">
      <template #item="{ item, index }">
        <div class="record-order__row">
          <slot name="item" :record="item" :index="index" :busy="order.busy.value">{{ item.name }}</slot>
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

.record-order__row {
  overflow-wrap: anywhere;
}
</style>
