<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, watch } from 'vue';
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
 *
 * One instance per opening: the page renders it while the dialog is open, with a new `key` each time. So the fields,
 * what is sent and every answer belong to this one entry; a late answer finds nothing left to change.
 */
const props = defineProps<{ entry: ConversionEntry }>();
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

/** The conversion as last loaded; `undefined` = a new one. */
const conversion = ref(props.entry.conversion);
/** D31 g: a new conversion does not start with an inactive unit. */
const startUnit = conversion.value === undefined && props.entry.fromUnit?.active === true ? props.entry.fromUnit
  : undefined;
/** Closing the dialog cancels what it still reads. */
const closed = new AbortController();
onScopeDispose(() => closed.abort());

const form = useForm({
  id: 'conversion',
  initial: { ...EMPTY, fromUnitId: startUnit === undefined ? '' : String(startUnit.id) },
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
    return conversion.value === undefined ? createConversion(body)
      : updateConversion(conversion.value.id, { ...body, version });
  }),
  reload: async () => {
    const id = conversion.value?.id;
    if (id !== undefined) {
      await noticingGone(async () => edit(await loadConversion(id, closed.signal)));
      emit('changed');
    }
  },
});
if (conversion.value !== undefined) {
  edit(conversion.value);
}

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
const unitsLoading = ref(false);
/** Stays until the units are there, so that "try again" keeps the focus while it loads. */
const unitsFailed = ref(false);
const failure = ref<HTMLElement | null>(null);

/** D31 g: an inactive unit is offered only where the conversion already has it, never for a new conversion. */
const options = computed(() => {
  const own = conversion.value === undefined ? [] : [conversion.value.fromUnit, conversion.value.toUnit];
  const offered = units.value?.filter((unit) => unit.active || own.some(({ id }) => id === unit.id))
    ?? (startUnit === undefined ? own : [startUnit]);
  return offered.map((unit) => ({ value: String(unit.id),
    label: t('web.units.conversion.unitOption', [unit.name, unit.abbreviation]) }));
});
const unitPlaceholder = computed(() => (unitsLoading.value
  ? t('web.units.conversion.loadingUnits') : t('web.units.conversion.chooseUnit')));

function edit(current: Conversion): void {
  conversion.value = current;
  form.load({
    fromUnitId: String(current.fromUnit.id), toUnitId: String(current.toUnit.id),
    factor: fromApiNumber(current.factor), note: current.note ?? '',
  }, current.version);
}

async function loadUnits(): Promise<void> {
  if (unitsLoading.value) {
    return;
  }
  unitsLoading.value = true;
  try {
    units.value = await loadAllUnits(closed.signal);
    dropStartUnitGone();
    await endFailure();
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    unitsFailed.value = true;
  } finally {
    unitsLoading.value = false;
  }
}

/** W00.7: "try again" goes; the focus it had goes on to the first field instead of leaving the dialog. */
async function endFailure(): Promise<void> {
  const focused = failure.value?.contains(document.activeElement) === true;
  unitsFailed.value = false;
  if (focused) {
    await nextTick();
    document.getElementById(form.idOf('fromUnitId'))?.focus();
  }
}

/** The chosen unit was deactivated or deleted by someone else meanwhile: a new conversion does not start with it. */
function dropStartUnitGone(): void {
  if (startUnit !== undefined && !options.value.some((option) => option.value === String(startUnit.id))) {
    form.rebase(EMPTY);
  }
}

void loadUnits();

/** "Two different units" stands at the second unit, but choosing another first unit mends it too. */
watch(() => form.values.fromUnitId, () => {
  if (form.errorsOf('toUnitId').length > 0) {
    form.set('toUnitId', form.values.toUnitId);
  }
});

const title = computed(() => (conversion.value === undefined ? t('web.units.conversion.newTitle')
  : t('web.units.conversion.editTitle')));

/** W00.7: not while the save runs: its answer decides (it closes the dialog, or says why it was refused). */
async function close(): Promise<void> {
  if (!form.busy.value && await form.confirmDiscard()) {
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
  <UiDialog open :title="title" :close-label="t('web.dialog.close')" @close="close">
    <form class="conversion-dialog" novalidate @submit.prevent="submit">
      <p class="conversion-dialog__hint">{{ t('web.units.conversion.hint') }}</p>
      <div v-if="unitsFailed" ref="failure" class="conversion-dialog__failure">
        <span v-if="!unitsLoading" role="alert">{{ t('web.units.conversion.unitsFailed') }}</span>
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
