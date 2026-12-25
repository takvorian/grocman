<script setup lang="ts">
import { computed, nextTick, onScopeDispose, reactive, ref, shallowRef, useId, watch } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { decimal, required, serverFieldMessage, TRY_AGAIN, useStoredMessages, type StoredFieldMessage } from '@/shared/form';
import { toApiNumber, useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure, useReferenceList } from '@/shared/record';
import { UiButton, UiDecimalField, UiMessage, UiSelectField } from '@/shared/ui';
import { FACTOR_FRACTION_DIGITS, loadAllUnits, useConversionText, type StartUnit } from '@/shared/units';
import { loadBarcodes } from './barcodesApi';
import { AMOUNT } from './limits';
import {
  CONVERSION_NOT_FOUND, CONVERSION_OUT_OF_RANGE, resolveConversion, type ConversionResult,
} from './productConversionsApi';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';

/**
 * W04.3, FM-U-3, FM-U-4: converts a sample amount as every booking of the product would, and shows the path; without a
 * path it offers to create the conversion. It changes nothing, so its input is nothing to ask about when leaving.
 */
const props = defineProps<{ product: Product; canWrite: boolean; revision: number }>();
const emit = defineEmits<{ create: [units: { fromUnit: StartUnit | undefined; toUnit: StartUnit | undefined }] }>();
const { t, locale } = useText();
const format = useFormat();
const text = useConversionText();
const messages = useStoredMessages();
const id = useId();

/** Named as the server names its parameters. */
const FIELDS = ['amount', 'from', 'to', 'barcode'] as const;
type Field = (typeof FIELDS)[number];
const RULES = { amount: [required(), decimal({ ...AMOUNT, min: 0 })], from: [required()], to: [required()], barcode: [] };

const { purchaseUnit, stockUnit } = props.product;
const input = reactive<Record<Field, string>>({ amount: '1', from: String((purchaseUnit ?? stockUnit).id),
  to: purchaseUnit === undefined ? '' : String(stockUnit.id), barcode: '' });
const errors = reactive<Record<Field, readonly StoredFieldMessage[]>>({ amount: [], from: [], to: [], barcode: [] });

const units = useReferenceList(loadAllUnits);
const barcodes = useReferenceList((signal) => loadBarcodes(props.product.id, signal), dropBarcodeGone);

/**
 * Without the list those of the product, which names them itself. Whether they are active it does not say: they count as
 * such, and the dialog that creates a conversion drops an inactive one once it has read the units.
 */
const knownUnits = computed<readonly StartUnit[]>(() => units.records.value
  ?? [stockUnit, ...(purchaseUnit === undefined || purchaseUnit.id === stockUnit.id ? [] : [purchaseUnit])]
    .map((unit) => ({ ...unit, active: true })));
const unitOptions = computed(() => knownUnits.value.map((unit) => ({ value: String(unit.id), label: t('web.units.conversion.unitOption', [unit.name, unit.abbreviation]) })));
const barcodeOptions = computed(() => (barcodes.records.value ?? [])
  .map(({ barcode }) => ({ value: barcode, label: barcode })));

type Outcome = { result: ConversionResult } | { code: typeof CONVERSION_NOT_FOUND | typeof CONVERSION_OUT_OF_RANGE;
  from: StartUnit | undefined; to: StartUnit | undefined };
const outcome = shallowRef<Outcome>();
const result = computed(() => (outcome.value !== undefined && 'result' in outcome.value ? outcome.value.result : undefined));
const failure = computed(() => (outcome.value !== undefined && 'code' in outcome.value ? outcome.value : undefined));
const busy = ref(false);
let running = new AbortController();
onScopeDispose(() => running.abort());

const idOf = (field: Field): string => `${id}-${field}`;
/** What the control of a field gets, as `form.bind` gives it. */
const binding = (field: Field) => ({ id: idOf(field), modelValue: input[field],
  errors: messages.fieldMessages(errors[field], TRY_AGAIN),
  'onUpdate:modelValue': (value: string) => changed(field, value) });
const bound = computed(() => ({ amount: binding('amount'), from: binding('from'), to: binding('to'),
  barcode: binding('barcode') }));

function check(field: Field): void {
  errors[field] = RULES[field].map((rule) => rule(input[field], { values: input })).filter((error) => error !== undefined);
}

function changed(field: Field, value: string): void {
  input[field] = value;
  errors[field] = [];
  running.abort(); // an answer about the input before
  outcome.value = undefined;
}

/** The chosen barcode was changed or deleted. */
function dropBarcodeGone(): void {
  if (input.barcode !== '' && !barcodeOptions.value.some(({ value }) => value === input.barcode)) {
    changed('barcode', '');
  }
}

async function submit(): Promise<void> {
  FIELDS.forEach(check);
  const invalid = FIELDS.find((field) => errors[field].length > 0);
  if (invalid !== undefined) {
    document.getElementById(idOf(invalid))?.focus();
    return;
  }
  await convert();
}

async function convert(): Promise<void> {
  running.abort();
  const current = new AbortController();
  running = current;
  busy.value = true;
  const language = locale.value; // of the server's messages in the answer
  try {
    outcome.value = { result: await resolveConversion({ productId: props.product.id, amount: toApiNumber(input.amount) as number,
      fromUnitId: input.from, toUnitId: input.to, barcode: input.barcode || undefined }, current.signal) };
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    if (!current.signal.aborted && error.code !== ErrorCode.ABORTED) {
      refused(error, language);
    }
  } finally {
    if (current === running) {
      busy.value = false;
    }
  }
}

