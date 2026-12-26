<script setup lang="ts">
import { computed, ref, useId } from 'vue';
import { ApiError, isApiError } from '@/api';
import { useReading } from '@/shared/composables/useReading';
import type { Validator } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { containsText } from '@/shared/list';
import { RecordDialog, ReferenceFailure, useCombinedFailure, useRecordDialog } from '@/shared/record';
import { UiMultiSelect, UiTextField, type ChoiceOption } from '@/shared/ui';
import { MAX_COPY_PRODUCTS } from './limits';
import { TRANSITION_LABELS } from './transitionForm';
import { copyTransition, loadTransition, loadTransitionsOf, type Transition, type TransitionLists } from './transitions';
import { useTransitionText } from './transitionText';

/**
 * W09.3 "also for …": gives further products the same state change, all of them or none. Those that have one for this
 * action and state already are named and not offered: nothing is overwritten. A chosen product that gets one meanwhile, or
 * is deactivated or deleted, stays in the choice and says so until it is taken out. One instance per opening.
 */
const props = defineProps<{ transition: Transition; lists: TransitionLists }>();
const emit = defineEmits<{ close: []; copied: [names: string[]]; changed: []; gone: [] }>();
const { t } = useText();
const format = useFormat();
const text = useTransitionText();
const searchId = useId();
const PRODUCT_ITEM = /^productIds\[(\d+)\]$/;

interface CopyForm {
  productIds: string[];
}

const { products } = props.lists;
void products.refresh(); // someone else may have changed them
/** The products that have a state change for the action and the state before. */
const taken = useReading(async (signal) => (await loadTransitionsOf(source.value.action.id, signal))
  .filter(({ fromState }) => fromState?.id === source.value.fromState?.id).map(({ product }) => product));
const isTaken = (id: string): boolean => (taken.value.value ?? []).some((product) => String(product.id) === id);

/** Every name read since the dialog is open: the last one of a deleted product. */
const names = new Map<string, string>();
const nameOf = (id: string): string => products.records.value?.find((product) => String(product.id) === id)?.name
  ?? names.get(id) ?? '';

/** Why a chosen product cannot be saved any more. */
function obstacleOf(id: string): string | undefined {
  if (isTaken(id)) {
    return t('web.states.transition.copy.takenOption', [nameOf(id)]);
  }
  if (products.records.value === undefined) {
    return undefined;
  }
  const product = products.records.value.find((entry) => String(entry.id) === id);
  if (product === undefined) {
    return t('web.products.choice.gone', [nameOf(id)]);
  }
  return product.active ? undefined : t('web.products.choice.inactive', [product.name]);
}
const available: Validator = (value) => ((value as string[]).some((id) => obstacleOf(id) !== undefined)
  ? { code: 'REFERENCE_UNAVAILABLE', key: textKey('web.states.transition.copy.unavailable') } : undefined);
const notTooMany: Validator = (value) => ((value as string[]).length > MAX_COPY_PRODUCTS
  ? { code: 'SIZE', key: textKey('web.states.transition.copy.tooMany'), args: [{ number: MAX_COPY_PRODUCTS }] } : undefined);
const atLeastOne: Validator = (value) => ((value as string[]).length === 0
  ? { code: 'REQUIRED', key: textKey('web.states.transition.copy.required') } : undefined);

/** A refusal names a product by its place in the request: it is said with its name at the choice. */
function withNames(error: ApiError, ids: readonly string[]): ApiError {
  return new ApiError(error.status, error.code, error.detail, error.fieldErrors.map((entry) => {
    const id = ids[Number(PRODUCT_ITEM.exec(entry.field)?.[1])];
    return id === undefined ? entry
      : { ...entry, field: 'productIds', message: t('web.form.fieldMessage', [nameOf(id), entry.message]) };
  }), error.retryAfterSeconds);
}

/** The names of the products that got it, in the order of the choice. */
let copied: string[] = [];
async function copy(id: number, { productIds }: CopyForm): Promise<Transition> {
  try {
    copied = (await copyTransition(id, productIds.map(Number))).map(({ product }) => product.name);
    return source.value;
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    if (error.fieldErrors.length > 0) {
      void products.refresh();
      void taken.load();
    }
    throw withNames(error, productIds);
  }
}

