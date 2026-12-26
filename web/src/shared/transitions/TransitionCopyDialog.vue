<script setup lang="ts">
import { computed, ref, shallowRef, useId } from 'vue';
import { ApiError, ErrorCode, isApiError } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useReading } from '@/shared/composables/useReading';
import type { Validator } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { containsText } from '@/shared/list';
import { RecordDialog, ReferenceFailure, useCombinedFailure, useRecordDialog } from '@/shared/record';
import { FACTOR_FRACTION_DIGITS } from '@/shared/units';
import { UiButton, UiMultiSelect, UiTextField, type ChoiceOption } from '@/shared/ui';
import { MAX_COPY_PRODUCTS, NAMES_IN_SENTENCE } from './limits';
import { TRANSITION_LABELS } from './transitionForm';
import { copyTransition, loadTransition, loadTransitionsOf, type Transition, type TransitionLists } from './transitions';
import { useTransitionText } from './transitionText';

/**
 * W09.3 "also for …": gives further products the same state change, all of them or none. The dialog reads the state
 * change itself and shows what it copies; if someone else changed it before the user confirms, nothing is copied until
 * the user has seen the current values and confirms again. Those that have one for this
 * action and state already are named and not offered: nothing is overwritten. A chosen product that gets one meanwhile, or
 * is deactivated or deleted, stays in the choice and says so until it is taken out. One instance per opening.
 */
const props = defineProps<{ transition: Transition; lists: TransitionLists }>();
const emit = defineEmits<{ close: []; copied: [names: string[]]; changed: []; gone: [] }>();
const { t } = useText();
const format = useFormat();
const text = useTransitionText();
const searchId = useId();
const chosenId = useId();
const takenId = useId();
const CONFLICT_STATUS = 409;
const PRODUCT_ITEM = /^productIds\[(\d+)\]$/;

interface CopyForm {
  productIds: string[];
}

const { products } = props.lists;
void products.refresh(); // someone else may have changed them
/** What is copied, as the user sees it: never the row the dialog was opened from, which may be outdated. */
const source = shallowRef<Transition>();
const opened = useReading(async (signal) => {
  try {
    const current = await loadTransition(props.transition.id, signal);
    void showSource(current);
    if (current.version !== props.transition.version) {
      emit('changed');
    }
    return current;
  } catch (error) {
    if (!isApiError(error, ErrorCode.NOT_FOUND)) {
      throw error;
    }
    form.reset();
    emit('gone');
    throw ApiError.aborted();
  }
});
function showSource(current: Transition): Promise<void> {
  source.value = current;
  return taken.load();
}
/** The products that have a state change for the action and the state before. */
const taken = useReading(async (signal) => {
  const { action, fromState: before } = source.value ?? props.transition;
  return (await loadTransitionsOf(action.id, signal)).filter(({ fromState }) => fromState?.id === before?.id)
    .map(({ product }) => product);
});
const takenIds = computed(() => new Set((taken.value.value ?? []).map(({ id }) => String(id))));
const isTaken = (id: string): boolean => takenIds.value.has(id);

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

/**
 * The request for the copies names no version, so the dialog compares it itself right before: what someone else changed
 * meanwhile is shown first.
 */
async function requireUnchanged(id: number): Promise<Transition> {
  const current = await loadTransition(id);
  if (current.version !== source.value?.version) {
    await showSource(current);
    emit('changed');
    throw new ApiError(CONFLICT_STATUS, 'TRANSITION_CHANGED', t('web.states.transition.copy.changed'), []);
  }
  return current;
}

