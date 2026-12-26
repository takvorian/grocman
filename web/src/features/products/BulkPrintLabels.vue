<script setup lang="ts" generic="F extends FilterDefinitions, S extends string">
import { computed, onScopeDispose, ref, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { routePermitted } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { confirm } from '@/shared/composables/confirmation';
import { keepingFocus, returnFocusWhenDisabled } from '@/shared/composables/focusReturn';
import { showPageNotice, type PageMessage } from '@/shared/composables/pageNotices';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import {
  confirmDiscard, leaveRequestCount, navigateAfterSave, trackUnsavedChanges, TRY_AGAIN, useStoredMessages, type StoredText,
} from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { addToPrintList } from '@/shared/labels';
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
const root = ref<HTMLElement | null>(null);
const isDisabled = computed(() => selected.value.length === 0 || props.grid.locked.value);
returnFocusWhenDisabled(() => root.value, () => isDisabled.value); // an answer without the selected products
interface Refusal {
  headline: { key: TextKey };
  reasons: readonly { name?: string; reason: StoredText }[];
}
const refusal = shallowRef<Refusal>();

/** Leaving waits for the save and for the answer of the print list. */
let running: Promise<unknown> | undefined;
onScopeDispose(trackUnsavedChanges(() => false, () => running));

/** Whether the user agrees that open changes are saved first. */
async function maySave(): Promise<boolean> {
  const { edits } = props.grid;
  await props.grid.endEditing();
  return edits.changeCount.value === 0 || confirm({ title: textKey('web.products.bulk.labels.saveTitle'),
    message: textKey('web.products.bulk.labels.saveMessage'), args: [{ number: edits.changeCount.value }],
    confirm: textKey('web.products.bulk.labels.saveConfirm'), cancel: textKey('web.form.keepEditing') });
}

/** Whether nothing unsaved is left in the table; else the page says why. */
async function settled(): Promise<boolean> {
  const { edits } = props.grid;
  if (edits.changeCount.value > 0) {
    await props.save();
  }
  if (edits.changeCount.value > 0) {
    return false;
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
    await addToPrintList(products.map(({ id }) => ({ productId: id, copies: 1 })));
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

/** What the page says, for a user who has left it before the answer. */
function noticeOf(products: readonly Product[], failed: Refusal | undefined): PageMessage {
  const names = failed?.reasons.flatMap(({ name }) => name ?? []) ?? [];
  return failed === undefined ? { key: textKey('web.products.bulk.labels.leftDone'), args: [{ number: products.length }] }
    : names[0] === undefined ? { key: failed.headline.key, args: [] }
      : { key: textKey('web.products.bulk.labels.leftRefused'), args: [{ number: names.length }, names[0]] };
}

/** Whether everything is on the print list; `undefined`: nothing was sent. */
async function saveAndAdd(products: readonly Product[]): Promise<boolean | undefined> {
  busy.value = true;
  try {
    return await settled() ? await add(products, locale.value) : undefined;
  } finally {
    busy.value = false;
  }
}

function print(): Promise<void> {
  return keepingFocus(async () => {
    if (busy.value || selected.value.length === 0) {
      return;
    }
    refusal.value = undefined;
    const products = selected.value;
    if (!await maySave()) {
      return;
    }
    const leaveRequests = leaveRequestCount();
    const leaveRequested = (): boolean => leaveRequestCount() !== leaveRequests;
    const adding = saveAndAdd(products);
    running = adding;
    let added: boolean | undefined;
    try {
      added = await adding;
    } finally {
      running = undefined;
    }
    if (added === true && await navigateAfterSave({ leaveRequested }, router, { name: LABELS })) {
      return;
    }
    if (added !== undefined && leaveRequested()) {
      showPageNotice(noticeOf(products, refusal.value), added ? 'information' : 'failure');
    }
  }, () => (refusal.value === undefined ? undefined : MESSAGE_ID));
}
</script>

<template>
  <div v-if="permitted" ref="root" class="bulk-labels" role="group" :aria-label="t('web.products.bulk.labels.print')"
    tabindex="-1" data-focus-home>
    <UiButton variant="secondary" :label="t('web.products.bulk.labels.print')" :busy="busy"
      :disabled="isDisabled" @click="print" />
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
