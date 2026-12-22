<script setup lang="ts">
import { useId, watch } from 'vue';
import { api, call } from '@/api';
import { useDeletion } from '@/shared/composables/deletion';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { CONVERSION_SCOPES } from '@/shared/i18n/dynamicKeys';
import { choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { UiBadge, UiButton, UiMessage, type MenuEntry } from '@/shared/ui';
import { FACTOR_FRACTION_DIGITS } from './limits';
import { deleteConversion, type Conversion, type ConversionScope, type Unit } from './unitsApi';

/**
 * Conversions, each read as "1 Packung = 500 g" (FM-U-1): with `unit` those of the unit in either direction, with
 * their scope and the filter for it (W07.2), without it the global ones of all units (W07.3). Every conversion the
 * server knows is listed; only global ones are changed here, those of a product or barcode with the product.
 */
const props = defineProps<{ unit?: Unit; canWrite: boolean; revision: number }>();
const emit = defineEmits<{ add: []; edit: [conversion: Conversion]; changed: [] }>();
const { t } = useText();
const format = useFormat();
const deletion = useDeletion();
const headingId = useId();
/** Which of the two lists this is; the parent creates the component anew for another unit. */
const ofUnit = props.unit !== undefined;

function fromSide(conversion: Conversion): string {
  return format.amount(1, conversion.fromUnit.name);
}

/** With every decimal the factor has (up to six), never rounded to nothing. */
function toSide(conversion: Conversion): string {
  return format.amount(conversion.factor, conversion.toUnit.abbreviation, FACTOR_FRACTION_DIGITS);
}

function equation(conversion: Conversion): string {
  return t('web.units.conversions.equation', [fromSide(conversion), toSide(conversion)]);
}

function scopeName(scope: ConversionScope): string {
  return t(enumKey('ConversionScope', scope));
}

/** In rem: a long name or note wraps instead of widening the list beside the units (Q-UX-1). */
const FROM_WIDTH = { min: 5.5, max: 14 };
const TO_WIDTH = { min: 4.5, max: 12 };
const NOTE_WIDTH = { min: 4, max: 20 };

const columns = listColumns<Conversion>()([
  { key: 'from', label: textKey('web.units.conversions.from'), value: fromSide, sortField: 'fromUnit',
    hideable: false, width: FROM_WIDTH },
  { key: 'to', label: textKey('web.units.conversions.to'), value: toSide, sortField: 'toUnit',
    hideable: false, width: TO_WIDTH },
  ...(ofUnit ? [{ key: 'scope', label: textKey('web.units.conversions.scope'),
    value: (conversion: Conversion) => scopeName(conversion.scope) }] : []),
  { key: 'note', label: textKey('web.units.conversions.note'), value: (conversion) => conversion.note,
    width: NOTE_WIDTH },
  // the bare number, for sorting and for calculating in the exported file
  { key: 'factor', label: textKey('web.units.conversions.factor'), type: 'number',
    value: (conversion) => conversion.factor, fractionDigits: FACTOR_FRACTION_DIGITS, sortField: 'factor',
    hiddenByDefault: true },
]);

function actions(conversion: Conversion): MenuEntry[] {
  if (!props.canWrite || conversion.scope !== 'GLOBAL') {
    return [];
  }
  return [
    { kind: 'action', id: 'edit', label: t('web.units.conversions.edit'), icon: 'edit',
      select: () => emit('edit', conversion) },
    { kind: 'action', id: 'delete', label: t('web.units.conversions.delete'), icon: 'delete',
      select: () => void deletion.remove({ name: equation(conversion), version: conversion.version,
        send: (headers) => deleteConversion(conversion.id, headers),
        done: () => emit('changed'),
        refresh: () => emit('changed') }) },
  ];
}

const list = useListView({
  viewKey: ofUnit ? 'units.conversions' : 'units.globalConversions',
  title: ofUnit ? textKey('web.units.conversions.title') : textKey('web.units.conversions.globalTitle'),
  columns,
  rowKey: (conversion) => conversion.id,
  rowName: equation,
  compact: true,
  rowActions: actions,
  showRowActions: () => props.canWrite,
  filters: ofUnit ? {
    scope: choiceFilter(textKey('web.units.conversions.scope'),
      () => CONVERSION_SCOPES.map((scope) => ({ value: scope, label: scopeName(scope) }))),
  } : undefined,
  load: (query, signal) => call(api.listUnitConversions({
    query: { ...pageParams(query), unitId: props.unit?.id,
      scope: ofUnit ? (query.filters.scope || undefined) as ConversionScope | undefined : 'GLOBAL' },
    signal, headers: listHeaders(query),
  })),
});

watch(() => props.revision, () => list.reload());
</script>

<template>
  <section class="conversions" :aria-labelledby="headingId">
    <div class="conversions__head">
      <h2 :id="headingId" class="conversions__heading">
        {{ unit === undefined ? t('web.units.conversions.globalTitle')
          : t('web.units.conversions.heading', [unit.name]) }}
      </h2>
      <UiButton v-if="canWrite" variant="secondary" icon="add"
        :label="unit === undefined ? t('web.units.conversions.addGlobal') : t('web.units.conversions.add')"
        @click="emit('add')" />
    </div>
    <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="deletion.dismiss()">
      {{ deletion.message.value }}
    </UiMessage>
    <DataTable :list="list">
      <template #cell-to="{ text }">{{ t('web.units.conversions.equals', [text]) }}</template>
      <template #cell-scope="{ row, text }">
        <UiBadge :tone="row.scope === 'GLOBAL' ? 'neutral' : 'accent'">{{ text }}</UiBadge>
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

.conversions__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.conversions__heading {
  margin: 0;
  overflow-wrap: anywhere;
  font-size: 1.125rem;
}
</style>
