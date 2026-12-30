<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { isApiError } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useStockRevision } from '@/shared/booking';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { useRecordTitle } from '@/shared/composables/pageState';
import { revealHeading } from '@/shared/composables/revealHeading';
import { RecordUnavailable } from '@/shared/form';
import { sameValues } from '@/shared/form/equality';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { RecordMessage, useRecordActions, useRecordChanges, useRecordPanel } from '@/shared/record';
import { UiBadge, UiButton, UiMessage, UiPageHeader, UiTabs, type MenuAction } from '@/shared/ui';
import { useProductChoices, type ProductChoices } from './productChoices';
import { useProductEntries } from './productEntries';
import { useProductFigures } from './productFigures';
import {
  NEW_PRODUCT, PRODUCT_LABELS, productBody, productRules, productValues, type ProductForm,
} from './productForm';
import { useProductLabelText } from './productLabelText';
import type { ProductPage } from './productPage';
import PartsLeft from './PartsLeft.vue';
import { deleteProduct, loadProduct, updateProduct, type Product } from './productsApi';
import { PRODUCT_TABS } from './productTabs';
import ProductTags from './ProductTags.vue';
import { ProductsRoute, ProductTabName } from './routeNames';
import { useStockUnitChange, withStockUnitChange, type StockUnitChange } from './stockUnitChange';

/**
 * W04: one product – its name, tags and state, the actions "copy" and "delete" (W04.7: one that is in use is
 * deactivated instead) and its tabs (W04.1, `PRODUCT_TABS`). The tab is in the query, so changing it keeps the page and
 * its input.
 */
const { t } = useText();
const format = useFormat();
const route = useRoute();
const router = useRouter();
/** The order of the tags is no change. */
const UNORDERED: ReadonlySet<string> = new Set(['keyIds']);
/** Fixed while the page is open: input is not thrown away because a permission changed; the server refuses it. */
const session = useSessionStore();
const canWrite = session.holdsAny(['MASTERDATA_WRITE']);

const revision = ref(0);
/** Everything that shows the product reads it again. */
function refresh(): Promise<void> {
  revision.value += 1;
  return Promise.resolve();
}
const changes = useRecordChanges({
  refresh,
  conflict: textKey('web.products.changeConflict'),
  notFound: refresh, // reading it again makes the page say that the product is gone
});

/**
 * The newest state read, also while the form has input and keeps the one it was loaded with. Reads may overtake each
 * other: an older answer that comes later changes nothing.
 */
const newest = shallowRef<Product>();
/** W04.1, W04.2, D63: the open entries in the tab "stock" and the key figures; nothing is asked for who may not see them. */
const figures = useProductFigures(Number(route.params.id));
function readFigures(): void {
  if (session.holdsAny(['STOCK_READ'])) {
    void figures.reading.load();
  }
}
/**
 * W04.1: how many readings of the product have begun, the last one that has ended and the last one that was answered:
 * what is on its way may bring another number.
 */
const begun = ref(0);
const ended = ref(0);
const answered = ref(0);
const isReading = computed(() => ended.value < begun.value);
const bookings = computed(() => (answered.value === begun.value ? newest.value?.usage.bookings : undefined));
async function read(id: number, signal?: AbortSignal): Promise<Product> {
  readFigures();
  begun.value += 1;
  const reading = begun.value;
  const loaded = await loadProduct(id, signal).finally(() => {
    ended.value = Math.max(ended.value, reading);
  });
  answered.value = Math.max(answered.value, reading);
  if (newest.value === undefined || loaded.version >= newest.value.version) {
    newest.value = loaded;
  }
  return newest.value;
}

const panel = useRecordPanel<Product, ProductForm>({
  idParam: String(route.params.id), canWrite, changes, chosenHere: false,
  get revision() {
    return revision.value;
  },
}, {
  id: 'product',
  initial: NEW_PRODUCT,
  rules: withStockUnitChange(productRules(() => choices), () => stockUnitChange),
  labels: PRODUCT_LABELS,
  unordered: [...UNORDERED],
  load: read,
  save: (id, values, { version = 0 }) => {
    const saving = updateProduct(id, { ...productBody(values), version });
    return choices?.saving(saving) ?? saving;
  },
  values: productValues,
  counts: ({ usage, pictureFileId }) => ({ usage, pictureFileId }),
  loaded: () => changes.dismiss(),
  changed: () => void refresh(),
  conflict: textKey('web.products.picture.conflict'),
});
const { record: product, routed } = panel;
/**
 * What the head shows and its actions send: the newest state known. After a refusal because someone else changed the
 * product, the next attempt therefore succeeds, while a form with input keeps its version and offers "reload".
 */
const current = computed(() => (product.value !== undefined && newest.value !== undefined
  && newest.value.version > product.value.version ? newest.value : product.value));
const choices: ProductChoices | undefined = canWrite ? useProductChoices(() => panel.form, () => product.value)
  : undefined;
const stockUnitChange: StockUnitChange | undefined = choices === undefined ? undefined
  : useStockUnitChange(panel.form, () => product.value, choices);
useRecordTitle(() => current.value?.name);
/** W04.1: the numbers in the tabs; saving the product can change them, as its units decide on conversions (FM-P-4). */
const entries = useProductEntries(routed.id);
watch(() => current.value?.version, (version) => {
  if (version !== undefined) {
    void entries.load();
  }
});

