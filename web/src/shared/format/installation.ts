import { readonly, ref, type Ref } from 'vue';

/** Q-NF-5: the installation's currency until the settings deliver it (backend `general.currency`). */
export const DEFAULT_CURRENCY = 'EUR';

/** The days of the week as the server names them (`general.weekStart`, java.time.DayOfWeek). */
export const WEEK_DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;
export type WeekDay = (typeof WEEK_DAYS)[number];

/** The first day of the week until the settings deliver it (backend default of `general.weekStart`). */
export const DEFAULT_WEEK_START: WeekDay = 'SATURDAY';

const currency = ref(DEFAULT_CURRENCY);
const weekStart = ref<WeekDay>(DEFAULT_WEEK_START);

/** The currency of prices (Q-NF-5), ISO 4217 code: the one seam for it, like the time zone. */
export const installationCurrency: Readonly<Ref<string>> = readonly(currency);

/** The first day of the week in calendars and the meal plan (`general.weekStart`). */
export const installationWeekStart: Readonly<Ref<WeekDay>> = readonly(weekStart);

export function setInstallationCurrency(code: string): void {
  currency.value = code;
}

export function setInstallationWeekStart(day: WeekDay): void {
  weekStart.value = day;
}

export function isWeekDay(value: unknown): value is WeekDay {
  return typeof value === 'string' && (WEEK_DAYS as readonly string[]).includes(value);
}
