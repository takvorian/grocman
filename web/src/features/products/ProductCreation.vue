<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, useTemplateRef } from 'vue';
import { ApiError, isApiError, type Ref as RecordRef } from '@/api';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { useSessionStore } from '@/app/stores/session';
import { stockChanged } from '@/shared/booking';
import { confirmBooking } from '@/shared/booking/confirmation';
import { showPageNotice } from '@/shared/composables/pageNotices';
import type { ProductCreationStart } from '@/shared/composables/productCreation';
import { confirmDiscard, FormStatus, useForm, type Form, type LeaveRequests, type Validator } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { RecordMessage, ReferenceFailure, useRecordChanges } from '@/shared/record';
import { CameraScan } from '@/shared/scan';
import { DIALOG_ACTIONS_CLASS, PREFILLED_FIELD_CLASS, UiButton, UiLiveRegion, UiTextField, useAnnouncer } from '@/shared/ui';
import { useBarcodeBound } from './barcodeBound';
import { barcodeCheck, barcodeOf, isBarcode, isSameBarcode } from './barcodeCodes';
import { useContentPair } from './barcodeContent';
import { useBarcodeLookup } from './barcodeLookup';
import { BARCODE_NOT_UNIQUE, createBarcode } from './barcodesApi';
import {
  contentBody, CREATION_LABELS, creationBody, creationRules, NEW_CREATION, PACKAGE, suggestedValues, takenOverParts,
  type CreationForm,
} from './creationForm';
import CreationNotices from './CreationNotices.vue';
import CreationNutrition from './CreationNutrition.vue';
import { isSameRequest, useCreationRequest, type Created, type Earlier } from './creationRequest';
import { useCreationScans } from './creationScans';
import { EARLIER_NOTICE_ID, noticeMissing, useFollowUps, type Takeover } from './followUps';
import { provideFieldMarks, useGivenValues } from './givenValues';
import { useGroupDefaults } from './groupDefaults';
import type { LookupAnswer } from './lookupApi';
import InitialStockSection from './InitialStockSection.vue';
import LookupResult from './LookupResult.vue';
import { useProductDefaults } from './newProduct';
import { useOfferedSuggestion } from './offeredSuggestion';
import PackageFields from './PackageFields.vue';
import { useProductChoices, type ProductChoices } from './productChoices';
import ProductFields from './ProductFields.vue';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';
import { useRecordChoice } from './recordChoice';
import { EARLIER_STOCK_TEXTS, findTransaction, STOCK_OUTCOME_TEXTS } from './stockOfCreation';
import StockNotice from './StockNotice.vue';
import { useInitialStock } from './useInitialStock';

/**
 * W05: a new product, starting with its barcode: search, the most important fields, the content of the package, save. All
 * steps are on one page, so that a step is skipped by going past it, and a product without a barcode is entered as before.
 * Product and barcode are created by one request, or neither; picture and origin of the data follow (`useFollowUps`).
 * `called` (W05.6): another page needs exactly one product. The first stock (W05.4) is part of the same request.
 */
const props = defineProps<{ called?: boolean; start?: ProductCreationStart }>();
const emit = defineEmits<{ created: [product: RecordRef, form: LeaveRequests]; cancel: [] }>();
const { t } = useText();
const announcer = useAnnouncer();
const session = useSessionStore();
const request = useCreationRequest();
const lookup = useBarcodeLookup((found) => suggested.prepare(found));
const followUps = useFollowUps({ handsOver: () => props.called });

const SAVE_KEYS = 'Control+Enter';
const root = useTemplateRef<HTMLElement>('root');
const barcodeSection = useTemplateRef<HTMLElement>('barcodeSection');
const allFields = ref(false);
const takePicture = ref(true);
/** Search without anything entered. */
const isAsked = ref(false);
const done = shallowRef<{ product: RecordRef; attached: string | undefined }>();
/** Created by an attempt whose answer was lost, without what the user has entered since (W05.5). */
const earlier = shallowRef<Earlier>();
/** Nobody knows whose it is: whether it holds what the page shows now, or only what was entered then. */
const uncertain = computed(() => {
  const { isUncertain = false, sent } = earlier.value ?? {};
  return !isUncertain || sent === undefined ? undefined : isSameRequest(sent, creationBody(form.values)) ? 'asEntered' : 'changedSince';
});

/** Set by a save that found such a product. */
let hasFoundEarlier = false;
/** Set when a save starts: what follows it. */
const opensProduct = ref(true);
let takeover: Takeover | undefined;

