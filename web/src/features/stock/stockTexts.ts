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

  /** What the actions of a line call it: the product, or the entry by what tells it from the others. */
  function nameOf(line: StockLine): string {
    const { row: { product }, entry } = line;
    if (entry === undefined) {
      return product.name;
    }
    const parts = [product.name, single(amountOf(line)), entry.entry.location.name];
    const dueDate = dueDateOf(line);
    return dueDate === undefined ? t('web.stock.entryName', parts)
      : t('web.stock.entryNameWithDue', [...parts, format.date(dueDate)]);
  }

  const status = (of: StockStatus): string => t(enumKey('StockStatus', of));

  return { single, amount, nameOf, status };
}
