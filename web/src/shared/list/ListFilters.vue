<script setup lang="ts" generic="Row, F extends FilterDefinitions">
import { computed } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { useFormat } from '@/shared/format';
import { UiButton, UiDecimalField, UiMultiSelect, UiSelectField, UiTextField, type ChoiceOption } from '@/shared/ui';
import {
  dateRangeProblem, isChoosable, isOffered, numberRangeProblem, TEXT_FILTER_MAX_LENGTH, type BooleanFilter, type DateRange,
  type FilterDefinitions, type ListFilter, type MultiChoiceFilter, type NumberRange, type NumberRangeFilter,
} from './filters';
import type { FieldMessage } from '@/shared/ui';
import ListChosenRecord from './ListChosenRecord.vue';
import ListRecordFilter from './ListRecordFilter.vue';
import type { ListView } from './useListView';

/**
 * W00.6, Q-UX-2: the search field and the filter controls a list declares, with "reset filters", which goes when it is
 * pressed and leaves the focus here (Q-UX-1).
 */
const props = defineProps<{ list: ListView<Row, F>; idPrefix: string }>();
const { t } = useText();
const format = useFormat();
/** The search goes to the same kind of API parameter as a text filter. */
const SEARCH_MAX_LENGTH = TEXT_FILTER_MAX_LENGTH;
const MIN = 'min';
const MAX = 'max';
const TRUE = 'true';
const FALSE = 'false';
const FROM = 'from';
const TO = 'to';

const entries = computed((): [string, ListFilter][] => Object.entries(props.list.options.filters ?? {})
  .filter(([key, filter]) => isOffered(filter) && (isChoosable(filter) || valueOf(key) !== filter.empty)));

function valueOf(key: string): unknown {
  return (props.list.filters as Record<string, unknown>)[key];
}

function set(key: string, value: unknown): void {
  props.list.setFilter(key as never, value as never);
}

function booleanOptions(filter: BooleanFilter): ChoiceOption[] {
  return [{ value: TRUE, label: t(filter.yes) }, { value: FALSE, label: t(filter.no) }];
}

function booleanText(value: unknown): string {
  return typeof value === 'boolean' ? String(value) : '';
}

