<script setup lang="ts">
import { computed } from 'vue';
import { isApiError, type ProductPriceCreateRequest } from '@/api';
import { calendarDate, decimal, maxLength, positive, required, type Validator } from '@/shared/form';
import { fromApiNumber, installationCurrency, toApiNumber, useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordDialog, ReferenceFailure, useRecordDialog, useReferenceList } from '@/shared/record';
import { UiCheckbox, UiDateField, UiDecimalField, UiSelectField, UiTextArea } from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import { loadBarcodes, type Barcode } from './barcodesApi';
import { AMOUNT, PRICE, PRICE_NOTE_MAX_LENGTH } from './limits';
import { changePrice, createPrice, DISH_HAS_NO_PRICES, loadPrice, type Price } from './pricesApi';
import { loadStores, type Product } from './productsApi';
import { useRecordChoice } from './recordChoice';

/**
 * W04.9, FM-PR-3, D44 (a): a price entered by hand, new or corrected: what a package cost and what it held. A chosen
 * barcode fills in the content of its package. `dish`: someone else made the product a dish, which has no prices. One instance per opening (`useRecordEditing`).
 */
const props = defineProps<{ product: Product; price?: Price | undefined }>();
const emit = defineEmits<{ close: []; saved: [price: Price]; changed: []; gone: []; dish: [] }>();
const { t } = useText();
const format = useFormat();

/** Named as the server names its fields. */
interface PriceForm {
  date: string;
  storeId: string;
  productBarcodeId: string;
  packPrice: string;
  packAmount: string;
  packUnitId: string;
  discounted: boolean;
  note: string;
}

/** D44 (f). */
const notInFuture: Validator = (value) => (String(value) > format.today()
  ? { code: 'DATE_IN_FUTURE', key: textKey('web.products.prices.dateInFuture') } : undefined);

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));

/** Only called with values the rules accept: price and amount are there. */
function requestBody(values: PriceForm): ProductPriceCreateRequest {
  return {
    date: values.date, storeId: idOf(values.storeId), productBarcodeId: idOf(values.productBarcodeId),
    packPrice: toApiNumber(values.packPrice) as number, packAmount: toApiNumber(values.packAmount) as number,
    packUnitId: Number(values.packUnitId), discounted: values.discounted, note: values.note.trim() || undefined,
  };
}

const packageContent = ({ amount, unit }: Barcode): string | undefined => (amount === undefined || unit === undefined
  ? undefined : format.amount(amount, unit.abbreviation, AMOUNT.fractionDigits));

const units = useReferenceList(loadAllUnits);
const stores = useReferenceList(loadStores);
/** As a choice of records, named with their content; a barcode is never inactive. */
const barcodes = useReferenceList(async (signal) => (await loadBarcodes(props.product.id, signal)).map((barcode) => {
  const content = packageContent(barcode);
  return { ...barcode, active: true,
    name: content === undefined ? barcode.barcode : t('web.products.inUnit', [barcode.barcode, content]) };
}));

