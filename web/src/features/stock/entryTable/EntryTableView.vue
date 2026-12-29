<script setup lang="ts">
import { computed, defineAsyncComponent, nextTick, onScopeDispose, useId } from 'vue';
import { onBeforeRouteLeave, useRouter } from 'vue-router';
import { useReachable } from '@/app/navigation/reachable';
import { useStockBooking } from '@/shared/booking';
import { JOURNAL_ROUTE } from '@/shared/booking/reversal';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { confirmDiscard, trackUnsavedChanges, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { ColumnSets, EditableTable, GridProblems, SetFieldBar, useEditableTable, useGridEdits, type GridEdits } from '@/shared/list/grid';
import { PageNote, ReferenceFailure } from '@/shared/record';
import { ScanGuard } from '@/shared/scan';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import type { Entry } from './entryApi';
import { useEntryChoices } from './entryChoices';
import { COLUMN_SETS, entryRules, useEntryList } from './entryList';
import { useEntrySave } from './entrySave';
import { useEntryTexts } from './plannedEntries';

/**
 * W06.6: the open stock entries in one table, edited like a spreadsheet and saved together. What changes of place and dates is booked, as a
 * transfer and as a correction; the view before saving (`SaveEntriesDialog.vue`) says what will be booked.
 */
const SaveEntriesDialog = defineAsyncComponent(() => import('./SaveEntriesDialog.vue'));
const { t } = useText();
const format = useFormat();
const router = useRouter();
const messages = useStoredMessages();
const texts = useEntryTexts();
const problemsId = useId();
const savedId = useId();
const STOCK_ROUTE = 'stock';
const TABLE_ID = 'stock-entry-table';

const choices = useEntryChoices();
const { columns, list } = useEntryList(choices);
const rowKey = ({ id }: Entry): number => id;
const edits: GridEdits<Entry> = useGridEdits<Entry>({
  columns, rowKey, versionOf: ({ version }) => version, rules: entryRules(choices),
  valuesOf: (read) => Object.fromEntries(columns.map(({ key }) => [key, read(key)])),
});
const saving = useEntrySave(edits, choices, () => list.rows.value);
const grid = useEditableTable({
  list, columns, edits, rowKey, rowName: ({ row }) => texts.nameOf(row), locked: () => saving.busy.value,
  goneTexts: { cell: textKey('web.stockEntries.gone'), problem: textKey('web.stockEntries.goneProblem') },
});
useStockBooking(() => list.reload());

const changedCells = edits.changeCount;
const conflicts = edits.conflictCount;
const doubts = edits.doubtCount;
const changedEntries = computed(() => edits.changed.value.length);
const refusal = computed(() => (saving.outcome.value?.kind === 'refused' ? saving.outcome.value : undefined));
const arrival = computed(() => (saving.outcome.value?.kind === 'arrived' ? saving.outcome.value : undefined));
const isReachable = useReachable();
const success = computed(() => (saving.outcome.value?.kind === 'saved' ? saving.outcome.value : undefined));

onScopeDispose(trackUnsavedChanges(() => changedCells.value > 0 || grid.editing.value !== undefined, saving.running));
// Before the question about unsaved changes, which gives the focus back to where it was.
onBeforeRouteLeave(() => grid.endEditing());

function save(): Promise<void> {
  return keepingFocus(async () => {
    grid.say(undefined);
    await saving.save();
    await nextTick();
    document.getElementById(savedId)?.scrollIntoView?.({ block: 'nearest' }); // it can stand above what is on screen
  }, () => (refusal.value === undefined ? undefined : problemsId));
}

function discard(): Promise<void> {
  return keepingFocus(async () => {
    if (await confirmDiscard()) {
      edits.discard();
      grid.showChangedOnly(false);
      grid.say(undefined);
      saving.outcome.value = undefined;
    }
  });
}
const goBack = (): Promise<unknown> => router.push({ name: STOCK_ROUTE });
const showOwnFilters = (): Promise<unknown> => keepingFocus(() => router.replace({ query: {} }));
</script>

<template>
  <UiPageHeader :title="t('web.stockEntries.title')">
    <template #actions>
      <UiButton variant="secondary" :label="t('web.stockEntries.back')" @click="goBack" />
    </template>
  </UiPageHeader>
  <div class="entry-table">
    <PageNote v-if="list.presetActive.value" class="entry-table__preset">
      <span>{{ t('web.stockEntries.preset') }}</span>
      <UiButton variant="secondary" icon="resetFilters" :label="t('web.stockEntries.presetEnd')" @click="showOwnFilters" />
    </PageNote>
    <ReferenceFailure :list="choices.failed.failure" :text="t('web.products.choice.failed', [choices.failed.failedLabels.value])" :next-field="TABLE_ID" />
    <div class="entry-table__bar" role="group" :aria-label="t('web.products.bulk.changes')" tabindex="-1" data-focus-home>
      <span class="entry-table__count" role="status">
        {{ t('web.stockEntries.count', [format.number(changedCells), format.number(changedEntries)]) }}
      </span>
      <UiButton variant="secondary" icon="undo" :label="t('web.products.bulk.undo')"
        :disabled="!edits.canUndo.value || saving.busy.value" @click="grid.undo()" />
      <UiButton variant="secondary" :label="t('web.products.bulk.changedOnly')"
        :disabled="changedCells === 0 || grid.changedOnly.value" @click="keepingFocus(() => grid.showChangedOnly(true))" />
      <UiButton variant="secondary" :label="t('web.form.discard')" :disabled="changedCells === 0 || saving.busy.value" @click="discard" />
      <UiButton icon="check" :label="t('web.stockEntries.review')" :busy="saving.busy.value"
        :disabled="changedCells === 0 && grid.editing.value === undefined" @click="save" />
      <ScanGuard :text="textKey('web.stockEntries.scanNotUsed')" />
    </div>
    <GridProblems v-if="refusal !== undefined || conflicts > 0" :grid="grid" :heading-id="problemsId">
      <p v-if="refusal !== undefined" class="entry-table__line">{{ t('web.products.bulk.notSaved') }}</p>
      <p v-if="refusal === undefined && conflicts > doubts" class="entry-table__line">
        {{ t('web.products.bulk.conflicts', [format.number(conflicts - doubts)]) }}
      </p>
      <p v-if="doubts > 0" class="entry-table__line">{{ t('web.products.bulk.doubts', [format.number(doubts)]) }}</p>
      <p v-for="(reason, index) in refusal?.reasons" :key="index" class="entry-table__line">{{ messages.text(reason) }}</p>
      <p v-if="refusal?.outdated && conflicts > 0" class="entry-table__line">{{ t('web.products.bulk.conflictListed') }}</p>
      <p v-else-if="refusal?.outdated && changedCells > 0 && !saving.unsavable.value" class="entry-table__line">
        {{ refusal.outdated === 'others' ? t('web.products.bulk.conflictNone') : t('web.products.bulk.conflictNoneUnsure') }}
      </p>
      <UiButton v-if="refusal?.unread !== undefined" variant="secondary" icon="reload" :label="t('web.record.failed.retry')"
        :busy="saving.busy.value" @click="keepingFocus(() => saving.readUnread(), () => problemsId)" />
      <p v-if="refusal?.stepwise" class="entry-table__line entry-table__hint">{{ t('web.products.bulk.stepwise') }}</p>
    </GridProblems>
    <UiMessage v-if="success !== undefined" :id="savedId" class="entry-table__saved" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="saving.outcome.value = undefined">
      <p class="entry-table__line">{{ t('web.stockEntries.saved', [format.number(success.entries)]) }}</p>
      <p v-if="success.left > 0" class="entry-table__line">{{ t('web.stockEntries.left', [format.number(success.left)]) }}</p>
    </UiMessage>
    <UiMessage v-if="arrival !== undefined" :id="savedId" class="entry-table__saved" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="saving.outcome.value = undefined">
      <p class="entry-table__line">{{ arrival.isRefused ? t('web.stockEntries.arrivedRefused') : t('web.stockEntries.arrived') }}</p>
      <p v-if="arrival.isBooked" class="entry-table__line">
        {{ t('web.stockEntries.arrivedUndo') }}
        <RouterLink v-if="isReachable(JOURNAL_ROUTE)" :to="{ name: JOURNAL_ROUTE }">{{ t('web.booking.undo.toJournal') }}</RouterLink>
      </p>
      <p v-if="arrival.left > 0" class="entry-table__line">{{ t('web.stockEntries.left', [format.number(arrival.left)]) }}</p>
    </UiMessage>
    <EditableTable :id="TABLE_ID" :grid="grid">
      <template #tools><ColumnSets :list="list" :sets="COLUMN_SETS" /></template>
      <template #above><SetFieldBar :grid="grid" /></template>
    </EditableTable>
  </div>
  <SaveEntriesDialog v-if="saving.review.value !== undefined" :saving="saving" :review="saving.review.value" />
</template>

<style scoped>
.entry-table {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);

  --grid-covered: 6.5rem;

  /* a message that unfolds above the table is scrolled to; keeping the table in place would push it behind the bar */
  overflow-anchor: none;
}

.entry-table__preset {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-4);
}

/* What takes the focus, or is scrolled to, never hides behind the bar. */
.entry-table :deep(:is(.entry-table__saved, .grid-problems__heading, .grid-problems button, .grid__toolbar *, .set-field *)) {
  scroll-margin-block-start: var(--grid-covered);
}

/* Above the messages, which come and go, and in view while the page scrolls: "Save" never moves under the mouse. */
.entry-table__bar {
  position: sticky;
  top: 0;
  z-index: 5;
  padding-block: var(--app-space-2);
  background: var(--app-background);
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}

.entry-table__count {
  margin-inline-end: auto;
  font-weight: 650;
}

.entry-table__line {
  margin: 0;
}

.entry-table__hint {
  font-weight: 400;
}
</style>
