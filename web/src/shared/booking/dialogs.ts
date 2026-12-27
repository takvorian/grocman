import { readonly, shallowRef, type Component, type ShallowRef } from 'vue';
import type { BookingKind, BookingRequest, BookingResult } from './requests';

/**
 * Loads the dialog of a booking. It is drawn once per request, open from the start, with the prop `request`
 * ({@link BookingDialogProps}) and says how it ended ({@link BookingDialogEvents}).
 */
export type BookingDialogLoader = () => Promise<{ default: Component }>;
export type BookingDialogs = Readonly<Partial<Record<BookingKind, BookingDialogLoader>>>;

export interface BookingDialogProps<K extends BookingKind = BookingKind> {
  request: BookingRequest<K>;
}

export interface BookingDialogEvents {
  booked: [result: BookingResult];
  /** The user gave up, asked about input before (`form.confirmDiscard()`). */
  close: [];
  /** What the page shows is outdated although nothing is known to be booked: a lost answer, a conflict. */
  changed: [];
}

const dialogs = shallowRef<BookingDialogs>({});

/**
 * For `src/features/<feature>/bookingDialogs.ts`, which the shell finds by itself:
 * `export default defineBookingDialogs({ transfer: () => import('./TransferDialog.vue') })`.
 */
export function defineBookingDialogs(definition: BookingDialogs): BookingDialogs {
  return definition;
}

/** Makes dialogs available; the answer takes them away again. A kind has one dialog: a second one is a defect. */
export function registerBookingDialogs(added: BookingDialogs): () => void {
  const kinds = Object.keys(added) as BookingKind[];
  const taken = kinds.filter((kind) => dialogs.value[kind] !== undefined);
  if (taken.length > 0) {
    throw new Error(`These bookings have a dialog already: ${taken.join(', ')}`);
  }
  dialogs.value = { ...dialogs.value, ...added };
  return () => {
    dialogs.value = Object.fromEntries(Object.entries(dialogs.value).filter(([kind]) => !(kind in added)));
  };
}

/**
 * Whether a booking has a dialog: a page offers an action only then (and to who holds the `permission` of its
 * `BOOKING_KINDS`), as the navigation shows no entry without a route. Read reactively.
 */
export function isBookingAvailable(kind: BookingKind): boolean {
  return dialogs.value[kind] !== undefined;
}

export interface OpenBooking {
  readonly request: BookingRequest;
  readonly load: BookingDialogLoader;
  readonly answer: (result: BookingResult | undefined) => void;
  readonly changed: () => void;
}

const open = shallowRef<OpenBooking>();

export interface BookingOptions {
  /** Reads what the page shows again when the dialog says that it is outdated. After a booking the caller reads itself. */
  changed?: () => unknown;
}

/**
 * W03.3: opens the dialog of a booking above the page, which keeps its state, and answers what was booked, or `undefined`
 * when the user gave up, the page below changed, or nothing could be opened (no dialog, no permission, another one open).
 * The focus returns to the control that had it; run the call in `keepingFocus` if that control can go with the booking.
 */
export function openBooking(request: BookingRequest, { changed }: BookingOptions = {}): Promise<BookingResult | undefined> {
  const load = dialogs.value[request.kind];
  if (load === undefined || open.value !== undefined) {
    return Promise.resolve(undefined);
  }
  return new Promise((resolve) => {
    open.value = {
      request, load, changed: () => void changed?.(),
      answer(result) {
        open.value = undefined;
        resolve(result);
      },
    };
  });
}

/** For the host in the shell: the booking asked for now. */
export function openedBooking(): Readonly<ShallowRef<OpenBooking | undefined>> {
  return readonly(open) as Readonly<ShallowRef<OpenBooking | undefined>>;
}
