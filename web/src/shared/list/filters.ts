import { isCalendarDate, isDateRange } from '@/shared/format';
import type { TextKey } from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';

/**
 * W00.6, Q-UX-2: the filters a list declares. Each kind has its value type, an empty value ("no filter"), its control
 * (rendered by the list) and the rules for restoring a remembered value. A new kind is added here and in
 * ListFilterControl.vue.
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
}

/** Free text, sent after a short pause in typing. */
export interface TextFilter extends FilterBase<'text', string> {
  maxLength: number;
}

/** One of several values; `''` = all. Options are read when shown, so they may load later or follow the language. */
export interface ChoiceFilter extends FilterBase<'choice', string> {
  options: () => readonly ChoiceOption[];
}

/** Yes, no or either (`null`). */
export interface BooleanFilter extends FilterBase<'boolean', boolean | null> {
  yes: TextKey;
  no: TextKey;
}

export type DateRangeFilter = FilterBase<'dateRange', DateRange>;

export type ListFilter = TextFilter | ChoiceFilter | BooleanFilter | DateRangeFilter;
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

export function isEmptyFilterValue(filter: ListFilter, value: unknown): boolean {
  if (filter.kind === 'dateRange') {
    const range = value as DateRange;
    return range.from === '' && range.to === '';
  }
  return value === filter.empty;
}

/** Copies a value, so that the empty value of a definition is never changed through a list's state. */
export function copyFilterValue<V>(value: V): V {
  return (typeof value === 'object' && value !== null ? { ...value } : value);
}

/**
 * The value the list sends and remembers: a date range with an invalid end (no calendar date, outside 1900–9999) or
 * with `from` after `to` sends nothing (the control shows why); every other kind as it is.
 */
export function effectiveFilterValue(filter: ListFilter, value: unknown): unknown {
  if (filter.kind !== 'dateRange') {
    return value;
  }
  const range = value as DateRange;
  return isDateRange(range.from, range.to) ? range : filter.empty;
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

/**
 * A remembered value that still fits the filter, or `undefined` (Q-UX-2: a stored state that no longer fits the dialog
 * is ignored piecewise). A choice is kept while the options are not loaded yet; an unknown value then selects nothing.
 */
export function restoreFilterValue(filter: ListFilter, stored: unknown): unknown {
  switch (filter.kind) {
    case 'text':
      return typeof stored === 'string' && stored.length <= filter.maxLength ? stored : undefined;
    case 'choice': {
      const options = filter.options();
      const known = options.length === 0 || options.some((option) => option.value === stored);
      return typeof stored === 'string' && known ? stored : undefined;
    }
    case 'boolean':
      return typeof stored === 'boolean' ? stored : undefined;
    case 'dateRange': {
      const range = stored as Partial<DateRange> | null;
      return typeof range === 'object' && range !== null && isDateRange(range.from, range.to)
        ? { from: range.from as string, to: range.to as string } : undefined;
    }
  }
}
