/**
 * Q-I18N-6: the only place where numbers, amounts, dates and durations become text, always in the language of the user
 * interface (de: `1.250,5 g`, `18.12.2026`). Components use {@link useFormat}, which binds the current language.
 */

/** A decimal as the API sends it: JSON number, or a decimal string to keep every digit. */
export type Decimal = number | `${number}`;

/** Amounts carry up to four decimal places (DECIMAL(15,4)). */
const AMOUNT_MAX_FRACTION_DIGITS = 4;
const SECONDS_PER_MINUTE = 60;
const SECONDS_PER_HOUR = 3600;
const SECONDS_PER_DAY = 86400;
const LOCAL_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;
/** Local dates are formatted in UTC so that no time zone can move them to another day. */
const UTC = 'UTC';

const cache = new Map<string, Intl.NumberFormat | Intl.DateTimeFormat | Intl.RelativeTimeFormat>();

function cached<T extends Intl.NumberFormat | Intl.DateTimeFormat | Intl.RelativeTimeFormat>(key: string,
  create: () => T): T {
  const existing = cache.get(key);
  if (existing !== undefined) {
    return existing as T;
  }
  const created = create();
  cache.set(key, created);
  return created;
}

export function formatNumber(locale: string, value: Decimal, maximumFractionDigits = AMOUNT_MAX_FRACTION_DIGITS):
  string {
  return cached(`number|${locale}|${maximumFractionDigits}`,
    () => new Intl.NumberFormat(locale, { maximumFractionDigits })).format(value);
}

/** An amount with its unit symbol: `1.250,5 g`. The symbol is user data (Q-I18N-7) and is not translated. */
export function formatAmount(locale: string, value: Decimal, unit: string): string {
  return `${formatNumber(locale, value)}\u00a0${unit}`;
}

/** A calendar date (`YYYY-MM-DD` from the API, or a Date): `18.12.2026` in German. */
export function formatDate(locale: string, date: string | Date): string {
  return cached(`date|${locale}`, () => new Intl.DateTimeFormat(locale, {
    year: 'numeric', month: '2-digit', day: '2-digit', timeZone: UTC,
  })).format(typeof date === 'string' ? parseLocalDate(date) : utcDateOf(date));
}

/** A point in time (ISO-8601 instant from the API) in the given time zone, by default the browser's. */
export function formatDateTime(locale: string, instant: string | Date, timeZone?: string): string {
  return cached(`dateTime|${locale}|${timeZone ?? ''}`, () => new Intl.DateTimeFormat(locale, {
    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
    ...(timeZone === undefined ? {} : { timeZone }),
  })).format(typeof instant === 'string' ? new Date(instant) : instant);
}

/**
 * A waiting time from now (`in 5 minutes`, `in 5 Minuten`): seconds below a minute, then whole minutes, hours or days,
 * always rounded up so that the user never tries too early.
 */
export function formatRelativeDuration(locale: string, seconds: number): string {
  const format = cached(`relative|${locale}`, () => new Intl.RelativeTimeFormat(locale, { numeric: 'always' }));
  if (seconds < SECONDS_PER_MINUTE) {
    return format.format(Math.max(0, Math.ceil(seconds)), 'second');
  }
  if (seconds < SECONDS_PER_HOUR) {
    return format.format(Math.ceil(seconds / SECONDS_PER_MINUTE), 'minute');
  }
  if (seconds < SECONDS_PER_DAY) {
    return format.format(Math.ceil(seconds / SECONDS_PER_HOUR), 'hour');
  }
  return format.format(Math.ceil(seconds / SECONDS_PER_DAY), 'day');
}

function parseLocalDate(value: string): Date {
  const parts = LOCAL_DATE.exec(value);
  if (parts === null) {
    throw new RangeError(`Not a date (YYYY-MM-DD): ${value}`);
  }
  return new Date(Date.UTC(Number(parts[1]), Number(parts[2]) - 1, Number(parts[3])));
}

/** The calendar day a Date shows in the browser, as UTC midnight (formatted in UTC). */
function utcDateOf(date: Date): Date {
  return new Date(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()));
}
