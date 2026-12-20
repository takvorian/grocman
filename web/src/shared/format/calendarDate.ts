/**
 * Dates as the API takes them (`YYYY-MM-DD`): a real calendar date between 1900-01-01 and 9999-12-31, the range every
 * database stores unchanged (CLAUDE.md, `TimePrecision`). One check for list filters, stored views and date fields.
 */
export const MIN_DATE = '1900-01-01';
export const MAX_DATE = '9999-12-31';

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;
const FIRST_MONTH = 1;
const LAST_MONTH = 12;

function daysIn(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

export function isCalendarDate(value: unknown): value is string {
  const match = typeof value === 'string' ? ISO_DATE.exec(value) : null;
  if (match === null) {
    return false;
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  return month >= FIRST_MONTH && month <= LAST_MONTH && day >= 1 && day <= daysIn(year, month)
    && (value as string) >= MIN_DATE && (value as string) <= MAX_DATE;
}

/** A range of calendar dates; `''` leaves an end open. Valid when both ends are dates or open and `from` ≤ `to`. */
export function isDateRange(from: unknown, to: unknown): boolean {
  const end = (value: unknown) => value === '' || isCalendarDate(value);
  return end(from) && end(to) && (from === '' || to === '' || (from as string) <= (to as string));
}
