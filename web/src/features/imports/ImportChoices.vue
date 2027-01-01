<script setup lang="ts">
import { computed } from 'vue';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { IMPORT_BEHAVIOURS, IMPORT_SCOPES } from '@/shared/i18n/dynamicKeys';
import { UiCheckboxGroup, UiRadioGroup } from '@/shared/ui';
import { BEHAVIOUR_TEXTS, isBehaviour, isScope, SCOPE_TEXTS, type ImportBehaviour, type ImportScope } from './choices';

/** W26.2: what is imported and what happens to records an earlier import created. Nothing here is saved. */
const props = defineProps<{ scope: readonly ImportScope[]; behaviour: ImportBehaviour }>();
const emit = defineEmits<{ 'update:scope': [scope: ImportScope[]]; 'update:behaviour': [behaviour: ImportBehaviour] }>();
const { t } = useText();

const scopes = IMPORT_SCOPES.map((value) => ({ value }));
const behaviours = computed(() => IMPORT_BEHAVIOURS.map((value) => ({ value, note: t(BEHAVIOUR_TEXTS[value]) })));
const chosenScope = computed({
  get: () => [...props.scope] as string[],
  set: (values) => emit('update:scope', values.filter(isScope)),
});
const chosenBehaviour = computed({
  get: () => props.behaviour as string,
  set: (value) => {
    if (isBehaviour(value)) {
      emit('update:behaviour', value);
    }
  },
});
const scopeErrors = computed(() => (props.scope.length > 0 ? []
  : [{ code: 'REQUIRED', message: t(textKey('web.import.scope.required')) }]));
</script>

<template>
  <div class="import-choices">
    <UiCheckboxGroup id="import-scope" v-model="chosenScope" :label="t('web.import.scope.label')" :options="scopes"
      :errors="scopeErrors">
      <template #option="{ option }">
        {{ t(enumKey('ImportScope', option.value)) }}
        <span class="import-choices__note">{{ t(SCOPE_TEXTS[option.value]) }}</span>
      </template>
    </UiCheckboxGroup>
    <UiRadioGroup id="import-behaviour" v-model="chosenBehaviour" :label="t('web.import.behaviour.label')"
      :options="behaviours" required>
      <template #option="{ option }">{{ t(enumKey('ImportBehaviour', option.value)) }}</template>
    </UiRadioGroup>
    <p class="import-choices__hint">{{ t('web.import.behaviour.own') }}</p>
  </div>
</template>

<style scoped>
.import-choices {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  max-width: 48rem;
}

.import-choices__note {
  display: block;
  font-size: 0.875rem;
}

.import-choices__hint {
  margin: 0;
}
</style>
