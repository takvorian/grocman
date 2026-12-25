import { computed, shallowReactive, shallowRef, type ComputedRef } from 'vue';
import type { FormRules, StoredFieldMessage } from '@/shared/form';
import { NOT_A_DECIMAL } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import {
  emptyValue, isInvalidInput, sameValue, type CellBlock, type GridColumn, type GridValue, type ReadCell,
} from './columns';

/** One cell of the table, whether it is on the page or not. */
export interface CellRef {
  row: number;
  column: string;
}

export interface CellChange<Row> {
  row: Row;
  column: string;
  value: GridValue;
}

/** What the table knows of one row: the state it was loaded in and what the user makes of it. */
export interface RowState<Row> {
  /** The state the changes are based on: its version is sent. */
  readonly row: Row;
  /** The value of a cell as it is shown and would be saved. */
  readonly valueOf: ReadCell;
  /** The cells that differ from `row`, in the order of the columns; those a change empties are among them (D35). */
  readonly changes: ReadonlyMap<string, GridValue>;
  readonly blocks: ReadonlyMap<string, CellBlock>;
  /** The messages at the cells: those of the rules, which prevent saving, and those of the server's last answer. */
  readonly errors: ReadonlyMap<string, readonly StoredFieldMessage[]>;
  /** The rules refuse a cell. */
  readonly invalid: boolean;
  /** Changed cells someone else has changed as well: their new value is that of `row`. */
  readonly conflicts: ReadonlySet<string>;
  /** The row was deleted by someone else: its changes cannot be saved any more. */
  readonly gone: boolean;
}

export interface GridEditsOptions<Row> {
  columns: readonly GridColumn<Row>[];
  rowKey: (row: Row) => number;
  /** Raised by the server with every change of the row. */
  versionOf: (row: Row) => number;
  /** The rules of the cells by column key, as those of a form; read reactively (choices that become unavailable). */
  rules(row: Row): FormRules;
  /** What the rules compare: the values of the row as its form has them. */
  valuesOf(read: ReadCell): unknown;
}

/** The input of one row; replaced as a whole, so that only this row is computed and drawn again. */
interface RowInput<Row> {
  row: Row;
  values: ReadonlyMap<string, GridValue>;
  answers: ReadonlyMap<string, readonly StoredFieldMessage[]>;
  conflicts: ReadonlySet<string>;
  gone: boolean;
}

/** One undoable step: what the cells held before, `undefined` = no input. */
type Step = readonly { row: number; column: string; before: GridValue | undefined }[];

export interface GridEdits<Row> {
  /** The state of a row of the list; reactive to this row only. */
  stateOf(row: Row): RowState<Row>;
  /** The newest state known of a row that was changed, also of one whose changes were undone or saved. */
  rowOf(id: number): Row | undefined;
  /** The rows with open changes, in the order they were first changed. */
  readonly changed: ComputedRef<readonly RowState<Row>[]>;
  readonly changeCount: ComputedRef<number>;
  readonly canUndo: ComputedRef<boolean>;
  /**
   * Changes cells in one undoable step. A cell another one of its row blocks (judged with all changes made) keeps its
   * value: returns how many those were.
   */
  set(changes: readonly CellChange<Row>[]): { blocked: number };
  /** Takes back the last step; the cells it changed. */
  undo(): readonly CellRef[];
  /** W06.4: back to the loaded state, nothing can be undone. */
  discard(): void;
  /** Drops the changes of one row (one that was deleted meanwhile). */
  drop(row: number): void;
  /** The rows were saved: these are their states now. */
  accept(rows: readonly Row[]): void;
  /**
   * Someone else changed the rows: the input stays on top of their newest state; a cell both have changed is marked as
   * a conflict. Returns the cells without input that have a new value.
   */
  rebase(rows: readonly Row[]): readonly CellRef[];
  markGone(rows: readonly number[]): void;
  /** Shows the messages of the server at their cells, in place of those of its last answer. */
  answered(messages: readonly (CellRef & { message: StoredFieldMessage })[]): void;
}

const NO_INPUT = { values: new Map<string, GridValue>(), answers: new Map<string, readonly StoredFieldMessage[]>(),
  conflicts: new Set<string>(), gone: false };

/** What is wrong with a text that is no value of its column; a decimal is explained by its own rules. */
function unreadable<Row>(column: GridColumn<Row>, text: string): StoredFieldMessage | undefined {
  if (column.type === 'boolean') {
    return { code: 'NOT_A_BOOLEAN', key: textKey('web.grid.notYesOrNo'), args: [text] };
  }
  return column.type === 'choice' || column.type === 'choices'
    ? { code: 'UNKNOWN_CHOICE', key: textKey('web.grid.unknownChoice'), args: [text] } : undefined;
}

