import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import type { StockAmount, StockStatus } from './stockApi';
import { amountOf, chillFromOf, dueDateOf, isChilled, type StockLine } from './stockLines';

/** How the page words amounts and entries. */
export function useStockTexts() {
  const { t } = useText();
  const format = useFormat();

  const single = ({ amount, unit }: Pick<StockAmount, 'amount' | 'unit'>): string => format.amount(amount, unit.abbreviation);

  /** FM-U-8: with the second unit, as the server converted it. */
  function amount(of: StockAmount): string {
    return of.second === undefined ? single(of) : t('web.stock.amountWithSecond', [single(of), single(of.second)]);
  }

  /** What an entry is told apart by first: when and where it was bought. */
  function purchaseOf({ entry }: StockLine): string {
    const { purchasedOn, store } = entry?.entry ?? {};
    const bought = purchasedOn === undefined ? t('web.stock.entry')
      : t('web.stock.purchasedOn', [format.date(purchasedOn)]);
    return store === undefined ? bought : t('web.stock.purchasedAt', [bought, store.name]);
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
      dueDate === undefined ? undefined : t('web.stock.named.dueDate', [format.date(dueDate)]), chilling(line),
    ].filter((part) => part !== undefined).join(', ');
  }

  /** What the column "chill from" shows of an entry. */
  function chilling(line: StockLine): string | undefined {
    const chillFrom = chillFromOf(line);
    if (chillFrom !== undefined) {
      return t('web.stock.named.chillFrom', [format.date(chillFrom)]);
    }
    return line.entry !== undefined && isChilled(line.entry) ? t('web.stock.chilled') : undefined;
  }

  const status = (of: StockStatus): string => t(enumKey('StockStatus', of));

  return { single, amount, purchaseOf, nameOf, status };
}
