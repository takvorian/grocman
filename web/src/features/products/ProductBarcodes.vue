<script setup lang="ts">
import { nextTick, onMounted, ref, useId, useTemplateRef, watch } from 'vue';
import { useRoute } from 'vue-router';
import { api, call } from '@/api';
import { useReading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { PageNote, RecordMessage, ReferenceFailure, SectionHead, useRecordChanges, useRecordEditing } from '@/shared/record';
import { UiButton, UiMessage, type MenuEntry } from '@/shared/ui';
import { loadAllUnits, useConversionText } from '@/shared/units';
import BarcodeDialog from './BarcodeDialog.vue';
import { barcodeRows, lacksConversion, type BarcodeRow } from './barcodeRows';
import { deleteBarcode, loadBarcodes, type Barcode } from './barcodesApi';
import { guardTabDialog } from './dialogGuard';
import { AMOUNT } from './limits';
import { loadBarcodeConversions } from './productConversionsApi';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';
import { ProductTabName, PURCHASE_UNIT_HASH } from './routeNames';

/**
 * W04.4, FM-P-4: the tab "barcodes": every barcode of the product with content, store and last price, and the conversion
 * the server keeps with it ("1 Package = 500 g") or why there is none; where the product lacks what a conversion needs
 * (D40 (e)), a note leads there. `?barcode=11` marks the one a conversion belongs to.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const format = useFormat();
const text = useConversionText();
const route = useRoute();
const headingId = useId();

/** In rem: long codes and notes wrap (Q-UX-1). */
const CODE_WIDTH = { min: 7, max: 18 };
const TEXT_WIDTH = { min: 5, max: 18 };

function content({ amount, unit }: Barcode): string | undefined {
  return amount === undefined || unit === undefined ? undefined
    : format.amount(amount, unit.abbreviation, AMOUNT.fractionDigits);
}

function conversionText({ conversion, reason }: BarcodeRow): string {
  if (conversion !== undefined) {
    return text.equation(conversion);
  }
  const { purchaseUnit, stockUnit } = props.product;
  switch (reason) {
    case 'SAME_UNIT': return t('web.products.barcodes.reason.sameUnit', [(purchaseUnit ?? stockUnit).name]);
    case 'MEASURE': return t('web.products.barcodes.reason.measure', [purchaseUnit?.name ?? '']);
    case 'OUTDATED': return t('web.products.barcodes.reason.outdated');
    case 'NO_PACKAGE_UNIT': return t('web.products.barcodes.reason.noPackageUnit');
    default: return t('web.products.barcodes.reason.noContent');
  }
}

const columns = listColumns<BarcodeRow>()([
  { key: 'barcode', label: textKey('web.products.barcodes.code'), value: ({ barcode }) => barcode, sortField: 'barcode',
    hideable: false, width: CODE_WIDTH },
  { key: 'content', label: textKey('web.products.barcodes.content'), value: content, sortField: 'amount', singleLine: true },
  { key: 'conversion', label: textKey('web.products.barcodes.conversion'), value: conversionText, width: TEXT_WIDTH },
  { key: 'store', label: textKey('web.products.barcodes.store'), value: ({ store }) => store?.name, sortField: 'store',
    width: TEXT_WIDTH },
  { key: 'lastPrice', label: textKey('web.products.barcodes.lastPrice'), type: 'price', value: ({ lastPrice }) => lastPrice,
    sortField: 'lastPrice' },
  { key: 'note', label: textKey('web.products.barcodes.note'), value: ({ note }) => note, width: TEXT_WIDTH },
]);

const revision = ref(0);
let reading: Promise<void> = Promise.resolve();
watch([revision, () => props.product.version], () => {
  reading = list.reload();
  void lacking.load();
});
async function refresh(): Promise<void> {
  revision.value += 1;
  props.page.entriesChanged();
  await nextTick(); // the reading has started
  await reading; // only then is a deleted row gone and the focus can be put where it stays (Q-UX-1)
}
const changes = useRecordChanges({ refresh });
const editing = useRecordEditing<{ barcode?: Barcode }>(refresh);
guardTabDialog(useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('dialog'));

function actions(barcode: BarcodeRow): MenuEntry[] {
  return [
    { kind: 'action', id: 'edit', label: t('web.products.barcodes.edit'), icon: 'edit',
      select: () => editing.open({ barcode }) },
    { kind: 'action', id: 'delete', label: t('web.products.barcodes.delete'), icon: 'delete',
      select: () => void changes.remove({ name: barcode.barcode, version: barcode.version,
        ...(barcode.conversion === undefined ? {} : { question: { message: textKey('web.products.barcodes.deleteQuestion'),
          args: [barcode.barcode] } }),
        send: (headers) => deleteBarcode(props.product.id, barcode.id, headers), done: refresh, refresh }) },
  ];
}

/**
 * D40 (e): a content that cannot be told in the stock unit, as the product lacks a purchase unit or a conversion. Of all
 * barcodes of the product, whatever page of them the list shows.
 */
const lacking = useReading(async (signal) => {
  const { product } = props;
  const [barcodes, conversions, units] = await Promise.all([loadBarcodes(product.id, signal),
    loadBarcodeConversions(product.id, signal), loadAllUnits(signal)]);
  return lacksConversion(barcodeRows(barcodes, conversions, product, units), product, signal);
});
const conversionLacking = lacking.value;
void lacking.load();

const list = useListView({
  viewKey: 'products.barcodes',
  title: textKey('web.products.tab.barcodes'),
  columns,
  rowKey: ({ id }) => id,
  isSelected: ({ id }) => String(id) === route.query.barcode,
  compact: true,
  rowActions: actions,
  showRowActions: () => props.page.canWrite,
  rowActionsDisabled: () => changes.busy.value,
  load: async (query, signal) => {
    const { product } = props;
    const [page, conversions, units] = await Promise.all([
      call(api.listProductBarcodes({ path: { productId: product.id }, query: pageParams(query), signal, headers: listHeaders(query) })),
      loadBarcodeConversions(product.id, signal), loadAllUnits(signal),
    ]);
    return { ...page, content: barcodeRows(page.content, conversions, product, units) };
  },
});

const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));
</script>