function text(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

function setBoolean(key: string, text: string): void {
  set(key, text === '' ? null : text === TRUE);
}

function setRangeEnd(key: string, end: keyof DateRange, date: string): void {
  set(key, { ...(valueOf(key) as DateRange), [end]: date });
}

function rangeEnd(key: string, end: keyof DateRange): string {
  return (valueOf(key) as DateRange)[end];
}

function chosen(key: string): readonly string[] {
  return valueOf(key) as readonly string[];
}

/** The folded multi-choice filter shows what is chosen: "All" or the number. */
function multiSummary(key: string, filter: MultiChoiceFilter): string {
  const count = chosen(key).length;
  return `${t(filter.label)}: ${count === 0 ? t('web.list.all') : t('web.list.chosen', [format.number(count)])}`;
}

function numberEnd(key: string, end: keyof NumberRange): string {
  return (valueOf(key) as NumberRange)[end];
}

function setNumberEnd(key: string, end: keyof NumberRange, value: string): void {
  set(key, { ...(valueOf(key) as NumberRange), [end]: value });
}

/** Why a typed number range is not applied, at the field it concerns (the order at `max`). */
function numberErrors(key: string, filter: NumberRangeFilter, end: keyof NumberRange): FieldMessage[] {
  const problem = numberRangeProblem(valueOf(key) as NumberRange, filter.fractionDigits);
  if (problem === end) {
    return [{ code: 'NOT_A_NUMBER', message: t('web.list.invalidNumber', [format.number(filter.fractionDigits)]) }];
  }
  return problem === 'order' && end === MAX ? [{ code: 'RANGE_ORDER', message: t('web.list.numberOrder') }] : [];
}

/** Why a typed date range is not applied, at the field it concerns (the order at `to`). */
function rangeErrors(key: string, end: keyof DateRange): FieldMessage[] {
  const problem = dateRangeProblem(valueOf(key) as DateRange);
  if (problem === end) {
    return [{ code: 'INVALID_DATE', message: t('web.list.invalidDate') }];
  }
  return problem === 'order' && end === TO ? [{ code: 'RANGE_ORDER', message: t('web.list.rangeOrder') }] : [];
}
</script>

<template>
  <div class="list-filters" role="search" tabindex="-1" data-focus-home>
    <div v-if="list.options.search !== undefined" class="list-filters__search">
      <UiTextField
        :id="`${idPrefix}-search`"
        type="search"
        :label="t(list.options.search)"
        :model-value="list.search.value"
        :maxlength="SEARCH_MAX_LENGTH"
        @update:model-value="list.setSearch"
      />
    </div>
    <template v-for="[key, filter] in entries" :key="key">
      <ListChosenRecord
        v-if="!isChoosable(filter)"
        class="list-filters__record"
        :label="t(filter.label)"
        :name="t('web.list.record.unnamed', [text(valueOf(key))])"
        :remove-id="`${idPrefix}-filter-${key}-remove`"
        @remove="keepingFocus(() => set(key, filter.empty))"
      />
      <UiTextField
        v-else-if="filter.kind === 'text'"
        :id="`${idPrefix}-filter-${key}`"
        :label="t(filter.label)"
        :model-value="text(valueOf(key))"
        :maxlength="filter.maxLength"
        @update:model-value="set(key, $event)"
      />
      <div v-else-if="filter.kind === 'choice'" class="list-filters__choice">
        <UiSelectField
          :id="`${idPrefix}-filter-${key}`"
          :label="t(filter.label)"
          :options="filter.options()"
          :placeholder="t('web.list.all')"
          :model-value="text(valueOf(key))"
          @update:model-value="set(key, $event)"
        />
      </div>
      <div v-else-if="filter.kind === 'boolean'" class="list-filters__choice">
        <UiSelectField
          :id="`${idPrefix}-filter-${key}`"
          :label="t(filter.label)"
          :options="booleanOptions(filter)"
          :placeholder="t('web.list.all')"
          :model-value="booleanText(valueOf(key))"
          @update:model-value="setBoolean(key, $event)"
        />
      </div>
      <UiMultiSelect
        v-else-if="filter.kind === 'multiChoice' && filter.open"
        :id="`${idPrefix}-filter-${key}`"
        class="list-filters__open"
        :label="t(filter.label)"
        :options="filter.options()"
        :incomplete="filter.complete?.() === false"
        :model-value="chosen(key)"
        @update:model-value="set(key, $event)"
      />
      <UiMultiSelect
        v-else-if="filter.kind === 'multiChoice'"
        :id="`${idPrefix}-filter-${key}`"
        class="list-filters__multi"
        :label="t(filter.label)"
        :options="filter.options()"
        :summary="multiSummary(key, filter)"
        :incomplete="filter.complete?.() === false"
        :model-value="chosen(key)"
        @update:model-value="set(key, $event)"
      />
      <ListRecordFilter
        v-else-if="filter.kind === 'record'"
        :id="`${idPrefix}-filter-${key}`"
        :key="`${key}-${list.filterResets.value}`"
        class="list-filters__record"
        :filter="filter"
        :model-value="text(valueOf(key))"
        @update:model-value="set(key, $event)"
      />
      <fieldset v-else-if="filter.kind === 'numberRange'" class="list-filters__range">
        <legend>{{ t(filter.label) }}</legend>
        <UiDecimalField
          :id="`${idPrefix}-filter-${key}-min`"
          :label="t('web.list.from')"
          :fraction-digits="filter.fractionDigits"
          :model-value="numberEnd(key, MIN)"
          :errors="numberErrors(key, filter, MIN)"
          @update:model-value="setNumberEnd(key, MIN, $event)"
        />
        <UiDecimalField
          :id="`${idPrefix}-filter-${key}-max`"
          :label="t('web.list.to')"
          :fraction-digits="filter.fractionDigits"
          :model-value="numberEnd(key, MAX)"
          :errors="numberErrors(key, filter, MAX)"
          @update:model-value="setNumberEnd(key, MAX, $event)"
        />
      </fieldset>
      <fieldset v-else class="list-filters__range">
        <legend>{{ t(filter.label) }}</legend>
        <UiTextField
          :id="`${idPrefix}-filter-${key}-from`"
          type="date"
          :label="t('web.list.from')"
          :model-value="rangeEnd(key, FROM)"
          :max="rangeEnd(key, TO) || undefined"
          :errors="rangeErrors(key, FROM)"
          @update:model-value="setRangeEnd(key, FROM, $event)"
        />
        <UiTextField
          :id="`${idPrefix}-filter-${key}-to`"
          type="date"
          :label="t('web.list.to')"
          :model-value="rangeEnd(key, TO)"
          :min="rangeEnd(key, FROM) || undefined"
          :errors="rangeErrors(key, TO)"
          @update:model-value="setRangeEnd(key, TO, $event)"
        />
      </fieldset>
    </template>
    <UiButton
      v-if="list.narrowed.value"
      class="list-filters__reset"
      variant="quiet"
      icon="resetFilters"
      :label="t('web.list.resetFilters')"
      @click="keepingFocus(() => list.resetFilters())"
    />
  </div>
</template>

<style scoped>
.list-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--app-space-3);
}

/* Widths instead of flex bases: they make up the width the toolbar of the table compares with its own. */
.list-filters > * {
  flex: 0 1 auto;
  width: 10rem;
  min-width: 9rem;
}

/* As wide as the longest choice: the browser sizes its select by its options. */
.list-filters__choice {
  width: auto;
  min-width: 10rem;
  max-width: 18rem;
}

.list-filters__search {
  flex-grow: 1;
  width: 16rem;
}

.list-filters__record {
  width: 14rem;
}

.list-filters__range {
  display: flex;
  width: 20rem;
  gap: var(--app-space-2);
  margin: 0;
  padding: 0;
  border: 0;
}

.list-filters__range legend {
  padding: 0;
  margin-bottom: var(--app-space-1);
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.list-filters__multi {
  position: relative;
}

/* The unfolded choices lie above the list (their z-index is LAYER.popups); the elements are UiMultiSelect's own. */
.list-filters__multi :deep(details[open] > fieldset) {
  position: absolute;
  min-width: 100%;
  max-height: 20rem;
  overflow-y: auto;
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

/* W03.1: choices side by side, on a line of their own. */
.list-filters__open {
  width: 100%;
}

.list-filters__open :deep(fieldset) {
  flex-flow: row wrap;
  gap: var(--app-space-2) var(--app-space-4);
}

.list-filters__open :deep(legend) {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.list-filters__reset {
  flex: none;
  width: auto;
  min-width: 0;
}
</style>