const unknownOwner: Validator = (value) => (lookup.answer.value?.product !== undefined
  && isSameBarcode(lookup.answer.value.code, String(value))
  ? { code: BARCODE_NOT_UNIQUE, key: textKey('web.lookup.taken'), args: [lookup.answer.value.product.name] } : undefined);

const rules = creationRules(() => choices, unknownOwner, (...value) => unitChoice.available(...value), [
  (field) => (...value) => stock.rules[0](field)(...value), (...value) => stock.rules[1](...value), (...value) => stock.rules[2](...value),
]);
const plainForm: Form<CreationForm, Product> = useForm<CreationForm, Product>({
  id: 'product',
  initial: NEW_CREATION,
  rules,
  labels: CREATION_LABELS,
  unordered: ['keyIds'],
  save,
});
const choices: ProductChoices = useProductChoices(() => plainForm, () => undefined);
const { settings, values: emptyValues } = useProductDefaults(plainForm, choices, NEW_CREATION);
const suggested = useOfferedSuggestion(choices);
const given = useGivenValues(plainForm, emptyValues);
const { form } = given;
const unitChoice = useRecordChoice(form, PACKAGE.unitId, choices.lists.units, () => undefined);
const stock = useInitialStock(form, choices, { isRepeat: () => request.isRepeat(() => creationBody(form.values)),
  isUndecided: () => request.isUndecided() });
useContentPair(form, PACKAGE.amount, PACKAGE.unitId);
const group = useGroupDefaults(given, choices);

const code = computed(() => barcodeOf(form.values.barcodes[0].barcode));
const suggestion = computed(() => lookup.answer.value?.suggestion);
const barcodeBound = useBarcodeBound({ code: () => code.value, given, group, lookup, takePicture,
  search: () => void search() });

const nutrition = computed(() => (given.originOf('nutrition.refUnitId') === 'lookup'
  && given.originOf('nutrition.refAmount') !== undefined ? suggestion.value?.nutrition : undefined));

provideFieldMarks({
  of(path) {
    switch (given.originOf(path)) {
      case 'lookup': return { hint: t('web.lookup.mark.lookup'), class: PREFILLED_FIELD_CLASS };
      case 'group': return { hint: t('web.lookup.mark.group', [group.latest.value?.name ?? '']), class: PREFILLED_FIELD_CLASS };
      default: return {};
    }
  },
  isRevealed: (path) => given.wasGiven(path),
});
/** The names of what still is as the search found it. */
const filled = computed(() => takenOverParts(form.values, (path) => given.originOf(path) === 'lookup')
  .map((label) => t(label)).join(', '));

const changes = useRecordChanges({ refresh: () => Promise.resolve() });
/** The product is being saved, or its barcode is being added to another one: afterwards the page may be emptied. */
const isSaving = computed(() => form.busy.value || changes.busy.value);

const codeInput = (): HTMLInputElement | null =>
  document.getElementById(form.idOf(PACKAGE.barcode)) as HTMLInputElement | null;

async function focusCode(): Promise<void> {
  await nextTick();
  codeInput()?.focus();
  codeInput()?.select();
}

async function focusName(): Promise<void> {
  await nextTick();
  document.getElementById(form.idOf('name'))?.focus();
}

function announceResult({ status, code: found, product, suggestion: article }: LookupAnswer): void {
  if (product !== undefined) {
    announcer.announce(t('web.products.barcodes.taken', [product.name]));
  } else if (article !== undefined) {
    announcer.announce([t('web.lookup.result.found', [article.name, article.source.service]),
      filled.value === '' ? '' : t('web.lookup.result.filled', [filled.value])].join(' '));
  } else {
    announcer.announce(status === 'NOT_SEARCHABLE' ? t('web.lookup.result.notSearchable')
      : t('web.lookup.result.nothing', [found]));
  }
}

/** W05.1: searches for the barcode in the field; what the user has entered by then or meanwhile stays, and what was found stays found. */
async function search(refresh = false): Promise<void> {
  if (isSaving.value) {
    return;
  }
  const wanted = code.value;
  isAsked.value = wanted === '';
  form.touch(PACKAGE.barcode);
  if (!isBarcode(wanted)) {
    lookup.clear();
    await focusCode();
    return;
  }
  const known = refresh || suggestion.value === undefined ? undefined : lookup.answer.value;
  const found = known ?? await lookup.search(wanted, refresh);
  if (found === undefined) {
    await keepFocusAtCode();
    return;
  }
  if (known === undefined) {
    given.revoke('lookup', found.suggestion === undefined ? []
      : given.give('lookup', suggestedValues(suggested.offered(found.suggestion))));
  }
  await nextTick();
  announceResult(found);
  // on to the next step, unless the user has gone on already; a known barcode needs no further step
  if (found.product !== undefined) {
    await keepFocusAtCode();
  } else if (isFocusLost() || barcodeSection.value?.contains(document.activeElement) === true) {
    await focusName();
  }
}

