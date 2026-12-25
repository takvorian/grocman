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

export interface LostInput {
  value: GridValue;
  /** The cells whose value in `row`, saved by someone else, rules it out. */
  causes: readonly string[];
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
  /**
   * Cells whose value someone else has changed since the user began the input that replaces or empties it, whatever led
   * to that (input, undo, another cell that rules the value out): their new value is that of `row`.
   */
  readonly conflicts: ReadonlySet<string>;
  /**
   * Input a value of someone else rules out: it would be possible in the state it was made against, but not in `row`.
   * It is no change and is not sent; it is kept to be named, until it is dismissed or possible again.
   */
  readonly lost: ReadonlyMap<string, LostInput>;
  /** Cells the rules refuse because of what someone else has saved: the cells whose value in `row` leads to that. */
  readonly brokenBy: ReadonlyMap<string, readonly string[]>;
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

/** What was entered in a cell. */
interface Entry<Row> {
  value: GridValue;
  /**
   * The state the cell showed when this input began, that is when the cell last had none: what differs from it in the
   * newest state is the work of someone else. Going on with the input keeps it; a value taken over from them ends it.
   */
  origin: Row;
  /** The row as it was saved while this input was ruled out and named: what others had made of the cell is known since. */
  known?: Row;
}

/** The input of one row; replaced as a whole, so that only this row is computed and drawn again. */
interface RowInput<Row> {
  row: Row;
  /** Only what differs from the state it was entered in; also what others have agreed with since. */
  entries: ReadonlyMap<string, Entry<Row>>;
  answers: ReadonlyMap<string, readonly StoredFieldMessage[]>;
  gone: boolean;
}

/** One undoable step: what was entered in the cells before, `undefined` = nothing. */
type Step<Row> = readonly { row: number; column: string; before: Entry<Row> | undefined }[];

export interface GridEdits<Row> {
  /** The state of a row of the list; reactive to this row only. */
  stateOf(row: Row): RowState<Row>;
  /** The newest state known of a row that was changed, also of one whose changes were undone or saved. */
  rowOf(id: number): Row | undefined;
  /** The rows with open changes, in the order they were first changed. */
  readonly changed: ComputedRef<readonly RowState<Row>[]>;
  /** The rows with input that is named to the user: open changes, or input someone else's value rules out. */
  readonly withInput: ComputedRef<readonly RowState<Row>[]>;
  readonly changeCount: ComputedRef<number>;
  readonly lostCount: ComputedRef<number>;
  /** The cells in which saving replaces or empties a value of someone else. */
  readonly conflictCount: ComputedRef<number>;
  readonly canUndo: ComputedRef<boolean>;
  /** What was entered in a column, by row, also where another cell blocks it: for rules between the rows. */
  entered(column: string): ReadonlyMap<number, { row: Row; value: GridValue }>;
  /** What the rules say of a value, were it in this cell; empty: it can be there. */
  check(row: Row, column: string, value: GridValue): readonly StoredFieldMessage[];
  /**
   * Changes cells in one undoable step. They are judged by what all of them together make of the rows, in whatever order
   * they come, as the server judges a save; a cell that is blocked then keeps its value: returns how many those were.
   */
  set(changes: readonly CellChange<Row>[]): { blocked: number };
  /**
   * The same for cells that depend on each other (a pasted range): `read` makes the changes, and makes them again while
   * the state they lead to lets it read them differently.
   */
  setTogether(read: () => readonly CellChange<Row>[]): { blocked: number };
  /** Takes back the last step; the cells it changed. */
  undo(): readonly CellRef[];
  /** W06.4: back to the loaded state, nothing can be undone. */
  discard(): void;
  /** Lets go of input that is ruled out, in one undoable step. */
  dismiss(cell: CellRef): void;
  /** Drops the changes of one row (one that was deleted meanwhile). */
  drop(row: number): void;
  /** The rows were saved: these are their states now. Input that was ruled out, so not saved, stays named. */
  accept(rows: readonly Row[]): void;
  /**
   * Someone else changed the rows: the input stays on top of their newest state; a value of theirs it would replace is
   * a conflict. Returns the cells that show a new value.
   */
  rebase(rows: readonly Row[]): readonly CellRef[];
  markGone(rows: readonly number[]): void;
  /** Shows the messages of the server at their cells, in place of those of its last answer. */
  answered(messages: readonly (CellRef & { message: StoredFieldMessage })[]): void;
}

/**
 * How often cells that depend on each other are read freely; then what was unreadable once stays so, or two cells that
 * rule each other out would be read for ever.
 */
const MAX_READINGS = 4;

const NO_INPUT = { entries: new Map<string, never>(), answers: new Map<string, readonly StoredFieldMessage[]>(),
  gone: false };
const NO_CHANGES: ReadonlyMap<string, GridValue> = new Map<string, GridValue>();
const NO_LOSS: ReadonlyMap<string, LostInput> = new Map<string, LostInput>();
const NO_CONFLICTS: ReadonlySet<string> = new Set<string>();
const NOT_BROKEN: ReadonlyMap<string, readonly string[]> = new Map<string, readonly string[]>();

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
  const steps = shallowRef<readonly Step<Row>[]>([]);

