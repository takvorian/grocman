import { computed, readonly, shallowRef, type Component, type ShallowRef } from 'vue';
import type { BookingKind, BookingRequest, BookingResult } from './requests';

/**
 * Loads the dialog of a booking. It is drawn once per request, open from the start, with the prop `request`
 * ({@link BookingDialogProps}) and says how it ended ({@link BookingDialogEvents}). It opens no other booking dialog.
 */
export type BookingDialogLoader = () => Promise<{ default: Component }>;
export type BookingDialogs = Readonly<Partial<Record<BookingKind, BookingDialogLoader>>>;

export interface BookingDialogProps<K extends BookingKind = BookingKind> {
  /** Read-only in every part: copy what the user edits, field by field (`structuredClone` refuses it). */
  request: BookingRequest<K>;
}

export interface BookingDialogEvents {
  /** Before the dialog leaves: leaving the page waits for a running save (`useForm`), so this still arrives. */
  booked: [result: BookingResult];
  /** The user gave up, asked about input before (`form.confirmDiscard()`). */
  close: [];
  /** The stock may be another although nothing is known to be booked (a lost answer, a conflict); the dialog stays open. */
  changed: [];
}

const registered = shallowRef<BookingDialogs>({});
const overriding = shallowRef<BookingDialogs>();
const dialogs = computed(() => overriding.value ?? registered.value);

/** The type of the prop `request` of a component written with `<script setup>`; `never` without it (Vue calls it `unknown`). */
type RequestOf<Dialog> = Dialog extends new (...args: never[]) => { $props: { request: infer Request } }
  ? (unknown extends Request ? never : Request) : never;
/** The loader itself if its dialog takes the requests of the kind, else a type that no loader has. */
type CheckedLoader<Kind, Loader> = Kind extends BookingKind
  ? Loader extends () => Promise<{ default: infer Dialog }>
    ? [BookingRequest<Kind>] extends [RequestOf<Dialog>] ? Loader : { takesNoRequestOf: Kind }
    : never
  : { noBooking: Kind };

/**
 * For `src/features/<feature>/bookingDialogs.ts`, which the shell finds by itself:
 * `export default defineBookingDialogs({ transfer: () => import('./TransferDialog.vue') })`. The types refuse a dialog whose
 * prop `request` does not take the kind it is registered for; one dialog may serve several kinds
 * (`request: BookingRequest<'consumption' | 'spoilage'>`).
 */
export function defineBookingDialogs<const Loaders extends Record<string, BookingDialogLoader>>(
  definition: { [Kind in keyof Loaders]: CheckedLoader<Kind, Loaders[Kind]> }): BookingDialogs {
  return definition;
}

/**
 * For the shell and tests: makes dialogs available; the answer takes them away again. A kind has one dialog: a second one is
 * a defect.
 */
export function registerBookingDialogs(added: BookingDialogs): () => void {
  const kinds = Object.keys(added) as BookingKind[];
  const taken = kinds.filter((kind) => registered.value[kind] !== undefined);
  if (taken.length > 0) {
    throw new Error(`These bookings have a dialog already: ${taken.join(', ')}`);
  }
  registered.value = { ...registered.value, ...added };
  return () => {
    registered.value = Object.fromEntries(Object.entries(registered.value).filter(([kind]) => !(kind in added)));
  };
}

/** For tests: only these dialogs exist, whatever the features register, until the answer is called. */
export function overrideBookingDialogs(only: BookingDialogs): () => void {
  overriding.value = only;
  return () => {
    overriding.value = undefined;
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
  /** Ends this request, once: an answer that comes after it ended leaves the dialog opened since then alone. */
  readonly answer: (result: BookingResult | undefined) => void;
}

const open = shallowRef<OpenBooking>();

/**
 * W03.3: opens the dialog of a booking above the page, which keeps its state, and answers what was booked, or `undefined`
 * when the user gave up, the page below changed, or nothing could be opened: no dialog, no permission, or a second request
 * while a dialog is open or still loading (one booking dialog cannot open another). A page that shows stock opens it through
 * `useStockBooking`, which also reads again and returns the focus; the answer alone does not say that the stock is unchanged.
 */
export function openBooking(request: BookingRequest): Promise<BookingResult | undefined> {
  const load = dialogs.value[request.kind];
  if (load === undefined || open.value !== undefined) {
    return Promise.resolve(undefined);
  }
  return new Promise((resolve) => {
    const own: OpenBooking = {
      request, load,
      answer(result) {
        if (open.value === own) {
          open.value = undefined;
          resolve(result);
        }
      },
    };
    open.value = own;
  });
}

/** For the host in the shell: the booking asked for now. */
export function openedBooking(): Readonly<ShallowRef<OpenBooking | undefined>> {
  return readonly(open) as Readonly<ShallowRef<OpenBooking | undefined>>;
}
