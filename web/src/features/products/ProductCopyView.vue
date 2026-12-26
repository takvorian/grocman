<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  FormActions, FormStatus, navigateAfterSave, RecordUnavailable, useForm, useRoutedRecord, type Form,
} from '@/shared/form';
import { useText } from '@/shared/i18n';
import { PageNote } from '@/shared/record';
import { UiPageHeader } from '@/shared/ui';
import { useFollowUps } from './followUps';
import PartNotices from './PartNotices.vue';
import { useProductChoices, type ProductChoices } from './productChoices';
import ProductFields from './ProductFields.vue';
import { copyValues, NEW_PRODUCT, PRODUCT_LABELS, productBody, productRules, type ProductForm } from './productForm';
import { createProduct, loadProduct, type Product } from './productsApi';
import { ProductsRoute } from './routeNames';

/**
 * W04.7: the copy of a product: its master data without picture, barcodes and stock, under a name of its own. The form
 * shows every value, so the server adds none (`useDefaults: false`, D36 b).
 */
const { t } = useText();
const route = useRoute();
const router = useRouter();
const source = ref<Product>();

const routed = useRoutedRecord({ idParam: route.params.id, reload: loadSource, onGone: () => form.reset() });

const form: Form<ProductForm, Product> = useForm<ProductForm, Product>({
  id: 'product',
  initial: NEW_PRODUCT,
  rules: productRules(() => choices),
  labels: PRODUCT_LABELS,
  unordered: ['keyIds'],
  save,
});
const choices: ProductChoices = useProductChoices(() => form, () => undefined);

/**
 * D34 (b): where the data of the original come from is recorded for the copy, too. The copy stays whatever becomes of it:
 * what failed is said on the page of the copy, and can be tried again there.
 */
const followUps = useFollowUps({ handsOver: () => true });
async function save(values: ProductForm): Promise<Product> {
  const created = await choices.saving(createProduct({ ...productBody(values), useDefaults: false }));
  await followUps.run(created, { origin: { fromProductId: routed.id }, source: true, picture: false }, true);
  return created;
}

async function loadSource(): Promise<void> {
  const loaded = await routed.load(() => loadProduct(routed.id));
  if (loaded !== undefined) {
    form.load(copyValues(loaded, (name) => t('web.products.copy.name', [name])));
    source.value = loaded;
  }
}
onMounted(loadSource);

const title = computed(() => (source.value === undefined ? t('web.products.copy.title')
  : t('web.products.copy.of', [source.value.name])));

function cancel(): void {
  void router.push({ name: ProductsRoute.DETAIL, params: { id: routed.id } });
}

async function submit(): Promise<void> {
  const created = await form.submit();
  if (created !== undefined && !followUps.isInterrupted()) { // else the way leads to the sign-in page
    await navigateAfterSave(form, router, { name: ProductsRoute.DETAIL, params: { id: created.id } });
  }
}
</script>

<template>
  <RecordUnavailable v-if="routed.unavailable.value" :record="routed" :to="{ name: ProductsRoute.LIST }" />
  <template v-else>
    <UiPageHeader :title="title" />
    <PartNotices :follow-ups="followUps" />
    <p v-if="source === undefined">{{ t('web.products.loading') }}</p>
    <form v-else class="product-copy" novalidate @submit.prevent="submit">
      <PageNote>{{ t('web.products.copy.note') }}</PageNote>
      <ProductFields :form="form" :choices="choices" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.record.create')" @cancel="cancel" />
    </form>
  </template>
</template>

<style scoped>
.product-copy {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