  function blocksOf(read: ReadCell, row: Row): Map<string, CellBlock> {
    return new Map(columns.flatMap(({ key, blocked }) => {
      const block = blocked?.(read, row);
      return block === undefined ? [] : [[key, block] as const];
    }));
  }

  function messagesOf(column: GridColumn<Row>, value: GridValue, rules: FormRules, context: { values: unknown }):
    readonly StoredFieldMessage[] {
    const text = isInvalidInput(value) ? value.invalid : undefined;
    const checked = text === undefined ? value : NOT_A_DECIMAL;
    const message = (text === undefined ? undefined : unreadable(column, text))
      ?? rules[column.key]?.map((rule) => rule(checked, context)).find((found) => found !== undefined);
    return message === undefined ? [] : [message];
  }

  function errorsOf(row: Row, valueOf: ReadCell, raw: ReadCell, blocks: ReadonlyMap<string, CellBlock>):
    Map<string, readonly StoredFieldMessage[]> {
    const rules = options.rules(row);
    const context = { values: options.valuesOf(raw) };
    return new Map(columns.filter(({ key }) => !blocks.has(key)).flatMap((column) => {
      const messages = messagesOf(column, valueOf(column.key), rules, context);
      return messages.length === 0 ? [] : [[column.key, messages] as const];
    }));
  }

  function untouched(row: Row): RowState<Row> {
    const valueOf: ReadCell = (key) => columnOf.get(key)?.read(row) ?? '';
    return { row, valueOf, changes: NO_CHANGES, blocks: blocksOf(valueOf, row), errors: NO_INPUT.answers, invalid: false,
      conflicts: NO_CONFLICTS, lost: NO_LOSS, brokenBy: NOT_BROKEN, gone: false };
  }

  function isEmpty(key: string, value: GridValue): boolean {
    const column = columnOf.get(key);
    const empty = column === undefined ? undefined : emptyValue(column);
    return empty !== undefined && sameValue(value, empty);
  }

  function lostOf({ row, entries }: RowInput<Row>, blocks: ReadonlyMap<string, CellBlock>): ReadonlyMap<string, LostInput> {
    return new Map([...entries].flatMap(([key, { value, origin }]) => {
      const column = columnOf.get(key);
      if (column === undefined || origin === row || !blocks.has(key) || sameValue(value, column.read(row))) {
        return [];
      }
      const possibleWith = (read: ReadCell, of: Row): boolean => column.blocked?.(read, of) === undefined;
      const now = rawOf({ row, entries });
      const causes = changedSince(origin, row).filter((cause) => possibleWith(withCell(now, cause, origin), row));
      return possibleWith(rawOf({ row: origin, entries }), origin) ? [[key, { value, causes }] as const] : [];
    }));
  }

  /** The cells someone else has changed between two states. */
  function changedSince(origin: Row, row: Row): string[] {
    return columns.filter(({ read }) => !sameValue(read(row), read(origin))).map(({ key }) => key);
  }

  /** The cells as `read` has them, but one as it was in another state. */
  function withCell(read: ReadCell, key: string, origin: Row): ReadCell {
    return (other) => (other === key ? columnOf.get(key)?.read(origin) ?? '' : read(other));
  }

