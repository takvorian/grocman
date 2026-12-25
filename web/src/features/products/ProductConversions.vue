<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue';
import { textKey, useText } from '@/shared/i18n';
import { PageNote, useRecordEditing } from '@/shared/record';
import { ConversionDialog, ConversionList, type ConversionEntry, type ConversionScope } from '@/shared/units';
import { UiMessage } from '@/shared/ui';
import ConversionTest from './ConversionTest.vue';
import { guardTabDialog } from './dialogGuard';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';
import { ProductsRoute, ProductTabName } from './routeNames';

/**
 * W04.3, FM-U-1: the tab "units & conversions": the conversions of the product, edited here, with those of its barcodes,
 * which follow from the content of the barcode and are changed there (FM-P-4); a field that tries them out; and the
 * read-only ones the product inherits, by their origin (FM-U-3).
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();

const OWN_SCOPES: readonly ConversionScope[] = ['PRODUCT', 'BARCODE'];
const OWN_LIST = { viewKey: 'products.conversions', title: textKey('web.products.conversions.own'), scopes: OWN_SCOPES,
  withBarcode: true };
const PARENT_LIST = { viewKey: 'products.parentConversions', title: textKey('web.products.conversions.parentTitle') };
const PARENT_SCOPE = 'PRODUCT' as const;
/** Who may change the master data changes the conversions of the product, the others here nobody. */
const changeable = computed<ConversionScope | undefined>(() => (props.page.canWrite ? 'PRODUCT' : undefined));
const GLOBAL_LIST = { viewKey: 'products.globalConversions', title: textKey('web.products.conversions.global'),
  only: { scope: 'GLOBAL' as const } };
const UNITS_ROUTE = { name: 'units' };

const revision = ref(0);
function refresh(): Promise<void> {
  revision.value += 1;
  props.page.entriesChanged();
  return Promise.resolve();
}
watch(() => props.product.version, () => {
  revision.value += 1;
});

const editing = useRecordEditing<ConversionEntry>(refresh);
const editedTitle = computed(() => (editing.entry.value?.conversion === undefined
  ? t('web.products.conversions.newTitle', [props.product.name]) : t('web.products.conversions.editTitle', [props.product.name])));
guardTabDialog(useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('dialog'));

const own = useTemplateRef<{ heading(): HTMLElement | null }>('own');
onMounted(() => props.page.arrived(own.value?.heading() ?? null));
</script>

<template>
  <div class="product-conversions">
    <UiMessage v-if="editing.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="editing.dismiss()">
      {{ t('web.units.conversions.gone') }}
    </UiMessage>
    <ConversionList v-bind="OWN_LIST" ref="own" :heading="t('web.products.conversions.own')"
      :only="{ productId: product.id }" :changeable="changeable"
      :add-label="t('web.products.conversions.add')" :revision="revision" @add="editing.open({ product })"
      @edit="editing.open({ conversion: $event })" @changed="refresh()">
      <template #note>
        <p class="product-conversions__note">
          {{ page.canWrite ? t('web.products.conversions.ownNote') : t('web.products.conversions.ownNoteReader') }}
        </p>
      </template>
      <template #barcode="{ barcode }">
        <RouterLink :to="{ query: { tab: ProductTabName.BARCODES, barcode: barcode.id } }">{{ barcode.name }}</RouterLink>
      </template>
    </ConversionList>
    <ConversionTest :product="product" :can-write="page.canWrite" :revision="revision"
      @create="editing.open({ product, ...$event })" />
    <PageNote>{{ t('web.units.conversions.resolution') }} {{ t('web.products.conversions.replaced') }}</PageNote>
    <ConversionList v-if="product.parentProduct !== undefined" v-bind="PARENT_LIST" :key="product.parentProduct.id"
      :heading="t('web.products.conversions.parent', [product.parentProduct.name])"
      :only="{ productId: product.parentProduct.id, scope: PARENT_SCOPE }" :revision="revision">
      <template #note>
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: product.parentProduct.id },
          query: { tab: ProductTabName.CONVERSIONS } }">
          {{ t('web.products.conversions.toParent', [product.parentProduct.name]) }}
        </RouterLink>
      </template>
    </ConversionList>
    <ConversionList v-bind="GLOBAL_LIST" :heading="t('web.products.conversions.global')" :revision="revision">
      <template #note>
        <RouterLink :to="UNITS_ROUTE">{{ t('web.products.conversions.toUnits') }}</RouterLink>
      </template>
    </ConversionList>
    <ConversionDialog v-if="editing.entry.value !== undefined" :key="editing.opening.value" ref="dialog"
      :entry="editing.entry.value" :title="editedTitle" :hint="t('web.products.conversions.hint')"
      @close="editing.close()" @saved="editing.saved()" @changed="refresh()" @gone="editing.deleted()" />
  </div>
</template>

<style scoped>
.product-conversions {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-5);
  min-width: 0;
}

.product-conversions__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
