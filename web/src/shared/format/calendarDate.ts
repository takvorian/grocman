/**
 * Dates as the API takes them (`YYYY-MM-DD`): a real calendar date between 1900-01-01 and 9999-12-31, the range every
 * database stores unchanged (CLAUDE.md, `TimePrecision`). One check for list filters, stored views and date fields.
 */
export const MIN_DATE = '1900-01-01';
export const MAX_DATE = '9999-12-31';

import { dateIn } from './formatters';

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;
const MS_PER_DAY = 86_400_000;
/** Any locale with Latin digits: only the numeric parts are read. */
const NUMERIC_LOCALE = 'en-US';
const FIRST_MONTH = 1;
const LAST_MONTH = 12;

function daysIn(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

/** A day there is, whatever its year. */
export function isExistingDate(value: unknown): value is string {
  const match = typeof value === 'string' ? ISO_DATE.exec(value) : null;
  if (match === null) {
    return false;
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  return month >= FIRST_MONTH && month <= LAST_MONTH && day >= 1 && day <= daysIn(year, month);
}

export const isCalendarDate = (value: unknown): value is string => isExistingDate(value) && value >= MIN_DATE && value <= MAX_DATE;

/** A range of calendar dates; `''` leaves an end open. Valid when both ends are dates or open and `from` ≤ `to`. */
export function isDateRange(from: unknown, to: unknown): boolean {
  const end = (value: unknown) => value === '' || isCalendarDate(value);
  return end(from) && end(to) && (from === '' || to === '' || (from) <= (to));
}

/** How far the wall clock of a time zone is ahead of UTC at an instant (ms). */
function zoneOffset(timeZone: string, instant: number): number {
  const parts = new Intl.DateTimeFormat(NUMERIC_LOCALE, { timeZone, hourCycle: 'h23', year: 'numeric',
    month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric' }).formatToParts(instant);
  const part = (type: Intl.DateTimeFormatPartTypes) => Number(parts.find((entry) => entry.type === type)?.value);
  const wall = Date.UTC(part('year'), part('month') - 1, part('day'), part('hour'), part('minute'), part('second'));
  return wall - Math.floor(instant / 1000) * 1000;
}

const LOCAL_DATE_TIME = /^(\d{4}-\d{2}-\d{2})T([01]\d|2[0-3]):[0-5]\d$/;

/** A date and a time of day without a zone, as a `datetime-local` input gives them: `YYYY-MM-DDTHH:MM`. */
export function isLocalDateTime(value: unknown): value is string {
  const match = typeof value === 'string' ? LOCAL_DATE_TIME.exec(value) : null;
  return match !== null && isCalendarDate(match[1]);
}

/**
 * Q-NF-5: the instant at which the clocks of a time zone show a local date and time ({@link isLocalDateTime}). A time that
 * occurs twice (the end of summer time) is one of the two; one that is skipped is moved by the skipped hour.
 */
export function instantOf(timeZone: string, localDateTime: string): Date {
  const asUtc = Date.parse(`${localDateTime}:00Z`);
  const first = asUtc - zoneOffset(timeZone, asUtc);
  return new Date(asUtc - zoneOffset(timeZone, first));
}

/** The first instant of a calendar date in a time zone (midnight; where midnight is skipped, the first hour after). */
export function startOfDay(timeZone: string, date: string): Date {
  const midnightUtc = Date.parse(`${date}T00:00:00Z`);
  const first = midnightUtc - zoneOffset(timeZone, midnightUtc);
  const second = midnightUtc - zoneOffset(timeZone, first);
  return new Date(dateIn(timeZone, new Date(second)) === date ? second : first);
}

/**
 * W00.6, Q-NF-5: a range of days (inclusive, `''` open) as instants for an API that filters points in time:
 * `[from 00:00, the day after to 00:00)` in the installation's time zone, as ISO strings; an open end stays absent.
 */
export function dayRangeInstants(timeZone: string, from: string, to: string): { from?: string; before?: string } {
  const dayAfter = (date: string) => new Date(Date.parse(`${date}T00:00:00Z`) + MS_PER_DAY).toISOString().slice(0, 10);
  return {
    ...(from === '' ? {} : { from: startOfDay(timeZone, from).toISOString() }),
    ...(to === '' || to === MAX_DATE ? {} : { before: startOfDay(timeZone, dayAfter(to)).toISOString() }),
  };
}
