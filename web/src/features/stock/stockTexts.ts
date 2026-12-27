import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import type { StockAmount, StockStatus } from './stockApi';
import { amountOf, dueDateOf, type StockLine } from './stockLines';

/** How the page words amounts and entries. */
export function useStockTexts() {
  const { t } = useText();
  const format = useFormat();

  const single = ({ amount, unit }: Pick<StockAmount, 'amount' | 'unit'>): string => format.amount(amount, unit.abbreviation);

  /** FM-U-8: with the second unit, as the server converted it. */
  function amount(of: StockAmount): string {
    return of.second === undefined ? single(of) : t('web.stock.amountWithSecond', [single(of), single(of.second)]);
  }

  /** What the controls of a line call it: the product, or the entry by everything the page tells it apart by. */
  function nameOf(line: StockLine): string {
    const { row: { product }, entry } = line;
    if (entry === undefined) {
      return product.name;
    }
    const { location, state, opened, purchasedOn, store } = entry.entry;
    const dueDate = dueDateOf(line);
    return [product.name, single(amountOf(line)), location.name, state?.name, opened ? status('OPENED') : undefined,
      purchasedOn === undefined ? undefined : t('web.stock.named.purchasedOn', [format.date(purchasedOn)]), store?.name,
      dueDate === undefined ? undefined : t('web.stock.named.dueDate', [format.date(dueDate)]),
    ].filter((part) => part !== undefined).join(', ');
  }

  const status = (of: StockStatus): string => t(enumKey('StockStatus', of));

  return { single, amount, nameOf, status };
}