/** The names of the products that got it, in the order of the choice. */
let copied: string[] = [];
async function copy(id: number, { productIds }: CopyForm): Promise<Transition> {
  const current = await requireUnchanged(id);
  try {
    copied = (await copyTransition(id, productIds.map(Number))).map(({ product }) => product.name);
    return current;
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
  async load(id, signal) { // "reload" after a conflict
    const current = await loadTransition(id, signal);
    void showSource(current);
    return current;
  },
  create: () => Promise.reject(new Error('there is always a state change to copy')),
  update: copy,
  events: { close: () => emit('close'), saved: () => emit('copied', copied), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form } = dialog;
void opened.load();
defineExpose({ confirmDiscard: dialog.confirmDiscard });

const search = ref('');
const chosen = computed(() => form.values.productIds);
/** The products that can get it and match the search. */
const offered = computed(() => (taken.value.value === undefined ? [] : (products.records.value ?? [])
  .filter(({ id, active, name }) => active && !isTaken(String(id)) && id !== source.value?.product.id
    && containsText(name, search.value))));
/** Those, and every chosen one that stands in the way of saving. */
const options = computed<ChoiceOption[]>(() => {
  const blocked = chosen.value.filter((id) => obstacleOf(id) !== undefined)
    .map((id) => ({ value: id, label: obstacleOf(id) ?? '' }));
  offered.value.forEach(({ id, name }) => names.set(String(id), name));
  return [...blocked, ...offered.value.map(({ id, name }) => ({ value: String(id), label: name }))];
});

const field = computed(() => {
  const { modelValue, 'onUpdate:modelValue': update, ...binding } = form.bind<string[]>('productIds');
  const shown = new Set(options.value.map(({ value }) => value));
  return { ...binding, modelValue: modelValue.filter((id) => shown.has(id)),
    // those the search hides stay chosen; one that cannot get it goes from the list with its check box
    'onUpdate:modelValue': (now: readonly string[]) => void keepingFocus(() =>
      update([...chosen.value.filter((id) => !shown.has(id)), ...now])) };
});
function chooseShown(): void {
  form.set('productIds', [...new Set([...chosen.value, ...offered.value.map(({ id }) => String(id))])]);
}
function leaveOutShown(): void {
  const shown = new Set(options.value.map(({ value }) => value));
  form.set('productIds', chosen.value.filter((id) => !shown.has(id)));
}

const takenNames = computed(() => (taken.value.value ?? []).filter(({ id }) => id !== source.value?.product.id)
  .map(({ name }) => name));
const { failure } = useCombinedFailure([
  { label: TRANSITION_LABELS.productId, list: products }, { label: TRANSITION_LABELS.toStateId, list: opened },
  { label: TRANSITION_LABELS.actionId, list: taken },
]);
const failureText = computed(() => (opened.failed.value ? t('web.states.transition.copy.sourceFailed')
  : t('web.states.transition.copy.failed')));
const isLoading = computed(() => products.records.value === undefined || taken.value.value === undefined);
</script>

<template>
  <RecordDialog :dialog="dialog" :title="t('web.states.transition.copy.title')"
    :save-label="t('web.states.transition.copy.save')">
    <template v-if="source !== undefined">
      <p class="transition-copy__note">{{ t('web.states.transition.copy.explanation', [text.name(source)]) }}</p>
      <dl class="transition-copy__values">
        <dt>{{ t(TRANSITION_LABELS.dueMode) }}</dt>
        <dd>{{ text.due(source) }}</dd>
        <dt>{{ t(TRANSITION_LABELS.targetLocationId) }}</dt>
        <dd>
          {{ source.targetLocation === undefined ? t('web.states.transition.staysThere')
            : text.current(lists.locations, source.targetLocation) }}
        </dd>
        <dt>{{ t(TRANSITION_LABELS.yieldFactor) }}</dt>
        <dd>{{ format.number(source.yieldFactor, FACTOR_FRACTION_DIGITS) }}</dd>
      </dl>
    </template>
    <ReferenceFailure :list="failure" :text="failureText" :next-field="searchId" />
    <p v-if="takenNames.length > 0" class="transition-copy__note">
      {{ t('web.states.transition.copy.taken', [format.number(takenNames.length), text.names(takenNames)]) }}
    </p>
    <!-- Enter searches, as it seems to do; it does not copy yet -->
    <div @keydown.enter.prevent>
      <UiTextField :id="searchId" v-model="search" :label="t('web.states.transition.copy.search')" autocomplete="off" />
    </div>
    <div class="transition-copy__buttons">
      <UiButton variant="secondary" :label="t('web.states.transition.copy.all')" @click="chooseShown" />
      <UiButton variant="secondary" :label="t('web.states.transition.copy.noneShown')" @click="leaveOutShown" />
    </div>
    <div class="transition-copy__choice" role="group" :aria-labelledby="chosenId" data-focus-home tabindex="-1">
      <UiMultiSelect v-bind="field" :label="t('web.states.transition.copy.products')" :options="options" />
    </div>
    <p :id="chosenId" role="status" class="transition-copy__note">
      <template v-if="isLoading && !failure.failed.value">{{ t('web.products.choice.loading') }}</template>
      <template v-else-if="options.length === 0 && !isLoading">{{ t('web.states.transition.copy.none') }}</template>
      <template v-else>{{ t('web.states.transition.copy.chosen', [format.number(chosen.length)]) }}</template>
    </p>
    <details v-if="takenNames.length > NAMES_IN_SENTENCE">
      <summary :id="takenId">{{ t('web.states.transition.copy.takenAll') }}</summary>
      <ul class="transition-copy__taken" tabindex="0" :aria-labelledby="takenId">
        <li v-for="(name, index) in takenNames" :key="index">{{ name }}</li>
      </ul>
    </details>
  </RecordDialog>
</template>

<style scoped>
.transition-copy__note {
  margin: 0;
  overflow-wrap: anywhere;
  color: var(--app-text-muted);
}

.transition-copy__values {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-3);
  margin: 0;
  overflow-wrap: anywhere;
}

.transition-copy__values dt {
  color: var(--app-text-muted);
}

.transition-copy__values dd {
  margin: 0;
}

.transition-copy__buttons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.transition-copy__taken {
  max-height: 12rem;
  margin: var(--app-space-2) 0 0;
  overflow-y: auto;
  overflow-wrap: anywhere;
}

.transition-copy__choice {
  max-height: 18rem;
  padding: var(--app-space-2);
  overflow-y: auto;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}
</style>