<template>
  <section class="product-barcodes" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.barcodes')">
      <UiButton v-if="page.canWrite" variant="secondary" icon="add" :label="t('web.products.barcodes.add')"
        @click="editing.open({})" />
    </SectionHead>
    <UiMessage v-if="editing.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="editing.dismiss()">
      {{ t('web.products.barcodes.gone') }}
    </UiMessage>
    <RecordMessage :changes="changes" />
    <DataTable :list="list" />
    <ReferenceFailure :list="lacking" :text="t('web.products.barcodes.lackingFailed')" :next-field="headingId" />
    <PageNote v-if="conversionLacking">
      {{ t('web.products.barcodes.lacking', [product.stockUnit.name]) }}
      <template v-if="page.canWrite">
        {{ t('web.products.barcodes.lackingRemedy') }}
        <span class="product-barcodes__links">
          <RouterLink :to="{ hash: PURCHASE_UNIT_HASH }">{{ t('web.products.barcodes.toPurchaseUnit') }}</RouterLink>
          <RouterLink :to="{ query: { tab: ProductTabName.CONVERSIONS } }">{{ t('web.products.barcodes.toConversions') }}</RouterLink>
        </span>
      </template>
    </PageNote>
    <BarcodeDialog v-if="editing.entry.value !== undefined" :key="editing.opening.value" ref="dialog" :product="product"
      :barcode="editing.entry.value.barcode" @close="editing.close()" @saved="editing.saved()" @changed="refresh()"
      @gone="editing.deleted()" />
  </section>
</template>

<style scoped>
.product-barcodes {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.product-barcodes__links {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-4);
  margin-top: var(--app-space-2);
}
</style>
