<script setup lang="ts">
import { computed, ref, shallowRef, useTemplateRef, watch } from 'vue';
import { createProductInDialog } from '@/shared/composables/productCreation';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { pageMessageOf, TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { anyCode, CameraScan, useSaidAboveDrawer } from '@/shared/scan';
import { UiButton, UiMessage, UiTextField } from '@/shared/ui';
import { useFormat } from '@/shared/format';
import { useStockRevision } from '../stockRevision';
import type { ChosenProduct } from './bookedProduct';
import { useProductSearch } from './productSearch';
import { useStockTexts } from './stockTexts';

/**
 * W19.1, W00.4, FM-QR-2: the choice of the product of a booking: a field that takes a name, a barcode or the code of a label
 * (typed, with Enter or "search"), the camera, and codes of a hand scanner, which `<BookingFields>` hands to `takeScan`. A code
 * or a name with one product chooses it at once. Once chosen it shows the product with "choose another". An unknown code is
 * said; what the answer to a code says is in stock stands beside the name. `mayCreate` (the permission
 * MASTERDATA_WRITE, W05, D45) offers to create the product.
 */
const props = withDefaults(defineProps<{
  /** Of the field: `form.idOf('productId')`. */
  id: string;
  chosen: ChosenProduct | undefined;
  mayCreate?: boolean;
  /** The booking is being sent: nothing can be changed. */
  blocked?: boolean;
}>(), { mayCreate: false, blocked: false });
const emit = defineEmits<{
  /** `undefined`: the user wants another product (the form then puts the focus into the search field). */
  choose: [product: ChosenProduct | undefined];
}>();
defineSlots<{
  /** Beside the name of the chosen product, in place of what was in stock when its code was read. */
  default?: () => unknown;
}>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const messages = useStoredMessages();
const text = ref('');
const search = useProductSearch((product) => emit('choose', product));
const further = computed(() => (search.found.value === undefined ? 0
  : search.found.value.total - search.found.value.products.length));

const revision = useStockRevision();
/** The state of the stock the product was chosen in: a booking since makes what the scan said an old number. */
const chosenAt = shallowRef(revision.value);
/** FM-QR-2: the stock the server named with the code, by state where there is stock with one. */
const inStock = computed(() => {
  const stock = chosenAt.value === revision.value ? props.chosen?.stock : undefined;
  if (stock === undefined) {
    return undefined;
  }
  const total = texts.amount(stock.stockAmount);
  return stock.amountsByState.every(({ state }) => state === undefined) ? t('web.booking.product.inStock', [total])
    : t('web.booking.product.inStockByState', [total, stock.amountsByState.map(({ state, stockAmount }) =>
      t('web.booking.product.amountOfState',
        [texts.single(stockAmount), state?.name ?? t('web.booking.product.withoutState')])).join(', ')]);
});

const root = useTemplateRef<HTMLElement>('root');
useSaidAboveDrawer(() => root.value, () => search.message.value && pageMessageOf(search.message.value));
useSaidAboveDrawer(() => root.value, () => (search.unknown.value?.isBarcode !== true ? undefined
  : { key: textKey('web.booking.product.unknownBarcode'), args: [search.unknown.value.text] }));

function find(): void {
  const typed = text.value.trim();
  if (typed !== '' && !props.blocked) {
    void keepingFocus(() => search.search(typed));
  }
}

function takeScan(code: string): void {
  if (!props.blocked) {
    void keepingFocus(() => search.scan(code));
  }
}

/** Enter in the field searches; it books nothing. */
function entered(event: KeyboardEvent): void {
  event.preventDefault();
  find();
}

async function create(): Promise<void> {
  const unknown = search.unknown.value;
  if (unknown === undefined) {
    return;
  }
  const created = await createProductInDialog(unknown.isBarcode ? { barcode: unknown.text } : { name: unknown.text });
  if (created !== undefined) {
    await keepingFocus(() => (unknown.isBarcode ? search.scan(unknown.text) : search.take(created.id)));
  }
}

// what was said about a text before has no meaning once a product is there, wherever it came from
watch(() => props.chosen, () => {
  chosenAt.value = revision.value;
  text.value = '';
  search.clear();
});
defineExpose({ takeScan });
</script>

<template>
  <div ref="root" class="product-choice">
    <div v-if="chosen !== undefined" class="product-choice__chosen">
      <div class="product-choice__product">
        <span class="product-choice__label">{{ t('web.booking.product.label') }}</span>
        <span><strong>{{ chosen.name }}</strong> <slot>{{ inStock }}</slot></span>
      </div>
      <UiButton variant="secondary" :label="t('web.booking.product.change')" :blocked="blocked" @click="emit('choose', undefined)" />
    </div>
    <div v-else class="product-choice__search">
      <div class="product-choice__field" @keydown.enter="entered">
        <UiTextField :id="id" v-model="text" type="search" :label="t('web.booking.product.search')" autocomplete="off"
          autocapitalize="off" :spellcheck="false" />
      </div>
      <div class="product-choice__buttons">
        <UiButton variant="secondary" :label="t('web.booking.product.find')" :busy="search.busy.value" :blocked="blocked"
          @click="find" />
        <CameraScan :check="anyCode" :blocked="blocked" @read="takeScan" />
      </div>
    </div>
    <div v-if="search.message.value !== undefined">
      <UiMessage :dismiss-label="t('web.list.dismiss')" @dismiss="search.clear()">
        {{ messages.text(search.message.value, TRY_AGAIN) }}
      </UiMessage>
    </div>
    <div v-if="search.unknown.value !== undefined" class="product-choice__unknown">
      <UiMessage tone="info">
        {{ search.unknown.value.isBarcode ? t('web.booking.product.unknownBarcode', [search.unknown.value.text])
          : t('web.booking.product.unknownName', [search.unknown.value.text]) }}
      </UiMessage>
      <UiButton v-if="mayCreate" variant="secondary" icon="add" :label="t('web.booking.product.create')" @click="create" />
    </div>
    <div v-if="search.found.value !== undefined" role="group" :aria-label="t('web.booking.product.found')"
      class="product-choice__found">
      <UiButton v-for="product in search.found.value.products" :key="product.id" variant="secondary"
        :label="product.active ? product.name : t('web.booking.product.inactive', [product.name])" :blocked="blocked"
        @click="emit('choose', { id: product.id, name: product.name, stockUnit: product.stockUnit })" />
      <p v-if="further > 0">{{ t('web.booking.product.further', [format.number(further)]) }}</p>
    </div>
  </div>
</template>

<style scoped>
.product-choice {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.product-choice__chosen,
.product-choice__search,
.product-choice__buttons,
.product-choice__found {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.product-choice__chosen {
  align-items: center;
  justify-content: space-between;
}

.product-choice__product {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow-wrap: anywhere;
}

.product-choice__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.product-choice__field {
  flex: 1 1 14rem;
}

/* beside the input, below the line of its label */
.product-choice__buttons {
  align-items: start;
  padding-top: 1.5rem;
}

.product-choice__unknown {
  display: flex;
  flex-direction: column;
  align-items: start;
  gap: var(--app-space-2);
}

.product-choice__found p {
  flex: 1 1 100%;
  margin: 0;
}
</style>
