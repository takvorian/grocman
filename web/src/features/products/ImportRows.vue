<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { serverFieldMessage, TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import type { GridColumn } from '@/shared/list/grid';
import { UiButton, UiSelectField } from '@/shared/ui';
import { useImportTexts, type ImportRow } from './bulkTransfer';
import type { Product } from './productsApi';

/**
 * W06.5: the rows of an imported file, with what happens to each: the changed fields from what to what, the refused
 * cells with the server's reason, the nutrition hints. Rows with errors come first; one kind of rows can be shown
 * alone. Only some rows are drawn at a time, so that a file of 2,000 products stays quick.
 */
const props = defineProps<{ rows: readonly ImportRow[]; columns: readonly GridColumn<Product>[];
  /** The language the server's messages are written in. */
  language: string;
  /** The rows (by their number) that were imported otherwise than the preview had shown. */
  differing: ReadonlySet<number> }>();
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const texts = useImportTexts(() => props.columns);
const PAGE_SIZE = 50;

const KINDS = {
  all: { label: textKey('web.products.bulk.import.show.all'), has: (): boolean => true },
  refused: { label: textKey('web.products.bulk.import.refused'), has: ({ errors }: ImportRow) => errors.length > 0 },
  differing: { label: textKey('web.products.bulk.import.differing'), has: ({ row }: ImportRow) => props.differing.has(row) },
  effective: { label: textKey('web.products.bulk.import.show.effective'),
    has: ({ errors, action }: ImportRow) => errors.length === 0 && action !== 'UNCHANGED' },
  created: { label: textKey('web.products.bulk.import.created'),
    has: ({ errors, action }: ImportRow) => errors.length === 0 && action === 'CREATED' },
  changed: { label: textKey('web.products.bulk.import.changed'),
    has: ({ errors, action }: ImportRow) => errors.length === 0 && action === 'CHANGED' },
  unchanged: { label: textKey('web.products.bulk.import.unchanged'),
    has: ({ errors, action }: ImportRow) => errors.length === 0 && action === 'UNCHANGED' },
  warned: { label: textKey('web.products.bulk.import.show.warned'), has: ({ warnings }: ImportRow) => warnings.length > 0 },
} as const;
type Kind = keyof typeof KINDS;
const kind = ref<Kind>('all');
const page = ref(0);

const found = computed(() => Object.fromEntries((Object.keys(KINDS) as Kind[])
  .map((name) => [name, props.rows.filter(KINDS[name].has)])) as unknown as Record<Kind, readonly ImportRow[]>);
const options = computed(() => (Object.keys(KINDS) as Kind[]).filter((name) => found.value[name].length > 0)
  .map((value) => ({ value, label: t('web.products.bulk.import.show.count',
    [t(KINDS[value].label), format.number(found.value[value].length)]) })));

/** What matters first: what is refused, then what was imported differently, then what changes. */
watch(() => props.rows, () => {
  kind.value = (['refused', 'differing', 'effective'] as const).find((name) => found.value[name].length > 0) ?? 'all';
  page.value = 0;
}, { immediate: true });

const rank = (row: ImportRow): number => (row.errors.length > 0 ? 0 : props.differing.has(row.row) ? 1 : 2);
const chosen = computed(() => [...found.value[kind.value]].sort((left, right) => rank(left) - rank(right) || left.row - right.row));
const last = computed(() => Math.max(0, Math.ceil(chosen.value.length / PAGE_SIZE) - 1));
const shown = computed(() => chosen.value.slice(page.value * PAGE_SIZE, (page.value + 1) * PAGE_SIZE));

function choose(name: string): void {
  kind.value = name as Kind;
  page.value = 0;
}

function goTo(target: number): void {
  void keepingFocus(() => {
    page.value = target;
  });
}

const NAME = 'name';

/** A row that names its product by its number only has no name of its own: the product's is what it would replace. */
function nameOf({ name, changes }: ImportRow): string {
  return name || changes.find(({ column }) => column === NAME)?.oldValue || t('web.products.bulk.import.noName');
}

/** A cell that is refused changes nothing: what the server compares it with is no value of the file. */
const changesOf = ({ changes, errors }: ImportRow): ImportRow['changes'] => changes
  .filter(({ column }) => !errors.some(({ field }) => field === column));

function heading(entry: ImportRow): string {
  const { row, action, errors } = entry;
  const state = errors.length > 0 ? 'refused' : action === 'CREATED' ? 'created' : action === 'CHANGED' ? 'changed' : 'unchanged';
  return t('web.products.bulk.import.row', [nameOf(entry), format.number(row),
    t(KINDS[state].label)]);
}

/** FM-U-6, D68: more happens to such a product than its row names. */
const STOCK_UNIT = 'stockUnit';
const hasNewStockUnit = (row: ImportRow): boolean => row.action === 'CHANGED'
  && changesOf(row).some(({ column }) => column === STOCK_UNIT);

const errorsOf = ({ errors }: ImportRow): string[] => errors.map((error) => texts.cellText(error.field,
  messages.text(serverFieldMessage(error, props.language), TRY_AGAIN)));
</script>

<template>
  <div class="import-rows">
    <div class="import-rows__tools">
      <UiSelectField id="bulk-import-kind" class="import-rows__kind" :label="t('web.products.bulk.import.show')"
        :options="options" :model-value="kind" @update:model-value="choose" />
      <p class="import-rows__shown" role="status">
        {{ t('web.products.bulk.import.shown', [format.number(page * PAGE_SIZE + 1),
          format.number(page * PAGE_SIZE + shown.length), format.number(chosen.length)]) }}
      </p>
      <nav v-if="last > 0" class="import-rows__pages" :aria-label="t('web.list.pages')" tabindex="-1" data-focus-home>
        <UiButton variant="quiet" icon="previousPage" :aria-label="t('web.list.previousPage')" :disabled="page === 0"
          @click="goTo(page - 1)" />
        <span>{{ t('web.list.pageOf', [format.number(page + 1), format.number(last + 1)]) }}</span>
        <UiButton variant="quiet" icon="nextPage" :aria-label="t('web.list.nextPage')" :disabled="page === last"
          @click="goTo(page + 1)" />
      </nav>
    </div>
    <ul class="import-rows__list" :aria-label="t('web.products.bulk.import.rows')">
      <li v-for="row in shown" :key="row.row" class="import-rows__row"
        :class="{ 'import-rows__row--refused': row.errors.length > 0 }">
        <strong>{{ heading(row) }}</strong>
        <p v-if="differing.has(row.row)" class="import-rows__line">{{ t('web.products.bulk.import.differs') }}</p>
        <ul v-if="row.errors.length > 0" class="import-rows__errors">
          <li v-for="error in errorsOf(row)" :key="error">{{ error }}</li>
        </ul>
        <details v-if="row.action === 'CREATED' && changesOf(row).length > 0">
          <summary>{{ t('web.products.bulk.import.fields', [format.number(changesOf(row).length)]) }}</summary>
          <ul class="import-rows__changes">
            <li v-for="change in changesOf(row)" :key="change.column">{{ texts.changeText(change, true) }}</li>
          </ul>
        </details>
        <ul v-else-if="changesOf(row).length > 0" class="import-rows__changes">
          <li v-for="change in changesOf(row)" :key="change.column">{{ texts.changeText(change, false) }}</li>
        </ul>
        <p v-if="hasNewStockUnit(row)" class="import-rows__line">{{ t('web.products.bulk.import.stockUnit') }}</p>
        <p v-if="row.warnings.length > 0" class="import-rows__line import-rows__warning">
          {{ t('web.products.bulk.import.warning') }}
          <span v-for="{ code } in row.warnings" :key="code">{{ t(enumKey('NutritionWarning', code)) }} </span>
        </p>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.import-rows,
.import-rows__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.import-rows__tools {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--app-space-3);
}

.import-rows__kind {
  width: 18rem;
}

.import-rows__shown {
  margin: 0 auto 0 0;
  color: var(--app-text-muted);
}

.import-rows__pages {
  display: flex;
  align-items: center;
  gap: var(--app-space-1);
}

.import-rows__list {
  padding: 0;
  margin: 0;
  list-style: none;
}

.import-rows__row {
  padding: var(--app-space-2) var(--app-space-3);
  overflow-wrap: anywhere;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.import-rows__row--refused {
  border: 2px solid var(--app-error);
}

.import-rows__line {
  margin: 0;
}

.import-rows__warning {
  color: var(--app-text-muted);
}

.import-rows__errors,
.import-rows__changes {
  padding-inline-start: var(--app-space-4);
  margin: 0;
  white-space: pre-line;
}

.import-rows__errors {
  font-weight: 650;
}
</style>
