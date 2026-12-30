<script setup lang="ts">
import { computed, defineAsyncComponent, nextTick, onScopeDispose, ref, useId } from 'vue';
import { onBeforeRouteLeave, useRouter } from 'vue-router';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { confirmDiscard, trackUnsavedChanges, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import {
  ColumnSets, EditableTable, GridProblems, SetFieldBar, useEditableTable, useGridEdits, type GridEdits,
} from '@/shared/list/grid';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import { useBulkChoices } from './bulkChoices';
import { useBulkParents } from './bulkParents';
import { COLUMN_SETS, useBulkProducts } from './bulkProducts';
import { useBulkSave } from './bulkSave';
import BulkPrintLabels from './BulkPrintLabels.vue';
import { useProductChoiceLists } from './productChoices';
import { useCombinedFailure, useProductFilterChoices } from './productFilters';
import { productRules } from './productForm';
import type { Product } from './productsApi';
import { ProductsRoute } from './routeNames';

/**
 * W06: many products in one table, edited like a spreadsheet and saved together (FM-P-7). The fields, their rules and
 * choices are those of the product's page (W04). Its CSV file is the server's (W06.5), read when it is first asked for.
 */
const BulkExportDialog = defineAsyncComponent(() => import('./BulkExportDialog.vue'));
const BulkImportDialog = defineAsyncComponent(() => import('./BulkImportDialog.vue'));
const { t } = useText();
const format = useFormat();
const router = useRouter();
const messages = useStoredMessages();
const problemsId = useId();
const savedId = useId();
const TABLE_ID = 'products-bulk';
const FIRST_NUTRIENT = 'nutrition.energyKcal';

const lists = useProductChoiceLists();
const choices = useBulkChoices(lists, useBulkParents(lists.parents, (column) => edits.entered(column)));
const failed = useCombinedFailure([
  { label: textKey('web.products.group'), list: lists.groups },
  { label: textKey('web.products.parent'), list: lists.parents },
  { label: textKey('web.products.tags.label'), list: lists.tags },
  { label: textKey('web.products.bulk.units'), list: lists.units },
  { label: textKey('web.products.store'), list: lists.stores },
  { label: textKey('web.products.amounts.containerType'), list: lists.containerTypes },
  { label: textKey('web.products.storage.defaultLocation'), list: lists.locations },
]);
const { columns, list, exported } = useBulkProducts(choices, useProductFilterChoices({ group: lists.groups, tag: lists.tags,
  location: lists.locations, store: lists.stores, parent: lists.parents }));

const rowKey = ({ id }: Product): number => id;
const edits: GridEdits<Product> = useGridEdits<Product>({
  columns, rowKey,
  versionOf: ({ version }) => version,
  rules: (product) => productRules(() => choices.availabilityFor(product)),
  valuesOf: (read) => Object.fromEntries(columns.map(({ key }) => [key, read(key)])),
});
const saving = useBulkSave(edits, new Set(columns.map(({ key }) => key)), lists);
const grid = useEditableTable({
  list, columns, edits, rowKey,
  rowName: ({ row, valueOf }) => {
    const name = valueOf('name');
    return typeof name === 'string' && name.trim() !== '' ? name : row.name;
  },
  locked: () => saving.busy.value,
});

const changedCells = edits.changeCount;
/** W06.4: input that a value of someone else rules out. */
const lostEntries = edits.lostCount;
const lostDoubts = edits.lostDoubtCount;
/** W06.4: cells in which saving would overwrite someone else: listed before the question about them comes. */
const conflicts = edits.conflictCount;
const doubts = edits.doubtCount;
/** FM-U-6, D68: said before the changes are saved, because the server then changes more than the cells entered. */
const newStockUnits = computed(() => edits.changed.value.filter(({ changes }) => changes.has('stockUnitId')).length);
const hasInput = computed(() => edits.withInput.value.length > 0);
const changedProducts = computed(() => edits.changed.value.length);
const refusal = computed(() => (saving.outcome.value?.kind === 'refused' ? saving.outcome.value : undefined));
const success = computed(() => (saving.outcome.value?.kind === 'saved' ? saving.outcome.value : undefined));

const untrack = trackUnsavedChanges(() => hasInput.value || grid.editing.value !== undefined, saving.running);
onScopeDispose(untrack);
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

const exporting = ref(false);
const importing = ref(false);

/** W06.5: products were changed beside the table, which has no open changes now: it shows them as they are. */
function readImported(): void {
  saving.outcome.value = undefined;
  grid.say(undefined);
  grid.showChangedOnly(false);
  void lists.parents.refresh();
  void list.reload();
}

function readUnread(): Promise<void> {
  return keepingFocus(() => saving.readUnread(), () => problemsId);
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
</script>

<template>
  <UiPageHeader :title="t('web.products.bulk.title')">
    <template #actions>
      <UiButton variant="secondary" icon="download" :label="t('web.products.bulk.export.open')" :disabled="exported === undefined"
        @click="exporting = true" />
      <UiButton variant="secondary" icon="upload" :label="t('web.products.bulk.import.open')" :disabled="saving.busy.value"
        @click="importing = true" />
      <UiButton variant="secondary" :label="t('web.products.bulk.back')"
        @click="router.push({ name: ProductsRoute.LIST })" />
    </template>
  </UiPageHeader>
  <div class="product-bulk">
    <ReferenceFailure :list="failed.failure" :text="t('web.products.choice.failed', [failed.failedLabels.value])"
      :next-field="TABLE_ID" />
    <div class="product-bulk__bar" role="group" :aria-label="t('web.products.bulk.changes')" tabindex="-1" data-focus-home>
      <span class="product-bulk__count" role="status">
        {{ t('web.products.bulk.count', [format.number(changedCells), format.number(changedProducts)]) }}
      </span>
      <UiButton variant="secondary" icon="undo" :label="t('web.products.bulk.undo')"
        :disabled="!edits.canUndo.value || saving.busy.value" @click="grid.undo()" />
      <UiButton variant="secondary" :label="t('web.products.bulk.changedOnly')"
        :disabled="changedCells === 0 || grid.changedOnly.value"
        @click="keepingFocus(() => grid.showChangedOnly(true))" />
      <UiButton variant="secondary" :label="t('web.form.discard')" :disabled="!hasInput || saving.busy.value"
        @click="discard" />
      <UiButton icon="check" :label="t('web.form.save')" :busy="saving.busy.value" :disabled="changedCells === 0 && grid.editing.value === undefined"
        @click="save" />
    </div>
    <GridProblems v-if="refusal !== undefined || lostEntries > 0 || conflicts > 0" :grid="grid" :heading-id="problemsId">
      <p v-if="refusal !== undefined" class="product-bulk__line">
        {{ lostEntries === 0 ? t('web.products.bulk.notSaved') : t('web.products.bulk.notSavedOthers') }}
      </p>
      <p v-if="lostEntries > lostDoubts" class="product-bulk__line">
        {{ t('web.products.bulk.lost', [format.number(lostEntries - lostDoubts)]) }}
      </p>
      <p v-if="lostDoubts > 0" class="product-bulk__line">{{ t('web.products.bulk.lostUnsure', [format.number(lostDoubts)]) }}</p>
      <p v-if="refusal === undefined && conflicts > doubts" class="product-bulk__line">
        {{ t('web.products.bulk.conflicts', [format.number(conflicts - doubts)]) }}
      </p>
      <p v-if="doubts > 0" class="product-bulk__line">{{ t('web.products.bulk.doubts', [format.number(doubts)]) }}</p>
      <p v-for="(reason, index) in refusal?.reasons" :key="index" class="product-bulk__line">
        {{ messages.text(reason) }}
      </p>
      <p v-if="refusal?.outdated && conflicts > 0" class="product-bulk__line">{{ t('web.products.bulk.conflictListed') }}</p>
      <p v-else-if="refusal?.outdated && changedCells > 0 && !saving.unsavable.value" class="product-bulk__line">
        {{ refusal.outdated === 'others' ? t('web.products.bulk.conflictNone') : t('web.products.bulk.conflictNoneUnsure') }}
      </p>
      <UiButton v-if="refusal?.unread !== undefined" variant="secondary" icon="reload"
        :label="t('web.record.failed.retry')" :busy="saving.busy.value" @click="readUnread" />
      <p v-if="refusal?.stepwise" class="product-bulk__line product-bulk__hint">{{ t('web.products.bulk.stepwise') }}</p>
    </GridProblems>
    <UiMessage v-if="newStockUnits > 0" tone="info" politeness="polite">
      {{ t('web.products.bulk.stockUnits', [format.number(newStockUnits)]) }}
    </UiMessage>
    <UiMessage v-if="success !== undefined" :id="savedId" class="product-bulk__saved" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="saving.outcome.value = undefined">
      <p class="product-bulk__line">{{ t('web.products.bulk.saved', [format.number(success.products)]) }}</p>
      <p v-if="success.left > 0" class="product-bulk__line">
        {{ t('web.products.bulk.left', [format.number(success.left)]) }}
      </p>
      <template v-if="success.warnings.length > 0">
        <p class="product-bulk__line">{{ t('web.products.nutrition.warnings') }}</p>
        <ul class="product-bulk__warnings">
          <li v-for="{ product, codes } in success.warnings" :key="product.id">
            <UiButton variant="quiet" :label="product.name"
              @click="grid.goTo({ row: product.id, column: FIRST_NUTRIENT })" />
            <span v-for="{ code } in codes" :key="code">{{ t(enumKey('NutritionWarning', code)) }} </span>
          </li>
        </ul>
      </template>
    </UiMessage>
    <EditableTable :id="TABLE_ID" :grid="grid">
      <template #tools><ColumnSets :list="list" :sets="COLUMN_SETS" /></template>
      <template #above><SetFieldBar :grid="grid" /><BulkPrintLabels :grid="grid" :save="save" /></template>
    </EditableTable>
  </div>
  <BulkExportDialog v-if="exporting && exported !== undefined" :list="exported" :has-open-changes="hasInput"
    @close="exporting = false" />
  <BulkImportDialog v-if="importing" :columns="columns" :blocked="hasInput" @close="importing = false"
    @imported="readImported" />
</template>

<style scoped>
.product-bulk {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);

  --grid-covered: 6.5rem;

  /* a message that unfolds above the table is scrolled to; keeping the table in place would push it behind the bar */
  overflow-anchor: none;
}

/* What takes the focus, or is scrolled to, never hides behind the bar. */
.product-bulk :deep(:is(.product-bulk__saved, .grid-problems__heading, .grid-problems button, .grid__toolbar *, .set-field *)) {
  scroll-margin-block-start: var(--grid-covered);
}

/* Above the messages, which come and go, and in view while the page scrolls: "Save" never moves under the mouse. */
.product-bulk__bar {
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

.product-bulk__count {
  margin-inline-end: auto;
  font-weight: 650;
}

.product-bulk__line {
  margin: 0;
}

.product-bulk__hint {
  font-weight: 400;
}

.product-bulk__warnings {
  padding-inline-start: var(--app-space-4);
  margin: 0;
}
</style>
