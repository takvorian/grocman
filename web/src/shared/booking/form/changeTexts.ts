import type { DivisionPreviewPartResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

/** What a preview says of the state of an entry before and after; what it does not say is not worded. */
export type EntryChange = Partial<Pick<DivisionPreviewPartResponse, 'locationFrom' | 'location' | 'freezing' | 'thawing' | 'dueDateOld'
  | 'dueDate' | 'chillFromOld' | 'chillFrom'>>;

/** FM-BK-11 to FM-BK-13, D57: how the dialogs word what a booking changes about an entry beside its amount. */
export function useChangeTexts() {
  const { t } = useText();
  const format = useFormat();
  const dateText = (date: string | undefined): string => (date === undefined ? t('web.booking.change.noDate') : format.date(date));

  const dates = ({ dueDateOld, dueDate, chillFromOld, chillFrom }: EntryChange): string[] => [
    ...(dueDate === dueDateOld ? [] : [t('web.booking.change.due', [dateText(dueDateOld), dateText(dueDate)])]),
    ...(chillFrom === chillFromOld ? [] : [t('web.booking.change.chill', [dateText(chillFromOld), dateText(chillFrom)])]),
  ];
  return {
    dates,
    /** Place, freezer and dates, only what changes. */
    changes: (change: EntryChange): string[] => [
      ...(change.location === undefined || change.locationFrom === undefined || change.location.id === change.locationFrom.id ? []
        : [t('web.booking.change.move', [change.locationFrom.name, change.location.name])]),
      ...(change.freezing === true ? [t('web.booking.change.freezing')] : []),
      ...(change.thawing === true ? [t('web.booking.change.thawing')] : []),
      ...dates(change),
    ],
  };
}
