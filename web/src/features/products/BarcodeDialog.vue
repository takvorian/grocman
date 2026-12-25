<script setup lang="ts">
import { computed, nextTick, onScopeDispose, shallowRef, watch } from 'vue';
import { isApiError, type BarcodeCreateRequest } from '@/api';
import { decimal, maxLength, positive, required, type Validator } from '@/shared/form';
import { fromApiNumber, installationCurrency, toApiNumber } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordDialog, ReferenceFailure, useRecordDialog, useReferenceList } from '@/shared/record';
import { UiDecimalField, UiMessage, UiSelectField, UiTextArea, UiTextField } from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import { barcodeOf, isBarcode, validBarcode } from './barcodeCodes';
import {
  BARCODE_NOT_UNIQUE, createBarcode, findBarcode, loadBarcode, updateBarcode, type Barcode, type BarcodeOwner,
} from './barcodesApi';
import { AMOUNT, BARCODE_NOTE_MAX_LENGTH, PRICE } from './limits';
import { loadStores, type Product } from './productsApi';
import { useRecordChoice } from './recordChoice';
import { ProductsRoute, ProductTabName } from './routeNames';
import { scannerInput } from './scannerInput';

/**
 * W04.4, FM-P-4: a barcode of a product, new or changed. A hand scanner types the code and sends Enter, wherever the focus
 * is: Enter in a field therefore never saves, only the button does. In the field of the code it looks the code up, which
 * stays selected, so that the next scan replaces it; a scan into another field goes to the code, and that field gets back
 * what it had. A scan is taken as a whole or not at all (`scannerInput`), and while a save runs no key changes a field.
 * One instance per opening (`useRecordEditing`).
 */
const props = defineProps<{ product: Product; barcode?: Barcode | undefined }>();
const emit = defineEmits<{ close: []; saved: []; changed: []; gone: [] }>();
defineSlots<{
  /** The place beside the code for the camera and the search at other services (FM-BC). */
  codeActions?: () => unknown;
}>();
const { t } = useText();

/** Keys that press the button or link with the focus. */
const PRESSING_KEYS: readonly string[] = ['Enter', ' '];
/** Keys that lead out of a field or the dialog; every other one can change what a select has chosen. */
const KEYS_TO_LEAVE: readonly string[] = ['Tab', 'Escape'];

interface BarcodeForm {
  barcode: string;
  amount: string;
  unitId: string;
  storeId: string;
  lastPrice: string;
  note: string;
}

/** D40 (d): an amount without a unit, or a unit without an amount, says nothing. */
const contentComplete = (other: 'amount' | 'unitId'): Validator => (value, { values }) =>
  (value === '' && (values as BarcodeForm)[other] !== ''
    ? { code: 'CONTENT_INCOMPLETE', key: textKey('web.products.barcodes.contentIncomplete') } : undefined);

/** Every field: the server replaces the barcode as a whole, so what is left out here would be cleared. */
function requestBody(values: BarcodeForm): BarcodeCreateRequest {
  return {
    barcode: barcodeOf(values.barcode), amount: toApiNumber(values.amount) ?? undefined,
    unitId: values.unitId === '' ? undefined : Number(values.unitId),
    storeId: values.storeId === '' ? undefined : Number(values.storeId),
    lastPrice: toApiNumber(values.lastPrice) ?? undefined, note: values.note.trim() || undefined,
  };
}

const units = useReferenceList(loadAllUnits);
const stores = useReferenceList(loadStores);

