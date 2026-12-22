<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { decimal, FormActions, FormStatus, maxLength, required, useForm, type Validator } from '@/shared/form';
import { fromApiNumber, isCanonicalDecimal, toApiNumber } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiDecimalField, UiDialog, UiSelectField, UiTextArea } from '@/shared/ui';
import { CONVERSION_NOTE_MAX_LENGTH, FACTOR_FRACTION_DIGITS, FACTOR_INTEGER_DIGITS } from './limits';
import {
  createConversion, loadAllUnits, loadConversion, updateConversion, type Conversion, type ConversionEntry, type Unit,
} from './unitsApi';

/**
 * W07.2, FM-U-1: a global conversion, new or changed: "1 from-unit = factor × to-unit". Both directions follow from
 * the one entry (FM-U-2), so the server refuses a second one for the same two units.
 */
const props = defineProps<{
  /** What to edit; the dialog is open while there is something. */
  entry?: ConversionEntry;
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
const positive: Validator = (value) => (isCanonicalDecimal(value) && (value === '0' || value.startsWith('-'))
  ? { code: 'POSITIVE', key: textKey('web.units.conversion.factorPositive') } : undefined);

/**
 * The entry the fields were filled from; `undefined` conversion = a new one. What is sent (id, version, values) comes
 * from here and the form alone, never from the prop, so it always belongs to one conversion.
 */
const source = ref<ConversionEntry>({});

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
    const { conversion } = source.value;
    return conversion === undefined ? createConversion(body) : updateConversion(conversion.id, { ...body, version });
  }),
  reload: async () => {
    const { conversion } = source.value;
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

/** Every unit, by name; `undefined` until loaded: then only those of the entry can be named. */
const units = ref<readonly Unit[]>();
const unitsFailed = ref(false);
let loading: AbortController | undefined;
onScopeDispose(() => loading?.abort());

/** D31 g: an inactive unit is offered only where the conversion already has it, never for a new conversion. */
const options = computed(() => {
  const { conversion, fromUnit } = source.value;
  const own = conversion === undefined ? [] : [conversion.fromUnit, conversion.toUnit];
  const offered = units.value?.filter((unit) => unit.active || own.some(({ id }) => id === unit.id))
    ?? (fromUnit === undefined ? own : [fromUnit]);
  return offered.map((unit) => ({ value: String(unit.id),
    label: t('web.units.conversion.unitOption', [unit.name, unit.abbreviation]) }));
});
const unitPlaceholder = computed(() => (units.value === undefined && !unitsFailed.value
  ? t('web.units.conversion.loadingUnits') : t('web.units.conversion.chooseUnit')));

function edit(conversion: Conversion): void {
  source.value = { conversion };
  form.load({
    fromUnitId: String(conversion.fromUnit.id), toUnitId: String(conversion.toUnit.id),
    factor: fromApiNumber(conversion.factor), note: conversion.note ?? '',
  }, conversion.version);
}

function create(fromUnit?: Unit): void {
  const start = fromUnit?.active === true ? fromUnit : undefined;
  source.value = { fromUnit: start };
  form.load({ ...EMPTY, fromUnitId: start === undefined ? '' : String(start.id) });
}

async function loadUnits(): Promise<void> {
  loading?.abort();
  const own = new AbortController();
  loading = own;
  unitsFailed.value = false;
  units.value = undefined;
  try {
    const all = await loadAllUnits(own.signal);
    if (!own.signal.aborted) {
      units.value = all;
      dropStartUnitGone();
    }
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    unitsFailed.value = !own.signal.aborted;
  }
}

/** The chosen unit was deactivated or deleted by someone else meanwhile: a new conversion does not start with it. */
function dropStartUnitGone(): void {
  const { fromUnit } = source.value;
  if (fromUnit !== undefined && !options.value.some((option) => option.value === String(fromUnit.id))) {
    form.rebase(EMPTY);
  }
}

watch(() => props.entry, (entry) => {
  if (entry === undefined) {
    loading?.abort();
    return;
  }
  if (entry.conversion === undefined) {
    create(entry.fromUnit);
  } else {
    edit(entry.conversion);
  }
  void loadUnits();
}, { immediate: true });

/** "Two different units" stands at the second unit, but choosing another first unit mends it too. */
watch(() => form.values.fromUnitId, () => {
  if (form.errorsOf('toUnitId').length > 0) {
    form.set('toUnitId', form.values.toUnitId);
  }
});

const title = computed(() => (source.value.conversion === undefined ? t('web.units.conversion.newTitle')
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
  <UiDialog :open="entry !== undefined" :title="title" :close-label="t('web.dialog.close')" @close="close">
    <form class="conversion-dialog" novalidate @submit.prevent="submit">
      <p class="conversion-dialog__hint">{{ t('web.units.conversion.hint') }}</p>
      <div v-if="unitsFailed" class="conversion-dialog__failure">
        <span role="alert">{{ t('web.units.conversion.unitsFailed') }}</span>
        <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="loadUnits" />
      </div>
      <UiSelectField v-bind="form.bind('fromUnitId')" :label="t('web.units.conversion.fromUnit')" :options="options"
        :placeholder="unitPlaceholder" required />
      <UiDecimalField v-bind="form.bind('factor')" :label="t('web.units.conversion.factor')"
        :fraction-digits="FACTOR_FRACTION_DIGITS" :min="0" :hint="t('web.units.conversion.factorHint')" required />
      <UiSelectField v-bind="form.bind('toUnitId')" :label="t('web.units.conversion.toUnit')" :options="options"
        :placeholder="unitPlaceholder" required />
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

.conversion-dialog__failure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.conversion-dialog__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
