<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, nextTick, ref, useId } from 'vue';
import { isFocusLost, keepingFocus } from '@/shared/composables/focusReturn';
import { FormActions, FormStatus, maxLength, required, useForm } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiButton, UiDialog, UiMessage, UiSelectField, UiTextField } from '@/shared/ui';
import { comparisonKey } from '../comparisonKey';
import type { FilterDefinitions } from '../filters';
import type { ListView } from '../useListView';

/**
 * W06.1: shows a set of columns at once: those the page offers and those the user has named, which are remembered with
 * the list. Any other choice of columns is "own choice"; it is remembered as well, without a name.
 */
const props = defineProps<{
  list: ListView<Row, F, S>;
  sets: readonly { key: string; label: TextKey; columns: readonly string[] }[];
}>();
const { t } = useText();
const id = useId();
const choiceId = `${id}-set`;
const NAME_MAX_LENGTH = 40;
const FIXED = 'fixed:';
const OWN = 'own:';

const naming = ref(false);
const tooLarge = ref(false);

const options = computed(() => [
  ...props.sets.map(({ key, label, columns }) => ({ value: FIXED + key, label: t(label), columns })),
  ...props.list.columnSets.value.map(({ name, columns }) => ({ value: OWN + name, label: name, columns })),
]);
const shown = computed(() => props.list.visibleColumns.value.filter(({ hideable }) => hideable !== false)
  .map(({ key }) => key));
const current = computed(() => options.value.find(({ columns }) => {
  // a set may name a column twice (one put together from others)
  const hideable = [...new Set(columns)].filter((key) => props.list.columns.value.some((column) => column.key === key
    && column.hideable !== false));
  return hideable.length === shown.value.length && hideable.every((key) => shown.value.includes(key));
}));
const own = computed(() => props.list.columnSets.value.find(({ name }) => current.value?.value === OWN + name));

function choose(value: string): void {
  const set = options.value.find((option) => option.value === value);
  if (set !== undefined) {
    props.list.showColumns(set.columns);
  }
}

const isFixed = (name: string): boolean => props.sets.some(({ label }) => comparisonKey(t(label)) === comparisonKey(name));
const form = useForm({
  id: `${id}-form`,
  initial: { name: '' },
  rules: { name: [required(), maxLength(NAME_MAX_LENGTH), (value) => (isFixed(String(value))
    ? { code: 'NAME_NOT_UNIQUE', key: textKey('web.grid.sets.nameTaken') } : undefined)] },
  save: ({ name }) => Promise.resolve(props.list.saveColumnSet(name.trim())),
});

async function submit(): Promise<void> {
  const saved = await form.submit();
  if (saved !== undefined) {
    tooLarge.value = !saved;
    form.reset();
    naming.value = !saved;
    await nextTick();
    if (saved && isFocusLost()) { // the button that opened the dialog went with the save
      document.getElementById(choiceId)?.focus();
    }
  }
}

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    form.reset();
    tooLarge.value = false;
    naming.value = false;
  }
}

function remove(): void {
  const name = own.value?.name;
  if (name !== undefined) {
    void keepingFocus(() => props.list.removeColumnSet(name));
  }
}
</script>

<template>
  <div class="column-sets" tabindex="-1" data-focus-home>
    <UiSelectField :id="choiceId" class="column-sets__choice" :label="t('web.grid.sets.label')" :options="options"
      :placeholder="t('web.grid.sets.own')" :model-value="current?.value ?? ''" @update:model-value="choose" />
    <UiButton v-if="own !== undefined" variant="secondary" icon="delete" :label="t('web.grid.sets.remove')"
      @click="remove" />
    <UiButton v-else-if="current === undefined" variant="secondary" icon="add" :label="t('web.grid.sets.save')"
      @click="naming = true" />
    <UiDialog :open="naming" size="small" :title="t('web.grid.sets.title')" :close-label="t('web.dialog.close')"
      @close="close">
      <form class="column-sets__form" novalidate @submit.prevent="submit">
        <UiTextField v-bind="form.bind('name')" :label="t('web.grid.sets.name')" required />
        <UiMessage v-if="tooLarge">{{ t('web.grid.sets.tooLarge') }}</UiMessage>
        <FormStatus :form="form" />
        <FormActions :form="form" @cancel="close" />
      </form>
    </UiDialog>
  </div>
</template>

<style scoped>
.column-sets {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--app-space-2);
}

.column-sets__choice {
  width: 13rem;
}

.column-sets__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
