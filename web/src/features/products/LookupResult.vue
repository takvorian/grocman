<script setup lang="ts">
import { computed } from 'vue';
import type { LookupAttemptResponse, Ref as RecordRef } from '@/api';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import type { BarcodeLookup } from './barcodeLookup';
import { ProductsRoute, ProductTabName } from './routeNames';

/**
 * W05.1: what the search for a barcode found and where: the source with its page and its licences (D34), what every
 * service answered, products the barcode may belong to (FM-P-5), or the product it belongs to.
 */
const props = defineProps<{
  lookup: BarcodeLookup;
  /** The barcode in the field now: an answer about another one is not shown. */
  code: string;
  /** The names of the fields filled in from it. */
  filled: string;
  /** Opened by another page: a product found is handed to it. */
  called: boolean;
  /** Something is being saved. */
  busy: boolean;
}>();
const emit = defineEmits<{ again: []; cancel: []; attach: [product: RecordRef]; use: [product: RecordRef] }>();
const { t } = useText();
const messages = useStoredMessages();

const answer = computed(() => (props.lookup.answer.value?.code === props.code ? props.lookup.answer.value : undefined));
const suggestion = computed(() => answer.value?.suggestion);
const source = computed(() => suggestion.value?.source);
/** What the service says beside the fields: only to compare. */
const details = computed(() => [suggestion.value?.brand, suggestion.value?.contentText, suggestion.value?.category]
  .filter((detail) => detail !== undefined).join(', '));

const outcome = computed(() => {
  switch (answer.value?.status) {
    case 'NOT_FOUND': return t('web.lookup.result.notFound');
    case 'UNAVAILABLE': return t('web.lookup.result.unavailable');
    case 'NOT_SEARCHABLE': return t('web.lookup.result.notSearchable');
    case 'NO_SERVICE': return t('web.lookup.result.noService');
    default: return undefined;
  }
});
const canRepeat = computed(() => answer.value !== undefined && answer.value.attempts.length > 0);

function attemptText({ service, result, failure }: LookupAttemptResponse): string {
  const answered = t(enumKey('AttemptResult', result));
  return failure === undefined ? t('web.lookup.attempt', [service, answered])
    : t('web.lookup.attemptFailed', [service, answered, t(enumKey('LookupFailure', failure))]);
}
</script>

<template>
  <div v-if="lookup.running.value !== undefined" class="lookup-result__row">
    <span role="status">{{ t('web.lookup.running', [lookup.running.value]) }}</span>
    <UiButton variant="secondary" :label="t('web.lookup.cancel')" @click="emit('cancel')" />
  </div>
  <UiMessage v-else-if="lookup.failure.value !== undefined">
    <span class="lookup-result__row">
      <span>{{ messages.text(lookup.failure.value, TRY_AGAIN) }}</span>
      <UiButton variant="secondary" icon="reload" :label="t('web.lookup.again')" @click="emit('again')" />
    </span>
  </UiMessage>
  <div v-else-if="answer !== undefined" class="lookup-result">
    <p v-if="answer.product !== undefined" class="lookup-result__row">
      <span>{{ t('web.products.barcodes.taken', [answer.product.name]) }}</span>
      <UiButton v-if="called" :label="t('web.lookup.use', [answer.product.name])" @click="emit('use', answer.product)" />
      <RouterLink v-else :to="{ name: ProductsRoute.DETAIL, params: { id: answer.product.id },
        query: { tab: ProductTabName.BARCODES } }">
        {{ t('web.products.barcodes.toOwner', [answer.product.name]) }}
      </RouterLink>
    </p>
    <p v-else-if="outcome !== undefined">{{ outcome }}</p>
    <template v-else-if="suggestion !== undefined && source !== undefined">
      <p>
        <strong>{{ t('web.lookup.result.found', [suggestion.name, source.service]) }}</strong>
        <template v-if="details !== ''"> ({{ details }})</template>
      </p>
      <p v-if="filled !== ''">{{ t('web.lookup.result.filled', [filled]) }}</p>
      <ul class="lookup-result__links">
        <li v-if="source.productAddress !== undefined">
          <a :href="source.productAddress" target="_blank" rel="noopener noreferrer">
            {{ t('web.lookup.source.page', [source.service]) }}
          </a>
        </li>
        <li v-if="source.dataLicence !== undefined">
          <a :href="source.dataLicence.address" target="_blank" rel="noopener noreferrer">
            {{ t('web.lookup.source.dataLicence', [source.dataLicence.name]) }}
          </a>
        </li>
        <li v-if="suggestion.pictureAddress !== undefined && source.pictureLicence !== undefined">
          <a :href="source.pictureLicence.address" target="_blank" rel="noopener noreferrer">
            {{ t('web.lookup.source.pictureLicence', [source.pictureLicence.name]) }}
          </a>
        </li>
      </ul>
      <div v-if="answer.similarProducts.length > 0" class="lookup-result__similar">
        <p>{{ t('web.lookup.similar.question') }}</p>
        <UiButton v-for="product in answer.similarProducts" :key="product.id" variant="secondary" :disabled="busy"
          :label="t('web.lookup.similar.attach', [product.name])" @click="emit('attach', product)" />
      </div>
    </template>
    <div v-if="canRepeat" class="lookup-result__row">
      <ul class="lookup-result__attempts" :aria-label="t('web.lookup.attempts')">
        <li v-for="attempt in answer.attempts" :key="attempt.service">{{ attemptText(attempt) }}</li>
      </ul>
      <UiButton variant="secondary" icon="reload" :label="t('web.lookup.again')" :disabled="busy" @click="emit('again')" />
    </div>
  </div>
</template>

<style scoped>
.lookup-result {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  overflow-wrap: anywhere;
}

.lookup-result p,
.lookup-result ul {
  margin: 0;
}

.lookup-result__row,
.lookup-result__similar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.lookup-result__links {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-4);
  padding: 0;
  list-style: none;
}

.lookup-result__attempts {
  flex: 1 1 14rem;
  padding-left: var(--app-space-4);
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
