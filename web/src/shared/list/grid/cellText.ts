import { decimalToInput, isCanonicalDecimal, parseDecimalInput } from '@/shared/format';
import { comparisonKey } from '../comparisonKey';
import { isInvalidInput, type ColumnOf, type GridColumn, type GridOption, type GridValue, type ReadCell } from './columns';

/** The language of the user interface and its words for a boolean. */
export interface CellLanguage {
  locale: string;
  yes: string;
  no: string;
}

/** What spreadsheets write for a boolean in any language, beside the words of the user interface. */
const TRUE_WORDS = ['true', '1', 'x', 'wahr'];
const FALSE_WORDS = ['false', '0', 'falsch'];
/** Several choices in one cell of the clipboard. */
const SEPARATOR = /\s*[,;]\s*/;
const LINE_BREAKS = /\s*[\r\n\t]+\s*/g;

/** The text of a cell as it is edited and copied: decimals in the language without groups, choices by their names. */
export function inputText<Row>(column: GridColumn<Row>, value: GridValue, language: CellLanguage, row?: Row): string {
  if (isInvalidInput(value)) {
    return value.invalid;
  }
  if (typeof value === 'boolean') {
    return value ? language.yes : language.no;
  }
  if (typeof value === 'object') {
    return value.map((id) => (column as ColumnOf<Row, 'choices'>).labelOf(id, row)).join(', ');
  }
  if (column.type === 'choice') {
    return value === '' ? '' : column.labelOf(value, row);
  }
  return column.type === 'decimal' && isCanonicalDecimal(value) ? decimalToInput(language.locale, value) : value;
}

/** Compares names by the rules of the server; a paste compares the same names again and again. */
export type NameKey = (name: string) => string;

export function nameKeys(): NameKey {
  const keys = new Map<string, string>();
  return (name) => {
    const known = keys.get(name) ?? comparisonKey(name);
    keys.set(name, known);
    return known;
  };
}

/** The one option a text names: by its label or an alias, as written, else by the rules of the server; never one of two. */
function idNamed(options: readonly GridOption[], text: string, keyOf: NameKey): string | undefined {
  const key = keyOf(text);
  const readings: ((option: GridOption) => boolean)[] = [
    ({ label }) => label === text,
    ({ aliases = [] }) => aliases.includes(text),
    ({ label, aliases = [] }) => [label, ...aliases].some((name) => keyOf(name) === key),
  ];
  for (const reads of readings) {
    const named = options.filter(reads);
    if (named.length > 0) {
      return named.length === 1 ? named[0]?.value : undefined;
    }
  }
  return undefined;
}

function readBoolean(text: string, language: CellLanguage, keyOf: NameKey): boolean | undefined {
  const word = keyOf(text);
  if (word === keyOf(language.yes) || TRUE_WORDS.includes(word)) {
    return true;
  }
  return word === keyOf(language.no) || FALSE_WORDS.includes(word) ? false : undefined;
}

function readChoices(options: readonly GridOption[], text: string, keyOf: NameKey): readonly string[] | undefined {
  const whole = idNamed(options, text, keyOf); // a name may hold a comma itself
  if (whole !== undefined) {
    return [whole];
  }
  const ids = text.split(SEPARATOR).filter((name) => name !== '').map((name) => idNamed(options, name, keyOf));
  return ids.includes(undefined) ? undefined : [...new Set(ids as string[])];
}

/**
 * W06.2: the value of a text typed or pasted into a cell, in the user's language (`'1.234,5'`, "Ja", the name of a
 * record). What is no value of the column is kept as `InvalidInput`: nothing is guessed and nothing dropped.
 */
export function parseCell<Row>(column: GridColumn<Row>, text: string, language: CellLanguage,
  keyOf: NameKey = nameKeys(), row?: Row, read?: ReadCell): GridValue {
  const trimmed = text.trim();
  const invalid = { invalid: trimmed };
  switch (column.type) {
    case 'text':
      return column.multiline === true ? trimmed.replaceAll('\r\n', '\n') : trimmed.replace(LINE_BREAKS, ' ');
    case 'decimal':
      return trimmed === '' ? '' : parseDecimalInput(language.locale, trimmed) ?? invalid;
    case 'boolean':
      return readBoolean(trimmed, language, keyOf) ?? invalid;
    case 'choice':
      if (trimmed === '') {
        return column.none === undefined ? invalid : '';
      }
      return idNamed(column.options(row, read), trimmed, keyOf) ?? invalid;
    case 'choices':
      return trimmed === '' ? [] : readChoices(column.options(row, read), trimmed, keyOf) ?? invalid;
  }
}

/**
 * W06.2: the cells of a text a spreadsheet puts on the clipboard: rows by line breaks, columns by tabs; a cell with a
 * tab, a line break or a quote inside is in quotes, with its own quotes doubled. The line break after the last row is
 * no row.
 */
export function clipboardCells(text: string): string[][] {
  const rows: string[][] = [[]];
  let cell = '';
  let quoted = false;
  let atStart = true;
  const endCell = (): void => {
    rows.at(-1)?.push(cell);
    cell = '';
    atStart = true;
  };
  for (let index = 0; index < text.length; index += 1) {
    const character = text[index] as string;
    if (quoted) {
      if (character !== '"') {
        cell += character;
      } else if (text[index + 1] === '"') {
        cell += character;
        index += 1;
      } else {
        quoted = false;
      }
    } else if (character === '"' && atStart && isQuotedCell(text, index)) {
      quoted = true;
      atStart = false;
    } else if (character === '\t') {
      endCell();
    } else if (character === '\n' || character === '\r') {
      index += character === '\r' && text[index + 1] === '\n' ? 1 : 0;
      endCell();
      rows.push([]);
    } else {
      cell += character;
      atStart = false;
    }
  }
  if (cell !== '' || !atStart || rows.at(-1)?.length !== 0) {
    endCell();
  } else {
    rows.pop();
  }
  return rows;
}

/** A quote opens a quoted cell only if a closing one ends the cell: `"Extra" fine` is an ordinary text. */
function isQuotedCell(text: string, start: number): boolean {
  for (let index = start + 1; index < text.length; index += 1) {
    if (text[index] === '"') {
      if (text[index + 1] !== '"') {
        return index + 1 === text.length || /[\t\r\n]/.test(text[index + 1] as string);
      }
      index += 1;
    }
  }
  return false;
}