const dialog = useRecordDialog<Price, PriceForm>({
  id: 'price',
  record: props.price,
  initial: { date: format.today(), storeId: '', productBarcodeId: '', packPrice: '', packAmount: '1',
    packUnitId: String((props.product.purchaseUnit ?? props.product.stockUnit).id), discounted: false, note: '' },
  rules: {
    date: [required(), calendarDate(), notInFuture],
    storeId: [(...value) => storeChoice.available(...value)],
    productBarcodeId: [(...value) => barcodeChoice.available(...value)],
    packPrice: [required(), decimal({ ...PRICE, min: 0 })],
    packAmount: [required(), decimal(AMOUNT), positive(textKey('web.products.amountPositive'))],
    packUnitId: [required(), (...value) => unitChoice.available(...value)],
    note: [maxLength(PRICE_NOTE_MAX_LENGTH)],
  },
  values: (current) => ({
    date: current.date, storeId: String(current.store?.id ?? ''), productBarcodeId: String(current.barcode?.id ?? ''),
    packPrice: fromApiNumber(current.packPrice), packAmount: fromApiNumber(current.packAmount),
    packUnitId: String(current.packUnit.id), discounted: current.discounted, note: current.note ?? '',
  }),
  load: (id, signal) => loadPrice(props.product.id, id, signal),
  create: (values) => noticingRefusal(() => createPrice(props.product.id, requestBody(values))),
  update: (id, values, version) => noticingRefusal(() => changePrice(props.product.id, id, requestBody(values), version)),
  events: { close: () => emit('close'), saved: (price) => emit('saved', price), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form, record } = dialog;
const unitChoice = useRecordChoice(form, 'packUnitId', units, () => record.value?.packUnit);
const storeChoice = useRecordChoice(form, 'storeId', stores, () => record.value?.store);
const barcodeChoice = useRecordChoice(form, 'productBarcodeId', barcodes, () => (record.value?.barcode === undefined
  ? undefined : { id: record.value.barcode.id, name: record.value.barcode.barcode }));
defineExpose({ confirmDiscard: dialog.confirmDiscard });

async function noticingRefusal(request: () => Promise<Price>): Promise<Price> {
  try {
    return await request();
  } catch (error) {
    if (isApiError(error)) {
      [unitChoice, storeChoice, barcodeChoice].forEach((choice) => choice.refused(error));
      if (error.code === DISH_HAS_NO_PRICES) {
        emit('dish');
      }
    }
    throw error;
  }
}

/** The package of a barcode is offered as amount and unit; without a content they stay as they are. */
const barcodeField = computed(() => {
  const binding = form.bind('productBarcodeId');
  return { ...binding, 'onUpdate:modelValue': (id: string) => {
    binding['onUpdate:modelValue'](id);
    const chosen = barcodes.records.value?.find((barcode) => String(barcode.id) === id);
    if (chosen?.amount !== undefined && chosen.unit !== undefined) {
      form.set('packAmount', fromApiNumber(chosen.amount));
      form.set('packUnitId', String(chosen.unit.id));
    }
  } };
});

const title = computed(() => (record.value === undefined ? t('web.products.prices.newTitle', [props.product.name])
  : t('web.products.prices.editTitle', [props.product.name])));
const failed = (field: string): string => t('web.products.choice.failed', [field]);
</script>

<template>
  <RecordDialog :dialog="dialog" :title="title">
    <ReferenceFailure :list="stores" :text="failed(t('web.products.prices.store'))" :next-field="form.idOf('storeId')" />
    <ReferenceFailure :list="barcodes" :text="failed(t('web.products.prices.barcode'))"
      :next-field="form.idOf('productBarcodeId')" />
    <ReferenceFailure :list="units" :text="failed(t('web.products.prices.unit'))" :next-field="form.idOf('packUnitId')" />
    <div class="price-dialog__row">
      <UiDateField v-bind="form.bind('date')" :label="t('web.products.prices.date')" :max="format.today()" required />
      <UiSelectField v-bind="form.bind('storeId')" :label="t('web.products.prices.store')"
        :options="storeChoice.options.value" :placeholder="t('web.products.prices.noStore')" />
    </div>
    <UiSelectField v-if="barcodeChoice.options.value.length > 0" v-bind="barcodeField"
      :label="t('web.products.prices.barcode')" :options="barcodeChoice.options.value"
      :placeholder="t('web.products.prices.noBarcode')" />
    <UiDecimalField v-bind="form.bind('packPrice')" :label="t('web.products.prices.packPrice')"
      :fraction-digits="PRICE.fractionDigits" :min="0" :hint="t('web.products.prices.priceHint', [installationCurrency])"
      required />
    <div class="price-dialog__row">
      <UiDecimalField v-bind="form.bind('packAmount')" :label="t('web.products.prices.amount')"
        :fraction-digits="AMOUNT.fractionDigits" :min="0" :hint="t('web.products.prices.amountHint')" required />
      <UiSelectField v-bind="form.bind('packUnitId')" :label="t('web.products.prices.unit')"
        :options="unitChoice.options.value" required />
    </div>
    <UiCheckbox v-bind="form.bind('discounted')" :label="t('web.products.prices.discounted')" />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.products.prices.note')" :rows="2" />
  </RecordDialog>
</template>

<style scoped>
.price-dialog__row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
