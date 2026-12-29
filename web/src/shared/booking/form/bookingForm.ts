import { computed, nextTick, readonly, shallowReadonly, shallowRef, watch, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, type ApiError, type Shortage, type UnitAmount } from '@/api';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { localDateTime, maxLength, useForm, type Form, type FormOptions, type FormRules, type StoredText, type Validator } from '@/shared/form';
import { rulePathOf } from '@/shared/form/paths';
import { textKey, type TextKey } from '@/shared/i18n';
import { createBookingSender, type IdempotencyHeaders } from '../idempotency';
import type { BookingKind, BookingResult } from '../requests';
import { amountInput, fieldOfLine } from './amounts';
import { NOTE_MAX_LENGTH, useBookingHead, type BookingHead, type BookingHeadValues, type BookingType } from './bookingHead';

export interface BookingFormOptions<V extends BookingHeadValues, Body> {
  /**
   * Prefix of the field ids: `booking-<kind>`. A reversal (W21.3) and the entries saved together in their table (W06.6) are no kinds a
   * page asks for, but have the same form.
   */
  kind: BookingKind | 'reversal' | 'entries';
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
  /** What is said of a conflict (409) in place of the usual text, for a booking that can say more about it. */
  conflictText?: (error: ApiError) => TextKey | undefined;
  /**
   * Makes the request of `values`: what the form held when the button was pressed. It reads nothing of the form itself, least of
   * all after an `await`, but which fields are left empty (`Proposals.isLeftEmpty`), at once: the form does not change while it sends. For
   * a repetition after a lost answer it is not asked again.
   */
  request: (values: V) => Body | Promise<Body>;
  send: (body: Body, headers: IdempotencyHeaders) => Promise<BookingResult>;
  /**
   * D59: what is entered was read off the entry in the state the form holds (an amount counted), so the version is part of the input: against
   * another state the same number is another booking.
   */
  isAgainstVersion?: boolean;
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

/** Why a press booked nothing although nothing is wrong with the input; the next press may book. It says nothing about earlier ones. */
export interface BookingNotice {
  /**
   * `changed`: these fields have another proposal by now, or ask for something; `unchecked`: the proposals could not be asked for.
   * `effect`: the booking does something beyond the input that the page had not said yet; `unforeseen`: that could not be asked for.
   * `entryChanged`, `entryGone`: the server refused the booking because the entry is not as it was shown, or not in stock any more;
   * `entryChanged` also: the form has taken a newer state of the entry beside input (`useEntryBooking`), and nothing was sent.
   * `entryUnread`: the form could not show the entry, so nobody has seen what would be booked.
   * `entryNotShown`: it is not as it was shown, and the form could not read how it is now.
   * `shownNow`: what would be booked is on the page only since this press; `undetermined`: it could not be asked for, and without that
   * nothing is booked.
   */
  readonly reason: 'changed' | 'unchecked' | 'effect' | 'unforeseen' | 'entryChanged' | 'entryGone' | 'entryUnread' | 'entryNotShown'
    | 'shownNow' | 'undetermined';
  /** Paths (`lines[1].dueDate`), called as in `labels`. */
  readonly fields: readonly string[];
}

export interface BookingForm<V extends BookingHeadValues> {
  readonly form: Form<V, BookingResult>;
  readonly head: BookingHead;
  /** Books; after it was booked the form is as at the beginning and `events.booked` has run. */
  submit(): Promise<void>;
  /** The id of the frame around the fields (`<BookingFields>`), which has the focus while the field it belongs to is not there. */
  readonly frameId: string;
  /** There is a booking nobody knows about that can still be repeated, whatever the input is now. The fields must stay then. */
  readonly hasUnanswered: Readonly<Ref<boolean>>;
  /**
   * D58: takes an amount the server named into the line with this path (`lines[0]`; `''`: a request without lines), unchanged; its field gets the focus, because
   * the button that offered the amount goes (Q-UX-1).
   */
  takeAmount(line: string, amount: Pick<UnitAmount, 'amount' | 'unit'>): Promise<void>;
  /** Whether the input was sent already without an answer: booking it again repeats that request, so no rule about the stock applies. */
  isRepeat(): boolean;
  /**
   * The form may change: nothing is being sent, and the input would not repeat what was sent without an answer. From the press of the
   * button until then it stays as it is, or a repetition would be another booking (FM-BK-6). Reactive.
   */
  isOpen(): boolean;
  /**
   * A proposal for one field, by its path (`lines[0].dueDate`), as `form.propose`: never replaces what the user entered, and is
   * no input itself, so leaving asks nothing because of it. While the form may not change (`isOpen`) it is held back; then the
   * latest one of the field is put in, unless it was booked or given up: only the key is for the next booking as well.
   */
  propose(path: string, value: unknown): void;
  /**
   * What is asked between the press and the request, while the form is `busy` (`useProposals` does it): an answer means that
   * nothing is booked, and why. Not asked for a repetition.
   */
  beforeSending(check: () => Promise<BookingNotice | undefined>): void;
  /**
   * Asked about every refusal of a booking (`useSeenEntry`), after the pages were told of it and while the form is still `busy`: an answer is
   * said in place of the message of the form. `sent`: the values the refused request was made of, for a repetition those of the first one.
   */
  explainRefusal(explain: (error: ApiError, sent: V) => Promise<BookingNotice | undefined>): void;
  /**
   * What must be said of a booking whose answer was lost, for as long as it can still be repeated: until a booking was answered,
   * the repetition was refused, or the user has given it up. `repeat`: the input would repeat it, `another`: it would be another booking.
   * `undefined` also while the message of the form says it (right after the answer was lost).
   */
  readonly unanswered: ComputedRef<'repeat' | 'another' | undefined>;
  /** Said beside the button until something is entered or the button is pressed again. */
  readonly notice: Readonly<ShallowRef<BookingNotice | undefined>>;
  dismissNotice(): void;
  /** What the fields of a notice are called; in a form with several lines or parts with its number. */
  namesOf(notice: BookingNotice): StoredText[];
  /**
   * For what the user began before the press and what is answered later (a scan): whether nothing has been sent since `mark` was
   * called and nothing is being sent. Else it is dropped, and said where the user would miss it.
   */
  mark(): () => boolean;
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
/**
 * What the values of a form say of what the page has read, by the names every form gives them: the version of an entry (`version`) and those of
 * several (`versions`). They are values because the request is made of them, but the user has not entered them.
 */
const READ_BY_PAGE: readonly string[] = ['version', 'versions'];
const withoutRead = (name: string, value: unknown): unknown => (READ_BY_PAGE.includes(name) ? undefined : value);

/** The array a path leads into and the place in it: `parts[1].amount`. */
const ROW_OF_PATH = /^(\w+)\[(\d+)\]/;
/** What the rows of an array are called: the parts of a split are no entries yet. */
const FIELD_OF_ROW: Readonly<Record<string, TextKey>> = { parts: textKey('web.booking.form.fieldOfPart') };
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
  /** Bookings without an answer can still be repeated: the sender keeps their keys. */
  const hasUnanswered = shallowRef(false);
  /** The message of the form is the one about the lost answer. */
  const isLossSaid = shallowRef(false);
  const shortages = shallowRef<readonly Shortage[]>([]);
  const labels: NonNullable<FormOptions<V, BookingResult>['labels']> = { ...HEAD_LABELS, ...options.labels };
  /**
   * FM-BK-6, D54, D72: what the user has entered, as one text. It alone tells whether an input was sent before: the entry is read again
   * after a lost answer, and the same input with its newer version is still the same booking, however often it was changed and changed back.
   * Unless the input is about a version (`isAgainstVersion`): once the form has taken a newer state, it is another one.
   */
  const inputOf = (values: V): string => JSON.stringify(values, options.isAgainstVersion === true ? undefined : withoutRead);
  /** The values the last request was made of. */
  let sentValues = options.initial;
  const sender = createBookingSender<{ body: Body; values: V }, BookingResult>({
    post({ body, values }, headers) {
      sentValues = values;
      return options.send(body, headers);
    },
    lost(error) {
      lost = error;
      options.events.changed();
    },
  });

