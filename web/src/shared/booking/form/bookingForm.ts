import { nextTick, shallowRef, watch, type ShallowRef } from 'vue';
import { ErrorCode, type ApiError, type Shortage, type UnitAmount } from '@/api';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { localDateTime, maxLength, useForm, type Form, type FormOptions, type FormRules } from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import { createBookingSender, type IdempotencyHeaders } from '../idempotency';
import type { BookingKind, BookingResult } from '../requests';
import { amountInput, fieldOfLine } from './amounts';
import { NOTE_MAX_LENGTH, useBookingHead, type BookingHead, type BookingHeadValues, type BookingType } from './bookingHead';

export interface BookingFormOptions<V extends BookingHeadValues, Body> {
  /** Prefix of the field ids: `booking-<kind>`. */
  kind: BookingKind;
  /** Whose keys are offered. */
  type: BookingType;
  /** Everything the user enters, fields named by their path in the request (`lines[0].amount`), with `EMPTY_HEAD`. */
  initial: V;
  /** Rules of the fields beside the head. */
  rules?: FormRules;
  labels?: FormOptions<V, BookingResult>['labels'];
  /** A field the form offers once for all lines, as for `useForm`: `lines[1].storeId` → `storeId`. */
  fieldOf?: (serverField: string) => string;
  /** The server refused the booking: a choice whose records are older than the server's is read again (`useRecordField`). */
  refused?: (error: ApiError) => void;
  /** Makes the request of what was entered; for a repetition after a lost answer it is not asked again. */
  request: (values: V) => Body | Promise<Body>;
  send: (body: Body, headers: IdempotencyHeaders) => Promise<BookingResult>;
  /**
   * Reads again what the form shows of the stock ("reload" after a conflict), never touching the input. What it shows also
   * follows the revision of the stock (`useStockRevision`), which every refusal and lost answer raises. A booking against a
   * version answers the version read now.
   */
  refresh: () => Promise<number | undefined>;
  events: {
    booked: (result: BookingResult) => void;
    changed: () => void;
  };
}

export interface BookingForm<V extends BookingHeadValues> {
  readonly form: Form<V, BookingResult>;
  readonly head: BookingHead;
  /** Books; after it was booked the form is as at the beginning and `events.booked` has run. */
  submit(): Promise<void>;
  /** The id of the frame around the fields (`<BookingFields>`), which has the focus while the field it belongs to is not there. */
  readonly frameId: string;
  /**
   * D58: takes an amount the server named into the line with this path (`lines[0]`; `''`: a request without lines), unchanged; its field gets the focus, because
   * the button that offered the amount goes (Q-UX-1).
   */
  takeAmount(line: string, amount: Pick<UnitAmount, 'amount' | 'unit'>): Promise<void>;
  /** Whether the input was sent already without an answer: booking it again repeats that request, so no rule about the stock applies. */
  isRepeat(): boolean;
  /**
   * A proposal for one field, by its path (`lines[0].dueDate`), as `form.propose`: never replaces what the user entered, and is
   * no input itself, so leaving asks nothing because of it. While the input would repeat what was sent it does nothing.
   */
  propose(path: string, value: unknown): void;
  /** Sets fields whatever the user entered, as a new beginning: another product was chosen. */
  replace(values: Partial<V>): void;
  /** The form as at the beginning, but for the proposed key. */
  clear(): void;
  /** What a refused booking lacked (422), until something is entered or booked again; the preview says it more exactly. */
  readonly shortages: Readonly<ShallowRef<readonly Shortage[]>>;
  /**
   * Whether the form may go: asks when there is input. Then the input is given up: what was sent without an answer is not
   * repeated any more (`createBookingSender`), and after a lost answer the pages read the stock once more.
   */
  confirmDiscard(): Promise<boolean>;
}

const BAD_REQUEST = 400;
const HEAD_LABELS = {
  keyId: textKey('web.booking.form.key'), note: textKey('web.booking.form.note'), occurredAt: textKey('web.booking.form.occurredAt'),
} as const;

