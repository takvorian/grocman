<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, useId, useTemplateRef } from 'vue';
import { useRouter } from 'vue-router';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { productQrCodeUrl } from '@/api';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { addToPrintList, LabelTextCell, reasonOf } from '@/shared/labels';
import { PageNote, SectionHead, useRecordChanges } from '@/shared/record';
import { UiButton, UiMessage } from '@/shared/ui';
import ProductLabelPreview from './ProductLabelPreview.vue';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';

/**
 * W04.8, FM-QR-1, FM-QR-3: the tab "QR code": the code of the product, the text below it on a label, how a label looks,
 * and "print label", which puts one label on the user's print list and opens the print page (W27). A label always shows
 * what is saved (D42 s), so that waits until the text is saved or given up. Dishes and inactive products have it, too.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const messages = useStoredMessages();
const router = useRouter();
const session = useSessionStore();
const LABELS_ROUTE = 'labels';

const headingId = useId();
const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));

const edit = computed(() => props.page.labelText.edit(String(props.product.id)));
/** The text as typed; `undefined` while the label shows the saved one. */
const draft = computed(() => (edit.value === undefined || edit.value.draft === edit.value.original ? undefined
  : edit.value.draft));

/** W00.2: only who may open the print page is led there. */
const canPrint = computed(() => router.hasRoute(LABELS_ROUTE)
  && routePermitted(router.resolve({ name: LABELS_ROUTE }), (permissions) => session.holdsAny(permissions)));
const printing = useRecordChanges({ refresh: () => props.page.refresh() });
const refusal = shallowRef<StoredText>();
/** The label is on the list, but the user stayed on the page. */
const isListed = ref(false);
let isGone = false;
onBeforeUnmount(() => {
  isGone = true;
});

async function addLabel(): Promise<boolean> {
  const { id, name } = props.product;
  let isAdded = false;
  await printing.run(async () => {
    await addToPrintList([{ productId: id, copies: 1 }]);
    isAdded = true;
  }, {
    messagesOf: (error, language) => [{ code: error.code, ...reasonOf(error, language, [name]) }],
    show: ([message]) => {
      refusal.value = message;
    },
  });
  return isAdded;
}

async function print(): Promise<void> {
  const { name } = props.product;
  isListed.value = false;
  if (!await addLabel()) {
    return;
  }
  if (isGone) { // the user has gone on meanwhile
    showPageNotice({ key: textKey('web.products.qrCode.listed'), args: [name] });
    return;
  }
  const isStaying = await router.push({ name: LABELS_ROUTE }) !== undefined;
  isListed.value = isStaying && !isGone;
}
</script>

<template>
  <section class="product-code" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.qrCode')">
      <UiButton v-if="canPrint" icon="add" :label="t('web.products.qrCode.print')" :busy="printing.running.value"
        :disabled="draft !== undefined" @click="print" />
    </SectionHead>
    <UiMessage v-if="refusal !== undefined" :dismiss-label="t('web.list.dismiss')" @dismiss="refusal = undefined">
      {{ messages.text(refusal, TRY_AGAIN) }}
    </UiMessage>
    <UiMessage v-if="isListed" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="isListed = false">
      <span class="product-code__listed">
        <span>{{ t('web.products.qrCode.listed', [product.name]) }}</span>
        <RouterLink :to="{ name: LABELS_ROUTE }">{{ t('web.products.qrCode.toLabels') }}</RouterLink>
      </span>
    </UiMessage>
    <PageNote v-if="canPrint && draft !== undefined">{{ t('web.products.qrCode.saveFirst') }}</PageNote>
    <div class="product-code__parts">
      <img class="product-code__picture" :src="productQrCodeUrl(product.id)"
        :alt="t('web.products.qrCode.alt', [product.name])">
      <div class="product-code__label">
        <div>
          <h3 class="product-code__title">{{ t('web.products.labelText') }}</h3>
          <LabelTextCell :product="product" :editing="page.labelText" :can-write="page.canWrite" />
        </div>
        <ProductLabelPreview :product="product" :draft="draft" :next-field="headingId" />
      </div>
    </div>
    <PageNote>{{ t('web.products.qrCode.explanation') }}</PageNote>
  </section>
</template>

<style scoped>
.product-code {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.product-code__parts {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-5);
  align-items: flex-start;
}

/* Black on white in the dark scheme too, or no scanner reads it. */
.product-code__picture {
  flex: none;
  width: 12rem;
  height: 12rem;
  background: var(--app-paper);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.product-code__label {
  display: flex;
  flex: 1 1 18rem;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
  max-width: 32rem;
}

.product-code__title {
  margin: 0 0 var(--app-space-1);
  font-size: 1rem;
}

.product-code__listed {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-3);
}
</style>
