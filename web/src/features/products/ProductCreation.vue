<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, useTemplateRef } from 'vue';
import { isApiError, type Ref as RecordRef } from '@/api';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { showPageNotice } from '@/shared/composables/pageNotices';
import type { ProductCreationStart } from '@/shared/composables/productCreation';
import { confirmDiscard, FormStatus, useForm, type Form, type LeaveRequests, type Validator } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordMessage, ReferenceFailure, useRecordChanges } from '@/shared/record';
import { PREFILLED_FIELD_CLASS, UiButton, UiLiveRegion, UiTextField, useAnnouncer } from '@/shared/ui';
import { barcodeOf, isBarcode } from './barcodeCodes';
import { useContentPair } from './barcodeContent';
import { useBarcodeLookup } from './barcodeLookup';
import { BARCODE_NOT_UNIQUE, createBarcode } from './barcodesApi';
import {
  contentBody, CREATION_LABELS, creationBody, creationRules, NEW_CREATION, PACKAGE, SUGGESTED_PARTS, suggestedValues,
  type CreationForm,
} from './creationForm';
import CreationNotices from './CreationNotices.vue';
import CreationNutrition from './CreationNutrition.vue';
import { useCreationScans } from './creationScans';
import { noticeMissing, useFollowUps, type Takeover } from './followUps';
import { provideFieldMarks, useGivenValues } from './givenValues';
import { useGroupDefaults } from './groupDefaults';
import { findCreated, type LookupAnswer } from './lookupApi';
import LookupResult from './LookupResult.vue';
import { useProductDefaults } from './newProduct';
import PackageFields from './PackageFields.vue';
import { useProductChoices, type ProductChoices } from './productChoices';
import ProductFields from './ProductFields.vue';
import { createProduct, type Product } from './productsApi';
import ProductSection from './ProductSection.vue';
import { useRecordChoice } from './recordChoice';

/**
 * W05: a new product, starting with its barcode: search, the most important fields, the content of the package, save. All
 * steps are on one page, so that a step is skipped by going past it, and a product without a barcode is entered as before.
 * Product and barcode are created by one request, or neither; picture and origin of the data follow (`useFollowUps`).
 * `called` (W05.6): another page needs exactly one product. The initial stock (W05.4) gets its place before the messages of
 * the form.
 */
const props = defineProps<{ called?: boolean; start?: ProductCreationStart }>();
const emit = defineEmits<{ created: [product: RecordRef, form: LeaveRequests]; cancel: [] }>();
const { t } = useText();
const format = useFormat();
const announcer = useAnnouncer();
const lookup = useBarcodeLookup();
const followUps = useFollowUps();

const SAVE_KEYS = 'Control+Enter';
const root = useTemplateRef<HTMLElement>('root');
const barcodeSection = useTemplateRef<HTMLElement>('barcodeSection');
const allFields = ref(false);
const takePicture = ref(true);
/** Search without anything entered. */
const isAsked = ref(false);
const done = shallowRef<{ product: RecordRef; attached: string | undefined }>();

/** Set when a save starts: what follows it. */
let opensProduct = true;
let takeover: Takeover | undefined;
/** The answer to a save was lost: the product may exist (W05.5). */
let isUncertain = false;

const unknownOwner: Validator = (value) => (lookup.answer.value?.product !== undefined
  && lookup.answer.value.code === barcodeOf(String(value))
  ? { code: BARCODE_NOT_UNIQUE, key: textKey('web.lookup.taken'), args: [lookup.answer.value.product.name] } : undefined);

const plainForm: Form<CreationForm, Product> = useForm<CreationForm, Product>({
  id: 'product',
  initial: NEW_CREATION,
  rules: creationRules(() => choices, unknownOwner, (...value) => unitChoice.available(...value)),
  labels: CREATION_LABELS,
  unordered: ['keyIds'],
  save,
});
const choices: ProductChoices = useProductChoices(() => plainForm, () => undefined);
const { settings, values: emptyValues } = useProductDefaults(plainForm, choices, NEW_CREATION);
const given = useGivenValues(plainForm, emptyValues);
const { form } = given;
const unitChoice = useRecordChoice(form, PACKAGE.unitId, choices.lists.units, () => undefined);
useContentPair(form, PACKAGE.amount, PACKAGE.unitId);
const latestOfGroup = useGroupDefaults(given, choices);