/**
 * W19, W20: the form of every booking. A `useForm` whose save books exactly once (`createBookingSender`), with the head all
 * bookings share. A lost answer is said as such: nobody knows whether it was booked, and booking again without a change books
 * nothing twice. A conflict offers "reload", which reads the stock again and keeps the input.
 */
export function useBookingForm<V extends BookingHeadValues, Body>(options: BookingFormOptions<V, Body>): BookingForm<V> {
  /** The error of the last booking whose answer was lost; unlike an error while the request was being made. */
  let lost: unknown;
  const shortages = shallowRef<readonly Shortage[]>([]);
  const sender = createBookingSender<Body, BookingResult>({ post: options.send, lost: (error) => {
    lost = error;
    options.events.changed();
  } });

  function failureText(error: ApiError): TextKey | undefined {
    if (error === lost) {
      return textKey('web.booking.form.lost');
    }
    return error.code === ErrorCode.CONCURRENT_MODIFICATION ? textKey('web.booking.form.conflict') : undefined;
  }

  /** The key proposed stays, whatever the user chose for the booking before. */
  const beginning = (): V => ({ ...options.initial, keyId: form.loaded.value.keyId });

  /** A 409 or 422 says that the stock is not what the pages show; a key that is refused, that the keys are not. */
  async function noticingRefusal<T>(book: () => Promise<T>): Promise<T> {
    try {
      shortages.value = [];
      return await book();
    } catch (error) {
      if (isRefusal(error)) {
        shortages.value = error.shortages;
        options.refused?.(error);
        if (error.errorsOf('keyId').length > 0) {
          void head.types.refresh();
        }
        if (error.status !== BAD_REQUEST) {
          options.events.changed();
        }
      }
      throw error;
    }
  }

  const form: Form<V, BookingResult> = useForm<V, BookingResult>({
    id: `booking-${options.kind}`,
    initial: options.initial,
    rules: {
      note: [maxLength(NOTE_MAX_LENGTH)], occurredAt: [localDateTime()],
      keyId: [(value) => (head.keyRequired.value && value === ''
        ? { code: 'REQUIRED', key: textKey('web.booking.form.keyRequired') } : undefined)],
      ...options.rules,
    },
    labels: { ...HEAD_LABELS, ...options.labels },
    save: (values) => noticingRefusal(() => sender.send(JSON.stringify(values), () => options.request(values))),
    saved: () => ({ values: beginning() }),
    reload: async () => {
      const version = await options.refresh();
      form.rebase(form.loaded.value, version ?? form.version.value); // takes the conflict away and keeps what was entered
    },
    failureText,
    ...(options.fieldOf === undefined ? {} : { fieldOf: options.fieldOf }),
  });

  watch(() => JSON.stringify(form.values), () => {
    shortages.value = [];
  });

  const isRepeat = (): boolean => sender.isRepeat(JSON.stringify(form.values));

  function propose(path: string, value: unknown): void {
    if (!isRepeat()) { // else what was sent must stay as it is
      form.propose(path, value);
    }
  }

  const head = useBookingHead(options.type, (keyId) => propose('keyId', keyId));

  return {
    form, head, isRepeat, propose, shortages,
    frameId: `booking-${options.kind}-fields`,
    async takeAmount(line, available) {
      const { amount, unit } = amountInput(available);
      form.set(fieldOfLine(line, 'amount'), amount);
      form.set(fieldOfLine(line, 'unit'), unit);
      await nextTick();
      document.getElementById(form.idOf(fieldOfLine(line, 'amount')))?.focus();
    },
    clear() {
      sender.forget();
      form.load(beginning());
    },
    replace(values) {
      sender.forget();
      const base = form.loaded.value;
      for (const field of Object.keys(values)) {
        form.set(field, base[field as keyof V]); // as if untouched, so that messages inside it go, too
      }
      form.rebase({ ...base, ...values }, form.version.value);
    },
    async submit() {
      const result = await form.submit();
      if (result !== undefined) {
        lost = undefined;
        options.events.booked(result);
      }
    },
    async confirmDiscard() {
      if (!await form.confirmDiscard()) {
        return false;
      }
      sender.forget();
      if (lost !== undefined) {
        lost = undefined;
        options.events.changed();
      }
      return true;
    },
  };
}
