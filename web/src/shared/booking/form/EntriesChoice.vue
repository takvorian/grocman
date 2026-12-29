<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiCheckboxGroup, type FieldMessage } from '@/shared/ui';
import EntryFacts from './EntryFacts.vue';
import type { SelectableEntry } from './entrySelection';
import type { DueType } from './stockTexts';

/**
 * W20.3, FM-BK-14: the choice of several stock entries of one product (`useEntrySelection`). One that cannot be chosen says why. Binds
 * like a field: `v-bind="form.bind<string[]>('entryIds')"`.
 */
defineProps<{
  id: string;
  label: string;
  options: readonly SelectableEntry[];
  dueType?: DueType | undefined;
  errors?: readonly FieldMessage[];
}>();
const emit = defineEmits<{ blur: [] }>();
const chosen = defineModel<string[]>({ required: true });
const { t } = useText();
</script>

<template>
  <UiCheckboxGroup :id="id" v-model="chosen" :label="label" :options="options" :errors="errors" @blur="emit('blur')">
    <template #option="{ option }">
      <EntryFacts :entry="option.entry" :due-type="dueType">
        <strong v-if="option.hasChanged" class="entries-choice__more">{{ t('web.booking.entries.changed') }}{{ ' ' }}</strong>
        <span v-if="option.reason !== undefined" class="entries-choice__more">{{ t(option.reason) }}</span>
      </EntryFacts>
    </template>
  </UiCheckboxGroup>
</template>

<style scoped>
.entries-choice__more {
  flex: 1 1 100%;
  font-size: 0.875rem;
}
</style>
