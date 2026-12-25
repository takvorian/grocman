import type { Language } from './texts';

/**
 * How numbers and dates look in each language (Q-I18N-6), written down here on purpose: neither the application's
 * formatter nor `Intl`, which it uses, may decide what a test expects.
 */
const FORMATS: Record<Language, { group: string; decimal: string; date: (day: string, month: string, year: string) => string }> = {
  de: { group: '.', decimal: ',', date: (day, month, year) => `${day}.${month}.${year}` },
  en: { group: ',', decimal: '.', date: (day, month, year) => `${month}/${day}/${year}` },
};
const THOUSANDS = /\B(?=(\d{3})+$)/g;

/** `1234.5` as `1.234,5` in German and `1,234.5` in English. */
export function numberIn(language: Language, value: number): string {
  const { group, decimal } = FORMATS[language];
  const [whole = '', fraction] = String(value).split('.');
  const grouped = whole.replace(THOUSANDS, group);
  return fraction === undefined ? grouped : grouped + decimal + fraction;
}

/** The date `YYYY-MM-DD` as `04.03.2026` in German and `03/04/2026` in English. */
export function dateIn(language: Language, date: string): string {
  const [year = '', month = '', day = ''] = date.split('-');
  return FORMATS[language].date(day, month, year);
}
