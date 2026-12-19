import { useI18n } from 'vue-i18n';
import {
  formatAmount, formatDate, formatDateTime, formatNumber, formatRelativeDuration, type Decimal,
} from './formatters';

/**
 * Q-I18N-6, W00.3: the formatters bound to the language of the user interface. They read the language on every call,
 * so a template using them re-renders when the language changes.
 */
export function useFormat() {
  const { locale } = useI18n();
  return {
    number: (value: Decimal, maximumFractionDigits?: number) => formatNumber(locale.value, value, maximumFractionDigits),
    amount: (value: Decimal, unit: string) => formatAmount(locale.value, value, unit),
    date: (date: string | Date) => formatDate(locale.value, date),
    dateTime: (instant: string | Date, timeZone?: string) => formatDateTime(locale.value, instant, timeZone),
    relativeDuration: (seconds: number) => formatRelativeDuration(locale.value, seconds),
  };
}