  function failureText(error: ApiError): TextKey | null | undefined {
    if (notice.value !== undefined) {
      return null; // said by the notice
    }
    if (error === lost) {
      isLossSaid.value = true;
      return textKey('web.booking.form.lost');
    }
    return error.code === ErrorCode.CONCURRENT_MODIFICATION ? options.conflictText?.(error) ?? textKey('web.booking.form.conflict') : undefined;
  }

  /** The key proposed stays, whatever the user chose for the booking before. */
  const beginning = (): V => ({ ...options.initial, keyId: form.loaded.value.keyId });

  const checks: (() => Promise<BookingNotice | undefined>)[] = [];
  const explanations: ((error: ApiError, sent: V) => Promise<BookingNotice | undefined>)[] = [];
  const notice = shallowRef<BookingNotice>();
  /** How many bookings have been sent. */
  let sent = 0;

  /** What was sent once was right then: whatever the form has learned since, a repetition is the same request. */
  const unlessRepeated = (rule: Validator): Validator => (value, context) => (isRepeat() ? undefined : rule(value, context));
  const guarded = (rules: FormRules): FormRules =>
    Object.fromEntries(Object.entries(rules).map(([path, all]) => [path, all.map(unlessRepeated)]));

  /** Asks the checks one after another; the first that objects says why nothing is booked. */
  async function isReady(): Promise<boolean> {
    if (!isRepeat()) {
      for (const check of checks) {
        notice.value = await check();
        if (notice.value !== undefined) {
          return false;
        }
      }
    }
    return true;
  }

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
        for (const explain of explanations) {
          notice.value ??= await explain(error, sentValues);
        }
      }
      throw error;
    }
  }

  const ownForm: Form<V, BookingResult> = useForm<V, BookingResult>({
    id: `booking-${options.kind}`,
    initial: options.initial,
    rules: guarded({
      note: [maxLength(NOTE_MAX_LENGTH)], occurredAt: [localDateTime()],
      keyId: [(value) => (head.keyRequired.value && value === ''
        ? { code: 'REQUIRED', key: textKey('web.booking.form.keyRequired') } : undefined)],
      ...options.rules,
    }),
    labels,
    ready(values) {
      sentValues = values; // what the preview refuses is this input
      return noticingRefusal(isReady);
    },
    async save(values) {
      sent += 1;
      try {
        return await noticingRefusal(() => sender.send(inputOf(values), async () => ({ values, body: await options.request(values) })));
      } finally {
        hasUnanswered.value = sender.hasUnanswered();
      }
    },
    saved() {
      dropHeld();
      return { values: beginning() };
    },
    reload: async () => {
      const version = await options.refresh();
      form.rebase(form.loaded.value, version ?? form.version.value); // takes the conflict away and keeps what was entered
    },
    failureText,
    ...(options.fieldOf === undefined ? {} : { fieldOf: options.fieldOf }),
  });
  /** What was said of the lost answer ("if you book again without changing anything …") holds only for the input that was sent. */
  const form: Form<V, BookingResult> = { ...ownForm,
    message: computed(() => (isLossSaid.value && hasUnanswered.value && !isRepeat() ? undefined : ownForm.message.value)) };

  watch(() => JSON.stringify(form.values), () => {
    shortages.value = [];
  });

  const isRepeat = (): boolean => sender.isRepeat(inputOf(form.values));
  const isOpen = (): boolean => !form.busy.value && !isRepeat();

  /** Proposals that arrived while the form may not change, by their path. */
  const held = new Map<string, unknown>();
  function propose(path: string, value: unknown): void {
    if (isOpen()) {
      form.propose(path, value);
    } else {
      held.set(path, value);
    }
  }
  function release(): void {
    const waiting = [...held];
    held.clear();
    waiting.forEach(([path, value]) => propose(path, value));
  }
  /** They were for the booking that is done or given up; the default key is that of the next one, too. */
  function dropHeld(): void {
    [...held.keys()].filter((path) => path !== 'keyId').forEach((path) => held.delete(path));
  }
  watch(isOpen, (now) => {
    if (now) {
      release();
    }
  });

  /** The user has given up what was entered. */
  function forget(): void {
    sender.forget();
    hasUnanswered.value = false;
    notice.value = undefined;
    dropHeld();
    release();
  }

  const head = useBookingHead(options.type, (keyId) => propose('keyId', keyId));

  return {
    form, head, isRepeat, isOpen, propose, shortages,
    unanswered: computed(() => {
      const isSaid = isLossSaid.value && form.message.value !== undefined;
      return !hasUnanswered.value || isSaid ? undefined : isRepeat() ? 'repeat' : 'another';
    }),
    notice: shallowReadonly(notice),
    hasUnanswered: readonly(hasUnanswered),
    dismissNotice() {
      notice.value = undefined;
    },
    beforeSending: (check) => checks.push(check),
    explainRefusal: (explain) => explanations.push(explain),
    namesOf: ({ fields }) => fields.flatMap((path): StoredText[] => {
      const label = labels[rulePathOf(path)];
      const [, rows = '', index] = ROW_OF_PATH.exec(path) ?? [];
      const all = (form.values as Record<string, unknown>)[rows];
      return label === undefined ? [] : [!Array.isArray(all) || all.length < 2 ? { key: label }
        : { key: FIELD_OF_ROW[rows] ?? textKey('web.booking.form.fieldOfLine'), args: [{ number: Number(index) + 1 }, { key: label }] }];
    }),
    mark() {
      const before = form.busy.value ? undefined : sent;
      return () => sent === before && !form.busy.value;
    },
    frameId: `booking-${options.kind}-fields`,
    async takeAmount(line, available) {
      const { amount, unit } = amountInput(available);
      form.set(fieldOfLine(line, 'amount'), amount);
      form.set(fieldOfLine(line, 'unit'), unit);
      await nextTick();
      document.getElementById(form.idOf(fieldOfLine(line, 'amount')))?.focus();
    },
    clear() {
      forget();
      form.load(beginning());
    },
    replace(values) {
      forget();
      const base = form.loaded.value;
      for (const field of Object.keys(values)) {
        form.set(field, base[field as keyof V]); // as if untouched, so that messages inside it go, too
      }
      form.rebase({ ...base, ...values }, form.version.value);
    },
    async submit() {
      if (!form.busy.value) {
        notice.value = undefined; // of an earlier press, whatever becomes of this one
        isLossSaid.value = false;
      }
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
      forget();
      if (lost !== undefined) {
        lost = undefined;
        options.events.changed();
      }
      return true;
    },
  };
}