const dialog = useRecordDialog<Barcode, BarcodeForm>({
  id: 'barcode',
  record: props.barcode,
  initial: { barcode: '', amount: '', unitId: '', storeId: '', lastPrice: '', note: '' },
  rules: {
    barcode: [required(), validBarcode],
    amount: [contentComplete('unitId'), decimal(AMOUNT), positive(textKey('web.products.amountPositive'))],
    unitId: [contentComplete('amount'), (...value) => unitChoice.available(...value)],
    storeId: [(...value) => storeChoice.available(...value)],
    lastPrice: [decimal({ ...PRICE, min: 0 })],
    note: [maxLength(BARCODE_NOTE_MAX_LENGTH)],
  },
  values: (current) => ({
    barcode: current.barcode, amount: fromApiNumber(current.amount), unitId: String(current.unit?.id ?? ''),
    storeId: String(current.store?.id ?? ''), lastPrice: fromApiNumber(current.lastPrice), note: current.note ?? '',
  }),
  load: (id, signal) => loadBarcode(props.product.id, id, signal),
  create: (values) => noticingRefusal(() => createBarcode(props.product.id, requestBody(values))),
  update: (id, values, version) => noticingRefusal(() => updateBarcode(props.product.id, id,
    { ...requestBody(values), version })),
  events: { close: () => emit('close'), saved: () => emit('saved'), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form, record } = dialog;
const unitChoice = useRecordChoice(form, 'unitId', units, () => record.value?.unit);
const storeChoice = useRecordChoice(form, 'storeId', stores, () => record.value?.store);
defineExpose({ confirmDiscard: dialog.confirmDiscard });

async function noticingRefusal(request: () => Promise<Barcode>): Promise<Barcode> {
  try {
    return await request();
  } catch (error) {
    if (isApiError(error)) {
      unitChoice.refused(error);
      storeChoice.refused(error);
      if (error.code === BARCODE_NOT_UNIQUE) {
        void findOwner({ again: true });
      }
    }
    throw error;
  }
}

/** The product that had the code when it was looked up. */
const found = shallowRef<{ code: string; owner: BarcodeOwner }>();
const code = computed(() => barcodeOf(form.values.barcode));
/** Of the code in the field now; the edited barcode itself is no obstacle. */
const owner = computed(() => (found.value?.code === code.value && found.value.owner.barcodeId !== record.value?.id
  ? found.value.owner : undefined));
let search = new AbortController();
onScopeDispose(() => search.abort());
let searched = '';

/** Only a help: when it fails, saving says that the code is taken. */
async function findOwner({ again = false } = {}): Promise<void> {
  const wanted = code.value;
  if (!again && wanted === searched) {
    return; // by Enter, before the field was left
  }
  search.abort();
  searched = wanted;
  if (!isBarcode(wanted) || wanted === record.value?.barcode) {
    return;
  }
  const current = new AbortController();
  search = current;
  try {
    const answer = await findBarcode(wanted, current.signal);
    if (!current.signal.aborted) {
      found.value = answer === undefined ? undefined : { code: wanted, owner: answer };
    }
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    if (search === current) {
      searched = '';
    }
  }
}

const codeField = computed(() => {
  const { onBlur, ...binding } = form.bind('barcode');
  return { ...binding, onBlur: () => {
    onBlur();
    void findOwner();
  } };
});

const codeInput = (): HTMLInputElement | null => document.getElementById(form.idOf('barcode')) as HTMLInputElement | null;

/** Enter in the field of the code, or a scan. */
async function codeEntered(): Promise<void> {
  form.touch('barcode');
  void findOwner();
  await nextTick(); // the scanned code has arrived in the field
  codeInput()?.focus();
  codeInput()?.select();
}

type InputElement = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;
const isInput = (target: EventTarget | null): target is InputElement => target instanceof HTMLInputElement
  || target instanceof HTMLTextAreaElement || target instanceof HTMLSelectElement;

/** What stands in an element, as typed: also what is no number yet. */
interface Content {
  element: InputElement;
  text: string;
}

/** As if the user had typed it: the field tells its form. */
function putBack({ element, text }: Content): void {
  if (element.value !== text) {
    element.value = text;
    element.dispatchEvent(new Event(element instanceof HTMLSelectElement ? 'change' : 'input', { bubbles: true }));
  }
}

const noticeScan = scannerInput<Content | undefined>({
  isBlocked: () => form.busy.value,
  before: (target) => (isInput(target) && target !== codeInput() ? { element: target, text: target.value } : undefined),
  scanned(scan, before) {
    if (before !== undefined) {
      putBack(before);
    }
    form.set('barcode', scan);
    void codeEntered();
  },
});

/** Whether a key that does not count would change a field or press a button. */
const wouldAct = ({ key, ctrlKey, metaKey, target }: KeyboardEvent): boolean => key === 'Enter'
  || (key.length === 1 && !ctrlKey && !metaKey)
  || (target instanceof HTMLSelectElement && !KEYS_TO_LEAVE.includes(key));

function keyPressed(event: KeyboardEvent): void {
  const kind = noticeScan(event);
  const { key, target } = event;
  if (kind === 'blocked') {
    if (wouldAct(event)) {
      event.preventDefault();
    }
  } else if (kind === 'scanned' || (kind === 'following' && !isInput(target) && PRESSING_KEYS.includes(key))) {
    event.preventDefault(); // or the button that has the focus would be pressed
  } else if (key === 'Enter' && target instanceof HTMLInputElement) {
    event.preventDefault();
    if (target === codeInput()) {
      void codeEntered();
    }
  }
}

/** "Amount and unit" stands at the one that is missing, but clearing the other one mends it too. */
watch(() => [form.values.amount, form.values.unitId], () => {
  for (const [field, value] of [['amount', form.values.amount], ['unitId', form.values.unitId]] as const) {
    if (value === '' && form.errorsOf(field).length > 0) {
      form.set(field, value);
    }
  }
});

const title = computed(() => (record.value === undefined ? t('web.products.barcodes.newTitle', [props.product.name])
  : t('web.products.barcodes.editTitle', [props.product.name])));
const contentHint = computed(() => (props.product.purchaseUnit === undefined ? t('web.products.barcodes.contentHint')
  : t('web.products.barcodes.contentHintUnit', [props.product.purchaseUnit.name])));
</script>

<template>
  <RecordDialog :dialog="dialog" :title="title" @key="keyPressed">
    <div class="barcode-dialog__code">
      <div class="barcode-dialog__field">
        <UiTextField v-bind="codeField" :label="t('web.products.barcodes.code')" autocomplete="off"
          autocapitalize="off" :spellcheck="false" :hint="t('web.products.barcodes.codeHint')" required />
      </div>
      <slot name="codeActions" />
    </div>
    <UiMessage v-if="owner !== undefined">
      <template v-if="owner.product.id === product.id">{{ t('web.products.barcodes.takenHere') }}</template>
      <template v-else>
        {{ t('web.products.barcodes.taken', [owner.product.name]) }}
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: owner.product.id },
          query: { tab: ProductTabName.BARCODES } }">
          {{ t('web.products.barcodes.toOwner', [owner.product.name]) }}
        </RouterLink>
      </template>
    </UiMessage>
    <p class="barcode-dialog__hint">{{ contentHint }}</p>
    <ReferenceFailure :list="units" :text="t('web.units.conversion.unitsFailed')" :next-field="form.idOf('unitId')" />
    <div class="barcode-dialog__content">
      <UiDecimalField v-bind="form.bind('amount')" :label="t('web.products.barcodes.amount')"
        :fraction-digits="AMOUNT.fractionDigits" :min="0" />
      <UiSelectField v-bind="form.bind('unitId')" :label="t('web.products.barcodes.unit')"
        :options="unitChoice.options.value" :placeholder="t('web.products.barcodes.noUnit')" />
    </div>
    <ReferenceFailure :list="stores" :text="t('web.products.choice.failed', [t('web.products.barcodes.store')])"
      :next-field="form.idOf('storeId')" />
    <UiSelectField v-bind="form.bind('storeId')" :label="t('web.products.barcodes.store')"
      :options="storeChoice.options.value" :placeholder="t('web.products.noStore')" />
    <UiDecimalField v-bind="form.bind('lastPrice')" :label="t('web.products.barcodes.lastPrice')"
      :fraction-digits="PRICE.fractionDigits" :min="0"
      :hint="t('web.products.barcodes.priceHint', [installationCurrency])" />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.products.barcodes.note')" :rows="2" />
  </RecordDialog>
</template>

<style scoped>
.barcode-dialog__code {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  align-items: start;
}

.barcode-dialog__field {
  flex: 1 1 14rem;
}

.barcode-dialog__content {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

.barcode-dialog__hint {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
