<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, ref, useId, watch } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiDecimalField, UiMultiSelect, UiSelectField, UiTextArea, UiTextField, type ChoiceOption,
} from '@/shared/ui';
import type { FilterDefinitions } from '../filters';
import { emptyValue, isInvalidInput, type ColumnOf, type GridColumn, type GridValue } from './columns';
import type { EditableTable } from './editableTable';

/**
 * W06.3: sets one field for all selected rows, or adds and removes entries of a field with several choices (tags). It is
 * one step that Ctrl+Z takes back; the changes are saved like those made in the cells.
 */
const props = defineProps<{ grid: EditableTable<Row, F, S> }>();
const { t } = useText();
const format = useFormat();
const id = useId();
const YES = 'true';
const NO = 'false';
type Mode = 'add' | 'remove' | 'replace';

const field = ref('');
const text = ref('');
const chosen = ref<readonly string[]>([]);
const mode = ref<Mode>('add');

const settable = computed(() => props.grid.allColumns.filter(({ unique }) => unique !== true));
const fields = computed(() => settable.value.map(({ key, label }) => ({ value: key, label: t(label) })));
const column = computed(() => settable.value.find(({ key }) => key === field.value));
const count = computed(() => props.grid.selection.ids.value.size);
const modes = computed(() => [{ value: 'add', label: t('web.grid.set.add') },
  { value: 'remove', label: t('web.grid.set.remove') }, { value: 'replace', label: t('web.grid.set.replace') }]);

const options = computed<readonly ChoiceOption[]>(() => {
  const now = column.value;
  if (now?.type === 'boolean') {
    return [{ value: YES, label: t('web.list.yes') }, { value: NO, label: t('web.list.no') }];
  }
  return now?.type === 'choice' || now?.type === 'choices'
    ? (now as ColumnOf<Row, 'choice'>).options() : [];
});
/** What "nothing chosen" means; a field that must have a value has none. */
const emptyLabel = computed(() => (column.value?.type === 'choice' && column.value.none !== undefined
  ? t(column.value.none) : undefined));

/** `undefined`: nothing is entered yet that could be set. */
const value = computed<GridValue | undefined>(() => {
  const now = column.value;
  switch (now?.type) {
    case undefined:
      return undefined;
    case 'boolean':
      return text.value === '' ? undefined : text.value === YES;
    case 'choices':
      return chosen.value.length === 0 && mode.value !== 'replace' ? undefined : chosen.value;
    default:
      return text.value === '' ? emptyValue(now as GridColumn<Row, S>) : text.value;
  }
});
const possible = computed(() => count.value > 0 && value.value !== undefined && !props.grid.locked.value);

watch(field, () => {
  text.value = '';
  chosen.value = [];
  mode.value = 'add';
});

function combined(now: GridValue): GridValue {
  const before = Array.isArray(now) ? now as readonly string[] : [];
  if (isInvalidInput(now) && mode.value !== 'replace') {
    return now;
  }
  switch (mode.value) {
    case 'add':
      return [...new Set([...before, ...chosen.value])];
    case 'remove':
      return before.filter((entry) => !chosen.value.includes(entry));
    case 'replace':
      return chosen.value;
  }
}

function apply(): void {
  const [target, set] = [column.value, value.value];
  if (target !== undefined && set !== undefined && possible.value) {
    props.grid.setForSelection(target, ({ valueOf }) => (target.type === 'choices' ? combined(valueOf(target.key)) : set));
  }
}
</script>

<template>
  <form class="set-field" :aria-label="t('web.grid.set.title')" @submit.prevent="apply">
    <span class="set-field__count">{{ t('web.grid.set.selected', [format.number(count)]) }}</span>
    <UiSelectField :id="`${id}-field`" v-model="field" class="set-field__field" :label="t('web.grid.set.field')"
      :options="fields" :placeholder="t('web.grid.set.chooseField')" />
    <template v-if="column !== undefined">
      <UiSelectField v-if="column.type === 'choices'" :id="`${id}-mode`" class="set-field__mode" :model-value="mode"
        :label="t('web.grid.set.mode')" :options="modes" @update:model-value="mode = $event as Mode" />
      <UiMultiSelect v-if="column.type === 'choices'" :id="`${id}-choices`" v-model="chosen" class="set-field__choices"
        :label="t(column.label)" :options="options" :summary="t('web.list.chosen', [format.number(chosen.length)])" />
      <UiSelectField v-else-if="column.type === 'choice' || column.type === 'boolean'" :id="`${id}-choice`"
        v-model="text" class="set-field__field" :label="t('web.grid.set.value')" :options="options"
        :placeholder="emptyLabel ?? t('web.grid.set.chooseValue')" />
      <UiDecimalField v-else-if="column.type === 'decimal'" :id="`${id}-decimal`" v-model="text"
        :label="t('web.grid.set.value')" :fraction-digits="column.fractionDigits" />
      <UiTextArea v-else-if="column.multiline" :id="`${id}-area`" v-model="text" :label="t('web.grid.set.value')"
        :rows="1" />
      <UiTextField v-else :id="`${id}-text`" v-model="text" :label="t('web.grid.set.value')" />
    </template>
    <UiButton type="submit" variant="secondary" :label="t('web.grid.set.apply')" :disabled="!possible" />
    <small v-if="count === 0" class="set-field__hint">{{ t('web.grid.set.hint') }}</small>
  </form>
</template>

<style scoped>
.set-field {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--app-space-3);
}

.set-field__count,
.set-field__hint {
  align-self: center;
}

.set-field__hint {
  color: var(--app-text-muted);
}

.set-field__field {
  width: 14rem;
}

.set-field__mode {
  width: 9rem;
}

.set-field__choices {
  position: relative;
}

.set-field__choices :deep(fieldset) {
  position: absolute;
  max-height: 50vh;
  overflow-y: auto;
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  box-shadow: 0 8px 24px rgb(0 0 0 / 18%);
}
</style>
