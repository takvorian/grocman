import { describe, expect, it } from 'vitest';
import { formatDate } from './formatters';
import { isDateOutOfRange, parseDateInput } from './dateInput';

describe('dates typed or pasted into a cell (W06.2, Q-I18N-6)', () => {
  it('Q-I18N-6: are read as the language writes them, and as YYYY-MM-DD in any', () => {
    expect(parseDateInput('de', ' 9.1.2027 ')).toBe('2027-01-09');
    expect(parseDateInput('de', '09.01.27')).toBe('2027-01-09');
    expect(parseDateInput('en', '1/9/2027')).toBe('2027-01-09');
    for (const locale of ['de', 'en', 'fr', 'sv']) {
      expect(parseDateInput(locale, formatDate(locale, '2027-01-09')), locale).toBe('2027-01-09');
      expect(parseDateInput(locale, '2027-01-09'), locale).toBe('2027-01-09');
    }
  });

  it('W06.2: nothing is guessed: another notation, a day that does not exist and a part are no date', () => {
    for (const text of ['01/09/2027', '31.2.2027', '9.1.', '9.1.027', 'tomorrow', '', '9.13.2027', '9.1.2027.', '1.1.0999']) {
      expect(parseDateInput('de', text), text).toBeUndefined();
    }
    expect(parseDateInput('en', '29.12.2026')).toBeUndefined();
    expect(parseDateInput('en', '29/12/2026')).toBeUndefined();
  });

  it('W06.2: a day outside 1900 to 9999 is no date to store, but told apart from what is no date', () => {
    for (const text of ['01/01/1899', '12/31/1899', '1899-12-31']) {
      expect(parseDateInput('en', text), text).toBeUndefined();
      expect(isDateOutOfRange('en', text), text).toBe(true);
    }
    for (const text of ['01/01/1900', '12/31/9999', '02/30/1899', 'soon', '']) {
      expect(isDateOutOfRange('en', text), text).toBe(false);
    }
  });
});
