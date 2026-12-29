<script setup lang="ts" generic="Row">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { CellEditorProps } from './cellEditor';
import { inputText } from './cellText';
import ChoiceEditor from './ChoiceEditor.vue';
import ChoicesEditor from './ChoicesEditor.vue';
import { isInvalidInput, type GridColumn, type GridValue } from './columns';
import { SELECT_COLUMN, type EditableTable, type EditMove } from './editableTable';
import TextEditor from './TextEditor.vue';

/**
 * One row of an editable table. It is drawn again only when something of it changes: its state, the active or edited
 * cell in it, its selection, the columns; so a key press costs one or two rows, however many the table has.
 */
const props = defineProps<{
  grid: EditableTable<Row>;
  row: Row;
  columns: readonly GridColumn<Row>[];
  /** The column of the active cell, if it is in this row. */
  active?: number | undefined;
  /** The column being edited, if it is in this row. */
  editing?: string | undefined;
  typed?: string | undefined;
  /** Where the row stands, while a cell of it is edited: what the editor unfolds follows it. */
  place?: number | undefined;
  selected: boolean;
  locked: boolean;
  /** The element that describes the active cell (its messages). */
  describedBy: string;
}>();
const { t } = useText();
/** The first column names the row for screen readers. */
const NAMING_ROLE = 'rowheader';
const CELL_ROLE = 'gridcell';
const format = useFormat();
const state = computed(() => props.grid.edits.stateOf(props.row));
const name = computed(() => props.grid.nameOf(props.row));

/** A refused value is shown as it was entered: rounded, it would look right. */
function shown(column: GridColumn<Row>, value: GridValue, invalid: boolean): string {
  return column.type === 'decimal' && typeof value === 'string' && value !== '' && !invalid
    ? format.number(value as `${number}`, column.fractionDigits)
    : inputText(column, value, props.grid.language.value, state.value.row);
}

const cells = computed(() => props.columns.map((column, index) => {
  const value = state.value.valueOf(column.key);
  const { changes, errors, blocks, conflicts, lost } = state.value;
  const invalid = errors.has(column.key);
  const text = shown(column, value, invalid);
  return {
    column, key: column.key, text, invalid, detail: index === 0 ? column.detail?.(state.value.row) : undefined,
    // no character is wider than 1rem; cutting off every text would make painting a large table slow
    long: text.length > column.width - 1,
    classes: ['grid__cell', {
      'grid__cell--end': column.type === 'decimal' && !isInvalidInput(value),
      'grid__cell--off': value === false,
      'grid__cell--changed': changes.has(column.key),
      'grid__cell--error': invalid,
      'grid__cell--conflict': conflicts.has(column.key) || lost.has(column.key),
      'grid__cell--blocked': blocks.has(column.key) && column.readonly !== true,
      'grid__cell--readonly': column.readonly === true && index > 0,
    }],
    readonly: blocks.has(column.key) || state.value.gone || props.locked,
  };
}));

const EDITORS = { text: TextEditor, decimal: TextEditor, date: TextEditor, boolean: TextEditor, choice: ChoiceEditor, choices: ChoicesEditor };

function editorProps(column: GridColumn<Row>): CellEditorProps<Row> {
  return { id: `${props.describedBy}-editor`, label: t('web.grid.cell', [t(column.label), name.value]), column,
    state: state.value, language: props.grid.language.value, typed: props.typed, place: props.place };
}

function commit(value: GridValue, move: EditMove): void {
  props.grid.commit(value, move);
}
</script>

<template>
  <tr role="row" :aria-selected="selected ? 'true' : 'false'"
    :class="{ 'grid__row--selected': selected, 'grid__row--gone': state.gone }">
    <td role="gridcell" class="grid__cell grid__cell--select">
      <input data-cell-control type="checkbox" :checked="selected" :tabindex="active === SELECT_COLUMN ? 0 : -1"
        :aria-label="t('web.grid.selectRow', [name])">
    </td>
    <component :is="index === 0 ? 'th' : 'td'" v-for="(cell, index) in cells" :key="cell.key"
      :role="index === 0 ? NAMING_ROLE : CELL_ROLE" :scope="index === 0 ? 'row' : undefined"
      :class="[cell.classes, { 'grid__cell--editing': editing === cell.key }]"
      :tabindex="active === index + 1 ? 0 : -1"
      :aria-invalid="cell.invalid ? 'true' : undefined"
      :aria-readonly="cell.readonly || undefined"
      :aria-describedby="active === index + 1 ? describedBy : undefined">
      <component :is="EDITORS[cell.column.type]" v-if="editing === cell.key" v-bind="editorProps(cell.column)"
        @commit="commit" @cancel="grid.cancelEditing()" />
      <span v-else class="grid__text" :class="{ 'grid__text--long': cell.long }"
        :title="cell.long ? cell.text : undefined">{{ cell.text }}</span>
      <small v-if="cell.detail !== undefined" class="grid__detail" :title="cell.detail">{{ ' ' }}{{ cell.detail }}</small>
    </component>
  </tr>
</template>
