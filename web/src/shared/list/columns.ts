import type { Decimal } from '@/shared/format';
import type { TextArgument, TextKey } from '@/shared/i18n';

/**
 * W00.6: how a column shows its value. The list formats it in the user's language (`useFormat()`) and writes it to the
 * CSV export in a form a spreadsheet reads (csv.ts); a cell slot changes only the presentation, never the export.
 */
export type ColumnType = 'text' | 'number' | 'price' | 'date' | 'dateTime' | 'boolean';

/**
 * The value of a cell: text (already translated, e.g. an enum label through `t(enumKey(…))`), a decimal for
 * `number`/`price`, a `YYYY-MM-DD` date, an ISO instant for `dateTime`, a boolean; `null`/`undefined` = empty.
 */
export type CellValue = number | string | boolean | null | undefined;

/**
 * `S` is the union of the sort fields the columns declare: declare columns with `listColumns<Row>()([...])`, and the
 * list's `defaultSort` and `sortBy` accept only those fields.
 */
export interface ListColumn<Row, S extends string = string> {
  /** Stable name of the column: remembered state, cell slot `#cell-<key>`; never changes once released. */
  key: string;
  /** Column head, also the CSV header. */
  label: TextKey;
  /** Fills `{n}` of `label`, for columns known only at run time (one column per language: "{0} ({1})"). */
  labelArgs?: readonly TextArgument[];
  value: (row: Row) => CellValue;
  type?: ColumnType;
  /**
   * A word that stands in the row for a value there is none of ("chilled" in a column of dates), in the table and in the
   * export; asked only for an empty value.
   */
  wordInstead?: (row: Row) => string | undefined;
  /** The server's sort field (`sort=<field>,asc`); without it the column cannot be sorted. */
  sortField?: S;
  /** `false`: always shown (the first column, which names the row). Default `true`. */
  hideable?: boolean;
  /** Hidden until the user shows it. Default `false`. */
  hiddenByDefault?: boolean;
  /**
   * The width of a text column's content in rem: as wide as the text up to `max`, down to `min` where the table is
   * short of space. Longer text wraps, also within a word, so that one long name does not widen the table. Default: as
   * wide as the content, never narrower than its longest word. No effect on a value that stays on one line.
   */
  width?: { min: number; max: number };
  /** The text is a value (an amount with its unit) and stays on one line, as numbers, prices and dates always do. */
  singleLine?: boolean;
  /** `number`: the most decimals shown in the table (the export keeps all). */
  fractionDigits?: number;
}

/** Declares the columns of a list so that their sort fields are known by type: `listColumns<User>()([...])`. */
export function listColumns<Row>(): <S extends string>(columns: readonly ListColumn<Row, S>[]) =>
  readonly ListColumn<Row, S>[] {
  return (columns) => columns;
}

/** The formatters a cell needs (`useFormat()`) and the texts of `true` and `false`. */
export interface CellFormat {
  number(value: Decimal, maximumFractionDigits?: number): string;
  price(value: Decimal): string;
  date(date: string): string;
  dateTime(instant: string): string;
  yes: string;
  no: string;
}

/** The text of a cell in the table, formatted in the user's language; `''` for an empty value. */
export function cellText<Row>(column: ListColumn<Row>, row: Row, format: CellFormat): string {
  const value = column.value(row);
  if (value === null || value === undefined) {
    return column.wordInstead?.(row) ?? '';
  }
  switch (columnType(column)) {
    case 'number':
      return format.number(value as Decimal, column.fractionDigits);
    case 'price':
      return format.price(value as Decimal);
    case 'date':
      return format.date(String(value));
    case 'dateTime':
      return format.dateTime(String(value));
    case 'boolean':
      return value === true ? format.yes : format.no;
    case 'text':
      return String(value);
  }
}

export function columnType<Row>(column: ListColumn<Row>): ColumnType {
  return column.type ?? 'text';
}

/** Numbers, prices, dates and amounts are never broken: a part of them would read as another value. */
export function staysOnOneLine<Row>(column: ListColumn<Row>): boolean {
  const type = columnType(column);
  return column.singleLine === true || (type !== 'text' && type !== 'boolean');
}

/** Numbers line up on the right, everything else on the left. */
export function alignsEnd<Row>(column: ListColumn<Row>): boolean {
  const type = columnType(column);
  return type === 'number' || type === 'price';
}