function refused(error: ApiError, language: string): void {
  outcome.value = undefined;
  if (error.code === CONVERSION_NOT_FOUND || error.code === CONVERSION_OUT_OF_RANGE) {
    const unit = (chosen: string) => knownUnits.value.find((entry) => String(entry.id) === chosen);
    outcome.value = { code: error.code, from: unit(input.from), to: unit(input.to) };
    return;
  }
  const refusedFields = FIELDS.filter((field) => error.errorsOf(field).length > 0);
  if (refusedFields.length === 0) {
    throw error;
  }
  for (const field of refusedFields) {
    errors[field] = error.errorsOf(field).map((entry) => serverFieldMessage(entry, language));
  }
  void units.refresh(); // someone else deleted what was chosen
  void barcodes.refresh();
}

/** A conversion was created or changed: the outcome is computed again; "create", if it was pressed here, may go with it. */
watch(() => props.revision, async () => {
  void barcodes.refresh();
  if (outcome.value !== undefined) {
    await nextTick(); // the dialog has gone and returned the focus
    await keepingFocus(convert);
  }
});

/** The conversion of a step as it is stored, "1 Package = 500 g"; used backwards it divides. */
function storedConversion({ fromUnit, toUnit, factor, inverse }: ConversionResult['steps'][number]): string {
  return text.equation(inverse ? { fromUnit: toUnit, toUnit: fromUnit, factor } : { fromUnit, toUnit, factor });
}

function stepText(step: ConversionResult['steps'][number]): string {
  const args = [step.fromUnit.name, step.toUnit.name, format.number(step.factor, FACTOR_FRACTION_DIGITS),
    storedConversion(step), t(enumKey('ResolutionLevel', step.level))];
  return step.inverse ? t('web.products.conversionTest.divide', args) : t('web.products.conversionTest.multiply', args);
}
</script>

<template>
  <ProductSection :title="t('web.products.conversionTest.title')">
    <p class="conversion-test__note">{{ t('web.products.conversionTest.note') }}</p>
    <ReferenceFailure :list="units" :text="t('web.units.conversion.unitsFailed')" :next-field="bound.from.id" />
    <ReferenceFailure :list="barcodes" :text="t('web.products.conversionTest.barcodesFailed')"
      :next-field="bound.barcode.id" />
    <form class="conversion-test__form" novalidate @submit.prevent="submit">
      <UiDecimalField v-bind="bound.amount" :label="t('web.products.conversionTest.amount')"
        :fraction-digits="AMOUNT.fractionDigits" :min="0" required />
      <UiSelectField v-bind="bound.from" :label="t('web.units.conversion.fromUnit')" :options="unitOptions" required />
      <UiSelectField v-bind="bound.to" :label="t('web.units.conversion.toUnit')" :options="unitOptions"
        :placeholder="t('web.units.conversion.chooseUnit')" required />
      <UiSelectField v-bind="bound.barcode" :label="t('web.products.conversionTest.barcode')"
        :options="barcodeOptions" :placeholder="t('web.products.conversionTest.noBarcode')" />
      <div class="conversion-test__action">
        <UiButton type="submit" variant="secondary" :label="t('web.products.conversionTest.convert')" />
      </div>
    </form>
    <div class="conversion-test__result" :aria-busy="busy">
      <UiMessage v-if="result !== undefined" tone="info" politeness="polite">
        <p class="conversion-test__equation">
          {{ t('web.units.conversions.equation', [
            format.amount(result.amount, result.fromUnit.abbreviation, AMOUNT.fractionDigits),
            format.amount(result.result, result.toUnit.abbreviation, AMOUNT.fractionDigits)]) }}
        </p>
        <p v-if="result.steps.length === 0" class="conversion-test__note">{{ t('web.products.conversionTest.sameUnit') }}</p>
        <ol v-else class="conversion-test__steps" :aria-label="t('web.products.conversionTest.path')">
          <li v-for="step in result.steps" :key="step.conversionId">{{ stepText(step) }}</li>
        </ol>
      </UiMessage>
      <UiMessage v-else-if="failure !== undefined" politeness="polite">
        <p class="conversion-test__equation">
          {{ failure.code === CONVERSION_NOT_FOUND
            ? t('web.products.conversionTest.noPath', [failure.from?.name ?? '', failure.to?.name ?? ''])
            : t('web.products.conversionTest.outOfRange') }}
        </p>
        <UiButton v-if="canWrite && failure.code === CONVERSION_NOT_FOUND" variant="secondary" icon="add"
          :label="t('web.products.conversionTest.create')"
          @click="emit('create', { fromUnit: failure.from, toUnit: failure.to })" />
      </UiMessage>
    </div>
  </ProductSection>
</template>

<style scoped>
.conversion-test__form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

/* beside the fields, not beside their labels */
.conversion-test__action {
  padding-top: 1.5rem;
}

.conversion-test__note {
  margin: 0;
  color: var(--app-text-muted);
}

.conversion-test__equation {
  margin: 0 0 var(--app-space-2);
  font-weight: 600;
}

.conversion-test__steps {
  margin: 0;
  padding-inline-start: var(--app-space-5);
}
</style>
