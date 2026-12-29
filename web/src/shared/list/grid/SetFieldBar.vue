<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, nextTick, ref, shallowRef, useId, watch } from 'vue';
import { returnFocusWhenDisabled } from '@/shared/composables/focusReturn';
import { useStoredMessages, type StoredFieldMessage } from '@/shared/form';
import { NOT_A_DECIMAL, useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiDecimalField, UiMultiSelect, UiSelectField, UiTextArea, UiTextField, type ChoiceOption,
} from '@/shared/ui';
import type { FilterDefinitions } from '../filters';
import { readDate } from './cellText';
import { emptyValue, isInvalidInput, type ColumnOf, type GridColumn, type GridValue } from './columns';
import type { EditableTable } from './editableTable';

/**
 * W06.3: sets one field for all selected rows, or adds and removes entries of a field with several choices (tags). It is
 * one step that Ctrl+Z takes back; the changes are saved like those made in the cells. A value the rules of the cells
 * refuse is refused here, at its field, and set nowhere.
 */
const props = defineProps<{ grid: EditableTable<Row, F, S> }>();
const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const id = useId();
const valueId = `${id}-value`;
const YES = 'true';
const NO = 'false';
type Mode = 'add' | 'remove' | 'replace';

const field = ref('');
const text = ref('');
const chosen = ref<readonly string[]>([]);
const mode = ref<Mode>('add');
/** Why the entered value was refused. */
const refused = shallowRef<readonly StoredFieldMessage[]>([]);
const errors = computed(() => messages.fieldMessages(refused.value));

const settable = computed(() => props.grid.allColumns
  .filter(({ unique, readonly }) => unique !== true && readonly !== true));
const fields = computed(() => settable.value.map(({ key, label }) => ({ value: key, label: t(label) })));
const column = computed(() => settable.value.find(({ key }) => key === field.value));
const count = computed(() => props.grid.selection.ids.value.size);
const modes = computed(() => [{ value: 'add', label: t('web.grid.set.add') },
  { value: 'remove', label: t('web.grid.set.remove') }, { value: 'replace', label: t('web.grid.set.replace') }]);

/** What the selected rows have now, also what is offered no longer: exactly that can be removed. */
function carried(target: ColumnOf<Row, 'choices'>): readonly ChoiceOption[] {
  const found = new Map<string, ChoiceOption>();
  props.grid.rows.value.filter((row) => props.grid.selection.ids.value.has(props.grid.keyOf(row))).forEach((shown) => {
    const { row, valueOf } = props.grid.edits.stateOf(shown);
    const now = valueOf(target.key);
    if (Array.isArray(now) && (now as readonly string[]).some((value) => !found.has(value))) {
      target.options(row, valueOf).filter(({ value }) => (now as readonly string[]).includes(value))
        .forEach((option) => found.set(option.value, option));
    }
  });
  return [...found.values()];
}

const options = computed<readonly ChoiceOption[]>(() => {
  const now = column.value;
  if (now?.type === 'choices' && mode.value === 'remove') {
    return carried(now);
  }
  if (now?.type === 'boolean') {
    return [{ value: YES, label: t('web.list.yes') }, { value: NO, label: t('web.list.no') }];
  }
  return now?.type === 'choice' || now?.type === 'choices'
    ? (now as ColumnOf<Row, 'choice'>).options() : [];
});
/** What is chosen of what the action offers. */
const usable = computed(() => chosen.value.filter((entry) => options.value.some((option) => option.value === entry)));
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
      return usable.value.length === 0 && mode.value !== 'replace' ? undefined : usable.value;
    case 'decimal':
      return text.value === NOT_A_DECIMAL ? { invalid: text.value } : text.value;
    case 'date': // typed as into a cell: a date picker does not tell one filled in halfway from an empty one
      return readDate(props.grid.language.value.locale, text.value);
    default: // white space around a text is dropped, as in a cell
      return text.value.trim() === '' ? emptyValue(now as GridColumn<Row, S>) : text.value.trim();
  }
});
const possible = computed(() => count.value > 0 && value.value !== undefined && !props.grid.locked.value);
const root = ref<HTMLElement | null>(null);
// an answer without the selected rows
returnFocusWhenDisabled(() => root.value?.querySelector('[type="submit"]'), () => !possible.value);

watch(field, () => {
  text.value = '';
  chosen.value = [];
  mode.value = 'add';
});
watch([field, text, chosen, mode], () => {
  refused.value = [];
});

function combined(now: GridValue): GridValue {
  const before = Array.isArray(now) ? now as readonly string[] : [];
  if (isInvalidInput(now) && mode.value !== 'replace') {
    return now;
  }
  switch (mode.value) {
    case 'add':
      return [...new Set([...before, ...usable.value])];
    case 'remove':
      return before.filter((entry) => !usable.value.includes(entry));
    case 'replace':
      return usable.value;
  }
}

async function apply(): Promise<void> {
  const [target, set] = [column.value, value.value];
  if (target !== undefined && set !== undefined && possible.value) {
    refused.value = props.grid.setForSelection(target,
      ({ valueOf }) => (target.type === 'choices' ? combined(valueOf(target.key)) : set));
    if (refused.value.length > 0) {
      props.grid.say(undefined);
      await nextTick();
      document.getElementById(valueId)?.focus();
    }
  }
}
</script>

<template>
  <form ref="root" class="set-field" :aria-label="t('web.grid.set.title')" tabindex="-1" data-focus-home @submit.prevent="apply">
    <span class="set-field__count">{{ t('web.grid.set.selected', [format.number(count)]) }}</span>
    <UiSelectField :id="`${id}-field`" v-model="field" class="set-field__field" :label="t('web.grid.set.field')"
      :options="fields" :placeholder="t('web.grid.set.chooseField')" />
    <template v-if="column !== undefined">
      <UiSelectField v-if="column.type === 'choices'" :id="`${id}-mode`" class="set-field__mode" :model-value="mode"
        :label="t('web.grid.set.mode')" :options="modes" @update:model-value="mode = $event as Mode" />
      <UiMultiSelect v-if="column.type === 'choices'" :id="valueId" v-model="chosen" class="set-field__choices"
        :label="t(column.label)" :options="options" :summary="t('web.list.chosen', [format.number(usable.length)])"
        :errors="errors" />
      <UiSelectField v-else-if="column.type === 'choice' || column.type === 'boolean'" :id="valueId"
        v-model="text" class="set-field__field" :label="t('web.grid.set.value')" :options="options"
        :placeholder="emptyLabel ?? t('web.grid.set.chooseValue')" :errors="errors" />
      <UiDecimalField v-else-if="column.type === 'decimal'" :id="valueId" v-model="text"
        :label="t('web.grid.set.value')" :fraction-digits="column.fractionDigits" :errors="errors" />
      <UiTextArea v-else-if="column.type === 'text' && column.multiline" :id="valueId" v-model="text" :label="t('web.grid.set.value')"
        :rows="1" :errors="errors" />
      <UiTextField v-else :id="valueId" v-model="text" :label="t('web.grid.set.value')" :errors="errors" />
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
