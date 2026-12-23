<script setup lang="ts">
import { nextTick, useId, useTemplateRef, watch } from 'vue';
import { api, call } from '@/api';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { RecordMessage, SectionHead, useRecordChanges } from '@/shared/record';
import { UiBadge, UiButton, type MenuEntry } from '@/shared/ui';
import { deleteConversion, useConversionText, type Conversion, type ConversionScope } from './conversions';
import { FACTOR_FRACTION_DIGITS } from './limits';

/**
 * Conversions, each read as "1 Package = 500 g" (FM-U-1): of a unit (W07.2), the global ones (W07.3), those of a
 * product and the ones it inherits (W04.3). The list shows every conversion that `only` picks; those of the scope
 * `changeable` are edited and deleted here, all others are read-only.
 */
const props = defineProps<{
  /** Where the list remembers its state: a constant per list. */
  viewKey: string;
  /** The name of the table and its export. */
  title: TextKey;
  heading: string;
  /** Read on every load; a list of another record gets a `:key` of its own. */
  only: { unitId?: number; productId?: number; scope?: ConversionScope };
  /** The scopes that can occur, shown in a column and offered as filter; absent where there is only one. */
  scopes?: readonly ConversionScope[];
  /** Names the barcode of a conversion in a column (slot `barcode`). */
  withBarcode?: boolean;
  /** Absent for a user who may not change conversions, and where they are only shown. */
  changeable?: ConversionScope;
  /** The label of the button for a new one, there with `changeable`. */
  addLabel?: string;
  /** Counts the changes on the page: the list reads again. */
  revision: number;
}>();
const emit = defineEmits<{ add: []; edit: [conversion: Conversion]; changed: [] }>();
defineSlots<{
  /** Explains the list, below its heading. */
  note?: () => unknown;
  barcode?: (scope: { barcode: NonNullable<Conversion['barcode']> }) => unknown;
}>();
const { t } = useText();
const text = useConversionText();
const headingId = useId();
const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
defineExpose({ heading: () => head.value?.heading ?? null });

function scopeName(scope: ConversionScope): string {
  return t(enumKey('ConversionScope', scope));
}

/** In rem: a long name or note wraps instead of widening the list beside the units (Q-UX-1). */
const FROM_WIDTH = { min: 5.5, max: 14 };
const NOTE_WIDTH = { min: 3.5, max: 20 };
const BARCODE_WIDTH = { min: 6, max: 16 };

const columns = listColumns<Conversion>()([
  { key: 'from', label: textKey('web.units.conversions.from'), value: text.from, sortField: 'fromUnit',
    hideable: false, width: FROM_WIDTH },
  { key: 'to', label: textKey('web.units.conversions.to'), value: text.to, sortField: 'toUnit',
    hideable: false, singleLine: true },
  ...(props.scopes !== undefined ? [{ key: 'scope', label: textKey('web.units.conversions.scope'),
    value: (conversion: Conversion) => scopeName(conversion.scope) }] : []),
  ...(props.withBarcode ? [{ key: 'barcode', label: textKey('web.units.conversions.barcode'),
    value: (conversion: Conversion) => conversion.barcode?.name, width: BARCODE_WIDTH }] : []),
  { key: 'note', label: textKey('web.units.conversions.note'), value: (conversion) => conversion.note,
    width: NOTE_WIDTH },
  // the bare number, for sorting and for calculating in the exported file
  { key: 'factor', label: textKey('web.units.conversions.factor'), type: 'number',
    value: (conversion) => conversion.factor, fractionDigits: FACTOR_FRACTION_DIGITS, sortField: 'factor',
    hiddenByDefault: true },
]);

/** The page counts the change (`revision`), which makes this list and the others read again. */
let reading: Promise<void> = Promise.resolve();
async function refresh(): Promise<void> {
  emit('changed');
  await nextTick(); // the new revision has arrived and started the reading
  await reading; // only then is the deleted row gone and the focus can be put where it stays (Q-UX-1)
}
const changes = useRecordChanges({ refresh });

function actions(conversion: Conversion): MenuEntry[] {
  if (conversion.scope !== props.changeable) {
    return [];
  }
  return [
    { kind: 'action', id: 'edit', label: t('web.units.conversions.edit'), icon: 'edit',
      select: () => emit('edit', conversion) },
    { kind: 'action', id: 'delete', label: t('web.units.conversions.delete'), icon: 'delete',
      select: () => void changes.remove({ name: text.equation(conversion), version: conversion.version,
        send: (headers) => deleteConversion(conversion.id, headers), done: refresh, refresh }) },
  ];
}

const list = useListView({
  viewKey: props.viewKey,
  title: props.title,
  columns,
  rowKey: (conversion) => conversion.id,
  rowName: text.equation,
  compact: true,
  rowActions: actions,
  showRowActions: () => props.changeable !== undefined,
  rowActionsDisabled: () => changes.busy.value,
  filters: props.scopes !== undefined ? {
    scope: choiceFilter(textKey('web.units.conversions.scope'),
      () => (props.scopes ?? []).map((scope) => ({ value: scope, label: scopeName(scope) }))),
  } : undefined,
  load: (query, signal) => call(api.listUnitConversions({
    query: { ...pageParams(query), ...props.only,
      ...(props.scopes !== undefined && query.filters.scope !== '' ? { scope: query.filters.scope as ConversionScope } : {}) },
    signal, headers: listHeaders(query),
  })),
});

watch(() => props.revision, () => {
  reading = list.reload();
});
</script>

<template>
  <section class="conversions" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="heading">
      <UiButton v-if="changeable !== undefined && addLabel !== undefined" variant="secondary" icon="add"
        :label="addLabel" @click="emit('add')" />
    </SectionHead>
    <slot name="note" />
    <RecordMessage :changes="changes" />
    <DataTable :list="list">
      <template #cell-to="{ text: amount }">{{ t('web.units.conversions.equals', [amount]) }}</template>
      <template #cell-scope="{ row, text: scope }">
        <UiBadge :tone="row.scope === 'GLOBAL' ? 'neutral' : 'accent'">{{ scope }}</UiBadge>
      </template>
      <template #cell-barcode="{ row }">
        <slot v-if="row.barcode !== undefined" name="barcode" :barcode="row.barcode" />
      </template>
    </DataTable>
  </section>
</template>

<style scoped>
.conversions {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}
</style>
