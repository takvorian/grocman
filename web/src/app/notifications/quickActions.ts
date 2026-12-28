import { defineStore } from 'pinia';
import { reactive, watch } from 'vue';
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
import { trackUnsavedChanges } from '@/shared/form/unsavedChanges';
import { textKey } from '@/shared/i18n';
import { useNotificationSource, type Notification } from './source';

interface Target {
  readonly id: number;
  readonly name: string;
}

/** What can be done about a notification at once; `target`: where the entry goes without a question. */
export type QuickAction =
  | { readonly kind: 'transfer'; readonly target: Target }
  | { readonly kind: 'transfer' | 'spoilage' | 'consumption'; readonly target?: undefined };

/** Where the user pressed: what became of it is said there and only there. */
export type Place = 'bell' | 'page';

export type ActionState = { readonly place: Place; readonly subject: string } & (
  /** `target`: of a move; the button names it until there is an answer, whatever the server would propose now. */
  | { readonly is: 'running'; readonly target?: Target }
  /**
   * The answer to a move was lost: nobody knows whether it was booked. `body` is the very request, which can go again;
   * `reason`: why its repetition got no answer either.
   */
  | { readonly is: 'lost'; readonly target: Target; readonly body: TransferRequest; readonly reason?: StoredText }
  | { readonly is: 'refused'; readonly reason: StoredText });

/** The booking whose dialog a notification offers for its entry. */
const DIALOGS: Readonly<Partial<Record<Notification['type'], QuickAction['kind']>>> = {
  TO_CHILL: 'transfer', EXPIRED: 'spoilage', EXPIRING: 'consumption',
};
/** The most entries the server gives at once; those of one product and status are far fewer. */
const ENTRIES_READ = 500;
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
 * them is running in the other. What is to be chilled is moved at once where the server says; everything else opens the
 * dialog of its booking.
 *
 * FM-BK-6, D54: when the answer to a move is lost, its notification stays, whatever is read meanwhile, and its button repeats
 * the very request (key and body) until it is answered or the user gives it up. The server answers a request that was booked
 * with its first answer, so the confirmation with "undo" comes then.
 *
 * An action belongs to the session it was started in: signing out and leaving the page wait for a move, and an answer that
 * comes after the session has ended all the same is nobody's any more.
 */
