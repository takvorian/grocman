<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiColorField, UiColorMarker, UiTextField } from '@/shared/ui';
import type { StateForm } from './stateForm';
import type { State } from './statesApi';

/** W09.1: the fields of a state, the same for a new one (dialog) and the chosen one (panel). */
const props = defineProps<{ form: Form<StateForm, State> }>();
const { t } = useText();
const previewLabel = computed(() => props.form.values.name.trim() || t('web.states.state.previewEmpty'));
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.states.name')" required />
  <UiColorField v-bind="form.bind('color')" :label="t('web.states.state.color')"
    :picker-label="t('web.states.state.colorPicker')" :hint="t('web.states.state.colorHint')" />
  <p class="state-preview">
    <span>{{ t('web.states.state.preview') }}</span>
    <UiColorMarker :color="form.values.color" :label="previewLabel" />
  </p>
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.states.active')" />
</template>

<style scoped>
.state-preview {
  display: flex;
  gap: var(--app-space-3);
  align-items: center;
  min-width: 0;
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}
</style>
