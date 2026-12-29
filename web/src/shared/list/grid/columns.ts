import type { TextKey } from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';
import type { ListColumn } from '../columns';

/** What was typed or pasted and is no value of its column: kept as it was, marked, and never sent. */
export interface InvalidInput {
  readonly invalid: string;
  /** It is a date, but none the application can store. */
  readonly outOfRange?: boolean;
}

/**
 * The value of an editable cell: text, a canonical decimal (`'1234.5'`), a date (`'2026-12-31'`) or the id of a choice (all
 * `''` when empty), a boolean, or the ids of several choices.
 */
export type GridValue = string | boolean | readonly string[] | InvalidInput;

/** Reads the value of another cell of the same row. */
export type ReadCell = (key: string) => GridValue;

/** Why a cell cannot be edited now, because of other cells or of what else is known of its row. */
export interface CellBlock {
  reason: TextKey;
  /** The change that blocks the cell also empties it, as the server would refuse its value (D35). */
  clears: boolean;
  /**
   * The cell can be empty all the same: only a value is refused. One that was entered before the cell was blocked stays,
   * as an error with this reason, until it is taken back.
   */
  keeps?: boolean;
}

export interface GridOption extends ChoiceOption {
  /** Further texts that name the option in a pasted cell (the abbreviation of a unit). */
  aliases?: readonly string[];
  /** What the same record is called in another state ("x (inactive)"): a pasted text can come from then. Never searched. */
  otherLabels?: readonly string[];
}

interface ColumnBase<Row, S extends string> {
  /** Stable name of the column (remembered state) and the path of its field in the messages of the server. */
  key: string;
  label: TextKey;
  /** In rem. The columns have fixed widths: neither input nor a longer text moves the cells beside it. */
  width: number;
  sortField?: S;
  hideable?: boolean;
  hiddenByDefault?: boolean;
  /** Of the column that names the row, which stays in view: what tells rows of the same name apart, in a short line below it. */
  detail?: (row: Row) => string;
  /** The value of a row as the server sent it. */
  read: (row: Row) => GridValue;
  blocked?: (read: ReadCell, row: Row) => CellBlock | undefined;
  /** The same value makes no sense in several rows (a unique name): not offered for a selection. */
  unique?: boolean;
  /**
   * Its cells only tell the rows apart: no input, paste or value for a selection reaches them, and they are no change. `read` may
   * then give any text, also one made for reading (an amount with its unit).
   */
  readonly?: boolean;
}

interface OptionSource<Row> {
  /** What a row can choose from (`read`: its other cells); without a row, what any row can. */
  options(row?: Row, read?: ReadCell): readonly GridOption[];
  /** The label of a chosen id, also of one that is offered no longer. */
  labelOf(id: string, row?: Row): string;
}

export type GridColumn<Row, S extends string = string> = ColumnBase<Row, S> & (
  | { type: 'text'; multiline?: boolean }
  | { type: 'decimal'; fractionDigits: number }
  /** `YYYY-MM-DD`, shown, typed and pasted as the user's language writes it. */
  | { type: 'date' }
  | { type: 'boolean' }
  /** `none`: what "nothing chosen" means; without it the cell must have a choice. */
  | ({ type: 'choice'; none?: TextKey } & OptionSource<Row>)
  | ({ type: 'choices' } & OptionSource<Row>)
);

export type ColumnOf<Row, T extends GridColumn<Row>['type']> = Extract<GridColumn<Row>, { type: T }>;

/** Declares the columns of an editable table; their sort fields are known by type, as with `listColumns`. */
export function gridColumns<Row>(): <S extends string>(columns: readonly GridColumn<Row, S>[]) =>
  readonly GridColumn<Row, S>[] {
  return (columns) => columns;
}

/** The columns as `useListView` takes them (column choice, sort order, remembered state). */
export function asListColumns<Row, S extends string>(columns: readonly GridColumn<Row, S>[]): readonly ListColumn<Row, S>[] {
  return columns.map(({ key, label, sortField, hideable = true, hiddenByDefault = false, read }) => ({
    key, label, hideable, hiddenByDefault, ...(sortField === undefined ? {} : { sortField }),
    value: (row) => JSON.stringify(read(row)), // shown by nobody: the cells of the table draw themselves
  }));
}

export function isInvalidInput(value: GridValue): value is InvalidInput {
  return typeof value === 'object' && !Array.isArray(value);
}

/** The empty value of a column; `undefined`: its cells cannot be empty. */
export function emptyValue<Row>(column: GridColumn<Row>): GridValue | undefined {
  switch (column.type) {
    case 'boolean':
      return undefined;
    case 'choices':
      return [];
    case 'choice':
      return column.none === undefined ? undefined : '';
    default:
      return '';
  }
}

/** Several choices are the same in any order. */
export function sameValue(left: GridValue, right: GridValue): boolean {
  if (Array.isArray(left) && Array.isArray(right)) {
    const chosen = new Set(left as readonly string[]);
    return left.length === right.length && (right as readonly string[]).every((id) => chosen.has(id));
  }
  if (typeof left === 'object' && typeof right === 'object') {
    return isInvalidInput(left) && isInvalidInput(right) && left.invalid === right.invalid;
  }
  return left === right;
}
