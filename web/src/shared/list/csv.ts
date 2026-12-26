import { decimalSeparator, isoDateTimeIn, plainDecimal, type Decimal } from '@/shared/format';
import type { CellValue, ColumnType } from './columns';

/**
 * W00.6: the CSV export of a list, made for spreadsheets (Excel, LibreOffice) in the user's language:
 * - separator `;` where the decimal mark is a comma (de), else `,` (en): what a spreadsheet of that language expects;
 * - numbers and prices with the language's decimal mark, no digit groups, no currency, every digit (never rounded);
 * - dates `YYYY-MM-DD`, date-times `YYYY-MM-DD HH:mm` in the installation's time zone: read as dates in every language;
 * - booleans and other texts as shown; UTF-8 with BOM (Excel otherwise misreads umlauts), lines end with CRLF;
 * - fields quoted per RFC 4180 when they contain the separator, a quote or a line break (quotes doubled);
 * - a text cell starting with `=`, `+`, `-`, `@`, tab or CR gets a leading `'`, so a spreadsheet never runs it as a
 *   formula (CSV injection). Numbers, dates and booleans come from the application and are written unchanged.
 */
export interface CsvDialect {
  separator: string;
  decimal: string;
}

export interface CsvContext {
  dialect: CsvDialect;
  /** The installation's time zone (Q-NF-5). */
  timeZone: string;
  /** The texts of `true` and `false` as the list shows them. */
  yes: string;
  no: string;
}

export const CSV_BOM = '\ufeff';
export const CSV_LINE_END = '\r\n';
export const CSV_MIME_TYPE = 'text/csv;charset=utf-8';
const COMMA = ',';
const SEMICOLON = ';';
/** Leading white space does not stop a spreadsheet from reading `  =1+1` as a formula. */
const FORMULA_START = /^(?:[\t\r]|[\s\u00a0\u3000]*[=+\-@\uff1d\uff0b\uff0d\uff20])/;
const NEEDS_QUOTES = /["\r\n]/;
/** Characters not allowed in file names on common systems, and control characters. */
const FILE_NAME_FORBIDDEN = /[\\/:*?"<>|\u0000-\u001f\u007f]/g;

export function csvDialect(locale: string): CsvDialect {
  const decimal = decimalSeparator(locale);
  return { decimal, separator: decimal === COMMA ? SEMICOLON : COMMA };
}

/**
 * A text cell that a spreadsheet would read as formula gets a leading apostrophe: it starts with tab or CR, or its
 * first character after white space is `=`, `+`, `-`, `@` (or their full-width forms, which some spreadsheets read too).
 */
export function neutraliseFormula(text: string): string {
  return FORMULA_START.test(text) ? `'${text}` : text;
}

export function quoteField(text: string, separator: string): string {
  return NEEDS_QUOTES.test(text) || text.includes(separator) ? `"${text.replaceAll('"', '""')}"` : text;
}

/** One cell of the export as text (before quoting). */
export function csvCell(type: ColumnType, value: CellValue, context: CsvContext): string {
  if (value === null || value === undefined || value === '') {
    return '';
  }
  switch (type) {
    case 'number':
    case 'price':
      return plainDecimal(value as Decimal).replace('.', context.dialect.decimal);
    case 'date':
      return String(value);
    case 'dateTime':
      return isoDateTimeIn(context.timeZone, String(value));
    case 'boolean':
      return value === true ? context.yes : context.no;
    case 'text':
      return neutraliseFormula(String(value));
  }
}

/** The whole file: BOM, header, rows; every line ends with CRLF. */
export function csvDocument(header: readonly string[], rows: readonly (readonly string[])[], dialect: CsvDialect):
  string {
  const line = (cells: readonly string[]) => cells.map((cell) => quoteField(cell, dialect.separator))
    .join(dialect.separator) + CSV_LINE_END;
  return CSV_BOM + line(header.map(neutraliseFormula)) + rows.map(line).join('');
}

/** `<list title>-<YYYY-MM-DD>.csv`, without characters a file system rejects. */
export function exportFileName(title: string, date: string): string {
  const name = title.replace(FILE_NAME_FORBIDDEN, '_').trim();
  return `${name}-${date}.csv`;
}

/** Offers a text as a file download (the browser's save dialog or download bar). */
export function downloadText(fileName: string, text: string, mimeType: string): void {
  downloadBlob(fileName, new Blob([text], { type: mimeType }));
}

/** The same for a file the server wrote, byte by byte. */
export function downloadBlob(fileName: string, file: Blob): void {
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.hidden = true;
  document.body.append(link);
  link.click();
  link.remove();
  // Some browsers read the address after the click returns.
  setTimeout(() => URL.revokeObjectURL(url), 0);
}
