import { computed, shallowReactive, shallowRef, type ComputedRef } from 'vue';
import type { FormRules, StoredFieldMessage } from '@/shared/form';
import { MAX_DATE, MIN_DATE, NOT_A_DECIMAL } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import {
  emptyValue, isInvalidInput, sameValue, type CellBlock, type GridColumn, type GridValue, type InvalidInput, type ReadCell,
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
  /**
   * The state the cell showed when this input began, if the row may have been read again since (an editor was open and
   * covered the cell); absent: the state the row has now.
   */
  seen?: Row;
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
   * Those of `conflicts` that are one only because a save got no answer: whether anybody else has saved the value of
   * `row`, or the user did with that save, is not known.
   */
  readonly doubts: ReadonlySet<string>;
  /**
   * Input a value of someone else rules out: it would be possible in the state it was made against, but not in `row`.
   * It is no change and is not sent; it is kept to be named, until it is dismissed or possible again.
   */
  readonly lost: ReadonlyMap<string, LostInput>;
  /** Cells the rules refuse because of what someone else has saved: the cells whose value in `row` leads to that. */
  readonly brokenBy: ReadonlyMap<string, readonly string[]>;
  /** Cells whose value in `row` a save without an answer had sent: it may be the user's own, so nobody else is named. */
  readonly mayBeOwn: ReadonlySet<string>;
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

/** What saves without an answer have sent for the cells of a row. */
type SentValues = ReadonlyMap<string, readonly GridValue[]>;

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
  /**
   * The cells for which a value of someone else has stood against this input once: the user has seen that value, so none
   * that is saved afterwards is what the input was made against, not even the one that was there at first (D43 f).
   */
  contested?: ReadonlySet<string>;
  /**
   * A save of this input got no answer, and the row read since holds another value: nobody knows whether someone else
   * has replaced it on purpose, so saving it again asks, whatever the value is. What was sent for the cells of the row:
   * such a value may be the user's own.
   */
  unsure?: SentValues;
}

/** `seen`: it was there when the input was made; `unknown`: a save without an answer may have left or brought it. */
type ValueOrigin = 'seen' | 'others' | 'unknown';

/** The input of one row; replaced as a whole, so that only this row is computed and drawn again. */
interface RowInput<Row> {
  row: Row;
  /** Only what differs from `row`: an input that equals the value read is done, and never comes back by itself. */
  entries: ReadonlyMap<string, Entry<Row>>;
  answers: ReadonlyMap<string, readonly StoredFieldMessage[]>;
  gone: boolean;
  /** What saves without an answer had sent before `row` was read. */
  sent: SentValues;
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
  /** Those of them that only values rule out which may be the user's own, because a save got no answer. */
  readonly lostDoubtCount: ComputedRef<number>;
  /** The cells in which saving replaces or empties a value of someone else. */
  readonly conflictCount: ComputedRef<number>;
  /** Those of them of which nobody knows who saved the value, because a save got no answer. */
  readonly doubtCount: ComputedRef<number>;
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
  /** W06.4: back to the loaded state, nothing can be undone. What saves without an answer sent is still remembered. */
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
  /**
   * The user has changed the rows in another way than by a save of the table (an undone booking): the input stays on top of these states as if
   * it had been made against them; what someone else had changed before stays theirs.
   */
  follow(rows: readonly Row[]): void;
  /** A save of these cells got no answer: until the rows are read in a newer state, nobody knows what became of it. */
  unanswered(rows: readonly RowState<Row>[]): void;
  /** Whether a save of this row got no answer and no newer state of the row was read since. */
  isUnanswered(row: number): boolean;
  /**
   * To be asked before `rebase`: whether everything that is new in this state of a row may come from saves of the user
   * that got no answer. What else could have changed it is then not known.
   */
  mayBeOwnSave(row: Row): boolean;
  markGone(rows: readonly number[]): void;
  /** Shows the messages of the server at their cells, in place of those of its last answer. */
  answered(messages: readonly (CellRef & { message: StoredFieldMessage })[]): void;
}

/**
 * How often cells that depend on each other are read freely; then what was unreadable once stays so, or two cells that
 * rule each other out would be read for ever.
 */
const MAX_READINGS = 4;