/**
 * A booking, wherever it was made: `usage` tells how many there are, and whether the product can still be deleted, and the
 * key figures are read with the product. The form keeps its input.
 */
watch(useStockRevision(), () => void refresh());

/** W04.6: a list has shown that someone else has booked; the user has not asked for this reading. */
async function follow(): Promise<void> {
  try {
    await panel.refresh();
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
  }
}

/** The product was changed beside the form, which keeps its input. */
function takeOwnChange(before: Product, saved: Product): void {
  newest.value = saved;
  panel.handle.takeOwnChange(before, saved);
}
/**
 * The label text was saved, but its answer was lost. If that is all that differs from what the form was loaded with,
 * the new version is the user's own, else the form keeps its version and saving it is answered with the conflict.
 */
function takeFoundLabelText(found: Product): void {
  const loaded = product.value;
  if (loaded !== undefined && sameValues(productValues({ ...found, labelText: loaded.labelText }), productValues(loaded),
    UNORDERED)) {
    takeOwnChange(loaded, found);
  }
}
const labelText = useProductLabelText({ changes, newest: () => current.value, read, saved: takeOwnChange,
  found: takeFoundLabelText, refresh });

const actions = useRecordActions<Product>({
  chosen: {
    async dropDeleted() {
      panel.handle.discardInput();
      labelText.discardAll();
      await router.push({ name: ProductsRoute.LIST });
    },
    takeOwnChanges([before], [saved]) {
      if (before !== undefined && saved !== undefined) {
        takeOwnChange(before, saved);
      }
    },
  },
  section: { changes, refresh },
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteProduct,
  activation: {
    inUseCode: 'PRODUCT_IN_USE',
    load: read,
    save: (current, active) => updateProduct(current.id,
      { ...productBody(productValues(current)), active, version: current.version }),
  },
});
/** FM-P-8: "delete" where the product may be deleted, else "deactivate". */
const retire = computed<MenuAction | undefined>(() => {
  const offered = current.value === undefined ? [] : actions.entries(current.value)
    .filter((entry): entry is MenuAction => entry.kind === 'action');
  return offered.find(({ id }) => id === 'delete') ?? offered.find(({ id }) => id === 'deactivate');
});

/** Q-SEC-7: a tab the user may not read is not there, and its address shows what one without a tab does. */
const offeredTabs = computed(() =>
  PRODUCT_TABS.filter(({ permissions }) => permissions === undefined || session.holdsAny(permissions)));
const tab = computed(() => offeredTabs.value.find(({ name }) => name === route.query.tab) ?? PRODUCT_TABS[0]);
const tabs = computed(() => offeredTabs.value.map(({ name, label, count }) => {
  const number = newest.value === undefined ? undefined
    : count?.(newest.value, { ...entries, openEntries: figures.openEntries, bookings });
  return { value: name, label: t(label), count: number === undefined ? undefined : format.number(number) };
}));

function showTab(name: string): void {
  void router.push({ query: { tab: name === PRODUCT_TABS[0].name ? undefined : name } });
}

const openedWith = tab.value;
let changedTab = false;
watch(tab, (now) => {
  changedTab ||= now !== openedWith;
}, { flush: 'sync' });
const page: ProductPage = {
  panel, figures, bookings, isReading, canWrite, choices, stockUnitChange, labelText, refresh, follow,
  entriesChanged: () => void entries.load(),
  productChanged: () => void refresh(),
  arrived(target) {
    if (changedTab && isFocusLost()) {
      revealHeading(target, document.activeElement);
    }
  },
};
</script>

<template>
  <RecordUnavailable v-if="routed.unavailable.value" :record="routed" :to="{ name: ProductsRoute.LIST }" />
  <template v-else>
    <UiPageHeader :title="current?.name ?? t('web.products.product')">
      <template v-if="canWrite && product !== undefined" #actions>
        <UiButton variant="secondary" :label="t('web.products.copy.action')"
          @click="router.push({ name: ProductsRoute.COPY, params: { id: product.id } })" />
        <UiButton v-if="retire !== undefined" :variant="retire.id === 'delete' ? 'danger' : 'secondary'"
          :icon="retire.icon" :label="retire.label" :busy="actions.running.value" :disabled="panel.busy.value"
          @click="retire.select()" />
      </template>
    </UiPageHeader>
    <PartsLeft />
    <p v-if="product === undefined || current === undefined">{{ t('web.products.loading') }}</p>
    <div v-else class="product">
      <div v-if="!current.active || current.kind === 'DISH' || current.keys.length > 0" class="product__marks">
        <UiBadge v-if="!current.active" tone="muted">{{ t('web.products.inactive') }}</UiBadge>
        <UiBadge v-if="current.kind === 'DISH'">{{ t(enumKey('ProductKind', current.kind)) }}</UiBadge>
        <ProductTags v-if="current.keys.length > 0" :tags="current.keys" />
      </div>
      <UiMessage v-if="!canWrite" tone="info" politeness="polite">
        {{ t('web.products.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
      </UiMessage>
      <RecordMessage :changes="changes" :actions="actions" />
      <UiTabs :model-value="tab.name" :tabs="tabs" :label="t('web.products.tab.label')" @update:model-value="showTab">
        <component :is="tab.component" :product="tab.name === ProductTabName.DATA ? product : current" :page="page" />
      </UiTabs>
    </div>
  </template>
</template>

<style scoped>
.product {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.product__marks {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  align-items: center;
}
</style>
