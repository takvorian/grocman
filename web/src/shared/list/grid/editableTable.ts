import { computed, nextTick, ref, shallowRef, watch, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { isFocusLost } from '@/shared/composables/focusReturn';
import type { StoredFieldMessage, StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { FilterDefinitions } from '../filters';
import type { ListView } from '../useListView';
import { HEADER_ROW, SELECT_COLUMN, useActiveCell, type CellPosition } from './activeCell';
import { clipboardCells, clipboardText, copiedText, inputText, nameKeys, parseCell, type CellLanguage } from './cellText';
import { emptyValue, sameValue, type ColumnOf, type GridColumn, type GridValue } from './columns';
import type { CellChange, CellRef, GridEdits, RowState } from './edits';
import { useRowSelection, type RowSelection } from './rowSelection';

export { HEADER_ROW, SELECT_COLUMN, type CellPosition } from './activeCell';

/**
 * The cell being edited; `typed`: the character that started it, which replaces the value; `seen`: the state and `shown`
 * the value the cell showed before the editor covered it, whatever is read of the row meanwhile.
 */
export interface CellEditing<Row = unknown> extends CellRef {
  seen: Row;
  shown: GridValue;
  typed?: string | undefined;
}

export type EditMove = 'next' | 'previous' | 'down' | 'up' | 'stay' | 'none';

export interface EditableTableOptions<Row, F extends FilterDefinitions, S extends string> {
  list: ListView<Row, F, S>;
  columns: readonly GridColumn<Row, S>[];
  edits: GridEdits<Row>;
  rowKey: (row: Row) => number;
  /** Names a row for messages and screen readers. */
  rowName(state: RowState<Row>): string;
  /** A save runs: nothing can be changed. */
  locked: () => boolean;
  /** What is said of a row with changes that is there no longer; default: someone else has deleted it. */
  goneTexts?: GoneTexts;
}

export interface GoneTexts {
  /** At its cells. */
  readonly cell: TextKey;
  /** Among the problems; `{0}` is the name of the row. */
  readonly problem: TextKey;
}

export interface EditableTable<Row, F extends FilterDefinitions = FilterDefinitions, S extends string = string> {
  readonly list: ListView<Row, F, S>;
  readonly allColumns: readonly GridColumn<Row, S>[];
  readonly edits: GridEdits<Row>;
  readonly selection: RowSelection;
  /** The rows on the page: those of the list, or those with open changes only. */
  readonly rows: ComputedRef<readonly Row[]>;
  readonly columns: ComputedRef<readonly GridColumn<Row, S>[]>;
  readonly locked: ComputedRef<boolean>;
  readonly goneTexts: GoneTexts;
  readonly language: ComputedRef<CellLanguage>;
  /** The rows can be shown: the list has answered, or only those with open changes are. */
  readonly ready: ComputedRef<boolean>;
  /** The one cell the Tab key reaches (roving `tabindex`). */
  readonly active: Readonly<Ref<CellPosition>>;
  /** The cell that takes the keys: the one the user chose, wherever it stands now, until it leaves the page. */
  readonly chosen: Readonly<Ref<CellPosition | undefined>>;
  readonly editing: Readonly<ShallowRef<CellEditing<Row> | undefined>>;
  /** What the last action did beyond the cells one sees change (a paste, an undo). */
  readonly note: Readonly<ShallowRef<StoredText | undefined>>;
  /** Only the rows with open changes are shown, wherever the list would have them. */
  readonly changedOnly: ComputedRef<boolean>;
  readonly element: Ref<HTMLTableElement | null>;
  keyOf(row: Row): number;
  nameOf(row: Row): string;
  showChangedOnly(only: boolean): void;
  /** Moves the focus to a cell; a place outside the table is the nearest one inside. */
  activate(position: CellPosition): Promise<void>;
  /** Marks the cell as the one Tab reaches, when the focus came to it by itself. */
  focused(position: CellPosition): void;
  /** The rows were arranged anew and the focus went with them: back to the open editor, else to the chosen cell. */
  refocus(): void;
  /** Brings a cell to the page, whatever filter, page or column choice hides it, and moves the focus to it. */
  goTo(cell: CellRef): Promise<void>;
  /** The nearest cell before or after that can be edited, across the ends of the rows. */
  editableBeside(position: CellPosition, step: 1 | -1): CellPosition | undefined;
  startEditing(typed?: string): void;
  commit(value: GridValue, move: EditMove): void;
  cancelEditing(): void;
  /** Keeps the input of an open editor and gives the focus to its cell, before something else takes it (a question). */
  endEditing(): Promise<void>;
  toggleBoolean(): void;
  clearCell(): void;
  undo(): Promise<void>;
  paste(text: string): void;
  copyText(): string | undefined;
  /**
   * W06.3: sets a field of the selected rows; `valueFor` makes the value of each (tags are added to its own). A value
   * the rules refuse in every row is not set: returns their messages.
   */
  setForSelection(column: GridColumn<Row, S>, valueFor: (state: RowState<Row>) => GridValue): readonly StoredFieldMessage[];
  say(note: StoredText | undefined): void;
}

/** W06.1–W06.4: the state of an editable table, for `<EditableTable :grid>` and the parts around it. */
export function useEditableTable<Row, F extends FilterDefinitions, S extends string>(
  options: EditableTableOptions<Row, F, S>): EditableTable<Row, F, S> {
  const { list, edits, rowKey } = options;
  const { t, locale } = useText();
  const element = ref<HTMLTableElement | null>(null);
  const language = computed(() => ({ locale: locale.value, yes: t('web.list.yes'), no: t('web.list.no') }));
  const note = shallowRef<StoredText>();

  /** The rows of the "changed only" view: fixed when it opens, so that no row vanishes while it is corrected. */
  const fixedRows = shallowRef<readonly Row[]>();
  const rows = computed(() => fixedRows.value ?? list.rows.value);
  /** Columns shown because a message or an undone change is in them; not remembered. */
  const revealed = ref<ReadonlySet<string>>(new Set());
  const columns = computed(() => options.columns.filter(({ key }) => list.isVisible(key) || revealed.value.has(key)));
  watch(() => list.visibleColumns.value.map(({ key }) => key).join(), () => {
    revealed.value = new Set();
  });

  const selection = useRowSelection(() => rows.value.map(rowKey));
  const ready = computed(() => list.status.value === 'ready' || fixedRows.value !== undefined);
  const rowKeys = computed(() => (ready.value ? rows.value.map(rowKey) : []));
  const columnKeys = computed(() => columns.value.map(({ key }) => key));
  const { chosen, tabStop, choose } = useActiveCell(() => rowKeys.value, () => columnKeys.value);
  const editing = shallowRef<CellEditing<Row>>();

  function focused(position: CellPosition): void {
    if (position.row !== chosen.value?.row || position.column !== chosen.value.column) {
      choose(position);
    }
  }

  /** Gives the focus to the chosen cell, without scrolling; without one, to the table as a whole if it is lost. */
  function focusChosen(): HTMLTableCellElement | undefined {
    if (chosen.value === undefined) {
      focusTable();
      return undefined;
    }
    const { row, column } = chosen.value;
    const line = row === HEADER_ROW ? element.value?.tHead?.rows[0] : element.value?.tBodies[0]?.rows[row];
    const cell = line?.cells[column];
    (cell?.querySelector<HTMLElement>('[data-cell-control]') ?? cell)?.focus({ preventScroll: true });
    return cell;
  }

  async function activate(position: CellPosition): Promise<void> {
    choose(position);
    await nextTick();
    const cell = focusChosen();
    // the browser's own scrolling to the focus may leave a cell behind the columns that stay in place
    if (typeof cell?.scrollIntoView === 'function') { // jsdom has none
      cell.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    }
  }

  function refocus(): void {
    const editor = element.value?.querySelector<HTMLElement>('.grid__cell--editing :is(input, textarea, [tabindex="0"])');
    if (editor) {
      editor.focus({ preventScroll: true });
    } else {
      focusChosen();
    }
  }

  function columnAt({ column }: CellPosition): GridColumn<Row, S> | undefined {
    return column === SELECT_COLUMN ? undefined : columns.value[column - 1];
  }

  /** The cell, by default the chosen one, if it can be edited now. */
  function editable(position: CellPosition | undefined = chosen.value):
    { row: Row; column: GridColumn<Row, S>; state: RowState<Row> } | undefined {
    const row = position === undefined ? undefined : rows.value[position.row];
    const column = position === undefined ? undefined : columnAt(position);
    if (row === undefined || column === undefined || options.locked()) {
      return undefined;
    }
    const state = edits.stateOf(row);
    return state.gone || state.blocks.has(column.key) ? undefined : { row, column, state };
  }

  function editableBeside(from: CellPosition, step: 1 | -1): CellPosition | undefined {
    let { row, column } = from;
    while (row > HEADER_ROW && row < rows.value.length) {
      column += step;
      if (column < 1 || column > columns.value.length) {
        row += step;
        column = step === 1 ? 0 : columns.value.length + 1;
      } else if (editable({ row, column }) !== undefined) {
        return { row, column };
      }
    }
    return undefined;
  }

  function change(changes: readonly CellChange<Row>[]): number {
    note.value = undefined;
    return edits.set(changes).blocked;
  }

  function move(from: CellPosition, to: EditMove): void {
    const target: Record<EditMove, CellPosition | undefined> = {
      next: editableBeside(from, 1), previous: editableBeside(from, -1), down: { ...from, row: from.row + 1 },
      up: { ...from, row: Math.max(0, from.row - 1) }, stay: from, none: undefined,
    };
    if (to === 'none') {
      void keepFocus();
    } else {
      void activate(target[to] ?? from);
    }
  }

  /** The editor is gone and took the focus with it: the table gets it, no cell, which would take the keys still typed. */
  async function keepFocus(): Promise<void> {
    await nextTick();
    focusTable();
  }

  function focusTable(): void {
    if (isFocusLost()) {
      element.value?.closest<HTMLElement>('[data-focus-home]')?.focus({ preventScroll: true });
    }
  }

  /** The row went while its editor was open: what was typed there was never confirmed, so it is said, not entered. */
  function sayNotEntered({ seen, column: key }: CellEditing<Row>, value: GridValue): void {
    const column = options.columns.find((candidate) => candidate.key === key);
    if (column !== undefined) {
      const state = edits.stateOf(seen);
      note.value = { key: textKey('web.grid.notEntered'), args: [options.rowName(state), { key: column.label },
        inputText(column, value, language.value, state.row) || { key: textKey('web.grid.empty') }] };
    }
  }

  function showChangedOnly(only: boolean): void {
    fixedRows.value = only ? edits.changed.value.map(({ row }) => row) : undefined;
  }

  async function goTo({ row, column }: CellRef): Promise<void> {
    if (!rows.value.some((shown) => rowKey(shown) === row)) {
      const target = edits.rowOf(row);
      if (target === undefined) {
        return;
      }
      const changed = edits.changed.value.map((state) => state.row);
      fixedRows.value = changed.some((shown) => rowKey(shown) === row) ? changed : [target, ...changed];
    }
    if (!columns.value.some(({ key }) => key === column)) {
      revealed.value = new Set([...revealed.value, column]);
    }
    await activate({ row: rows.value.findIndex((shown) => rowKey(shown) === row),
      column: columns.value.findIndex(({ key }) => key === column) + 1 });
  }

  function paste(text: string): void {
    const start = chosen.value;
    if (start === undefined || start.row === HEADER_ROW || start.column === SELECT_COLUMN || options.locked()) {
      return;
    }
    const keyOf = nameKeys();
    let outside = 0;
    let gone = 0;
    const targets: { row: Row; column: GridColumn<Row, S>; text: string }[] = [];
    clipboardCells(text).forEach((cells, down) => cells.forEach((cell, right) => {
      const row = rows.value[start.row + down];
      const column = columnAt({ row: 0, column: start.column + right });
      if (row === undefined || column === undefined) {
        outside += 1;
        return;
      }
      if (edits.stateOf(row).gone) {
        gone += 1;
        return;
      }
      targets.push({ row, column, text: cell });
    }));
    note.value = undefined;
    const { blocked } = edits.setTogether(() => targets.map(({ row, column, text: cell }) => {
      const state = edits.stateOf(row);
      return { row, column: column.key,
        value: parseCell(column, cell, language.value, keyOf, state.row, state.valueOf) };
    }));
    note.value = { key: textKey('web.grid.pasted'),
      args: [{ number: targets.length - blocked }, { number: outside }, { number: blocked + gone }] };
  }

  function setForSelection(column: GridColumn<Row, S>, valueFor: (state: RowState<Row>) => GridValue):
    readonly StoredFieldMessage[] {
    const selected = rows.value.filter((row) => selection.ids.value.has(rowKey(row))).map((row) => edits.stateOf(row));
    const refused = selected.map((state) => edits.check(state.row, column.key, valueFor(state)));
    if (refused.length > 0 && refused.every((messages) => messages.length > 0)) {
      return refused[0] ?? [];
    }
    const possible = selected.filter((state) => !state.gone && offers(column, state, valueFor(state)));
    const blocked = selected.length - possible.length
      + change(possible.map((state) => ({ row: state.row, column: column.key, value: valueFor(state) })));
    const emptied = possible.reduce((sum, before) => sum + emptiedBeside(column.key, before), 0);
    const args = [{ key: column.label }, { number: selected.length - blocked }, { number: blocked }];
    note.value = emptied === 0 ? { key: textKey('web.grid.setDone'), args }
      : { key: textKey('web.grid.setDoneEmptied'), args: [...args, { number: emptied }] };
    return [];
  }

  /** The other cells of a row that a change has emptied, whether their columns are shown or not. */
  function emptiedBeside(changedKey: string, before: RowState<Row>): number {
    const after = edits.stateOf(before.row);
    return options.columns.filter((column) => {
      const empty = emptyValue(column);
      return column.key !== changedKey && empty !== undefined && sameValue(after.valueOf(column.key), empty)
        && !sameValue(before.valueOf(column.key), empty);
    }).length;
  }

  /** A choice this row is not offered (itself as its parent) is not set. */
  function offers(column: GridColumn<Row, S>, state: RowState<Row>, value: GridValue): boolean {
    return column.type !== 'choice' || value === '' || (column as ColumnOf<Row, 'choice'>)
      .options(state.row, state.valueOf).some((option) => option.value === value);
  }

  return {
    list, edits, selection, rows, columns, ready, language, active: tabStop, chosen, editing, note, element,
    allColumns: options.columns,
    goneTexts: options.goneTexts ?? { cell: textKey('web.grid.gone'), problem: textKey('web.grid.problem.gone') },
    locked: computed(options.locked),
    changedOnly: computed(() => fixedRows.value !== undefined),
    keyOf: rowKey,
    nameOf: (row) => options.rowName(edits.stateOf(row)),
    showChangedOnly,
    activate,
    focused,
    refocus,
    goTo,
    editableBeside,
    startEditing(typed) {
      const cell = editable();
      if (cell !== undefined) {
        editing.value = { row: rowKey(cell.row), column: cell.column.key,
          seen: cell.state.row, shown: cell.state.valueOf(cell.column.key), typed };
      }
    },
    commit(value, to) {
      const cell = editing.value;
      if (cell === undefined) {
        return;
      }
      editing.value = undefined;
      const isEntered = !sameValue(value, cell.shown); // left as it was: nothing, also if the row has another value now
      const row = rows.value[rowKeys.value.indexOf(cell.row)];
      if (row !== undefined && isEntered) {
        change([{ row, column: cell.column, value, seen: cell.seen }]);
      } else if (isEntered) {
        sayNotEntered(cell, value);
      }
      move(tabStop.value, row === undefined ? 'none' : to);
    },
    cancelEditing() {
      editing.value = undefined;
      void activate(tabStop.value);
    },
    async endEditing() {
      if (editing.value !== undefined && document.activeElement instanceof HTMLElement) {
        document.activeElement.blur();
        await activate(tabStop.value);
      }
    },
    toggleBoolean() {
      const cell = editable();
      if (cell !== undefined) {
        change([{ row: cell.row, column: cell.column.key, value: cell.state.valueOf(cell.column.key) !== true }]);
      }
    },
    clearCell() {
      const cell = editable();
      const empty = cell === undefined ? undefined : emptyValue(cell.column);
      if (cell !== undefined && empty !== undefined) {
        change([{ row: cell.row, column: cell.column.key, value: empty }]);
      }
    },
    async undo() {
      if (options.locked()) {
        return;
      }
      const cells = edits.undo();
      const first = cells[0];
      if (first !== undefined) {
        note.value = { key: textKey('web.grid.undone'), args: [{ number: cells.length }] };
        await goTo(first);
      }
    },
    paste,
    copyText() {
      const place = chosen.value;
      const row = place === undefined ? undefined : rows.value[place.row];
      const column = place === undefined ? undefined : columnAt(place);
      if (row === undefined || column === undefined) {
        return undefined;
      }
      const state = edits.stateOf(row);
      return clipboardText(copiedText(column, state.valueOf(column.key), language.value, state.row));
    },
    setForSelection,
    say: (message) => {
      note.value = message;
    },
  };
}
