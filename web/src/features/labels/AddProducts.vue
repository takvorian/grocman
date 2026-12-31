<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue';
import { isApiError, type ProductResponse } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { contentOf, putBack, type InputContent } from '@/shared/composables/scannerInput';
import { pageMessageOf, TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { reasonOf } from '@/shared/labels';
import { anyCode, CameraScan, saidAnew, usePlaceScanner, useSaidAboveDrawer } from '@/shared/scan';
import { UiButton, UiMessage, UiTextField } from '@/shared/ui';
import { findScanned } from './labelsApi';
import type { PrintList } from './printList';
import { SEARCH_SIZE, searchProducts } from './productsToAdd';

/**
 * W27.1, FM-QR-2: puts products on the print list: the field takes a name, a barcode or the code of a label. A code adds
 * its product at once; a name shows the products found. A hand scanner may be used wherever the focus is,
 * also many times in quick succession: a field it types into gets back what it had (`usePlaceScanner`).
 */
const props = defineProps<{ list: PrintList;
  /** The page a scan is taken on: not in a dialog above it. */
  page: HTMLElement | null }>();
const { t, locale } = useText();
const format = useFormat();
const messages = useStoredMessages();

const FIELD_ID = 'label-product-search';
const NOT_FOUND = 404;
const BAD_REQUEST = 400;
const UNKNOWN_BARCODE = 'BARCODE_NOT_FOUND';

const text = ref('');
const busy = ref(false);
/** What the last code or button did. */
const added = shallowRef<StoredText>();
/** A code, or the name of a product, that was not added; `typed`: into the field, where the next one replaces it. */
interface Failure {
  code: string;
  reason: StoredText;
  typed: boolean;
}
/** As many as the page names; the others are counted. */
const SHOWN_FAILURES = 5;
/** The newest first. They stay until they are closed or the code is added, or a quick next scan would hide them. */
const failures = shallowRef<readonly (Failure & { count: number })[]>([]);
const shownFailures = computed(() => failures.value.slice(0, SHOWN_FAILURES));
useSaidAboveDrawer(() => props.page, () => added.value && pageMessageOf(added.value));
useSaidAboveDrawer(() => props.page, () => {
  const [last] = failures.value;
  if (last === undefined) {
    return undefined;
  }
  const { code, reason } = last;
  return { key: textKey('web.labels.add.failed'), args: [code, 'key' in reason ? { key: reason.key, args: reason.args } : reason.text],
    ...(reason.language === undefined ? {} : { server: { language: reason.language, foreign: TRY_AGAIN } }) };
});
const furtherFailures = computed(() => failures.value.length - shownFailures.value.length);

function forget(code: string): void {
  failures.value = failures.value.filter((failure) => failure.code !== code);
}
function failed(failure: Failure): void {
  forget(failure.code);
  failures.value = [saidAnew(failure), ...failures.value];
}
/** Nobody knows whether it was added; the error itself goes on to the global handler. */
function lost(code: string, typed: boolean, error: unknown): void {
  if (isAnswerLost(error)) {
    failed({ code, typed, reason: { key: textKey('web.labels.add.lost') } });
  }
}
const results = shallowRef<{ name: string; products: ProductResponse[]; total: number }>();

/** Whether it was added. `code`: what the user scanned, typed or chose. */
async function add(product: { id: number; name: string }, code: string, typed: boolean): Promise<boolean> {
  const result = await props.list.add([{ productId: product.id, copies: 1 }]);
  if (!result.done) {
    failed({ code, typed, reason: reasonOf(result.error, result.language, [product.name]) });
    return false;
  }
  forget(code);
  const copies = props.list.entries.value.find((entry) => entry.product.id === product.id)?.copies ?? 1;
  added.value = { key: textKey('web.labels.add.added'), args: [product.name, { number: copies }] };
  return true;
}

async function addFound(product: ProductResponse): Promise<void> {
  try {
    await add(product, product.name, false);
  } catch (error) {
    lost(product.name, false, error);
    throw error;
  }
}

/** Adds the product of a code. `unknown`: a typed text that is no code anyone knows, and might be a name. */
async function addByCode(code: string, typed: boolean): Promise<'added' | 'failed' | 'unknown'> {
  const language = locale.value;
  try {
    const product = await findScanned(code);
    if (product !== undefined) {
      return await add(product, code, typed) ? 'added' : 'failed';
    }
    failed({ code, typed, reason: { key: textKey('web.labels.add.otherLabel') } });
  } catch (error) {
    if (!isApiError(error) || (error.status !== NOT_FOUND && error.status !== BAD_REQUEST)) {
      lost(code, typed, error);
      throw error;
    }
    if (typed && (error.status === BAD_REQUEST || error.code === UNKNOWN_BARCODE)) {
      return 'unknown';
    }
    failed({ code, typed, reason: { text: error.fieldErrors[0]?.message ?? error.detail, language } });
  }
  return 'failed';
}

async function lookUp(typed: string): Promise<void> {
  results.value = undefined;
  added.value = undefined;
  failures.value = failures.value.filter((failure) => !failure.typed);
  const outcome = await addByCode(typed, true);
  if (outcome === 'unknown') {
    results.value = { name: typed, ...await searchProducts(typed) };
  } else if (outcome === 'added' && text.value.trim() === typed) {
    text.value = '';
  }
}

function submit(): void {
  const typed = text.value.trim();
  if (typed === '' || busy.value) {
    return;
  }
  busy.value = true;
  void keepingFocus(async () => {
    try {
      await lookUp(typed);
    } finally {
      busy.value = false;
    }
  });
}

const copiesOf = (id: number): number | undefined => props.list.entries.value
  .find(({ product }) => product.id === id)?.copies;

function closeResults(): void {
  void keepingFocus(() => {
    results.value = undefined;
    document.getElementById(FIELD_ID)?.focus();
  });
}

/** A whole scan, of a hand scanner or the camera. */
const takeScan = (code: string): void => void addByCode(code, false);

usePlaceScanner<InputContent | undefined>({
  place: () => props.page,
  isBlocked: () => false,
  before: contentOf,
  scanned(code, before) {
    if (before !== undefined) {
      putBack(before);
    }
    takeScan(code);
  },
});
</script>

<template>
  <div class="add-products">
    <form class="add-products__form" role="search" novalidate @submit.prevent="submit">
      <div class="add-products__field">
        <UiTextField :id="FIELD_ID" v-model="text" type="search" :label="t('web.labels.add.search')"
          :hint="t('web.labels.add.searchHint')" autocomplete="off" autocapitalize="off" :spellcheck="false" />
      </div>
      <div class="add-products__buttons">
        <UiButton type="submit" variant="secondary" :label="t('web.labels.add.submit')" :busy="busy" />
        <CameraScan :check="anyCode" @read="takeScan" />
        <slot />
      </div>
    </form>
    <UiMessage v-if="failures.length > 0" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="failures = []">
      <span class="add-products__failures" role="list">
        <span v-for="failure in shownFailures" :key="failure.count" role="listitem">
          {{ t('web.labels.add.failed', [failure.code, messages.text(failure.reason, TRY_AGAIN)]) }}
        </span>
        <span v-if="furtherFailures > 0" role="listitem">
          {{ t('web.labels.add.furtherFailed', [format.number(furtherFailures)]) }}
        </span>
      </span>
    </UiMessage>
    <p class="add-products__added" role="status">{{ added === undefined ? '' : messages.text(added) }}</p>
    <div v-if="results !== undefined" class="add-products__results" role="group"
      :aria-label="t('web.labels.add.results', [results.name])">
      <p role="status">
        {{ results.products.length === 0 ? t('web.labels.add.nothing', [results.name])
          : results.total > SEARCH_SIZE ? t('web.labels.add.more', [format.number(SEARCH_SIZE), format.number(results.total)])
            : t('web.labels.add.results', [results.name]) }}
      </p>
      <ul v-if="results.products.length > 0">
        <li v-for="product in results.products" :key="product.id">
          <span class="add-products__name">
            {{ product.active ? product.name : t('web.labels.inactive', [product.name]) }}
            <small v-if="copiesOf(product.id) !== undefined">
              {{ t('web.labels.add.listed', [format.number(copiesOf(product.id) ?? 0)]) }}
            </small>
          </span>
          <UiButton variant="quiet" icon="add" :label="t('web.labels.add.one')"
            :aria-label="t('web.labels.add.oneOf', [product.name])" @click="addFound(product)" />
        </li>
      </ul>
      <UiButton variant="quiet" icon="close" :label="t('web.labels.add.closeResults')" @click="closeResults" />
    </div>
  </div>
</template>

<style scoped>
.add-products {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.add-products__form {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-3);
  align-items: flex-start;
}

.add-products__field {
  flex: 1 1 13rem;
}

/* In line with the input below its label. */
.add-products__buttons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  padding-top: 1.5rem;
}

.add-products__failures {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  overflow-wrap: anywhere;
}

.add-products__added {
  margin: 0;
}

.add-products__added:empty {
  display: none;
}

.add-products__results {
  padding: var(--app-space-3);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.add-products__results > p {
  margin: 0;
}

.add-products__results > ul {
  margin: var(--app-space-2) 0;
  padding: 0;
  list-style: none;
}

.add-products__results li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
  border-top: 1px solid var(--app-border);
}

.add-products__name {
  overflow-wrap: anywhere;
}

.add-products__name > small {
  color: var(--app-text-muted);
}
</style>
