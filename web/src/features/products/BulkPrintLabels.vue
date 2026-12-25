<script setup lang="ts" generic="F extends FilterDefinitions, S extends string">
import { computed, ref, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { api, call, ErrorCode, isApiError, type ApiError } from '@/api';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { confirm } from '@/shared/composables/confirmation';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { confirmDiscard, TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import type { FilterDefinitions } from '@/shared/list';
import type { EditableTableState } from '@/shared/list/grid';
import { UiButton, UiMessage } from '@/shared/ui';
import type { Product } from './productsApi';

/**
 * W06.3, W27: puts one label of every selected product on the print list of the user and goes to the page that prints
 * it. A label shows what is saved (D42), and the table is left: open changes are saved first, once the user agrees.
 * The print list takes all or nothing; the products it refuses are named. Not shown to those who may not open the page
 * of the labels.
 */
const props = defineProps<{ grid: EditableTableState<Product, F, S>; save: () => Promise<void> }>();
const { t, locale } = useText();
const router = useRouter();
const session = useSessionStore();
const messages = useStoredMessages();
const LABELS = 'labels';
const MESSAGE_ID = 'bulk-labels-message';
const ITEM = /^items\[(\d+)\]/;

const permitted = computed(() => router.hasRoute(LABELS)
  && routePermitted({ ...router.resolve({ name: LABELS }), name: LABELS }, session.holdsAny));
const selected = computed(() => props.grid.rows.value.filter((row) => props.grid.selection.ids.value.has(row.id)));
const busy = ref(false);
interface Refusal {
  headline: StoredText;
  reasons: readonly { name?: string; reason: StoredText }[];
}
const refusal = shallowRef<Refusal>();

/** Whether nothing unsaved is left in the table. */
async function settled(): Promise<boolean> {
  const { edits } = props.grid;
  await props.grid.endEditing();
  if (edits.changeCount.value > 0) {
    if (!await confirm({ title: textKey('web.products.bulk.labels.saveTitle'),
      message: textKey('web.products.bulk.labels.saveMessage'), args: [{ number: edits.changeCount.value }],
      confirm: textKey('web.products.bulk.labels.saveConfirm'), cancel: textKey('web.form.keepEditing') })) {
      return false;
    }
    await props.save();
    if (edits.changeCount.value > 0) {
      return false; // the page says why
    }
  }
  if (edits.withInput.value.length > 0) { // an entry someone else's value rules out
    if (!await confirmDiscard()) {
      return false;
    }
    edits.discard();
  }
  return true;
}

function refused(error: ApiError, products: readonly Product[], language: string): Refusal {
  const reasons = error.fieldErrors.map(({ field, message }) => {
    const product = products[Number(ITEM.exec(field)?.[1] ?? Number.NaN)];
    return { ...(product === undefined ? {} : { name: product.name }), reason: { text: message, language } };
  });
  return { headline: { key: textKey('web.products.bulk.labels.nothing') },
    reasons: reasons.length > 0 ? reasons : [{ reason: { text: error.detail, language } }] };
}

async function add(products: readonly Product[], language: string): Promise<boolean> {
  try {
    await call(api.addToPrintList({ body: { items: products.map(({ id }) => ({ productId: id, copies: 1 })) } }));
    return true;
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.UNAUTHENTICATED) {
      throw error;
    }
    if (isAnswerLost(error)) {
      refusal.value = { headline: { key: textKey('web.products.bulk.labels.unknown') }, reasons: [] };
    } else {
      refusal.value = refused(error, products, language);
      void props.grid.list.reload(); // one of them may have been deleted
    }
    return false;
  }
}

function print(): Promise<void> {
  return keepingFocus(async () => {
    if (busy.value || selected.value.length === 0) {
      return;
    }
    refusal.value = undefined;
    const products = selected.value;
    if (!await settled()) {
      return;
    }
    busy.value = true;
    try {
      if (await add(products, locale.value)) {
        await router.push({ name: LABELS });
      }
    } finally {
      busy.value = false;
    }
  }, () => (refusal.value === undefined ? undefined : MESSAGE_ID));
}
</script>

<template>
  <div v-if="permitted" class="bulk-labels">
    <UiButton variant="secondary" :label="t('web.products.bulk.labels.print')" :busy="busy"
      :disabled="selected.length === 0 || grid.locked.value" @click="print" />
    <div v-if="refusal !== undefined" :id="MESSAGE_ID" tabindex="-1">
      <UiMessage :dismiss-label="t('web.list.dismiss')" @dismiss="refusal = undefined">
        {{ messages.text(refusal.headline) }}
        <ul v-if="refusal.reasons.length > 0" class="bulk-labels__reasons">
          <li v-for="({ name, reason }, index) in refusal.reasons" :key="index">
            {{ name === undefined ? messages.text(reason, TRY_AGAIN)
              : t('web.products.bulk.labels.refused', [name, messages.text(reason, TRY_AGAIN)]) }}
          </li>
        </ul>
      </UiMessage>
    </div>
  </div>
</template>

<style scoped>
.bulk-labels {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.bulk-labels__reasons {
  max-height: 14rem;
  padding-inline-start: var(--app-space-4);
  margin: 0;
  overflow-y: auto;
}
</style>