  /**
   * The states whose value of a changed cell the user knew: the one its input was made against, and for a cell that is
   * emptied by others of the row those of their input.
   */
  function originsOf({ row, entries }: RowInput<Row>, column: GridColumn<Row>, emptied: boolean): readonly Row[] {
    const own = entries.get(column.key);
    if (own !== undefined && !emptied) {
      return [own.known ?? own.origin];
    }
    const now = rawOf({ row, entries });
    const beside = [...entries].filter(([key]) => key !== column.key);
    const causes = beside.filter(([key]) => column.blocked?.(withCell(now, key, row), row) === undefined);
    return [...own === undefined ? [] : [own], ...(causes.length === 0 ? beside : causes).map(([, entry]) => entry)]
      .map(({ origin, known }) => known ?? origin);
  }

  function brokenByOthers({ row, entries }: RowInput<Row>, refused: readonly GridColumn<Row>[]):
    ReadonlyMap<string, readonly string[]> {
    const now = rawOf({ row, entries });
    const rules = options.rules(row);
    const fits = (column: GridColumn<Row>, read: ReadCell): boolean =>
      messagesOf(column, read(column.key), rules, { values: options.valuesOf(read) }).length === 0;
    return new Map(refused.flatMap((column) => {
      const own = entries.get(column.key);
      const origins = new Set(own === undefined ? [...entries.values()].map(({ origin }) => origin) : [own.origin]);
      const causes = [...origins].filter((origin) => origin !== row).flatMap((origin) => changedSince(origin, row)
        .filter((cause) => !entries.has(cause) && fits(column, withCell(now, cause, origin))));
      return causes.length === 0 ? [] : [[column.key, [...new Set(causes)]] as const];
    }));
  }

