import { defineStore } from 'pinia';
import { reactive } from 'vue';
import {
  api, call, isApiError, type BookingTypeResponse, type StockedEntryResponse, type TransferRequest,
} from '@/api';
import { useLanguageStore } from '@/app/stores/language';
import { useSessionStore } from '@/app/stores/session';
import {
  BOOKING_KINDS, bookingDone, isBookingAvailable, stockChanged, type BookingRequest, type BookingResult,
} from '@/shared/booking';
import { createBookingSender, type BookingSender } from '@/shared/booking/idempotency';
import { isAnswerLost, isSessionAnswer } from '@/shared/composables/lostAnswer';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { showPageNotice } from '@/shared/composables/pageNotices';
import type { StoredText } from '@/shared/form/storedMessages';
import { textKey } from '@/shared/i18n';
import { useNotificationSource, type Notification } from './source';

/** What can be done about a notification at once; `target`: where the entry goes without a question. */
export type QuickAction =
  | { readonly kind: 'transfer'; readonly target: { readonly id: number; readonly name: string } }
  | { readonly kind: 'transfer' | 'spoilage' | 'consumption'; readonly target?: undefined };

/** Where the user pressed: what became of it is said there and only there. */
export type Place = 'bell' | 'page';

export type ActionState = { readonly place: Place; readonly subject: string } & (
  | { readonly is: 'running' }
  /** Nobody knows whether it was booked; the same request can go again. */
  | { readonly is: 'lost' }
  | { readonly is: 'refused'; readonly reason: StoredText });

/** The booking whose dialog a notification offers for its entry. */
const DIALOGS: Readonly<Partial<Record<Notification['type'], QuickAction['kind']>>> = {
  TO_CHILL: 'transfer', EXPIRED: 'spoilage', EXPIRING: 'consumption',
};
/** The most entries the server gives at once; those of one product and status are far fewer. */
const ENTRIES_READ = 500;
/** The entry is all a move needs: what the user would enter. */
const INPUT = '';

/** FM-BK-4: the key a booking takes by itself, as the booking types are set up now: the default one, if any. */
async function defaultKeyOf(type: BookingTypeResponse['bookingType']): Promise<{ keyId?: number; isMissing: boolean }> {
  const setup = (await call(api.listBookingTypes())).content.find(({ bookingType }) => bookingType === type);
  const key = setup?.keys.find(({ isDefault }) => isDefault);
  return key === undefined ? { isMissing: setup?.required === true } : { keyId: key.id, isMissing: false };
}

/**
 * The entry as the dialogs of the bookings take it. A notification names only its number, and there is no way to ask for one
 * entry of the stock by it: it is looked for among those of its product with the status the notification is about.
 */
async function stockedEntry({ type, product, stockEntry }: Notification): Promise<StockedEntryResponse | undefined> {
  if (product === undefined || stockEntry === undefined || type === 'UNMAPPED_INGREDIENTS') {
    return undefined;
  }
  const { content } = await call(api.getStockOverview({
    query: { q: product.name, status: [type], grouped: false, size: ENTRIES_READ } }));
  return content.flatMap(({ entries }) => entries).find(({ entry }) => entry.id === stockEntry.id);
}

/**
 * W02.3, W00.5, FM-CH-4: the quick actions of the notifications, once for the bell and the start page: what runs in one of
 * them is running in the other, and a move whose answer was lost keeps its `Idempotency-Key` (FM-BK-6, D54) while the bell is
 * closed. What is to be chilled is moved at once where the server says; everything else opens the dialog of its booking.
 */