const code = computed(() => barcodeOf(form.values.barcodes[0].barcode));
/** Of the barcode in the field now. */
const answer = computed(() => (lookup.answer.value?.code === code.value ? lookup.answer.value : undefined));
const suggestion = computed(() => answer.value?.suggestion);

const nutrition = computed(() => (given.originOf('nutrition.refUnitId') === 'lookup'
  && given.originOf('nutrition.refAmount') !== undefined ? suggestion.value?.nutrition : undefined));

provideFieldMarks({
  of(path) {
    switch (given.originOf(path)) {
      case 'lookup': return { hint: t('web.lookup.mark.lookup'), class: PREFILLED_FIELD_CLASS };
      case 'group': return { hint: t('web.lookup.mark.group', [latestOfGroup.value?.name ?? '']), class: PREFILLED_FIELD_CLASS };
      default: return {};
    }
  },
  isRevealed: (path) => given.wasGiven(path),
});
/** The names of the fields that still have what the search found. */
const filled = computed(() => SUGGESTED_PARTS.filter(({ path }) => given.originOf(path) === 'lookup')
  .map(({ label }) => t(label)).join(', '));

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

function announceResult({ status, code: found, product, suggestion: suggested }: LookupAnswer): void {
  if (product !== undefined) {
    announcer.announce(t('web.products.barcodes.taken', [product.name]));
  } else if (suggested !== undefined) {
    announcer.announce([t('web.lookup.result.found', [suggested.name, suggested.source.service]),
      filled.value === '' ? '' : t('web.lookup.result.filled', [filled.value])].join(' '));
  } else {
    announcer.announce(status === 'NOT_SEARCHABLE' ? t('web.lookup.result.notSearchable')
      : t('web.lookup.result.nothing', [found]));
  }
}