  function judge(input: RowInput<Row>): RowState<Row> {
    const loaded = untouched(input.row);
    const raw = rawOf(input);
    const possible = blocksOf(raw, input.row);
    const kept = new Map([...possible].filter(([key, { keeps }]) => keeps === true && !sameValue(raw(key), loaded.valueOf(key))));
    const refused = new Map([...kept].filter(([key]) => !isEmpty(key, raw(key))));
    const blocks = without(possible, new Set(refused.keys()));
    const values = new Map(columns.map((column) => {
      const block = blocks.get(column.key);
      if (block === undefined || kept.has(column.key)) {
        return [column.key, raw(column.key)] as const;
      }
      const cleared = block.clears && !loaded.blocks.has(column.key) ? emptyValue(column) : undefined;
      return [column.key, cleared ?? loaded.valueOf(column.key)] as const;
    }));
    const valueOf: ReadCell = (key) => values.get(key) ?? '';
    const changes = new Map([...values].filter(([key, value]) => !sameValue(value, loaded.valueOf(key))));
    const lost = lostOf(input, without(possible, new Set(kept.keys())));
    if (changes.size === 0) {
      return lost.size === 0 ? loaded : { ...loaded, lost, gone: input.gone };
    }
    const broken = errorsOf(input.row, valueOf, raw, blocks);
    const wrong = new Map([...broken,
      ...[...refused].map(([key, { reason }]) => [key, [{ code: 'BLOCKED', key: reason }]] as const)]);
    const isForeign = (column: GridColumn<Row>): boolean => originsOf(input, column, blocks.has(column.key) && !kept.has(column.key))
      .some((origin) => !sameValue(column.read(input.row), column.read(origin)));
    return { row: input.row, valueOf, changes, blocks, errors: new Map([...input.answers, ...wrong]),
      invalid: wrong.size > 0, lost, gone: input.gone,
      brokenBy: brokenByOthers(input, columns.filter(({ key }) => broken.has(key))),
      conflicts: new Set(columns.filter((column) => changes.has(column.key) && isForeign(column)).map(({ key }) => key)) };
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

  function isNamed({ changes, lost }: RowState<Row>): boolean {
    return changes.size > 0 || lost.size > 0;
  }

  function stateOf(row: Row): RowState<Row> {
    const state = stateWithInput(rowKey(row));
    return state !== undefined && isNamed(state) ? state : untouched(current(row));
  }

  const withInput = computed(() => [...inputs.keys()].map(stateWithInput)
    .filter((state) => state !== undefined && isNamed(state)) as RowState<Row>[]);
  const changed = computed(() => withInput.value.filter(({ changes }) => changes.size > 0));

  /** The input of a row; one with nothing to name starts again from the newest state, if there is a newer one. */
  function inputOf(row: Row): RowInput<Row> {
    const input = inputs.get(rowKey(row));
    const state = stateWithInput(rowKey(row));
    const isOpen = state !== undefined && isNamed(state);
    const latest = current(row);
    return input !== undefined && (isOpen || versionOf(input.row) >= versionOf(latest)) ? input
      : { ...NO_INPUT, row: latest };
  }

  function without<V>(entries: ReadonlyMap<string, V>, keys: ReadonlySet<string>): ReadonlyMap<string, V> {
    return new Map([...entries].filter(([key]) => !keys.has(key)));
  }

  function write(input: RowInput<Row>, entries: ReadonlyMap<string, Entry<Row> | undefined>): RowInput<Row> {
    const next = new Map(input.entries);
    entries.forEach((entry, key) => {
      if (entry === undefined) {
        next.delete(key);
      } else {
        next.set(key, entry);
      }
    });
    return { ...input, entries: next, answers: without(input.answers, new Set(entries.keys())) };
  }

  /** What a cell holds once a value is entered: the value it has without input is none, the state it has then the next origin. */
  function entryOf({ row, entries }: RowInput<Row>, key: string, value: GridValue): Entry<Row> | undefined {
    const saved = columnOf.get(key)?.read(row) ?? '';
    const before = entries.get(key);
    if (sameValue(value, saved)) {
      return undefined;
    }
    return before === undefined || sameValue(before.value, saved) ? { value, origin: row } : { ...before, value };
  }

  type WritableStep = { row: number; column: string; before: Entry<Row> | undefined }[];

  function keep(step: Step<Row>): void {
    if (step.length > 0) {
      steps.value = [...steps.value, step];
    }
  }

  function apply(changes: readonly CellChange<Row>[]): Step<Row> {
    const byRow = new Map<number, { row: Row; values: Map<string, GridValue> }>();
    for (const { row, column, value } of changes) {
      const entry = byRow.get(rowKey(row)) ?? { row, values: new Map<string, GridValue>() };
      entry.values.set(column, value);
      byRow.set(rowKey(row), entry);
    }
    const step: WritableStep = [];
    byRow.forEach(({ row, values }, id) => {
      const input = inputOf(row);
      const now = rawOf(input);
      const written = new Map([...values].filter(([key, value]) => !sameValue(value, now(key))));
      if (written.size > 0) {
        written.forEach((_value, column) => step.push({ row: id, column, before: input.entries.get(column) }));
        inputs.set(id, write(input, new Map([...written].map(([key, value]) => [key, entryOf(input, key, value)]))));
      }
    });
    return step;
  }

  /** Back to the input as it was, so that every reading of the changes starts from the same. */
  function restore(ids: ReadonlySet<number>, before: ReadonlyMap<number, RowInput<Row>>): void {
    ids.forEach((id) => {
      const input = before.get(id);
      if (input === undefined) {
        inputs.delete(id);
      } else {
        inputs.set(id, input);
      }
    });
  }

  function rawOf({ row, entries }: Pick<RowInput<Row>, 'row' | 'entries'>): ReadCell {
    return (key) => entries.get(key)?.value ?? columnOf.get(key)?.read(row) ?? '';
  }

  /** The changes that cannot be made in the state all of them lead to; taking back what a block keeps is possible. */
  function blockedOf(changes: readonly CellChange<Row>[]): ReadonlySet<string> {
    const blocks = new Map<number, ReadonlyMap<string, CellBlock>>();
    return new Set(changes.filter(({ row, column, value }) => {
      const id = rowKey(row);
      const input = inputOf(row);
      const ofRow = blocks.get(id) ?? blocksOf(rawOf(input), input.row);
      blocks.set(id, ofRow);
      const block = ofRow.get(column);
      return block !== undefined
        && !(block.keeps === true && (isEmpty(column, value) || sameValue(value, columnOf.get(column)?.read(input.row) ?? '')));
    }).map(cellKey));
  }

  function cellKey({ row, column }: CellChange<Row>): string {
    return `${rowKey(row)} ${column}`;
  }

  /** Every round reads fewer changes or, after some, more of them as unreadable: it ends with what fits together. */
  function setTogether(read: () => readonly CellChange<Row>[]): { blocked: number } {
    const before = new Map(inputs);
    const refused = new Set<string>();
    const all = read();
    const rows = new Set(all.map(({ row }) => rowKey(row)));
    let changes = all;
    let step: Step<Row> = [];
    for (let round = 1; round <= MAX_READINGS + 2 * all.length; round += 1) {
      restore(rows, before);
      step = apply(changes.filter((change) => !refused.has(cellKey(change))));
      const again = read().map((change, index) => (round < MAX_READINGS || isInvalidInput(change.value) ? change
        : changes[index] ?? change));
      if (again.some(({ value }, index) => !sameValue(value, changes[index]?.value ?? ''))) {
        changes = again;
        continue;
      }
      const blocked = blockedOf(changes.filter((change) => !refused.has(cellKey(change))));
      if (blocked.size === 0) {
        break;
      }
      blocked.forEach((cell) => refused.add(cell));
    }
    keep(step);
    return { blocked: refused.size };
  }

  /** Read by rules between rows; only what is entered counts, or the blocks would depend on themselves. */
  function entered(column: string): ReadonlyMap<number, { row: Row; value: GridValue }> {
    return new Map([...inputs].flatMap(([id, { row, entries }]) => {
      const entry = entries.get(column);
      return entry === undefined ? [] : [[id, { row, value: entry.value }] as const];
    }));
  }

  function undo(): readonly CellRef[] {
    const step = steps.value.at(-1) ?? [];
    steps.value = steps.value.slice(0, -1);
    const byRow = new Map<number, Map<string, Entry<Row> | undefined>>();
    step.forEach(({ row, column, before }) => {
      byRow.set(row, (byRow.get(row) ?? new Map<string, Entry<Row> | undefined>()).set(column, before));
    });
    byRow.forEach((entries, id) => {
      const input = inputs.get(id);
      if (input !== undefined) {
        inputs.set(id, write(inputOf(input.row), entries));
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
    const elsewhere = columns.filter(({ read }) => !sameValue(read(row), read(input.row)));
    const next = { ...input, row };
    const { changes, lost } = judge(next);
    // the server spoke of a value that the change of the user now empties, or of input that is ruled out
    const outdated = elsewhere.map(({ key }) => key).filter((key) => changes.has(key) && !before.changes.has(key));
    inputs.set(id, { ...next, answers: without(next.answers, new Set([...outdated, ...lost.keys()])) });
    return elsewhere.filter(({ key }) => !changes.has(key)).map(({ key }) => ({ row: id, column: key }));
  }

  return {
    stateOf,
    rowOf: (id) => inputs.get(id)?.row ?? newest.get(id),
    changed,
    withInput,
    lostCount: computed(() => withInput.value.reduce((count, { lost }) => count + lost.size, 0)),
    conflictCount: computed(() => changed.value.reduce((count, { conflicts }) => count + conflicts.size, 0)),
    changeCount: computed(() => changed.value.reduce((count, { changes }) => count + changes.size, 0)),
    canUndo: computed(() => steps.value.length > 0),
    entered,
    check(row, key, value) {
      const column = columnOf.get(key);
      const state = stateOf(row);
      return column === undefined ? [] : messagesOf(column, value, options.rules(row),
        { values: options.valuesOf((other) => (other === key ? value : state.valueOf(other))) });
    },
    set: (changes) => setTogether(() => changes),
    setTogether,
    undo,
    discard: () => forget(new Set(inputs.keys())),
    dismiss({ row, column }) {
      const input = inputs.get(row);
      if (input !== undefined) {
        keep([{ row, column, before: input.entries.get(column) }]);
        inputs.set(row, write(input, new Map([[column, undefined]])));
      }
    },
    drop: (row) => forget(new Set([row])),
    accept(rows) {
      const named = rows.flatMap((row): RowInput<Row>[] => {
        const input = inputs.get(rowKey(row));
        const lost = new Set(stateWithInput(rowKey(row))?.lost.keys());
        return input === undefined || lost.size === 0 ? [] : [{ ...NO_INPUT, row,
          entries: new Map([...input.entries].filter(([key]) => lost.has(key))
            .map(([key, entry]) => [key, { ...entry, known: row }])) }];
      });
      rows.forEach((row) => newest.set(rowKey(row), row));
      forget(new Set(rows.map(rowKey)));
      named.forEach((input) => inputs.set(rowKey(input.row), input));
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