const NO_CHOICE: CopyForm = { productIds: [] };
const dialog = useRecordDialog<Transition, CopyForm>({
  id: 'transition-copy',
  record: props.transition,
  initial: NO_CHOICE,
  rules: { productIds: [atLeastOne, notTooMany, available] },
  labels: TRANSITION_LABELS,
  unordered: ['productIds'],
  values: () => NO_CHOICE,
  load: loadTransition,
  create: () => Promise.reject(new Error('there is always a state change to copy')),
  update: copy,
  events: { close: () => emit('close'), saved: () => emit('copied', copied), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form } = dialog;
/** As last read: "reload" after a conflict brings the current one. */
const source = computed(() => dialog.record.value ?? props.transition);
void taken.load();
defineExpose({ confirmDiscard: dialog.confirmDiscard });

const search = ref('');
const chosen = computed(() => form.values.productIds);
/** The products on offer that match the search, and every chosen one that stands in the way of saving. */
const options = computed<ChoiceOption[]>(() => {
  const blocked = chosen.value.filter((id) => obstacleOf(id) !== undefined)
    .map((id) => ({ value: id, label: obstacleOf(id) ?? '' }));
  const offered = (products.records.value ?? []).filter(({ id, active, name }) => active && !isTaken(String(id))
    && id !== source.value.product.id && containsText(name, search.value));
  offered.forEach(({ id, name }) => names.set(String(id), name));
  return [...blocked, ...offered.map(({ id, name }) => ({ value: String(id), label: name }))];
});

const field = computed(() => {
  const { modelValue, 'onUpdate:modelValue': update, ...binding } = form.bind<string[]>('productIds');
  const shown = new Set(options.value.map(({ value }) => value));
  return { ...binding, modelValue: modelValue.filter((id) => shown.has(id)),
    // those the search hides stay chosen
    'onUpdate:modelValue': (now: readonly string[]) => update([...chosen.value.filter((id) => !shown.has(id)), ...now]) };
});
const takenNames = computed(() => (taken.value.value ?? []).filter(({ id }) => id !== source.value.product.id)
  .map(({ name }) => name).join(', '));
const { failure } = useCombinedFailure([
  { label: TRANSITION_LABELS.productId, list: products }, { label: TRANSITION_LABELS.actionId, list: taken },
]);
const isLoading = computed(() => products.records.value === undefined || taken.value.value === undefined);
</script>

<template>
  <RecordDialog :dialog="dialog" :title="t('web.states.transition.copy.title')"
    :save-label="t('web.states.transition.copy.save')">
    <p class="transition-copy__note">{{ t('web.states.transition.copy.explanation', [text.name(source)]) }}</p>
    <ReferenceFailure :list="failure" :text="t('web.states.transition.copy.failed')" :next-field="searchId" />
    <p v-if="takenNames !== ''" class="transition-copy__note">
      {{ t('web.states.transition.copy.taken', [takenNames]) }}
    </p>
    <!-- Enter searches, as it seems to do; it does not copy yet -->
    <div @keydown.enter.prevent>
      <UiTextField :id="searchId" v-model="search" :label="t('web.states.transition.copy.search')" autocomplete="off" />
    </div>
    <div class="transition-copy__choice">
      <UiMultiSelect v-bind="field" :label="t('web.states.transition.copy.products')" :options="options" />
    </div>
    <p role="status" class="transition-copy__note">
      <template v-if="isLoading && !failure.failed.value">{{ t('web.products.choice.loading') }}</template>
      <template v-else-if="options.length === 0">{{ t('web.states.transition.copy.none') }}</template>
      <template v-else>{{ t('web.states.transition.copy.chosen', [format.number(chosen.length)]) }}</template>
    </p>
  </RecordDialog>
</template>

<style scoped>
.transition-copy__note {
  margin: 0;
  overflow-wrap: anywhere;
  color: var(--app-text-muted);
}

.transition-copy__choice {
  max-height: 18rem;
  padding: var(--app-space-2);
  overflow-y: auto;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}
</style>
