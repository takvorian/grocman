<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { decimal, FormActions, FormStatus, maxLength, required, useForm, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiDecimalField, UiDialog, UiSelectField, UiTextArea } from '@/shared/ui';
import { CONVERSION_NOTE_MAX_LENGTH, FACTOR_FRACTION_DIGITS, FACTOR_INTEGER_DIGITS } from './limits';
import { createConversion, loadConversion, updateConversion, type Conversion, type Unit } from './unitsApi';

/**
 * W07.2, FM-U-1: a global conversion, new or changed: "1 from-unit = factor × to-unit". Both directions follow from
 * the one entry (FM-U-2), so the server refuses a second one for the same two units.
 */
const props = defineProps<{
  open: boolean;
  /** The conversion to change; absent for a new one. */
  conversion?: Conversion;
  /** The unit a new conversion starts with (the chosen one). */
  fromUnitId?: number;
  /** Every unit, by name. */
  units: readonly Unit[];
}>();
/** `changed`: the list shows an outdated state; `gone`: someone else deleted the conversion. */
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
const positive: Validator = (value) => (value !== '' && Number(value) <= 0
  ? { code: 'POSITIVE', key: textKey('web.units.conversion.factorPositive') } : undefined);

const form = useForm({
  id: 'conversion',
  initial: EMPTY,
  rules: {
    fromUnitId: [required()],
    toUnitId: [required(), differentUnits],
    factor: [required(), decimal({ fractionDigits: FACTOR_FRACTION_DIGITS, integerDigits: FACTOR_INTEGER_DIGITS }),
      positive],
    note: [maxLength(CONVERSION_NOTE_MAX_LENGTH)],
  },
  save: (values, { version }) => noticingGone(() => {
    const body = {
      fromUnitId: Number(values.fromUnitId), toUnitId: Number(values.toUnitId),
      factor: toApiNumber(values.factor) as number, note: values.note.trim() || undefined, // the factor is required
    };
    return props.conversion === undefined ? createConversion(body)
      : updateConversion(props.conversion.id, { ...body, version });
  }),
  reload: async () => {
    const { conversion } = props;
    if (conversion !== undefined) {
      await noticingGone(async () => edit(await loadConversion(conversion.id)));
      emit('changed');
    }
  },
});

/** A 404 means that the conversion is gone: the page closes the dialog and says so. */
async function noticingGone<T>(request: () => Promise<T>): Promise<T | undefined> {
  try {
    return await request();
  } catch (error) {
    if (!isApiError(error, ErrorCode.NOT_FOUND)) {
      throw error;
    }
    form.reset();
    emit('gone');
    return undefined;
  }
}

/** The units the entry started with stay selectable although they are inactive (D31 g). */
const startUnits = ref<readonly number[]>([]);
const options = computed(() => props.units.filter((unit) => unit.active || startUnits.value.includes(unit.id))
  .map((unit) => ({ value: String(unit.id), label: t('web.units.conversion.unitOption',
    [unit.name, unit.abbreviation]) })));

function edit(conversion: Conversion): void {
  startUnits.value = [conversion.fromUnit.id, conversion.toUnit.id];
  form.load({
    fromUnitId: String(conversion.fromUnit.id), toUnitId: String(conversion.toUnit.id),
    factor: fromApiNumber(conversion.factor), note: conversion.note ?? '',
  }, conversion.version);
}

function start(): void {
  if (props.conversion !== undefined) {
    edit(props.conversion);
    return;
  }
  startUnits.value = props.fromUnitId === undefined ? [] : [props.fromUnitId];
  form.load({ ...EMPTY, fromUnitId: props.fromUnitId === undefined ? '' : String(props.fromUnitId) });
}

watch(() => props.open, (open) => {
  if (open) {
    start();
  }
}, { immediate: true });

/** "Two different units" stands at the second unit, but choosing another first unit mends it too. */
watch(() => form.values.fromUnitId, () => {
  if (form.errorsOf('toUnitId').length > 0) {
    form.set('toUnitId', form.values.toUnitId);
  }
});

const title = computed(() => (props.conversion === undefined ? t('web.units.conversion.newTitle')
  : t('web.units.conversion.editTitle')));

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  if (await form.submit() !== undefined) {
    emit('saved');
  }
}
</script>

<template>
  <UiDialog :open="open" :title="title" :close-label="t('web.dialog.close')" @close="close">
    <form class="conversion-dialog" novalidate @submit.prevent="submit">
      <p class="conversion-dialog__hint">{{ t('web.units.conversion.hint') }}</p>
      <UiSelectField v-bind="form.bind('fromUnitId')" :label="t('web.units.conversion.fromUnit')" :options="options"
        :placeholder="t('web.units.conversion.chooseUnit')" required />
      <UiDecimalField v-bind="form.bind('factor')" :label="t('web.units.conversion.factor')"
        :fraction-digits="FACTOR_FRACTION_DIGITS" :min="0" :hint="t('web.units.conversion.factorHint')" required />
      <UiSelectField v-bind="form.bind('toUnitId')" :label="t('web.units.conversion.toUnit')" :options="options"
        :placeholder="t('web.units.conversion.chooseUnit')" required />
      <UiTextArea v-bind="form.bind('note')" :label="t('web.units.conversion.note')" :rows="2" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.conversion-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.conversion-dialog__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
