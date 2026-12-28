import { isCalendarDate, isCanonicalDecimal, isDateRange } from '@/shared/format';
import type { TextKey } from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';

/**
 * W00.6, Q-UX-2: the filters a list declares. Each kind has its value type, an empty value ("no filter"), its control
 * (rendered by the list) and the rules for restoring a remembered value. A new kind is added here and in
 * ListFilters.vue.
 */

/** A date range of `YYYY-MM-DD` dates; `''` leaves that end open. */
export interface DateRange {
  from: string;
  to: string;
}

interface FilterBase<Kind extends string, Value> {
  kind: Kind;
  label: TextKey;
  /** The value meaning "no filter"; a filter with this value is not sent and not remembered. */
  empty: Value;
  /**
   * Whether the filter is there (default: yes), for one whose choices need a permission of their own: without it there is no
   * control, and a remembered value neither narrows the list nor is kept.
   */
  offered?: () => boolean;
}

/** For the filters whose value is the id of a record. */
interface RecordChoice {
  /**
   * A choice filter that has it takes nothing but the id of a record from an address or the remembered view.
   *
   * Whether the user may read the records to choose from (default: yes). Without it nothing is offered or read, but a record the
   * address names or that is remembered still narrows the list: it is shown by its number and can be removed.
   */
  choosable?: () => boolean;
}

export function isChoosable(filter: ListFilter): boolean {
  return (filter.kind !== 'choice' && filter.kind !== 'record') || (filter.choosable?.() ?? true);
}

export function isOffered(filter: ListFilter): boolean {
  return filter.offered?.() ?? true;
}

/** Free text, sent after a short pause in typing. */
export interface TextFilter extends FilterBase<'text', string> {
  maxLength: number;
}

/** One of several values; `''` = all. Options are read when shown, so they may load later or follow the language. */
export interface ChoiceFilter extends FilterBase<'choice', string>, RecordChoice {
  options: () => readonly ChoiceOption[];
  /** Whether `options` are all there are (default: yes); until then a chosen value that is not among them is kept. */
  complete?: () => boolean;
}

/** Yes, no or either (`null`). */
export interface BooleanFilter extends FilterBase<'boolean', boolean | null> {
  yes: TextKey;
  no: TextKey;
}

export type DateRangeFilter = FilterBase<'dateRange', DateRange>;

/** Any of several values (`[]` = all), in the order of the options; options as for `choice`. */
export interface MultiChoiceFilter extends FilterBase<'multiChoice', readonly string[]> {
  options: () => readonly ChoiceOption[];
  /** Whether `options` are all there are (default: yes); until then a chosen value that is not among them is kept. */
  complete?: () => boolean;
  /** The few choices stand open side by side on a line of their own (W03.1: the status with its counters), not folded. */
  open?: boolean;
}

/** A range of numbers as canonical decimals (`'1.5'`, typed in the user's language); `''` leaves an end open. */
export interface NumberRange {
  min: string;
  max: string;
}

export interface NumberRangeFilter extends FilterBase<'numberRange', NumberRange> {
  fractionDigits: number;
}

/** The records found by a search and how many there are in all. */
export interface FoundRecords {
  records: readonly ChoiceOption[];
  total: number;
}

/**
 * One record of a kind too numerous for a list of all (a product): found by typing a part of its name; the value is its id,
 * `''` = all. Pass `signal` to the API calls.
 */
export interface RecordFilter extends FilterBase<'record', string>, RecordChoice {
  search(text: string, signal: AbortSignal): Promise<FoundRecords>;
  /** The name of a record known only by its id: a remembered or preset one. */
  nameOf(id: string, signal: AbortSignal): Promise<string>;
}

export type ListFilter = TextFilter | ChoiceFilter | BooleanFilter | DateRangeFilter | MultiChoiceFilter
  | NumberRangeFilter | RecordFilter;
export type FilterDefinitions = Record<string, ListFilter>;
export type FilterValue<F extends ListFilter> = F['empty'];
export type FilterValues<F extends FilterDefinitions> = { [K in keyof F]: FilterValue<F[K]> };

/** Upper length of a text filter by default (the API's search parameters take 100 characters). */
export const TEXT_FILTER_MAX_LENGTH = 100;

export function textFilter(label: TextKey, maxLength = TEXT_FILTER_MAX_LENGTH): TextFilter {
  return { kind: 'text', label, empty: '', maxLength };
}

export function choiceFilter(label: TextKey, options: () => readonly ChoiceOption[]): ChoiceFilter {
  return { kind: 'choice', label, empty: '', options };
}

/** `yes`/`no` name the two values for this filter, e.g. "active" / "inactive". */
export function booleanFilter(label: TextKey, labels: { yes: TextKey; no: TextKey }): BooleanFilter {
  return { kind: 'boolean', label, empty: null, ...labels };
}

export function dateRangeFilter(label: TextKey): DateRangeFilter {
  return { kind: 'dateRange', label, empty: { from: '', to: '' } };
}

export function multiChoiceFilter(label: TextKey, options: () => readonly ChoiceOption[],
  { open = false }: { open?: boolean } = {}): MultiChoiceFilter {
  return { kind: 'multiChoice', label, empty: [], options, open };
}

/** `fractionDigits`: the most decimals the ends take (0 for whole numbers). */
export function numberRangeFilter(label: TextKey, fractionDigits: number): NumberRangeFilter {
  return { kind: 'numberRange', label, empty: { min: '', max: '' }, fractionDigits };
}

