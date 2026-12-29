import { isCalendarDate, isExistingDate } from './calendarDate';

type DatePart = 'day' | 'month' | 'year';

/** How a language writes a date in numbers: the order of its parts and what stands between them. */
interface DateNotation {
  readonly order: readonly DatePart[];
  readonly separator: string;
}

/** Any day: only the order of its parts is read. */
const SAMPLE = new Date(Date.UTC(2031, 10, 22));
const PARTS: readonly string[] = ['day', 'month', 'year'] satisfies DatePart[];
const SHORT_YEAR_LENGTH = 2;
const YEAR_LENGTH = 4;
/** A short year is one of this century: dates of stock lie near the present. */
const CENTURY = '20';
const NUMBER = /^\d{1,4}$/;

const notations = new Map<string, DateNotation>();

function notationOf(locale: string): DateNotation {
  const known = notations.get(locale);
  if (known !== undefined) {
    return known;
  }
  const parts = new Intl.DateTimeFormat(locale, { year: 'numeric', month: '2-digit', day: '2-digit', timeZone: 'UTC' })
    .formatToParts(SAMPLE);
  const notation = { order: parts.map(({ type }) => type).filter((type): type is DatePart => PARTS.includes(type)),
    separator: parts.find(({ type }) => type === 'literal')?.value.trim() ?? '' };
  notations.set(locale, notation);
  return notation;
}

/** The day a text names, whatever its year; `undefined`: it names none. */
function readDate(locale: string, text: string): string | undefined {
  const trimmed: string = text.trim();
  const asIs: unknown = trimmed;
  if (isExistingDate(asIs)) {
    return asIs;
  }
  const { order, separator } = notationOf(locale);
  const numbers = separator === '' ? [] : trimmed.split(separator).map((part) => part.trim());
  if (numbers.length !== order.length || !numbers.every((part) => NUMBER.test(part))) {
    return undefined;
  }
  const partOf = (part: DatePart): string => numbers[order.indexOf(part)] ?? '';
  const year = partOf('year').length === SHORT_YEAR_LENGTH ? CENTURY + partOf('year') : partOf('year');
  const date = [year, partOf('month').padStart(2, '0'), partOf('day').padStart(2, '0')].join('-');
  return year.length === YEAR_LENGTH && isExistingDate(date) ? date : undefined;
}

/**
 * A date typed or pasted as the language writes it (`9.1.27`, `01/09/2027`), or as `YYYY-MM-DD`: the calendar date, or
 * `undefined` for anything else. The order of day and month is that of the language, never guessed.
 */
export function parseDateInput(locale: string, text: string): string | undefined {
  const date = readDate(locale, text);
  return isCalendarDate(date) ? date : undefined;
}

/** The text names a day there is, but none the application stores (`01/01/1899`). */
export function isDateOutOfRange(locale: string, text: string): boolean {
  const date = readDate(locale, text);
  return date !== undefined && !isCalendarDate(date);
}
