import type { LocalTime } from './clock';
import type { Language } from './texts';

/**
 * How numbers and dates look in each language (Q-I18N-6), written down here on purpose: neither the application's
 * formatter nor `Intl`, which it uses, may decide what a test expects.
 */
const FORMATS: Record<Language, {
  group: string; decimal: string; date: (day: string, month: string, year: string) => string;
  time: (hour: string, minute: string) => string;
}> = {
  de: { group: '.', decimal: ',', date: (day, month, year) => `${day}.${month}.${year}`,
    time: (hour, minute) => `${hour}:${minute}` },
  en: { group: ',', decimal: '.', date: (day, month, year) => `${month}/${day}/${year}`, time: timeOfTwelveHours },
};
const NOON = 12;
const TWO_DIGITS = 2;
const CENT_DIGITS = 2;
/** As many as a price has; what a calculation of a test adds beyond them is no part of it. */
const PRICE_DIGITS = 4;
const THOUSANDS = /\B(?=(\d{3})+$)/g;

/** `1234.5` as `1.234,5` in German and `1,234.5` in English. */
export function numberIn(language: Language, value: number): string {
  const { group, decimal } = FORMATS[language];
  const [whole = '', fraction] = String(value).split('.');
  const grouped = whole.replace(THOUSANDS, group);
  return fraction === undefined ? grouped : grouped + decimal + fraction;
}

/** A price in euros, the currency of a fresh installation: `1.5` as `1,50 €` in German and `€1.50` in English. */
export function priceIn(language: Language, value: number): string {
  const [whole = '', cents = ''] = String(Number(Math.abs(value).toFixed(PRICE_DIGITS))).split('.');
  const sign = value < 0 ? '-' : '';
  const amount = numberIn(language, Number(whole)) + FORMATS[language].decimal + cents.padEnd(CENT_DIGITS, '0');
  return language === 'de' ? `${sign}${amount} €` : `${sign}€${amount}`;
}

/** The date `YYYY-MM-DD` as `04.03.2026` in German and `03/04/2026` in English. */
export function dateIn(language: Language, date: string): string {
  const [year = '', month = '', day = ''] = date.split('-');
  return FORMATS[language].date(day, month, year);
}

function timeOfTwelveHours(hour: string, minute: string): string {
  const shown = String(Number(hour) % NOON || NOON).padStart(TWO_DIGITS, '0');
  return `${shown}:${minute} ${Number(hour) < NOON ? 'AM' : 'PM'}`;
}

/** Date and time of day as `04.03.2026, 15:07` in German and `03/04/2026, 03:07 PM` in English. */
export function dateTimeIn(language: Language, { date, time }: LocalTime): string {
  const [hour = '', minute = ''] = time.split(':');
  return `${dateIn(language, date)}, ${FORMATS[language].time(hour, minute)}`;
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

/** The date `YYYY-MM-DD` in a mail of the server: as on the pages in German, `Mar 4, 2026` in English. */
export function mailDateIn(language: Language, date: string): string {
  if (language === 'de') {
    return dateIn(language, date);
  }
  const [year = '', month = '', day = ''] = date.split('-');
  return `${MONTHS[Number(month) - 1] ?? ''} ${Number(day)}, ${year}`;
}

const DAY_IN_MILLISECONDS = 86_400_000;
const ISO_DATE_LENGTH = 10;

/** The day so many days after `date`, both `YYYY-MM-DD`; before it with a negative number. */
export function daysAfter(date: string, days: number): string {
  return new Date(Date.parse(date) + days * DAY_IN_MILLISECONDS).toISOString().slice(0, ISO_DATE_LENGTH);
}

/** `YYYY-MM-DD`: from two days on in the past in every time zone, and never today in one. */
export function daysAgo(days: number): string {
  return daysAfter(new Date().toISOString().slice(0, ISO_DATE_LENGTH), -days);
}
