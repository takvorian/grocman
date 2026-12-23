<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  FormActions, FormStatus, navigateAfterSave, RecordUnavailable, useForm, useRoutedRecord, type Form,
} from '@/shared/form';
import { useText } from '@/shared/i18n';
import { PageNote, ReferenceFailure, useReferenceList } from '@/shared/record';
import { UiPageHeader } from '@/shared/ui';
import { newProduct } from './newProduct';
import { useProductChoices, type ProductChoices } from './productChoices';
import ProductFields from './ProductFields.vue';
import { NEW_PRODUCT, PRODUCT_LABELS, productBody, productRules, productValues, type ProductForm } from './productForm';
import { createProduct, loadProduct, loadSettings, type Product } from './productsApi';
import { ProductsRoute } from './routeNames';

/**
 * A new product: the same master data form as W04.2, with the defaults of the settings (FM-P-1). W04.7: with an id in the
 * address the copy of that product: its master data without picture, barcodes and stock, under a name of its own. The
 * form shows every default, so the server adds none (`useDefaults: false`, D36 b).
 */
const { t } = useText();
const route = useRoute();
const router = useRouter();
const source = ref<Product>();
const isCopy = route.params.id !== undefined;

const routed = useRoutedRecord({ idParam: route.params.id, reload: loadSource, onGone: () => form.reset() });

const form: Form<ProductForm, Product> = useForm<ProductForm, Product>({
  id: 'product',
  initial: NEW_PRODUCT,
  rules: productRules(() => choices),
  labels: PRODUCT_LABELS,
  unordered: ['keyIds'],
  save: (values) => choices.saving(createProduct({ ...productBody(values), useDefaults: false })),
});
const choices: ProductChoices = useProductChoices(() => form, () => undefined);

async function loadSource(): Promise<void> {
  const loaded = await routed.load(() => loadProduct(routed.id));
  if (loaded !== undefined) {
    form.load({ ...productValues(loaded), name: t('web.products.copy.name', [loaded.name]) });
    source.value = loaded;
  }
}
onMounted(() => (isCopy ? loadSource() : undefined));

/** The defaults arrive while the form is open: a field the user has changed keeps the input. */
const settings = isCopy ? undefined : useReferenceList(loadSettings);
if (settings !== undefined) {
  watch([settings.records, choices.lists.units.records, choices.lists.locations.records],
    () => form.rebase(newProduct(settings.records.value, choices)));
}

const title = computed(() => {
  if (!isCopy) {
    return t('web.products.new');
  }
  return source.value === undefined ? t('web.products.copy.title') : t('web.products.copy.of', [source.value.name]);
});

function cancel(): void {
  void router.push(isCopy ? { name: ProductsRoute.DETAIL, params: { id: routed.id } } : { name: ProductsRoute.LIST });
}

async function submit(): Promise<void> {
  const created = await form.submit();
  if (created !== undefined) {
    await navigateAfterSave(form, router, { name: ProductsRoute.DETAIL, params: { id: created.id } });
  }
}
</script>

<template>
  <RecordUnavailable v-if="isCopy && routed.unavailable.value" :record="routed" :to="{ name: ProductsRoute.LIST }" />
  <template v-else>
    <UiPageHeader :title="title" />
    <p v-if="isCopy && source === undefined">{{ t('web.products.loading') }}</p>
    <form v-else class="product-new" novalidate @submit.prevent="submit">
      <ReferenceFailure v-if="settings !== undefined" :list="settings" :text="t('web.products.defaultsFailed')"
        :next-field="form.idOf('name')" />
      <PageNote>{{ isCopy ? t('web.products.copy.note') : t('web.products.picture.afterCreating') }}</PageNote>
      <ProductFields :form="form" :choices="choices" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.record.create')" @cancel="cancel" />
    </form>
  </template>
</template>

<style scoped>
.product-new {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
