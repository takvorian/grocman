import type { ProductResponse, StockAmountResponse, StockEntryResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

export type DueType = ProductResponse['dueType'];

/** How the dialogs of bookings word amounts and entries. */
export function useStockTexts() {
  const { t } = useText();
  const format = useFormat();

  const single = ({ amount, unit }: Pick<StockAmountResponse, 'amount' | 'unit'>): string =>
    format.amount(amount, unit.abbreviation);

  /** FM-U-8: with the second unit, as the server converted it. */
  const amount = (of: StockAmountResponse): string => (of.second === undefined ? single(of)
    : t('web.booking.stock.withSecond', [single(of), single(of.second)]));

  /** What tells an entry apart beside its amount and due date: place, state, whether it is opened, when it was bought. */
  const place = ({ location, state, opened, purchasedOn, store }: StockEntryResponse): string => [
    location.name, state?.name, opened ? t('web.booking.stock.opened') : undefined,
    purchasedOn === undefined ? undefined : t('web.booking.stock.purchased', [format.date(purchasedOn)]), store?.name,
  ].filter((part) => part !== undefined).join(' · ');

  /** D35: without a due date it never expires. */
  const due = ({ dueDate }: StockEntryResponse): string => (dueDate === undefined ? t('web.booking.stock.neverExpires')
    : t('web.booking.stock.due', [format.date(dueDate)]));

  /** FM-CH-2: the day from which it is to be chilled, if it has one. */
  const chillFrom = ({ chillFrom: day }: StockEntryResponse): string | undefined => (day === undefined ? undefined
    : t('web.booking.stock.chillFrom', [format.date(day)]));

  /** FM-S-3: past its date, seen from today in the installation's time zone. */
  const isExpired = ({ dueDate }: StockEntryResponse): boolean => dueDate !== undefined && dueDate < format.today();

  return { single, amount, place, due, chillFrom, isExpired };
}
