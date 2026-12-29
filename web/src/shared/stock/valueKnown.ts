import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

/** With what the entries without a price of their own are counted (FM-S-5, FM-PR-5). */
export interface CountedPrices {
  readonly entriesAtLastPrice: number;
  readonly entriesWithoutPrice: number;
}

/** In words how far a value of stock is known, wherever one is shown; nothing where every entry has its price. */
export function useValueKnown(): (counted: CountedPrices) => string[] {
  const { t } = useText();
  const format = useFormat();
  return ({ entriesAtLastPrice, entriesWithoutPrice }) => [
    ...(entriesAtLastPrice === 0 ? [] : [entriesAtLastPrice === 1 ? t('web.stock.totals.oneAtLastPrice')
      : t('web.stock.totals.atLastPrice', [format.number(entriesAtLastPrice)])]),
    ...(entriesWithoutPrice === 0 ? [] : [entriesWithoutPrice === 1 ? t('web.stock.totals.oneWithoutPrice')
      : t('web.stock.totals.withoutPrice', [format.number(entriesWithoutPrice)])]),
  ];
}
