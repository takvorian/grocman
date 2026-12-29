import { useChangeTexts, useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { RowState } from '@/shared/list/grid';
import type { Entry, EntryPreview } from './entryApi';

/** One entry of the view before saving. */
export interface PlannedEntry {
  readonly id: number;
  /** Its place in the request, and so in the paths of the form. */
  readonly index: number;
  readonly product: string;
  readonly name: string;
  /** What it is booked as. */
  readonly kind: TextKey;
  readonly sentences: readonly string[];
  /** The save does something to it that was not entered. */
  readonly hasMore: boolean;
}

const kindOf = ({ transferred, corrected }: EntryPreview): TextKey => (transferred
  ? corrected ? textKey('web.stockEntries.save.kind.both') : textKey('web.stockEntries.save.kind.transfer')
  : corrected ? textKey('web.stockEntries.save.kind.correction') : textKey('web.stockEntries.save.kind.none'));

/** W06.6: names entries and says what a save does to them, as the preview has it; what was not entered in a cell is marked. */
export function useEntryTexts() {
  const { t } = useText();
  const format = useFormat();
  const texts = useStockTexts();
  const { changes, dates } = useChangeTexts();

  /** By everything the table tells it apart by. */
  const nameOf = (entry: Entry): string => [entry.product.name, texts.single(entry.stockAmount), texts.place(entry), texts.due(entry)].join(', ');

  /** Before and afterwards; nothing when it stays. */
  function changed(key: TextKey, before: string | undefined, after: string | undefined): string[] {
    const shown = (value: string | undefined): string => value ?? t('web.booking.change.noDate');
    return before === after ? [] : [t(key, [shown(before), shown(after)])];
  }
  const weight = (value: number | undefined): string | undefined => (value === undefined ? undefined : format.amount(value, 'g'));

  function plan({ row, changes: entered }: RowState<Entry>, index: number, preview: EntryPreview): PlannedEntry {
    const parts: readonly { field: string; sentences: readonly string[] }[] = [
      { field: 'locationId', sentences: changes({ ...(preview.transferred ? { locationFrom: preview.locationFrom, location: preview.location } : {}),
        freezing: preview.freezing, thawing: preview.thawing }) },
      { field: 'dueDate', sentences: dates({ dueDateOld: preview.dueDateOld, dueDate: preview.dueDate }) },
      { field: 'chillFrom', sentences: dates({ chillFromOld: preview.chillFromOld, chillFrom: preview.chillFrom }) },
      { field: 'containerTypeId', sentences: changed(textKey('web.stockEntries.save.containerType'), row.containerType?.name, preview.containerType?.name) },
      { field: 'tareWeight', sentences: changed(textKey('web.stockEntries.save.tareWeight'), weight(row.tareWeight), weight(preview.tareWeight)) },
      { field: 'note', sentences: changed(textKey('web.stockEntries.save.note'), row.note, preview.note) },
    ];
    const isMore = ({ field, sentences }: (typeof parts)[number]): boolean => sentences.length > 0 && !entered.has(field);
    return { id: row.id, index, product: row.product.name, name: nameOf(row), kind: kindOf(preview), hasMore: parts.some(isMore),
      sentences: parts.flatMap((part) => (isMore(part) ? part.sentences.map((sentence) => t('web.stockEntries.save.more', [sentence])) : part.sentences)) };
  }

  return { nameOf, plan };
}
