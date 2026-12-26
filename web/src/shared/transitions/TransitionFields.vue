<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { TRANSITION_DUE_MODES } from '@/shared/i18n/dynamicKeys';
import { ReferenceFailure, useCombinedFailure } from '@/shared/record';
import { UiDecimalField, UiSelectField } from '@/shared/ui';
import { FACTOR_FRACTION_DIGITS, MAX_DUE_DAYS } from './limits';
import { TRANSITION_LABELS, type TransitionChoices, type TransitionForm } from './transitionForm';
import type { Transition, TransitionLists } from './transitions';

/** W09.2, FM-ST-4: the fields of a state change, the same for a new one and an existing one, on both pages. */
const props = defineProps<{
  form: Form<TransitionForm, Transition>;
  lists: TransitionLists;
  choices: TransitionChoices;
  /** The product is chosen here; it never changes later. */
  withProduct?: boolean;
  /** A new one takes the state the action proposes (W09.1). */
  isNew?: boolean;
}>();
const { t } = useText();
const format = useFormat();
/** An example of a loss of a twentieth. */
const EXAMPLE_FACTOR = 0.95;
const TRANSITION_EXISTS = 'TRANSITION_EXISTS';

const firstField = props.withProduct ? 'productId' : 'actionId';
const dueModes = computed(() => TRANSITION_DUE_MODES.map((mode) => ({ value: mode,
  label: t(enumKey('TransitionDueMode', mode)) })));
const { failure, failedLabels } = useCombinedFailure([
  ...(props.withProduct ? [{ label: TRANSITION_LABELS.productId, list: props.lists.products }] : []),
  { label: TRANSITION_LABELS.actionId, list: props.lists.actions },
  { label: textKey('web.states.state.title'), list: props.lists.states },
  { label: TRANSITION_LABELS.targetLocationId, list: props.lists.locations },
]);

/** Someone else may have changed them since the page read them. */
onMounted(() => {
  for (const list of Object.values(props.lists)) {
    if (list.records.value !== undefined) {
      void list.refresh();
    }
  }
});

/** The state the form has from the action chosen last; one the user chose stays. */
let proposed = '';
watch(() => props.form.values.actionId, (actionId) => {
  const { toStateId, fromStateId } = props.form.values;
  if (!props.isNew || actionId === '') {
    proposed = '';
    return;
  }
  if (toStateId !== '' && toStateId !== proposed) {
    return;
  }
  const action = props.lists.actions.records.value?.find(({ id }) => String(id) === actionId);
  const state = props.lists.states.records.value?.find(({ id, active }) => active && id === action?.defaultState?.id);
  proposed = state === undefined || String(state.id) === fromStateId ? '' : String(state.id);
  props.form.set('toStateId', proposed);
});

/** "There is one already" stands at the action, but it is about product, action and state before together. */
watch([() => props.form.values.productId, () => props.form.values.fromStateId], () => {
  if (props.form.errorsOf('actionId').some(({ code }) => code === TRANSITION_EXISTS)) {
    props.form.set('actionId', props.form.values.actionId);
  }
});

/** "The state has to change" stands at the state after, but another state before mends it too. */
watch(() => props.form.values.fromStateId, () => {
  if (props.form.errorsOf('toStateId').length > 0) {
    props.form.set('toStateId', props.form.values.toStateId);
  }
});
</script>

<template>
  <ReferenceFailure :list="failure" :text="t('web.products.choice.failed', [failedLabels])"
    :next-field="form.idOf(firstField)" />
  <UiSelectField v-if="withProduct" v-bind="form.bind('productId')" :label="t(TRANSITION_LABELS.productId)"
    :options="choices.productId.options.value" :placeholder="t('web.states.transition.chooseProduct')" required />
  <UiSelectField v-bind="form.bind('actionId')" :label="t(TRANSITION_LABELS.actionId)"
    :options="choices.actionId.options.value" :placeholder="t('web.states.transition.chooseAction')" required />
  <div class="transition-fields__pair">
    <UiSelectField v-bind="form.bind('fromStateId')" :label="t(TRANSITION_LABELS.fromStateId)"
      :options="choices.fromStateId.options.value" :placeholder="t('web.states.transition.freshChoice')" />
    <UiSelectField v-bind="form.bind('toStateId')" :label="t(TRANSITION_LABELS.toStateId)"
      :options="choices.toStateId.options.value" :placeholder="t('web.states.transition.chooseState')" required />
  </div>
  <div class="transition-fields__pair">
    <UiSelectField v-bind="form.bind('dueMode')" :label="t(TRANSITION_LABELS.dueMode)" :options="dueModes" required />
    <UiDecimalField v-if="form.values.dueMode !== 'KEEP'" v-bind="form.bind('dueDays')"
      :label="t(TRANSITION_LABELS.dueDays)" :fraction-digits="0" :min="0" :max="MAX_DUE_DAYS" required />
  </div>
  <UiSelectField v-bind="form.bind('targetLocationId')" :label="t(TRANSITION_LABELS.targetLocationId)"
    :options="choices.targetLocationId.options.value" :placeholder="t('web.states.transition.staysThere')" />
  <UiDecimalField v-bind="form.bind('yieldFactor')" :label="t(TRANSITION_LABELS.yieldFactor)"
    :fraction-digits="FACTOR_FRACTION_DIGITS" :min="0"
    :hint="t('web.states.transition.factorHint', [format.number(EXAMPLE_FACTOR)])" required />
</template>

<style scoped>
.transition-fields__pair {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