/** The button pressed has gone from the page. */
async function keepFocusAtCode(): Promise<void> {
  await nextTick();
  if (isFocusLost()) {
    await focusCode();
  }
}

function cancelSearch(): void {
  lookup.cancel();
  void focusCode();
}

/** The field of the barcode has another text: typed, scanned or put back. */
function codeChanged(): void {
  isAsked.value = false;
  barcodeBound.codeChanged();
  if (lookup.answer.value === undefined) {
    announcer.clear(); // or it would still name what was found for another barcode
  }
}

function setCode(barcode: string): void {
  form.set(PACKAGE.barcode, barcode);
  codeChanged();
}
const codeField = computed(() => {
  const { errors, 'onUpdate:modelValue': update, ...binding } = form.bind(PACKAGE.barcode);
  return { ...binding,
    errors: isAsked.value ? [...errors, { code: 'REQUIRED', message: t('web.lookup.required') }] : errors,
    'onUpdate:modelValue': (value: string) => {
      update(value);
      codeChanged();
    } };
});

const scans = useCreationScans({
  root,
  codeInput,
  code: () => code.value,
  isSaving: () => isSaving.value,
  hasInput: () => lookup.running.value !== undefined || given.hasInput('barcode'),
  take(scanned) {
    setCode(scanned);
    void focusCode();
    void search();
  },
  entered: () => void search(),
  save: () => void submit(!props.called),
});

/** An empty form for the next product; what the page shows of the last one stays. */
function startOver(): void {
  request.forget();
  earlier.value = undefined;
  lookup.clear();
  barcodeBound.clear();
  given.clear();
  isAsked.value = false;
  takePicture.value = true;
  form.load(emptyValues());
}

async function goOn(): Promise<void> {
  codeInput()?.focus(); // before the form is emptied: leaving a field checks it
  if (earlier.value !== undefined && earlier.value.isUncertain !== true) {
    done.value = { product: earlier.value.product, attached: undefined };
  }
  startOver();
  await focusCode();
  scans.next();
}

/** W05.5: what is still entered is not in a product that an attempt before created: then nothing is saved now. */
async function save(values: CreationForm): Promise<Product> {
  const created = await choices.saving(sendRequest(values));
  noticeStock(created);
  if (created.isEarlier) {
    earlier.value = created;
    hasFoundEarlier = true;
    throw ApiError.aborted(); // the notice says it, not the form
  }
  if (opensProduct.value && created.takeover !== undefined) {
    const missing = await followUps.run(created.product, created.takeover, false);
    if (!followUps.isInterrupted()) { // else they are kept for the user; the next one must not read them
      missing.forEach(noticeMissing);
    }
  }
  return created.product;
}

/**
 * FM-P-6: the stock sent with the product: pages that show stock read it again. A booking has the confirmation of every booking, with
 * "undo" (W00.8), else the user is told what became of it, also where nobody knows; that of an earlier attempt is said with the product.
 */
function noticeStock({ product, stock: outcome, isEarlier }: Created): void {
  if (outcome === undefined) {
    return;
  }
  stockChanged();
  if (isEarlier) {
    return;
  }
  if (outcome.is === 'booked') {
    void confirmStock(product.name, outcome.transactionId);
  } else {
    showPageNotice({ key: STOCK_OUTCOME_TEXTS[outcome.is], args: [product.name] });
  }
}

/** W00.8: what was booked is said as the server has booked it, never as it was entered; the user goes on meanwhile. */
async function confirmStock(product: string, transactionId: number): Promise<void> {
  const userId = session.user?.id;
  const transaction = session.holdsAny(['STOCK_READ', 'JOURNAL_READ']) ? await findTransaction(transactionId) : undefined;
  if (session.user?.id === userId) { // else it is nobody's business any more
    confirmBooking('initialStock', transaction === undefined ? { transactionId } : { transaction }, product);
  }
}

