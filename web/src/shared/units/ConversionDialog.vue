<script setup lang="ts">
import { computed, watch } from 'vue';
import { decimal, maxLength, positive, required, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordDialog, ReferenceFailure, useRecordDialog, useReferenceList } from '@/shared/record';
import { UiDecimalField, UiSelectField, UiTextArea } from '@/shared/ui';
import {
  createConversion, loadConversion, updateConversion, type Conversion, type ConversionEntry,
} from './conversions';
import { CONVERSION_NOTE_MAX_LENGTH, FACTOR_FRACTION_DIGITS, FACTOR_INTEGER_DIGITS } from './limits';
import { loadAllUnits } from './units';

/**
 * W07.2, W04.3, FM-U-1: a conversion, global or of a product, new or changed: "1 from-unit = factor × to-unit". Both
 * directions follow from the one entry (FM-U-2), so the server refuses a second one for the same two units. The page
 * says in `title` and `hint` where it applies. One instance per opening (`useRecordEditing`).
 */
const props = defineProps<{ entry: ConversionEntry; title: string; hint: string }>();
const emit = defineEmits<{ close: []; saved: []; changed: []; gone: [] }>();
const { t } = useText();

interface ConversionForm {
  fromUnitId: string;
  toUnitId: string;
  factor: string;
  note: string;
}

const EMPTY: ConversionForm = { fromUnitId: '', toUnitId: '', factor: '', note: '' };

const differentUnits: Validator = (value, { values }) => (value !== '' && value === (values as ConversionForm).fromUnitId
  ? { code: 'SAME_UNIT', key: textKey('web.units.conversion.sameUnit') } : undefined);

/** D31 g: a new conversion does not start with an inactive unit. */
const start = props.entry.conversion !== undefined ? {} : {
  from: props.entry.fromUnit?.active === true ? props.entry.fromUnit : undefined,
  to: props.entry.toUnit?.active === true ? props.entry.toUnit : undefined,
};
const startUnits = [start.from, start.to].filter((unit) => unit !== undefined);

function requestBody(values: ConversionForm) {
  return {
    fromUnitId: Number(values.fromUnitId), toUnitId: Number(values.toUnitId),
    factor: toApiNumber(values.factor) as number, note: values.note.trim() || undefined, // the factor is required
  };
}

const dialog = useRecordDialog<Conversion, ConversionForm>({
  id: 'conversion',
  record: props.entry.conversion,
  initial: { ...EMPTY, fromUnitId: start.from === undefined ? '' : String(start.from.id),
    toUnitId: start.to === undefined ? '' : String(start.to.id) },
  rules: {
    fromUnitId: [required()],
    toUnitId: [required(), differentUnits],
    factor: [required(), decimal({ fractionDigits: FACTOR_FRACTION_DIGITS, integerDigits: FACTOR_INTEGER_DIGITS }),
      positive(textKey('web.units.conversion.factorPositive'))],
    note: [maxLength(CONVERSION_NOTE_MAX_LENGTH)],
  },
  values: (current) => ({
    fromUnitId: String(current.fromUnit.id), toUnitId: String(current.toUnit.id),
    factor: fromApiNumber(current.factor), note: current.note ?? '',
  }),
  load: loadConversion,
  create: (values) => createConversion({ ...requestBody(values), productId: props.entry.product?.id }),
  update: (id, values, version) => updateConversion(id, { ...requestBody(values), version }),
  events: { close: () => emit('close'), saved: () => emit('saved'), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form, record: conversion } = dialog;
defineExpose({ confirmDiscard: () => form.confirmDiscard() });

/** Every unit, by name; until loaded only those of the entry can be named. */
const units = useReferenceList(loadAllUnits, dropStartUnitsGone);

/** D31 g: an inactive unit is offered only where the conversion already has it, never for a new conversion. */
const options = computed(() => {
  const own = conversion.value === undefined ? [] : [conversion.value.fromUnit, conversion.value.toUnit];
  const offered = units.records.value?.filter((unit) => unit.active || own.some(({ id }) => id === unit.id))
    ?? (startUnits.length === 0 ? own : startUnits);
  return offered.map((unit) => ({ value: String(unit.id),
    label: t('web.units.conversion.unitOption', [unit.name, unit.abbreviation]) }));
});
const unitPlaceholder = computed(() => (units.loading.value
  ? t('web.units.conversion.loadingUnits') : t('web.units.conversion.chooseUnit')));

/** A unit it starts with was deactivated or deleted by someone else meanwhile: a new conversion does not name it. */
function dropStartUnitsGone(): void {
  const kept = (unit: { id: number } | undefined): string => (unit !== undefined
    && options.value.some((option) => option.value === String(unit.id)) ? String(unit.id) : '');
  if (startUnits.some((unit) => kept(unit) === '')) {
    form.rebase({ ...EMPTY, fromUnitId: kept(start.from), toUnitId: kept(start.to) });
  }
}

/** "Two different units" stands at the second unit, but choosing another first unit mends it too. */
watch(() => form.values.fromUnitId, () => {
  if (form.errorsOf('toUnitId').length > 0) {
    form.set('toUnitId', form.values.toUnitId);
  }
});
</script>

<template>
  <RecordDialog :dialog="dialog" :title="title">
    <p class="conversion-dialog__hint">{{ hint }}</p>
    <ReferenceFailure :list="units" :text="t('web.units.conversion.unitsFailed')"
      :next-field="form.idOf('fromUnitId')" />
    <UiSelectField v-bind="form.bind('fromUnitId')" :label="t('web.units.conversion.fromUnit')" :options="options"
      :placeholder="unitPlaceholder" required />
    <UiDecimalField v-bind="form.bind('factor')" :label="t('web.units.conversion.factor')"
      :fraction-digits="FACTOR_FRACTION_DIGITS" :min="0" :hint="t('web.units.conversion.factorHint')" required />
    <UiSelectField v-bind="form.bind('toUnitId')" :label="t('web.units.conversion.toUnit')" :options="options"
      :placeholder="unitPlaceholder" required />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.units.conversion.note')" :rows="2" />
  </RecordDialog>
</template>

<style scoped>
.conversion-dialog__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