const NOTHING_SENT: SentValues = new Map<string, readonly GridValue[]>();
const NO_INPUT = { entries: new Map<string, never>(), answers: new Map<string, readonly StoredFieldMessage[]>(),
  gone: false, sent: NOTHING_SENT };
const NO_CHANGES: ReadonlyMap<string, GridValue> = new Map<string, GridValue>();
const NO_LOSS: ReadonlyMap<string, LostInput> = new Map<string, LostInput>();
const NO_CONFLICTS: ReadonlySet<string> = new Set<string>();
const NOT_BROKEN: ReadonlyMap<string, readonly string[]> = new Map<string, readonly string[]>();

/** Of a column that can only be read. */
const READ_ONLY: CellBlock = { reason: textKey('web.grid.readOnly'), clears: false };
/** The example in the "no date" message: shows how the language writes a date. */
const EXAMPLE_DATE = '2026-12-31';

/** What is wrong with a text that is no value of its column; a decimal is explained by its own rules. */
function unreadable<Row>(column: GridColumn<Row>, { invalid: text, outOfRange = false }: InvalidInput): StoredFieldMessage | undefined {
  if (column.type === 'boolean') {
    return { code: 'NOT_A_BOOLEAN', key: textKey('web.grid.notYesOrNo'), args: [text] };
  }
  if (column.type === 'date' && outOfRange) {
    return { code: 'DATE_OUT_OF_RANGE', key: textKey('web.grid.dateOutOfRange'), args: [text, { date: MIN_DATE }, { date: MAX_DATE }] };
  }
  if (column.type === 'date') {
    return { code: 'NOT_A_DATE', key: textKey('web.grid.notADate'), args: [text, { date: EXAMPLE_DATE }] };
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
  /** The cells that were sent without an answer, by row, with the version they were sent for (`unansweredOf`). */
  const sent = new Map<number, { version: number; values: SentValues }>();

  function blocksOf(read: ReadCell, row: Row): Map<string, CellBlock> {
    return new Map(columns.flatMap(({ key, blocked, readonly = false }) => {
      const block = readonly ? READ_ONLY : blocked?.(read, row);
      return block === undefined ? [] : [[key, block] as const];
    }));
  }

  function messagesOf(column: GridColumn<Row>, value: GridValue, rules: FormRules, context: { values: unknown }):
    readonly StoredFieldMessage[] {
    const input = isInvalidInput(value) ? value : undefined;
    const checked = input === undefined ? value : NOT_A_DECIMAL;
    const message = (input === undefined ? undefined : unreadable(column, input))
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
      conflicts: NO_CONFLICTS, doubts: NO_CONFLICTS, lost: NO_LOSS, brokenBy: NOT_BROKEN,
      mayBeOwn: NO_CONFLICTS, gone: false };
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
   * The inputs that lead to the value of a changed cell: its own, and for a cell that is emptied by others of the row
   * theirs. The user knew the values of the states they were made against.
   */
  function sourcesOf({ row, entries }: RowInput<Row>, column: GridColumn<Row>, emptied: boolean): readonly Entry<Row>[] {
    const own = entries.get(column.key);
    if (own !== undefined && !emptied) {
      return [own];
    }
    const now = rawOf({ row, entries });
    const beside = [...entries].filter(([key]) => key !== column.key);
    const causes = beside.filter(([key]) => column.blocked?.(withCell(now, key, row), row) === undefined);
    return [...own === undefined ? [] : [own], ...(causes.length === 0 ? beside : causes).map(([, entry]) => entry)];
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

  function isSent(values: SentValues, { key, read }: GridColumn<Row>, row: Row): boolean {
    return values.get(key)?.some((value) => sameValue(value, read(row))) === true;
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
    const mayBeOwn = new Set(columns.filter((column) => isSent(input.sent, column, input.row)).map(({ key }) => key));
    if (changes.size === 0) {
      return lost.size === 0 ? loaded : { ...loaded, lost, mayBeOwn, gone: input.gone };
    }
    const broken = errorsOf(input.row, valueOf, raw, blocks);
    const wrong = new Map([...broken,
      ...[...refused].map(([key, { reason }]) => [key, [{ code: 'BLOCKED', key: reason }]] as const)]);
    const sources = new Map([...changes.keys()].map((key) => [key, columnOf.get(key)] as const).flatMap(([key, column]) =>
      (column === undefined ? [] : [[key, sourcesOf(input, column, blocks.has(key) && !kept.has(key))
        .map((source) => originOfValue(source, column, input.row))] as const])));
    const cellsWith = (isIt: (origins: readonly ValueOrigin[]) => boolean): ReadonlySet<string> =>
      new Set([...sources].filter(([, origins]) => isIt(origins)).map(([key]) => key));
    return { row: input.row, valueOf, changes, blocks, errors: new Map([...input.answers, ...wrong]),
      invalid: wrong.size > 0, lost, mayBeOwn, gone: input.gone,
      brokenBy: brokenByOthers(input, columns.filter(({ key }) => broken.has(key))),
      conflicts: cellsWith((origins) => origins.some((origin) => origin !== 'seen')),
      doubts: cellsWith((origins) => origins.includes('unknown') && !origins.includes('others')) };
  }

  /** Who saved the value a cell has in the newest state, as far as the user who made this input can know. */
  function originOfValue({ origin, known, contested, unsure }: Entry<Row>, column: GridColumn<Row>, row: Row): ValueOrigin {
    const value = column.read(row);
    if (unsure === undefined) {
      return contested?.has(column.key) !== true && sameValue(value, column.read(known ?? origin)) ? 'seen' : 'others';
    }
    return [column.read(known ?? origin), ...unsure.get(column.key) ?? []].some((own) => sameValue(value, own)) ? 'unknown'
      : 'others';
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

  function isSaved(row: Row, key: string, value: GridValue): boolean {
    return sameValue(value, columnOf.get(key)?.read(row) ?? '');
  }

  /** What a cell holds once a value is entered: the value it has without input is none. */
  function entryOf({ row, entries }: RowInput<Row>, key: string, value: GridValue, seen: Row = row): Entry<Row> | undefined {
    const before = entries.get(key);
    if (isSaved(row, key, value)) {
      return undefined;
    }
    return before === undefined ? { value, origin: seen } : { ...before, value };
  }

  type WritableStep = { row: number; column: string; before: Entry<Row> | undefined }[];

  function keep(step: Step<Row>): void {
    if (step.length > 0) {
      steps.value = [...steps.value, step];
    }
  }

  function apply(changes: readonly CellChange<Row>[]): Step<Row> {
    const byRow = new Map<number, { row: Row; values: Map<string, CellChange<Row>> }>();
    for (const change of changes) {
      const { row, column } = change;
      const entry = byRow.get(rowKey(row)) ?? { row, values: new Map<string, CellChange<Row>>() };
      entry.values.set(column, change);
      byRow.set(rowKey(row), entry);
    }
    const step: WritableStep = [];
    byRow.forEach(({ row, values }, id) => {
      const input = inputOf(row);
      const now = rawOf(input);
      const written = new Map([...values].filter(([key, { value }]) => !sameValue(value, now(key))));
      if (written.size > 0) {
        written.forEach((_change, column) => step.push({ row: id, column, before: input.entries.get(column) }));
        inputs.set(id, write(input, new Map([...written].map(([key, { value, seen }]) => [key, entryOf(input, key, value, seen)]))));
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

  /**
   * The changes that cannot be made in the state all of them lead to; taking back what a block keeps is possible. An
   * input someone else has ruled out while its editor was open is kept: it is named as such, not dropped in silence.
   */
  function blockedOf(changes: readonly CellChange<Row>[]): ReadonlySet<string> {
    const blocks = new Map<number, ReadonlyMap<string, CellBlock>>();
    return new Set(changes.filter(({ row, column, value, seen }) => {
      const id = rowKey(row);
      const input = inputOf(row);
      const ofRow = blocks.get(id) ?? blocksOf(rawOf(input), input.row);
      blocks.set(id, ofRow);
      const block = ofRow.get(column);
      const wasPossible = seen !== undefined && seen !== input.row
        && columnOf.get(column)?.blocked?.(rawOf({ row: seen, entries: input.entries }), seen) === undefined;
      return block !== undefined && !wasPossible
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
        const now = inputOf(input.row);
        inputs.set(id, write(now, new Map([...entries].map(([key, entry]) => // others may have agreed with it since
          [key, entry === undefined || isSaved(now.row, key, entry.value) ? undefined : entry]))));
      }
    });
    return step.map(({ row, column }) => ({ row, column }));
  }

  /** The input of these rows is done with; what was changed elsewhere can still be undone. */
  function forgetInput(ids: ReadonlySet<number>): void {
    ids.forEach((id) => inputs.delete(id));
    steps.value = steps.value.map((step) => step.filter(({ row }) => !ids.has(row))).filter((step) => step.length > 0);
  }

  /** So are the saves of these rows: they were answered, or the row is gone. */
  function forget(ids: ReadonlySet<number>): void {
    forgetInput(ids);
    ids.forEach((id) => sent.delete(id));
  }

  /**
   * What saves without an answer have sent for a row, until a newer state of it is read. Discarding the input reads
   * nothing, so the page goes on not knowing whether they arrived; input made against a newer state has seen it.
   */
  function unansweredOf(id: number): SentValues | undefined {
    const unanswered = sent.get(id);
    const read = inputs.get(id)?.row ?? newest.get(id);
    return unanswered === undefined || (read !== undefined && versionOf(read) > unanswered.version) ? undefined
      : unanswered.values;
  }

  /**
   * The input that is done in a newer state of its row: what equals the value read, and what the user had ruled out by
   * an input others now agree with. The latter comes back only by undoing that input, so it goes into the same step.
   */
  function withoutAgreed(input: RowInput<Row>, before: RowState<Row>, row: Row): ReadonlyMap<string, Entry<Row>> {
    const id = rowKey(row);
    const blocks = untouched(row).blocks;
    const agreed = new Set([...input.entries].filter(([key, { value }]) => isSaved(row, key, value)).map(([key]) => key));
    const emptied = [...input.entries].filter(([key]) => !agreed.has(key) && blocks.has(key) && before.blocks.has(key)
      && before.changes.has(key) && isSaved(row, key, before.valueOf(key)));
    const undone = steps.value.findLastIndex((step) => step.some((cell) => cell.row === id && agreed.has(cell.column)));
    steps.value = steps.value.map((step, index) => (index !== undone ? step
      : [...step, ...emptied.filter(([key]) => !step.some((cell) => cell.row === id && cell.column === key))
        .map(([column, entry]) => ({ row: id, column, before: entry }))]));
    const rest = without(input.entries, new Set([...agreed, ...emptied.map(([key]) => key)]));
    return new Map([...rest].map(([key, entry]) => [key, dependsOn(agreed, key, entry, rest) && !blocks.has(key)
      ? { ...entry, origin: row, known: entry.known ?? entry.origin } : entry]));
  }

  /** Whether an input was possible only with inputs that are done now: it would not be named once others rule it out. */
  function dependsOn(agreed: ReadonlySet<string>, key: string, { origin }: Entry<Row>,
    rest: ReadonlyMap<string, Entry<Row>>): boolean {
    return agreed.size > 0 && columnOf.get(key)?.blocked?.(rawOf({ row: origin, entries: rest }), origin) !== undefined;
  }

  function allSent(before: SentValues | undefined, now: SentValues): SentValues {
    return new Map([...before ?? [], ...[...now].map(([key, values]) => [key, [...before?.get(key) ?? [], ...values]] as const)]);
  }

  /** Remembers with an input what others had made of the row; `before`, `now`: the state left and the one read (D43 f). */
  function contestedBy(entry: Entry<Row>, before: Row, now: Row): Entry<Row> {
    const base = entry.known ?? entry.origin;
    const cells = [...changedSince(base, before), ...changedSince(base, now)];
    return cells.length === 0 ? entry : { ...entry, contested: new Set([...entry.contested ?? [], ...cells]) };
  }

  /** Every input of a row, also one that only an undo would bring back. */
  function contest(input: RowInput<Row>, row: Row): RowInput<Row> {
    const id = rowKey(row);
    steps.value = steps.value.map((step) => step.map((cell) => (cell.row !== id || cell.before === undefined ? cell
      : { ...cell, before: contestedBy(cell.before, input.row, row) })));
    return { ...input, entries: new Map([...input.entries].map(([key, entry]) =>
      [key, contestedBy(entry, input.row, row)])) };
  }

  /** What was sent without an answer and is not what the row holds now; the same for what an undo brings back. */
  function doubted(id: number, entries: ReadonlyMap<string, Entry<Row>>): ReadonlyMap<string, Entry<Row>> {
    const columnsSent = unansweredOf(id);
    if (columnsSent === undefined) {
      return entries;
    }
    sent.delete(id);
    const doubt = (key: string, entry: Entry<Row>): Entry<Row> => (columnsSent.has(key)
      ? { ...entry, unsure: allSent(entry.unsure, columnsSent) } : entry);
    steps.value = steps.value.map((step) => step.map((cell) => (cell.row !== id || cell.before === undefined ? cell
      : { ...cell, before: doubt(cell.column, cell.before) })));
    return new Map([...entries].map(([key, entry]) => [key, doubt(key, entry)]));
  }

  /** All that saves without an answer have sent for a row. */
  function sentFor(id: number): SentValues {
    return allSent(inputs.get(id)?.sent, unansweredOf(id) ?? NOTHING_SENT);
  }

  function mayBeOwnSave(row: Row): boolean {
    const id = rowKey(row);
    const input = inputs.get(id);
    const unanswered = sentFor(id);
    if (input === undefined || unanswered.size === 0) {
      return false;
    }
    const seen = [input.row, ...[...input.entries.values()].filter(({ unsure }) => unsure !== undefined)
      .map(({ origin, known }) => known ?? origin)];
    return columns.every((column) => isSent(unanswered, column, row)
      || seen.some((state) => sameValue(column.read(state), column.read(row))));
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
    const next = { ...input, row, sent: sentFor(id),
      entries: doubted(id, withoutAgreed(contest(input, row), before, row)) };
    const { changes, lost } = judge(next);
    // the server spoke of a value that the change of the user now empties, or of input that is ruled out
    const outdated = elsewhere.map(({ key }) => key).filter((key) => changes.has(key) && !before.changes.has(key));
    inputs.set(id, { ...next, answers: without(next.answers, new Set([...outdated, ...lost.keys()])) });
    return elsewhere.filter(({ key }) => !changes.has(key)).map(({ key }) => ({ row: id, column: key }));
  }

  function followRow(row: Row): void {
    const id = rowKey(row);
    const input = inputs.get(id);
    newest.set(id, current(row));
    if (input === undefined || versionOf(row) <= versionOf(input.row)) {
      return;
    }
    steps.value = steps.value.map((step) => step.map((cell) => (cell.row !== id || cell.before === undefined ? cell
      : { ...cell, before: { ...cell.before, known: row } })));
    inputs.set(id, { ...input, row, entries: new Map([...input.entries].filter(([key, { value }]) => !isSaved(row, key, value))
      .map(([key, entry]) => [key, { ...entry, known: row }])) });
  }

  return {
    stateOf,
    rowOf: (id) => inputs.get(id)?.row ?? newest.get(id),
    changed,
    withInput,
    lostCount: computed(() => withInput.value.reduce((count, { lost }) => count + lost.size, 0)),
    lostDoubtCount: computed(() => withInput.value.reduce((count, { lost, mayBeOwn }) => count + [...lost.values()]
      .filter(({ causes }) => causes.length > 0 && causes.every((cause) => mayBeOwn.has(cause))).length, 0)),
    conflictCount: computed(() => changed.value.reduce((count, { conflicts }) => count + conflicts.size, 0)),
    doubtCount: computed(() => changed.value.reduce((count, { doubts }) => count + doubts.size, 0)),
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
    discard: () => forgetInput(new Set(inputs.keys())),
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
        return input === undefined || lost.size === 0 ? [] : [{ ...NO_INPUT, row, sent: input.sent,
          entries: new Map([...input.entries].filter(([key]) => lost.has(key))
            .map(([key, entry]) => [key, { ...entry, known: row, contested: NO_CONFLICTS }])) }];
      });
      rows.forEach((row) => newest.set(rowKey(row), row));
      forget(new Set(rows.map(rowKey)));
      named.forEach((input) => inputs.set(rowKey(input.row), input));
    },
    rebase: (rows) => rows.flatMap(rebaseRow),
    follow: (rows) => rows.forEach(followRow),
    unanswered: (rows) => rows.forEach(({ row, changes }) => sent.set(rowKey(row), { version: versionOf(row),
      values: allSent(unansweredOf(rowKey(row)), new Map([...changes].map(([key, value]) => [key, [value]]))) })),
    isUnanswered: (row) => unansweredOf(row) !== undefined,
    mayBeOwnSave,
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