/** W05.5: first what became of an attempt before, then whether the page shows what would be booked (D66), then the request. */
async function sendRequest(values: CreationForm): Promise<Created> {
  const body = creationBody(values);
  try {
    const before = await request.settle(body, takeover);
    if (before !== undefined) {
      stock.proposed.hold(); // its name is taken by the product of the earlier attempt
      return before;
    }
    stock.proposed.release();
    if (!await stock.proposed.isSeen()) {
      throw ApiError.aborted(); // the notice says it, not the form
    }
    stock.proposed.hold();
    return await request.send(body, takeover);
  } catch (error) {
    const own = await request.recognise(error, body, takeover);
    if (own !== undefined) {
      stock.proposed.hold();
      return own;
    }
    if (!isAnswerLost(error)) {
      stock.proposed.release(); // refused: there is no such product
    }
    if (isApiError(error)) {
      unitChoice.refused(error);
      stock.refused(error);
    }
    throw error;
  }
}

/** D34 (b): the origin is recorded as long as anything of the service is in the product. */
function plannedTakeover(): Takeover | undefined {
  const picture = takePicture.value && suggestion.value?.pictureAddress !== undefined;
  const source = suggestion.value !== undefined && filled.value !== '';
  return picture || source ? { origin: { code: code.value }, source, picture } : undefined;
}

/** W05.5: `stays`: "save & next". */
async function submit(stays: boolean): Promise<void> {
  if (isSaving.value) {
    return;
  }
  lookup.cancel();
  opensProduct.value = !stays;
  takeover = plannedTakeover();
  hasFoundEarlier = false;
  const planned = takeover;
  const product = await form.submit();
  if (product === undefined) {
    if (hasFoundEarlier && earlier.value !== undefined) {
      await goOnFromEarlier(earlier.value);
    } else if (form.errorsOf(PACKAGE.barcode).some((error) => error.code === BARCODE_NOT_UNIQUE) && lookup.answer.value?.product === undefined) {
      void lookup.search(code.value); // taken meanwhile: says by which product
    }
    return;
  }
  if (!stays) {
    if (!followUps.isInterrupted()) { // else the way leads to the sign-in page, and from there back here
      leaveWith(product);
    }
    return;
  }
  if (planned !== undefined) {
    void followUps.run(product, planned, true);
  }
  earlier.value = undefined; // the input has become a product of its own
  done.value = { product: { id: product.id, name: product.name }, attached: undefined };
  await goOn();
}

/** W05.5: what the attempt before planned follows; what was entered since stays, for the user to decide. */
async function goOnFromEarlier({ product, takeover: planned }: Earlier): Promise<void> {
  if (planned !== undefined) {
    void followUps.run(product, planned, true);
  }
  await nextTick();
  document.getElementById(EARLIER_NOTICE_ID)?.focus();
}

/** Barcodes scanned meanwhile are named: no page that follows knows them. */
function leaveWith({ id, name }: RecordRef): void {
  const waiting = scans.removeAll();
  if (waiting.length > 0) {
    showPageNotice({ key: textKey('web.lookup.waiting.left'), args: [waiting.join(', ')] });
  }
  emit('created', { id, name }, form);
}

/** FM-P-5: the barcode belongs to a product there is already. */
const attaching = ref<number>();
async function attach(product: RecordRef): Promise<void> {
  if (given.isEdited(PACKAGE.barcode) && !await confirmDiscard()) {
    return;
  }
  const attached = code.value;
  let isAttached = false;
  attaching.value = product.id;
  await changes.run(async () => {
    await createBarcode(product.id, { barcode: attached, ...contentBody(form.values.barcodes[0]) });
    isAttached = true;
  }).finally(() => {
    attaching.value = undefined;
  });
  if (!isAttached) {
    return;
  }
  if (props.called) {
    startOver();
    leaveWith(product);
    return;
  }
  done.value = { product, attached };
  await goOn();
}

function use(product: RecordRef): void {
  startOver();
  leaveWith(product);
}

/** @param first the field to go on with, which may be one shown only now */
async function showAllFields(first: 'parentProductId' | 'active' | 'stockTracked' = 'parentProductId'): Promise<void> {
  allFields.value = true;
  await nextTick();
  document.getElementById(form.idOf(first))?.focus();
}

/** What is typed or pasted while a save runs is not part of it. */
function refuseWhileSaving(event: Event): void {
  if (form.busy.value) {
    event.preventDefault();
  }
}

