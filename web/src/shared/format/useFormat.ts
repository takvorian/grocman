import { useText } from '@/shared/i18n';
import {
  dateIn, formatAmount, formatDate, formatDateTime, formatNumber, formatPreciseDateTime, formatPrice,
  formatRelativeDuration, type Decimal,
} from './formatters';
import { installationCurrency } from './installation';
import { installationTimeZone } from './timeZone';

/**
 * Q-I18N-6, W00.3: the formatters bound to the language of the user interface and the installation's time zone and
 * currency (Q-NF-5). They read all three on every call, so a template using them re-renders when one changes.
 */
export function useFormat() {
  const { locale } = useText();
  return {
    number: (value: Decimal, maximumFractionDigits?: number) => formatNumber(locale.value, value, maximumFractionDigits),
    amount: (value: Decimal, unit: string, maximumFractionDigits?: number) => formatAmount(locale.value, value, unit,
      maximumFractionDigits),
    /** A price in the installation's currency (Q-NF-5): `1,50 €`. */
    price: (value: Decimal) => formatPrice(locale.value, value, installationCurrency.value),
    /** A `YYYY-MM-DD` date, unchanged by any time zone. */
    date: (date: string) => formatDate(locale.value, date),
    /** An instant in the installation's time zone. */
    dateTime: (instant: string | Date) => formatDateTime(locale.value, instant, installationTimeZone.value),
    /** An instant to the second with the zone's name, in the installation's time zone. */
    preciseDateTime: (instant: string | Date) => formatPreciseDateTime(locale.value, instant,
      installationTimeZone.value),
    relativeDuration: (seconds: number) => formatRelativeDuration(locale.value, seconds),
    /** Today's date (`YYYY-MM-DD`) in the installation's time zone. */
    today: (now: Date = new Date()) => dateIn(installationTimeZone.value, now),
  };
}
