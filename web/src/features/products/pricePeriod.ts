import type { SettingResponse } from '@/api';
import { calendarDate, type StoredFieldMessage } from '@/shared/form';
import { isDateRange, MIN_DATE } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import type { PriceQuery } from './pricesApi';

/** FM-PR-6, W04.9: the values of the setting `shopping.priceHistoryPeriod`, and the period the user enters. */
export const PRICE_PERIODS = ['SIX_MONTHS', 'ONE_YEAR', 'ALL', 'CUSTOM'] as const;
export type PricePeriod = (typeof PRICE_PERIODS)[number];

/** A period entered by the user: `YYYY-MM-DD`, `''` = open. */
export interface PriceRange {
  from: string;
  to: string;
}

const SETTING = 'shopping.priceHistoryPeriod';
/** What the backend ships, for the case that the settings cannot be read. */
const SHIPPED_DEFAULT: PricePeriod = 'ONE_YEAR';
const MONTHS: Partial<Record<PricePeriod, number>> = { SIX_MONTHS: 6, ONE_YEAR: 12 };
const ISO_DATE_LENGTH = 10;

export function isPricePeriod(value: unknown): value is PricePeriod {
  return PRICE_PERIODS.some((period) => period === value);
}

export function defaultPeriod(settings: readonly SettingResponse[]): PricePeriod {
  const setting = settings.find(({ key }) => key === SETTING);
  const value = setting?.value ?? setting?.defaultValue;
  return isPricePeriod(value) ? value : SHIPPED_DEFAULT;
}

/** The same day some months before; the last day of the month where there is none: as the backend counts back. */
export function monthsBefore(date: string, months: number): string {
  const [year, month, day] = date.split('-').map(Number) as [number, number, number];
  const lastDay = new Date(Date.UTC(year, month - months, 0)).getUTCDate();
  return new Date(Date.UTC(year, month - 1 - months, Math.min(day, lastDay))).toISOString().slice(0, ISO_DATE_LENGTH);
}

/** The first day of a period up to today; `undefined`: open. */
export function firstDay(period: PricePeriod, range: PriceRange, today: string): string | undefined {
  const months = MONTHS[period];
  return months === undefined ? (period === 'CUSTOM' && range.from) || undefined : monthsBefore(today, months);
}

/** Without any limit the server would take the period of its setting: "everything" therefore names the first day there is. */
export function periodQuery(period: PricePeriod, range: PriceRange, today: string): Pick<PriceQuery, 'from' | 'to'> {
  const from = firstDay(period, range, today);
  const to = (period === 'CUSTOM' && range.to) || undefined;
  return { from: from === undefined && to === undefined ? MIN_DATE : from, to };
}

/** Why a period entered by the user is not sent, by field. */
export function rangeProblems(range: PriceRange): Record<keyof PriceRange, StoredFieldMessage[]> {
  const check = calendarDate();
  const problemsOf = (value: string) => [check(value, { values: range })].filter((problem) => problem !== undefined);
  const problems = { from: problemsOf(range.from), to: problemsOf(range.to) };
  const isReversed = problems.from.length + problems.to.length === 0 && !isDateRange(range.from, range.to);
  return isReversed ? { from: [], to: [{ code: 'PERIOD_REVERSED', key: textKey('web.products.prices.periodReversed') }] }
    : problems;
}