onMounted(() => {
  if (props.start?.name !== undefined) {
    form.set('name', props.start.name);
  }
  void focusCode();
  if (props.start?.barcode !== undefined) {
    setCode(props.start.barcode);
    void search();
  }
});

defineExpose({
  /** For a dialog that closes: asks about input and barcodes that wait. */
  async confirmDiscard(): Promise<boolean> {
    if (changes.busy.value) {
      return false;
    }
    return scans.waiting.value.length > 0 && !form.dirty.value ? confirmDiscard() : form.confirmDiscard();
  },
});
</script>

<template>
  <form ref="root" class="product-creation" tabindex="-1" data-focus-home novalidate @submit.prevent="submit(false)"
    @beforeinput.capture="refuseWhileSaving" @input="stock.proposed.dismissNotice()" @change="stock.proposed.dismissNotice()">
    <CreationNotices :done="done" :earlier="earlier?.product" :uncertain="uncertain"
      :earlier-stock="earlier?.stock === undefined ? undefined : EARLIER_STOCK_TEXTS[earlier.stock.is]"
      :follow-ups="followUps" :scans="scans" :called="called" :busy="isSaving"
      @dismiss="done = undefined" @discard="goOn" @use="use" />
    <ReferenceFailure :list="settings" :text="t('web.products.defaultsFailed')" :next-field="form.idOf('name')" />
    <div ref="barcodeSection">
      <ProductSection :title="t('web.lookup.title')">
        <div class="product-creation__search">
          <div class="product-creation__code">
            <UiTextField v-bind="codeField" :label="t('web.products.barcodes.code')" :hint="t('web.lookup.hint')"
              autocomplete="off" autocapitalize="off" :spellcheck="false" />
          </div>
          <div class="product-creation__search-button">
            <UiButton :label="t('web.lookup.search')" :blocked="isSaving" @click="search()" />
            <CameraScan :check="barcodeCheck" :blocked="isSaving" @read="scans.scannedIntoCode" />
          </div>
        </div>
        <LookupResult :lookup="lookup" :filled="filled" :called="called" :busy="isSaving" :attaching="attaching"
          @again="search(true)" @cancel="cancelSearch" @attach="attach" @use="use" />
        <RecordMessage :changes="changes" />
      </ProductSection>
    </div>
    <ProductFields :form="form" :choices="choices" :essential="!allFields">
      <template #nutrition>
        <CreationNutrition :form="form" :choices="choices" :found="nutrition" />
      </template>
    </ProductFields>
    <div v-if="!allFields">
      <UiButton variant="secondary" :label="t('web.lookup.allFields')" @click="showAllFields()" />
    </div>
    <PackageFields v-model:take-picture="takePicture" :form="form" :choices="choices" :unit-choice="unitChoice"
      :code="code" :suggestion="suggestion" />
    <InitialStockSection v-if="stock.isOffered" :stock="stock" :code="code" @lead="showAllFields" />
    <StockNotice :notice="stock.proposed.notice.value" />
    <FormStatus :form="form" />
    <p v-if="followUps.running.value && form.busy.value" class="product-creation__note" role="status">
      {{ t('web.lookup.takingOver') }}
    </p>
    <div :class="['product-creation__actions', DIALOG_ACTIONS_CLASS]">
      <span class="product-creation__note">{{ called ? t('web.lookup.saveKey') : t('web.lookup.nextKey') }}</span>
      <UiButton variant="secondary" :label="t('web.form.cancel')" @click="emit('cancel')" />
      <UiButton v-if="!called" variant="secondary" :label="t('web.lookup.saveNext')"
        :busy="form.busy.value && !opensProduct" :blocked="form.busy.value" :aria-keyshortcuts="SAVE_KEYS" @click="submit(true)" />
      <UiButton type="submit" :label="t('web.form.save')" :busy="form.busy.value && opensProduct"
        :blocked="form.busy.value" />
    </div>
    <UiLiveRegion :announcer="announcer" />
  </form>
</template>

<style scoped>
.product-creation {
  outline: none;
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

/* a control that gets the focus stays clear of the barcodes that wait at the top (CreationNotices) */
.product-creation :deep(:is(input, select, textarea, button, a)) {
  scroll-margin-block: 10rem;
}

.product-creation__search {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  align-items: start;
}

.product-creation__code {
  flex: 1 1 14rem;
}

/* beside the input, below the line of its label */
.product-creation__search-button {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  padding-top: 1.5rem;
}

.product-creation__note {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.product-creation__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
