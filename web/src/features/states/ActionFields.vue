<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import type { Form } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { ACTION_ICONS } from '@/shared/i18n/dynamicKeys';
import { ReferenceFailure, type ReferenceList } from '@/shared/record';
import { UiCheckbox, UiIconChoice, UiSelectField, UiTextField } from '@/shared/ui';
import { ACTION_ICON_NAMES, type ActionForm, type OfferedState } from './actionForm';
import type { Action, State } from './statesApi';

/** W09.1: the fields of an action, the same for a new one (dialog) and the chosen one (panel). */
const props = defineProps<{
  form: Form<ActionForm, Action>;
  /** The states of the page, for their failure and progress. */
  states: ReferenceList<State>;
  /** Those on offer (`offeredStates`). */
  offered: readonly OfferedState[];
}>();
const { t } = useText();

const icons = computed(() => ACTION_ICONS.map((icon) => ({ value: icon, label: t(enumKey('ActionIcon', icon)),
  icon: ACTION_ICON_NAMES[icon] })));
const options = computed(() => props.offered.map(({ id, name, active }) => ({ value: String(id),
  label: active ? name : t('web.states.action.stateInactive', [name]) })));
const loadingStates = computed(() => props.states.loading.value && props.states.records.value === undefined);

/** Someone else may have changed the states since the page read them. */
onMounted(() => (props.states.records.value === undefined ? undefined : props.states.refresh()));
/** A chosen state that is no longer on offer says so at once, and no longer when it is active again. */
watch(() => props.offered, () => {
  if (props.form.values.defaultStateId !== '') {
    props.form.touch('defaultStateId');
  }
});
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.states.name')" required />
  <UiIconChoice v-bind="form.bind('icon')" :label="t('web.states.action.icon')" :options="icons" />
  <ReferenceFailure :list="states" :text="t('web.states.action.statesFailed')"
    :next-field="form.idOf('defaultStateId')" />
  <UiSelectField v-bind="form.bind('defaultStateId')" :label="t('web.states.action.defaultState')" :options="options"
    :placeholder="loadingStates ? t('web.states.action.loadingStates') : t('web.states.action.noState')" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.states.active')" />
</template>
