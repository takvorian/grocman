import { describe, expect, it } from 'vitest';
import {
  CSV_BOM, csvCell, csvDialect, csvDocument, exportFileName, neutraliseFormula, quoteField, type CsvContext,
} from './csv';

function context(locale: string): CsvContext {
  return { dialect: csvDialect(locale), timeZone: 'Europe/Berlin', yes: locale === 'de' ? 'Ja' : 'Yes',
    no: locale === 'de' ? 'Nein' : 'No' };
}

describe('CSV export format (W00.6)', () => {
  it('W00.6: the dialect follows the language: de ";" and ",", en "," and "."', () => {
    expect(csvDialect('de')).toEqual({ separator: ';', decimal: ',' });
    expect(csvDialect('en')).toEqual({ separator: ',', decimal: '.' });
  });

  it('W00.6: RFC 4180 quoting only where needed, quotes doubled', () => {
    expect(quoteField('plain', ';')).toBe('plain');
    expect(quoteField('a;b', ';')).toBe('"a;b"');
    expect(quoteField('a,b', ';')).toBe('a,b');
    expect(quoteField('say "hi"', ',')).toBe('"say ""hi"""');
    expect(quoteField('two\nlines', ',')).toBe('"two\nlines"');
    expect(quoteField('cr\rhere', ',')).toBe('"cr\rhere"');
  });

  it('W00.6: text that a spreadsheet would run as a formula is neutralised', () => {
    for (const dangerous of ['=1+1', '+1', '-1', '@SUM(A1)', '\tx', '\rx', ' =1+1', '\u00a0 @x', '\n-1', '\uff1d1']) {
      expect(neutraliseFormula(dangerous)).toBe(`'${dangerous}`);
    }
    expect(neutraliseFormula('a=1')).toBe('a=1');
    expect(neutraliseFormula(' a-1')).toBe(' a-1');
    expect(csvCell('text', '=HYPERLINK("x")', context('en'))).toBe('\'=HYPERLINK("x")');
  });

  it('W00.6: numbers keep every digit with the language\'s decimal mark; negatives are numbers, not formulas', () => {
    expect(csvCell('number', 1234.5, context('de'))).toBe('1234,5');
    expect(csvCell('number', -2.25, context('de'))).toBe('-2,25');
    expect(csvCell('number', '1234567.1234', context('en'))).toBe('1234567.1234');
    expect(csvCell('price', 0.1234, context('de'))).toBe('0,1234');
    expect(csvCell('number', 1e-7, context('en'))).toBe('0.0000001');
  });

  it('W00.6: dates as YYYY-MM-DD and date-times in the installation time zone, booleans as shown, empty as empty',
    () => {
      expect(csvCell('date', '2026-12-18', context('de'))).toBe('2026-12-18');
      expect(csvCell('dateTime', '2026-12-18T23:30:00Z', context('de'))).toBe('2026-12-19 00:30');
      expect(csvCell('dateTime', '2026-07-01T09:05:00Z', { ...context('en'), timeZone: 'UTC' })).toBe('2026-07-01 09:05');
      expect(csvCell('boolean', true, context('de'))).toBe('Ja');
      expect(csvCell('boolean', false, context('en'))).toBe('No');
      expect(csvCell('number', null, context('en'))).toBe('');
      expect(csvCell('text', undefined, context('en'))).toBe('');
    });

  it('W00.6: the document has a BOM, a header and CRLF after every line', () => {
    const text = csvDocument(['Name', 'Menge'], [['Käse; alt', '1,5'], ['Brot', '']], csvDialect('de'));
    expect(text).toBe(`${CSV_BOM}Name;Menge\r\n"Käse; alt";1,5\r\nBrot;\r\n`);
  });

  it('W00.6: the file name comes from the list title and the date, without characters file systems reject', () => {
    expect(exportFileName('Users & roles', '2026-12-20')).toBe('Users & roles-2026-12-20.csv');
    expect(exportFileName('a/b:c*?"<>|', '2026-12-20')).toBe('a_b_c______-2026-12-20.csv');
  });
});