/**
 * W06.2, W06.4: the open changes of an editable table, apart from its rows: they survive paging, sorting and filtering.
 * A cell counts as changed while its value differs from the loaded one, however it got there. A value another cell
 * makes impossible is emptied while it is blocked, and comes back with the change undone or made again the other way.
 */
export function useGridEdits<Row>(options: GridEditsOptions<Row>): GridEdits<Row> {
  const { columns, rowKey, versionOf } = options;
  const columnOf = new Map(columns.map((column) => [column.key, column]));
  const inputs = shallowReactive(new Map<number, RowInput<Row>>());
  /** The states answered since the list was loaded, until it is loaded again. */
  const newest = shallowReactive(new Map<number, Row>());
  const states = new Map<number, ComputedRef<RowState<Row> | undefined>>();
  const steps = shallowRef<readonly Step[]>([]);

  function blocksOf(read: ReadCell): Map<string, CellBlock> {
    return new Map(columns.flatMap(({ key, blocked }) => {
      const block = blocked?.(read);
      return block === undefined ? [] : [[key, block] as const];
    }));
  }

  function errorsOf(row: Row, valueOf: ReadCell, raw: ReadCell, blocks: ReadonlyMap<string, CellBlock>):
    Map<string, readonly StoredFieldMessage[]> {
    const rules = options.rules(row);
    const context = { values: options.valuesOf(raw) };
    return new Map(columns.filter(({ key }) => !blocks.has(key)).flatMap((column) => {
      const value = valueOf(column.key);
      const text = isInvalidInput(value) ? value.invalid : undefined;
      const checked = text === undefined ? value : NOT_A_DECIMAL;
      const message = (text === undefined ? undefined : unreadable(column, text))
        ?? rules[column.key]?.map((rule) => rule(checked, context)).find((found) => found !== undefined);
      return message === undefined ? [] : [[column.key, [message]] as const];
    }));
  }

  function untouched(row: Row): RowState<Row> {
    const valueOf: ReadCell = (key) => columnOf.get(key)?.read(row) ?? '';
    return { row, valueOf, changes: NO_INPUT.values, blocks: blocksOf(valueOf), errors: NO_INPUT.answers, invalid: false,
      conflicts: NO_INPUT.conflicts, gone: false };
  }

  function judge(input: RowInput<Row>): RowState<Row> {
    const loaded = untouched(input.row);
    const raw: ReadCell = (key) => input.values.get(key) ?? loaded.valueOf(key);
    const blocks = blocksOf(raw);
    const values = new Map(columns.map((column) => {
      const block = blocks.get(column.key);
      if (block === undefined) {
        return [column.key, raw(column.key)] as const;
      }
      const cleared = block.clears && !loaded.blocks.has(column.key) ? emptyValue(column) : undefined;
      return [column.key, cleared ?? loaded.valueOf(column.key)] as const;
    }));
    const valueOf: ReadCell = (key) => values.get(key) ?? '';
    const changes = new Map([...values].filter(([key, value]) => !sameValue(value, loaded.valueOf(key))));
    if (changes.size === 0) {
      return loaded;
    }
    const wrong = errorsOf(input.row, valueOf, raw, blocks);
    const errors = new Map([...input.answers, ...wrong]);
    return { row: input.row, valueOf, changes, blocks, errors, invalid: wrong.size > 0, gone: input.gone,
      conflicts: new Set([...input.conflicts].filter((key) => changes.has(key))) };
  }

  /** `undefined` without input. */
  function stateWithInput(id: number): RowState<Row> | undefined {
    const known = states.get(id);
    if (known !== undefined) {
      return known.value;
    }
    const state = computed(() => {
      const input = inputs.get(id);
      return input === undefined ? undefined : judge(input);
    });
    states.set(id, state);
    return state.value;
  }

  function current(row: Row): Row {
    const known = newest.get(rowKey(row));
    return known !== undefined && versionOf(known) > versionOf(row) ? known : row;
  }

  function stateOf(row: Row): RowState<Row> {
    const state = stateWithInput(rowKey(row));
    return state !== undefined && state.changes.size > 0 ? state : untouched(current(row));
  }

  const changed = computed(() => [...inputs.keys()].map(stateWithInput)
    .filter((state) => state !== undefined && state.changes.size > 0) as RowState<Row>[]);

  /** The input of a row; one without open changes starts again from the newest state, if there is a newer one. */
  function inputOf(row: Row): RowInput<Row> {
    const input = inputs.get(rowKey(row));
    const isOpen = (stateWithInput(rowKey(row))?.changes.size ?? 0) > 0;
    const latest = current(row);
    return input !== undefined && (isOpen || versionOf(input.row) >= versionOf(latest)) ? input
      : { ...NO_INPUT, row: latest };
  }

  function without<V>(entries: ReadonlyMap<string, V>, keys: ReadonlySet<string>): ReadonlyMap<string, V> {
    return new Map([...entries].filter(([key]) => !keys.has(key)));
  }

  function write(input: RowInput<Row>, values: ReadonlyMap<string, GridValue | undefined>): RowInput<Row> {
    const next = new Map(input.values);
    values.forEach((value, key) => {
      if (value === undefined) {
        next.delete(key);
      } else {
        next.set(key, value);
      }
    });
    const written = new Set(values.keys());
    return { ...input, values: next, answers: without(input.answers, written),
      conflicts: new Set([...input.conflicts].filter((key) => !written.has(key))) };
  }

  function set(changes: readonly CellChange<Row>[]): { blocked: number } {
    const byRow = new Map<number, { row: Row; values: Map<string, GridValue> }>();
    for (const { row, column, value } of changes) {
      const entry = byRow.get(rowKey(row)) ?? { row, values: new Map<string, GridValue>() };
      entry.values.set(column, value);
      byRow.set(rowKey(row), entry);
    }
    const step: { row: number; column: string; before: GridValue | undefined }[] = [];
    let blocked = 0;
    byRow.forEach(({ row, values }, id) => {
      const input = inputOf(row);
      const { blocks } = judge(write(input, values));
      const possible = [...values].filter(([key]) => !blocks.has(key));
      blocked += values.size - possible.length;
      const now: ReadCell = (key) => input.values.get(key) ?? columnOf.get(key)?.read(input.row) ?? '';
      const written = new Map(possible.filter(([key, value]) => !sameValue(value, now(key))));
      if (written.size > 0) {
        written.forEach((_value, column) => step.push({ row: id, column, before: input.values.get(column) }));
        inputs.set(id, write(input, written));
      }
    });
    if (step.length > 0) {
      steps.value = [...steps.value, step];
    }
    return { blocked };
  }

  function undo(): readonly CellRef[] {
    const step = steps.value.at(-1) ?? [];
    steps.value = steps.value.slice(0, -1);
    const byRow = new Map<number, Map<string, GridValue | undefined>>();
    step.forEach(({ row, column, before }) => {
      byRow.set(row, (byRow.get(row) ?? new Map<string, GridValue | undefined>()).set(column, before));
    });
    byRow.forEach((values, id) => {
      const input = inputs.get(id);
      if (input !== undefined) {
        inputs.set(id, write(inputOf(input.row), values));
      }
    });
    return step.map(({ row, column }) => ({ row, column }));
  }

  /** The input of these rows is done with; what was changed elsewhere can still be undone. */
  function forget(ids: ReadonlySet<number>): void {
    ids.forEach((id) => inputs.delete(id));
    steps.value = steps.value.map((step) => step.filter(({ row }) => !ids.has(row))).filter((step) => step.length > 0);
  }

  function rebaseRow(row: Row): CellRef[] {
    const id = rowKey(row);
    newest.set(id, row);
    const input = inputs.get(id);
    if (input === undefined || versionOf(row) <= versionOf(input.row)) {
      return [];
    }
    const before = judge(input);
    const elsewhere = columns.filter(({ read }) => !sameValue(read(row), read(input.row))).map(({ key }) => key);
    const conflicts = elsewhere.filter((key) => before.changes.has(key));
    const taken = elsewhere.filter((key) => !before.changes.has(key));
    inputs.set(id, { ...input, row, values: without(input.values, new Set(taken)),
      conflicts: new Set([...input.conflicts, ...conflicts]) });
    return taken.map((column) => ({ row: id, column }));
  }

  return {
    stateOf,
    rowOf: (id) => inputs.get(id)?.row ?? newest.get(id),
    changed,
    changeCount: computed(() => changed.value.reduce((count, { changes }) => count + changes.size, 0)),
    canUndo: computed(() => steps.value.length > 0),
    set,
    undo,
    discard: () => forget(new Set(inputs.keys())),
    drop: (row) => forget(new Set([row])),
    accept(rows) {
      rows.forEach((row) => newest.set(rowKey(row), row));
      forget(new Set(rows.map(rowKey)));
    },
    rebase: (rows) => rows.flatMap(rebaseRow),
    markGone(rows) {
      rows.forEach((id) => {
        const input = inputs.get(id);
        if (input !== undefined) {
          inputs.set(id, { ...input, gone: true });
        }
      });
    },
    answered(messages) {
      const byRow = new Map<number, Map<string, StoredFieldMessage[]>>();
      for (const { row, column, message } of messages) {
        const cells = byRow.get(row) ?? new Map<string, StoredFieldMessage[]>();
        cells.set(column, [...cells.get(column) ?? [], message]);
        byRow.set(row, cells);
      }
      inputs.forEach((input, id) => {
        const answers = byRow.get(id) ?? NO_INPUT.answers;
        if (input.answers.size > 0 || answers.size > 0) {
          inputs.set(id, { ...input, answers });
        }
      });
    },
  };
}