/** W05.1: searches for the barcode in the field; what the user has entered by then or meanwhile stays. */
async function search(refresh = false): Promise<void> {
  if (form.busy.value) {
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
  if (lookup.answer.value?.code !== wanted) {
    given.revoke('lookup');
  }
  takePicture.value = true;
  const found = await lookup.search(wanted, refresh);
  if (found === undefined) {
    await keepFocusAtCode();
    return;
  }
  given.revoke('lookup');
  if (found.suggestion !== undefined) {
    given.give('lookup', suggestedValues(found.suggestion));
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

/** Another barcode is typed: a search still running is not for it. */
function codeChanged(): void {
  isAsked.value = false;
  if (lookup.running.value !== undefined && lookup.running.value !== code.value) {
    lookup.cancel();
  }
  if (lookup.failure.value !== undefined) {
    lookup.clear();
  }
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
  isSaving: () => form.busy.value || changes.busy.value,
  hasInput: () => lookup.running.value !== undefined || given.hasInput('barcode'),
  take(scanned) {
    form.set(PACKAGE.barcode, scanned);
    void focusCode();
    void search();
  },
  entered: () => void search(),
  save: () => void submit(!props.called),
});

/** An empty form for the next product; what the page shows of the last one stays. */
function startOver(): void {
  lookup.clear();
  given.clear();
  isAsked.value = false;
  takePicture.value = true;
  form.load(emptyValues());
}

async function goOn(): Promise<void> {
  startOver();
  await focusCode();
  scans.next();
}

/** W05.5: the server creates product and barcode together or not at all; after a lost answer it is asked which. */
async function create(values: CreationForm): Promise<Product> {
  const name = values.name.trim();
  const day = format.today();
  try {
    return await choices.saving(createProduct(creationBody(values)));
  } catch (error) {
    if (isApiError(error)) {
      unitChoice.refused(error);
    }
    if (isAnswerLost(error) || isUncertain) {
      isUncertain = true;
      const created = await findAfterLostAnswer(name, day);
      if (created !== undefined) {
        return created;
      }
    }
    throw error;
  }
}

async function findAfterLostAnswer(name: string, day: string): Promise<Product | undefined> {
  try {
    return await findCreated(name, day);
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    return undefined; // the server cannot be reached; the next save asks again
  }
}

async function save(values: CreationForm): Promise<Product> {
  const product = await create(values);
  isUncertain = false;
  if (opensProduct && takeover !== undefined) {
    (await followUps.run(product, takeover, false)).forEach(noticeMissing);
  }
  return product;
}

/** D34 (b): the origin is recorded as long as anything of the service is in the product. */
function plannedTakeover(): Takeover | undefined {
  const picture = takePicture.value && suggestion.value?.pictureAddress !== undefined;
  const source = suggestion.value !== undefined && filled.value !== '';
  return picture || source ? { code: code.value, source, picture } : undefined;
}

/** W05.5: `stays`: "save & next". */
async function submit(stays: boolean): Promise<void> {
  if (form.busy.value || changes.busy.value) {
    return;
  }
  lookup.cancel();
  opensProduct = !stays;
  takeover = plannedTakeover();
  const planned = takeover;
  const product = await form.submit();
  if (product === undefined) {
    if (form.errorsOf(PACKAGE.barcode).some((error) => error.code === BARCODE_NOT_UNIQUE) && answer.value?.product === undefined) {
      void lookup.search(code.value); // taken meanwhile: says by which product
    }
    return;
  }
  if (!stays) {
    leaveWith(product);
    return;
  }
  if (planned !== undefined) {
    void followUps.run(product, planned, true);
  }
  done.value = { product: { id: product.id, name: product.name }, attached: undefined };
  await goOn();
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
const changes = useRecordChanges({ refresh: () => Promise.resolve() });
async function attach(product: RecordRef): Promise<void> {
  if (given.isEdited(PACKAGE.barcode) && !await confirmDiscard()) {
    return;
  }
  const attached = code.value;
  let isAttached = false;
  await changes.run(async () => {
    await createBarcode(product.id, { barcode: attached, ...contentBody(form.values.barcodes[0]) });
    isAttached = true;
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

async function showAllFields(): Promise<void> {
  allFields.value = true;
  await nextTick();
  document.getElementById(form.idOf('parentProductId'))?.focus();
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
    form.set(PACKAGE.barcode, props.start.barcode);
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
  <form ref="root" class="product-creation" novalidate @submit.prevent="submit(false)"
    @beforeinput.capture="refuseWhileSaving">
    <CreationNotices :done="done" :follow-ups="followUps" :scans="scans" :called="called"
      :busy="form.busy.value"
      @dismiss="done = undefined" @discard="goOn" />
    <ReferenceFailure :list="settings" :text="t('web.products.defaultsFailed')" :next-field="form.idOf('name')" />
    <div ref="barcodeSection">
      <ProductSection :title="t('web.lookup.title')">
        <div class="product-creation__search">
          <div class="product-creation__code">
            <UiTextField v-bind="codeField" :label="t('web.products.barcodes.code')" :hint="t('web.lookup.hint')"
              autocomplete="off" autocapitalize="off" :spellcheck="false" />
          </div>
          <div class="product-creation__search-button">
            <UiButton :label="t('web.lookup.search')" :disabled="form.busy.value" @click="search()" />
          </div>
        </div>
        <LookupResult :lookup="lookup" :code="code" :filled="filled" :called="called" :busy="form.busy.value || changes.busy.value"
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
      <UiButton variant="secondary" :label="t('web.lookup.allFields')" @click="showAllFields" />
    </div>
    <PackageFields v-model:take-picture="takePicture" :form="form" :choices="choices" :unit-choice="unitChoice"
      :code="code" :suggestion="suggestion" />
    <FormStatus :form="form" />
    <p v-if="followUps.running.value && form.busy.value" class="product-creation__note" role="status">
      {{ t('web.lookup.takingOver') }}
    </p>
    <div class="product-creation__actions">
      <span class="product-creation__note">{{ called ? t('web.lookup.saveKey') : t('web.lookup.nextKey') }}</span>
      <UiButton variant="secondary" :label="t('web.form.cancel')" @click="emit('cancel')" />
      <UiButton v-if="!called" variant="secondary" :label="t('web.lookup.saveNext')" :disabled="form.busy.value"
        :aria-keyshortcuts="SAVE_KEYS" @click="submit(true)" />
      <UiButton type="submit" :label="t('web.form.save')" :busy="form.busy.value" />
    </div>
    <UiLiveRegion :announcer="announcer" />
  </form>
</template>

<style scoped>
.product-creation {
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
