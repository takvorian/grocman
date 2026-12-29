import { decimalToInput, formatDate, isCalendarDate, isCanonicalDecimal, isDateOutOfRange, parseDateInput, parseDecimalInput } from '@/shared/format';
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
/**
 * One of several choices in a cell of the clipboard, up to the separator: a name in quotes, with its own quotes doubled,
 * or any other text. A quote opens a name only if a closing one ends it.
 */
const CHOICE = /\s*(?:"((?:[^"]|"")+)"\s*(?=[,;]|$)|[^,;]*)([,;]|$)/gy;
/** What would end the name of a choice, or open a quoted one. */
const CHOICE_NEEDS_QUOTES = /[,;"]/;
const LINE_BREAKS = /\s*[\r\n\t]+\s*/g;

/** The text of a cell as it is edited: decimals in the language without groups, dates as it writes them, choices by their names. */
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
  if (column.type === 'date') {
    return isCalendarDate(value) ? formatDate(language.locale, value) : value;
  }
  return column.type === 'decimal' && isCanonicalDecimal(value) ? decimalToInput(language.locale, value) : value;
}

/** W06.2: the same for the clipboard, which `parseCell` reads back as it was: a name with a separator is in quotes. */
export function copiedText<Row>(column: GridColumn<Row>, value: GridValue, language: CellLanguage, row?: Row): string {
  return column.type === 'choices' && typeof value === 'object' && !isInvalidInput(value)
    ? value.map((id) => column.labelOf(id, row)).map((name) => (CHOICE_NEEDS_QUOTES.test(name) ? quoted(name) : name)).join(', ')
    : inputText(column, value, language, row);
}

function quoted(text: string): string {
  return `"${text.replaceAll('"', '""')}"`;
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

type Reading = (option: GridOption) => boolean;

/** How a text names an option: by its label or an alias, as written, else by the rules of the server. */
function namedBy(text: string, keyOf: NameKey): Reading[] {
  const key = keyOf(text);
  return [
    ({ label }) => label === text,
    ({ aliases = [] }) => aliases.includes(text),
    ({ label, aliases = [] }) => [label, ...aliases].some((name) => keyOf(name) === key),
  ];
}

/**
 * W06.1: the options a typed text can mean, the one it names first (as a pasted text is read), then those that begin
 * with it, then those that contain it; each in the order of the list.
 */
export function matchingOptions(options: readonly GridOption[], text: string, keyOf: NameKey): readonly GridOption[] {
  const typed = text.trim();
  if (typed === '') {
    return options;
  }
  const key = keyOf(typed);
  const keys = ({ label, aliases = [] }: GridOption): string[] => [label, ...aliases].map(keyOf);
  const readings: Reading[] = [...namedBy(typed, keyOf),
    (option) => keys(option).some((name) => name.startsWith(key)),
    (option) => keys(option).some((name) => name.includes(key))];
  return options.map((option) => ({ option, rank: readings.findIndex((reads) => reads(option)) }))
    .filter(({ rank }) => rank >= 0).sort((left, right) => left.rank - right.rank).map(({ option }) => option);
}

/** The one option a text names, by what it is called now or was called in another state; never one of two. */
export function idNamed(options: readonly GridOption[], text: string, keyOf: NameKey): string | undefined {
  const key = keyOf(text);
  const before: Reading = ({ otherLabels = [] }) => otherLabels.some((name) => keyOf(name) === key);
  for (const reads of [...namedBy(text, keyOf), before]) {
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

/**
 * The choices a text names. Every separator outside quotes divides it; only where that leaves a part without a name can
 * a longer part be one (`Salt, fine`).
 */
function readChoices(options: readonly GridOption[], text: string, keyOf: NameKey): readonly string[] | undefined {
  const parts = [...text.matchAll(CHOICE)].map(({ 0: whole, 1: name, 2: separator = '', index }) => ({ start: index,
    end: index + whole.length - separator.length, name: name?.replaceAll('""', '"') }))
    .filter(({ start, end }) => text.slice(start, end).trim() !== '');
  const hopeless = new Set<number>();

  function from(first: number): readonly string[] | undefined {
    const part = parts[first];
    if (part === undefined || hopeless.has(first)) {
      return part === undefined ? [] : undefined;
    }
    for (let last = first; last === first || (part.name === undefined && parts[last]?.name === undefined
      && last < parts.length); last += 1) {
      const id = idNamed(options, part.name ?? text.slice(part.start, parts[last]?.end).trim(), keyOf);
      const rest = id === undefined ? undefined : from(last + 1);
      if (id !== undefined && rest !== undefined) {
        return [id, ...rest];
      }
    }
    hopeless.add(first);
    return undefined;
  }
  const ids = from(0);
  return ids === undefined ? undefined : [...new Set(ids)];
}

/** A date typed or pasted; one the application cannot store is told apart from what is no date. */
export function readDate(locale: string, text: string): GridValue {
  const trimmed = text.trim();
  return trimmed === '' ? '' : parseDateInput(locale, trimmed)
    ?? { invalid: trimmed, ...(isDateOutOfRange(locale, trimmed) ? { outOfRange: true } : {}) };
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
    case 'date':
      return readDate(language.locale, trimmed);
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

/** What would end a cell of the clipboard, or open a quoted one. */
const NEEDS_QUOTES = /[\t\r\n"]/;

/** W06.2: a cell as spreadsheets put it on the clipboard, read back by `clipboardCells`; an empty one is an empty line. */
export function clipboardText(cell: string): string {
  if (cell === '') {
    return '\n';
  }
  return NEEDS_QUOTES.test(cell) ? quoted(cell) : cell;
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