export const useQuickActions = defineStore('notificationActions', () => {
  const languages = useLanguageStore();
  const session = useSessionStore();
  const source = useNotificationSource();
  const states = reactive(new Map<number, ActionState>());
  const senders = new Map<number, BookingSender<TransferRequest, BookingResult>>();
  /** The places on the page now, with their own ways to open a dialog. */
  const places = new Map<Place, (request: BookingRequest) => Promise<unknown>>();

  const offers = (kind: QuickAction['kind']): boolean => session.holdsAny([BOOKING_KINDS[kind].permission]);

  /**
   * What is offered: nothing without the permission, without an entry, or where the dialog is not there yet. Stock below its
   * minimum gets its action with the shopping list.
   */
  function actionOf({ type, stockEntry, targetLocation }: Notification): QuickAction | undefined {
    if (stockEntry === undefined) {
      return undefined;
    }
    if (type === 'TO_CHILL' && targetLocation !== undefined) {
      return offers('transfer') ? { kind: 'transfer', target: targetLocation } : undefined;
    }
    const kind = DIALOGS[type];
    return kind !== undefined && offers(kind) && isBookingAvailable(kind) ? { kind } : undefined;
  }

  function senderOf(id: number): BookingSender<TransferRequest, BookingResult> {
    const sender = senders.get(id) ?? createBookingSender<TransferRequest, BookingResult>({
      post: (body, headers) => call(api.bookTransfer({ body, headers })),
      lost: stockChanged,
    });
    senders.set(id, sender);
    return sender;
  }

  async function openDialog(notification: Notification, kind: QuickAction['kind'], place: Place): Promise<StoredText | undefined> {
    const entry = await stockedEntry(notification);
    if (entry === undefined) {
      stockChanged();
      return { key: textKey('web.notifications.changed') };
    }
    states.delete(notification.id);
    // the user has left the place meanwhile: a dialog would come out of nowhere
    await places.get(place)?.({ kind, entry });
    return undefined;
  }

  /** FM-CH-4: the whole entry. Which key it takes is read before; a repetition is what it was. */
  async function move(notification: Notification, target: { id: number }, place: Place): Promise<StoredText | undefined> {
    const { id, stockEntry, product } = notification;
    if (stockEntry === undefined) {
      return undefined;
    }
    const sender = senderOf(id);
    const { keyId, isMissing } = sender.isRepeat(INPUT) ? { isMissing: false } : await defaultKeyOf('TRANSFER');
    if (isMissing) {
      return isBookingAvailable('transfer') ? openDialog(notification, 'transfer', place)
        : { key: textKey('web.notifications.needsKey') };
    }
    const result = await sender.send(INPUT, () => ({
      lines: [{ stockEntryId: stockEntry.id, locationId: target.id }], ...(keyId === undefined ? {} : { keyId }) }));
    states.delete(id);
    bookingDone('transfer', result, product?.name);
    return undefined;
  }

  /** A refusal is said where the user pressed, or in the notice area if that is gone. */
  function refuse(id: number, place: Place, subject: string, reason: StoredText): void {
    if (places.has(place)) {
      states.set(id, { is: 'refused', place, subject, reason });
      return;
    }
    states.delete(id);
    const message = 'key' in reason ? { key: reason.key, args: reason.args ?? [] }
      : { key: textKey('web.notifications.refusedElsewhere'), args: [subject, reason.text],
        server: { language: reason.language, foreign: textKey('web.notifications.refusedForeign') } };
    showPageNotice(message);
  }

  async function perform(notification: Notification, { kind, target }: QuickAction, place: Place): Promise<void> {
    const { id, product } = notification;
    const subject = product?.name ?? '';
    const language = languages.current;
    states.set(id, { is: 'running', place, subject });
    try {
      const reason = target === undefined ? await openDialog(notification, kind, place) : await move(notification, target, place);
      if (reason !== undefined) {
        refuse(id, place, subject, reason);
      }
    } catch (error) {
      states.delete(id);
      if (!isApiError(error) || isSessionAnswer(error)) {
        throw error;
      }
      if (isAnswerLost(error)) {
        if (senders.get(id)?.isRepeat(INPUT) === true) {
          states.set(id, { is: 'lost', place, subject });
        } else { // only something was read before the booking
          refuse(id, place, subject, { key: textKey('web.notifications.notStarted') });
        }
        return;
      }
      refuse(id, place, subject, { text: error.fieldErrors[0]?.message ?? error.detail, language });
      stockChanged(); // the entry is not what the notification says
    }
  }

  /** Runs the action of a notification, once; `messageId` tells where its refusal stands. */
  async function run(notification: Notification, action: QuickAction, place: Place, messageId: () => string | undefined):
    Promise<void> {
    if (states.get(notification.id)?.is === 'running') {
      return;
    }
    await keepingFocus(async () => {
      await perform(notification, action, place);
      await source.settled();
    }, messageId);
  }

  /**
   * The bell or the start page shows notifications, until the answer is called; `book` opens a dialog from it. Refusals go with
   * it; a lost answer stays, because its request can still be repeated.
   */
  function attach(place: Place, book: (request: BookingRequest) => Promise<unknown>): () => void {
    places.set(place, book);
    return () => {
      places.delete(place);
      [...states].filter(([, state]) => state.place === place && state.is === 'refused').forEach(([id]) => states.delete(id));
    };
  }

  /** The user has read what became of it. */
  const dismiss = (id: number): boolean => states.delete(id);

  /** The session ended: nothing of it is for the next user. */
  function forget(): void {
    states.clear();
    senders.clear();
  }

  return { states, actionOf, run, attach, dismiss, forget };
});
