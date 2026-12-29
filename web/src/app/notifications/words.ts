import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import type { Notification } from './source';

export interface NotificationWords {
  /** The product, else what the notification is about. */
  name(notification: Notification): string;
  /** The entry it is about: how much of it and where; `undefined` for one about a product as a whole. */
  entry(notification: Notification): string | undefined;
  /** What is the matter, with its date or amounts; `undefined` when the server says no more than the type. */
  matter(notification: Notification): string | undefined;
  /** Everything in one sentence, for whoever only hears it. */
  sentence(notification: Notification): string;
}

/** FM-N-1: a notification in words, made of its type and what the server says of its product and entry now. */
export function useNotificationWords(): NotificationWords {
  const { t } = useText();
  const format = useFormat();

  const name = ({ product, type }: Notification): string => product?.name ?? t(enumKey('NotificationType', type));

  function entry({ stockEntry }: Notification): string | undefined {
    return stockEntry === undefined ? undefined
      : t('web.notifications.entry', [format.amount(stockEntry.amount, stockEntry.unit.abbreviation), stockEntry.location.name]);
  }

  function belowMinimum({ minimumStock }: Notification): string | undefined {
    if (minimumStock === undefined) {
      return undefined;
    }
    const { unit, missing, available, amount, incomplete } = minimumStock;
    const args = [missing, available, amount].map((value) => format.amount(value, unit.abbreviation));
    return incomplete ? t('web.notifications.belowMinimumIncomplete', args) : t('web.notifications.belowMinimum', args);
  }

  /**
   * The date in the words of its kind: past a use-by date nothing is to be eaten any more, past a best-before date it
   * may be.
   */
  function dated({ type, stockEntry }: Notification): string | undefined {
    const { dueDate, dueType, chillFrom } = stockEntry ?? {};
    const isUseBy = dueType === 'USE_BY';
    switch (type) {
      case 'TO_CHILL':
        return chillFrom === undefined ? undefined : t('web.notifications.toChill', [format.date(chillFrom)]);
      case 'EXPIRED':
        return dueDate === undefined ? undefined
          : isUseBy ? t('web.notifications.expired.useBy', [format.date(dueDate)])
          : t('web.notifications.expired.bestBefore', [format.date(dueDate)]);
      case 'EXPIRING':
        return dueDate === undefined ? undefined
          : isUseBy ? t('web.notifications.expiring.useBy', [format.date(dueDate)])
          : t('web.notifications.expiring.bestBefore', [format.date(dueDate)]);
      default:
        return undefined;
    }
  }

  const matter = (notification: Notification): string | undefined =>
    (notification.type === 'BELOW_MIN' ? belowMinimum(notification) : dated(notification));

  function sentence(notification: Notification): string {
    const about = entry(notification);
    const what = matter(notification) ?? t(enumKey('NotificationType', notification.type));
    if (notification.product === undefined) {
      return what;
    }
    return about === undefined ? t('web.notifications.ofProduct', [name(notification), what])
      : t('web.notifications.ofEntry', [name(notification), about, what]);
  }

  return { name, entry, matter, sentence };
}
