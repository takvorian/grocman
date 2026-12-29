import type { Language } from './texts';

/** What separates the fields of an exported file (W00.6). */
const SEPARATORS: Record<Language, string> = { de: ';', en: ',' };
const BYTE_ORDER_MARK = '\uFEFF';
const LINE_END = '\r\n';

/** The fields of a line; a quoted one may hold the separator and doubled quotes. */
function fieldsOf(line: string, separator: string): string[] {
  const fields: string[] = [];
  let field = '';
  let isQuoted = false;
  for (const character of line) {
    if (character === '"') {
      isQuoted = !isQuoted;
    }

    if (character === separator && !isQuoted) {
      fields.push(field);
      field = '';
    } else {
      field += character;
    }
  }
  return [...fields, field].map((text) => (text.startsWith('"') ? text.slice(1, -1).replaceAll('""', '"') : text));
}

/** The lines of an exported file without line breaks in its fields, each by the heads of the columns. */
export function csvRecords(file: string, language: Language): Record<string, string>[] {
  if (!file.startsWith(BYTE_ORDER_MARK) || !file.endsWith(LINE_END)) {
    throw new Error('An exported file begins with a byte order mark and ends with a line end (W00.6)');
  }
  const [heads = [], ...records] = file.slice(BYTE_ORDER_MARK.length, -LINE_END.length).split(LINE_END)
    .map((line) => fieldsOf(line, SEPARATORS[language]));
  return records.map((fields) => {
    if (fields.length !== heads.length) {
      throw new Error(`A line has ${fields.length} fields for ${heads.length} columns: ${fields.join(' | ')}`);
    }
    return Object.fromEntries(heads.map((head, index) => [head, fields[index] ?? '']));
  });
}
