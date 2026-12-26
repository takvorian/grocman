<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiExternalLink } from '@/shared/ui';
import { loadLookupSources, recordedSources, type LookupSource } from './lookupApi';
import type { Product } from './productsApi';

/**
 * D34 (b), FM-P-5, FM-P-9: what the product has from barcode services, with the page and the licence the services ask to
 * be named. Nothing is shown for a product without any. The pages are opened without telling where the user came from.
 */
const props = defineProps<{ product: Product }>();
const { t } = useText();
const format = useFormat();
const headingId = useId();
const placeId = useId();

const sources = useReading((signal) => loadLookupSources(props.product.id, signal));
const content = computed(() => sources.value.value ?? []);
/** The place stays after a failure: it takes the focus from "try again", also when there is nothing to show. */
const hasFailed = ref(false);
watch(sources.failed, (failed) => {
  hasFailed.value ||= failed;
});
/** Taking or removing a picture changes the product and what comes from a service. */
watch([() => props.product.version, recordedSources], () => void sources.load(), { immediate: true });

const licenceText = ({ part, licence }: LookupSource): string => (part === 'PICTURE'
  ? t('web.lookup.source.pictureLicence', [licence?.name ?? '']) : t('web.lookup.source.dataLicence', [licence?.name ?? '']));
</script>

<template>
  <div v-if="hasFailed" :id="placeId" tabindex="-1">
    <ReferenceFailure :list="sources" :text="t('web.products.sources.failed')" :next-field="placeId" />
  </div>
  <section v-if="content.length > 0" class="product-sources" :aria-labelledby="headingId">
    <h2 :id="headingId" class="product-sources__title">{{ t('web.products.sources.title') }}</h2>
    <ul class="product-sources__list">
      <li v-for="source in content" :key="`${source.barcode}-${source.part}`">
        <span>{{ t('web.products.sources.entry', [t(enumKey('LookupPart', source.part)), source.service,
          format.dateTime(source.takenAt), source.barcode]) }}</span>
        <UiExternalLink v-if="source.productAddress !== undefined" :address="source.productAddress">{{
          t('web.lookup.source.page', [source.service]) }}</UiExternalLink>
        <UiExternalLink v-if="source.licence !== undefined" :address="source.licence.address">{{ licenceText(source) }}</UiExternalLink>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.product-sources {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.product-sources__title {
  margin: 0 0 var(--app-space-1);
  font-size: 0.875rem;
}

.product-sources__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  margin: 0;
  padding: 0;
  list-style: none;
}

.product-sources__list li {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-3);
  overflow-wrap: anywhere;
}
</style>