export const useQuickActions = defineStore('notificationActions', () => {
  const languages = useLanguageStore();
  const session = useSessionStore();
  const source = useNotificationSource();
  const states = reactive(new Map<number, ActionState>());
  const senders = new Map<number, BookingSender<TransferRequest, BookingResult>>();
  /** The places on the page now, with their own ways to open a dialog. */
  const places = new Map<Place, (request: BookingRequest) => Promise<unknown>>();
  /** Ends with the session. */
  let life = new AbortController();

  const offers = (kind: QuickAction['kind']): boolean => session.holdsAny([BOOKING_KINDS[kind].permission]);

  /**
   * What is offered: nothing without the permission, without an entry, or where the dialog is not there yet. Stock below its
   * minimum gets its action with the shopping list.
   */
  function actionOf({ id, type, stockEntry, targetLocation }: Notification): QuickAction | undefined {
    const state = states.get(id);
    if (state !== undefined && 'target' in state && state.target !== undefined) {
      return offers('transfer') ? { kind: 'transfer', target: state.target } : undefined;
    }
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
      post: (body, headers) => call(api.bookTransfer({ body, headers })) });
    senders.set(id, sender);
    return sender;
  }

  /** A refusal is said where the user pressed, or in the notice area if that is gone. */
  function refuse({ id, product }: Notification, place: Place, reason: StoredText): void {
    const subject = product?.name ?? '';
    if (places.has(place)) {
      states.set(id, { is: 'refused', place, subject, reason });
      return;
    }
    states.delete(id);
    showPageNotice('key' in reason ? { key: reason.key, args: reason.args ?? [] }
      : { key: textKey('web.notifications.refusedElsewhere'), args: [subject, reason.text],
        server: { language: reason.language, foreign: textKey('web.notifications.refusedForeign') } });
  }

  /** What an error of a request says to the user; what the application handles itself, and a defect, is thrown on. */
  function reasonOf(error: unknown, language: string): StoredText {
    if (!isApiError(error) || isSessionAnswer(error)) {
      throw error;
    }
    return { text: error.fieldErrors[0]?.message ?? error.detail, language };
  }

  /** Something was only read, before any booking: so nothing was booked. */
  function refuseUnsent(notification: Notification, place: Place, error: unknown, language: string): void {
    states.delete(notification.id);
    const reason = reasonOf(error, language);
    refuse(notification, place, isAnswerLost(error) ? { key: textKey('web.notifications.notStarted') } : reason);
  }

  async function openDialog(notification: Notification, kind: QuickAction['kind'], place: Place): Promise<void> {
    const { signal } = life;
    const language = languages.current;
    let entry: StockedEntryResponse | undefined;
    try {
      entry = await stockedEntry(notification);
    } catch (error) {
      if (!signal.aborted) {
        refuseUnsent(notification, place, error, language);
      }
      return;
    }
    if (signal.aborted) {
      return;
    }
    if (entry === undefined) {
      refuse(notification, place, { key: textKey('web.notifications.changed') });
      stockChanged();
      return;
    }
    states.delete(notification.id);
    // the user has left the place meanwhile: a dialog would come out of nowhere
    await places.get(place)?.({ kind, entry });
  }

  /** FM-CH-4, FM-BK-4: the request for the whole entry, with the key it takes; `undefined`: one must be chosen. */
  async function requestOf(entryId: number, target: Target): Promise<TransferRequest | undefined> {
    const { keyId, isMissing } = await defaultKeyOf('TRANSFER');
    return isMissing ? undefined
      : { lines: [{ stockEntryId: entryId, locationId: target.id }], ...(keyId === undefined ? {} : { keyId }) };
  }

  /** Sends a move, for the first time or again; the body is all it depends on, so it is the input of the sender. */
  async function send(notification: Notification, place: Place, target: Target, body: TransferRequest): Promise<void> {
    const { signal } = life;
    const { id, product } = notification;
    const subject = product?.name ?? '';
    const sender = senderOf(id);
    const language = languages.current;
    try {
      const result = await sender.send(JSON.stringify(body), () => body);
      if (!signal.aborted) {
        states.delete(id);
        source.release(id);
        bookingDone('transfer', result, product?.name);
      }
    } catch (error) {
      if (signal.aborted) {
        return;
      }
      if (sender.hasUnanswered()) {
        states.set(id, { is: 'lost', place, subject, target, body,
          ...(isAnswerLost(error) || isSessionAnswer(error) ? {} : { reason: reasonOf(error, language) }) });
        source.keep(notification);
        if (!places.has(place)) {
          showPageNotice({ key: textKey('web.notifications.lostElsewhere'), args: [subject] });
        }
      } else {
        states.delete(id);
        source.release(id);
        refuse(notification, place, reasonOf(error, language));
      }
      stockChanged(); // the entry is not what the notification says, or may not be
    }
  }

  /** @returns whether a key must be chosen first, so nothing was sent */
  async function move(notification: Notification, entryId: number, target: Target, place: Place): Promise<boolean> {
    const { signal } = life;
    const { id, product } = notification;
    const before = states.get(id);
    const language = languages.current;
    states.set(id, { is: 'running', place, subject: product?.name ?? '', target });
    if (before?.is === 'lost') {
      await send(notification, place, before.target, before.body);
      return false;
    }
    let body: TransferRequest | undefined;
    try {
      body = await requestOf(entryId, target);
    } catch (error) {
      if (!signal.aborted) {
        refuseUnsent(notification, place, error, language);
      }
      return false;
    }
    if (signal.aborted) {
      return false; // never with the session of the next user
    }
    if (body !== undefined) {
      await send(notification, place, target, body);
    }
    return body === undefined;
  }

  /**
   * W00.8: leaving and signing out wait for its answer, as for a running save; nobody is asked
   * anything. The next user, who signs in before it has come, does not wait.
   */
  async function whileLeavingWaits<T>(action: Promise<T>): Promise<T> {
    const stopTracking = trackUnsavedChanges(() => false, () => action);
    life.signal.addEventListener('abort', stopTracking);
    try {
      return await action;
    } finally {
      stopTracking();
    }
  }

  async function perform(notification: Notification, { kind, target }: QuickAction, place: Place): Promise<void> {
    const { id, product, stockEntry } = notification;
    if (target !== undefined && stockEntry !== undefined) {
      const { signal } = life;
      const needsKey = await whileLeavingWaits(move(notification, stockEntry.id, target, place));
      if (!needsKey || signal.aborted) {
        return;
      }
      if (!isBookingAvailable('transfer')) {
        refuse(notification, place, { key: textKey('web.notifications.needsKey') });
        return;
      }
    }
    states.set(id, { is: 'running', place, subject: product?.name ?? '' });
    await openDialog(notification, kind, place);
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

  /** The user does not repeat the request that got no answer: from now on the list says what the server says. */
  function giveUp(id: number): void {
    senders.get(id)?.forget();
    states.delete(id);
    source.release(id);
  }

  /** The session ended: nothing of it is for the next user. */
  watch(() => session.signedIn, (signedIn) => {
    if (!signedIn) {
      life.abort();
      life = new AbortController();
      states.forEach((_state, id) => giveUp(id));
      senders.clear();
    }
  }, { flush: 'sync' });

  return { states, actionOf, run, attach, dismiss, giveUp };
});