export function recordFilter(label: TextKey, reading: Pick<RecordFilter, 'search' | 'nameOf'>): RecordFilter {
  return { kind: 'record', label, empty: '', ...reading };
}

const RECORD_ID = /^[1-9]\d*$/;

/** The id of a record as a text: canonical, and a number JavaScript holds exactly. */
export function isRecordId(value: unknown): value is string {
  return typeof value === 'string' && RECORD_ID.test(value) && Number.isSafeInteger(Number(value));
}

export function isEmptyFilterValue(filter: ListFilter, value: unknown): boolean {
  switch (filter.kind) {
    case 'dateRange': {
      const range = value as DateRange;
      return range.from === '' && range.to === '';
    }
    case 'numberRange': {
      const range = value as NumberRange;
      return range.min === '' && range.max === '';
    }
    case 'multiChoice':
      return (value as readonly string[]).length === 0;
    default:
      return value === filter.empty;
  }
}

/** Copies a value, so that the empty value of a definition is never changed through a list's state. */
export function copyFilterValue<V>(value: V): V {
  if (Array.isArray(value)) {
    return [...(value as unknown[])] as V;
  }
  return (typeof value === 'object' && value !== null ? { ...value } : value);
}

function isNumberEnd(value: unknown, fractionDigits: number): value is string {
  return value === '' || (isCanonicalDecimal(value) && (value.split('.')[1]?.length ?? 0) <= fractionDigits);
}

/** Valid when both ends are numbers with at most `fractionDigits` decimals (or open) and `min` ≤ `max`. */
export function isNumberRange(range: Partial<NumberRange> | null, fractionDigits: number): range is NumberRange {
  return range !== null && isNumberEnd(range.min, fractionDigits) && isNumberEnd(range.max, fractionDigits)
    && (range.min === '' || range.max === '' || Number(range.min) <= Number(range.max));
}

/** Why a number range sends nothing, for its control: `min`/`max` is no number, or `min` is above `max`. */
export function numberRangeProblem(range: NumberRange, fractionDigits: number): 'min' | 'max' | 'order' | undefined {
  if (!isNumberEnd(range.min, fractionDigits)) {
    return 'min';
  }
  if (!isNumberEnd(range.max, fractionDigits)) {
    return 'max';
  }
  return isNumberRange(range, fractionDigits) ? undefined : 'order';
}

function knownChoices(options: readonly ChoiceOption[], stored: readonly unknown[]): string[] | undefined {
  if (!stored.every((value) => typeof value === 'string')) {
    return undefined;
  }
  return options.length === 0 ? [...stored] as string[]
    : options.map((option) => option.value).filter((value) => stored.includes(value));
}

/**
 * The value the list sends and remembers: a date range with an invalid end (no calendar date, outside 1900–9999) or
 * with `from` after `to` sends nothing (the control shows why); every other kind as it is.
 */
export function effectiveFilterValue(filter: ListFilter, value: unknown): unknown {
  if (!isOffered(filter)) {
    return filter.empty;
  }
  if (filter.kind === 'dateRange') {
    const range = value as DateRange;
    return isDateRange(range.from, range.to) ? range : filter.empty;
  }
  if (filter.kind === 'numberRange') {
    return isNumberRange(value as NumberRange, filter.fractionDigits) ? value : filter.empty;
  }
  return value;
}

/** Why a date range sends nothing, for its control: `from`/`to` is no date, or `from` is after `to`. */
export function dateRangeProblem(range: DateRange): 'from' | 'to' | 'order' | undefined {
  if (range.from !== '' && !isCalendarDate(range.from)) {
    return 'from';
  }
  if (range.to !== '' && !isCalendarDate(range.to)) {
    return 'to';
  }
  return isDateRange(range.from, range.to) ? undefined : 'order';
}

/** The options by which a chosen value is judged: none while they are not all there, so that it is kept. */
export function settledOptions(filter: ChoiceFilter | MultiChoiceFilter): readonly ChoiceOption[] {
  return filter.complete?.() === false ? [] : filter.options();
}

/**
 * A remembered value that still fits the filter, or `undefined` (Q-UX-2: a stored state that no longer fits the dialog
 * is ignored piecewise). A choice is kept while the options are not loaded yet; an unknown value then selects nothing.
 */
export function restoreFilterValue(filter: ListFilter, stored: unknown): unknown {
  if (!isOffered(filter)) {
    return undefined;
  }
  switch (filter.kind) {
    case 'text':
      return typeof stored === 'string' && stored.length <= filter.maxLength ? stored : undefined;
    case 'choice': {
      if (filter.choosable !== undefined && !isRecordId(stored)) {
        return undefined;
      }
      if (!isChoosable(filter)) {
        return stored;
      }
      const options = settledOptions(filter);
      const known = options.length === 0 || options.some((option) => option.value === stored);
      return typeof stored === 'string' && known ? stored : undefined;
    }
    case 'boolean':
      return typeof stored === 'boolean' ? stored : undefined;
    case 'record':
      return isRecordId(stored) ? stored : undefined;
    case 'dateRange': {
      const range = stored as Partial<DateRange> | null;
      return typeof range === 'object' && range !== null && isDateRange(range.from, range.to)
        ? { from: range.from as string, to: range.to as string } : undefined;
    }
    case 'multiChoice':
      return Array.isArray(stored) ? knownChoices(settledOptions(filter), stored) : undefined;
    case 'numberRange': {
      const range = typeof stored === 'object' && !Array.isArray(stored) ? stored as Partial<NumberRange> | null : null;
      return isNumberRange(range, filter.fractionDigits) ? { min: range.min, max: range.max } : undefined;
    }
  }
}
