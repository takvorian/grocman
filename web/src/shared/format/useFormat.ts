import { useText } from '@/shared/i18n';
import {
  dateIn, formatAmount, formatDate, formatDateTime, formatNumber, formatRelativeDuration, type Decimal,
} from './formatters';
import { installationTimeZone } from './timeZone';

/**
 * Q-I18N-6, W00.3: the formatters bound to the language of the user interface and the installation's time zone
 * (Q-NF-5). They read both on every call, so a template using them re-renders when one changes.
 */
export function useFormat() {
  const { locale } = useText();
  return {
    number: (value: Decimal, maximumFractionDigits?: number) => formatNumber(locale.value, value, maximumFractionDigits),
    amount: (value: Decimal, unit: string) => formatAmount(locale.value, value, unit),
    /** A `YYYY-MM-DD` date, unchanged by any time zone. */
    date: (date: string) => formatDate(locale.value, date),
    /** An instant in the installation's time zone. */
    dateTime: (instant: string | Date) => formatDateTime(locale.value, instant, installationTimeZone.value),
    relativeDuration: (seconds: number) => formatRelativeDuration(locale.value, seconds),
    /** Today's date (`YYYY-MM-DD`) in the installation's time zone. */
    today: (now: Date = new Date()) => dateIn(installationTimeZone.value, now),
  };
}
