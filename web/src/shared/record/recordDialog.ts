import { onScopeDispose, readonly, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { isAnswerLost, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { useForm, type Form, type FormOptions, type FormRules } from '@/shared/form';

/** What the dialog tells the page: `changed`: the list shows an outdated state; `gone`: someone else deleted the record. */
export interface RecordDialogEvents<R> {
  close(): void;
  saved(record: R): void;
  changed(): void;
  gone(): void;
}

export interface RecordDialogOptions<R, V extends object> {
  /** Prefix of the field ids, unique on the page. */
  id: string;
  /** The record to change; `undefined` for a new one, which starts with `initial`. */
  record: R | undefined;
  initial: V;
  rules: FormRules;
  /** The labels of fields the dialog may hide (`useForm`). */
  labels?: FormOptions<V, R>['labels'];
  unordered?: FormOptions<V, R>['unordered'];
  values(record: R): V;
  load(id: number, signal: AbortSignal): Promise<R>;
  create(values: V): Promise<R>;
  update(id: number, values: V, version: number | undefined): Promise<R>;
  events: RecordDialogEvents<R>;
}

export interface RecordDialogState<R, V extends object> {
  readonly form: Form<V, R>;
  /** The record as last loaded; `undefined` = a new one. */
  readonly record: Readonly<ShallowRef<R | undefined>>;
  /**
   * Whether the dialog may go: asks when there is input. If the answer to a save was lost before, the page reads its
   * records again when the user gives up, for the server may have saved it (W00.7).
   */
  confirmDiscard: () => Promise<boolean>;
  /** For the close event and "cancel": asks when there is input, and does nothing while a save runs. */
  close(): Promise<void>;
  submit(): Promise<void>;
}

/**
 * W07.2, W04.4: a dialog (`<RecordDialog>`) that creates a record or changes one of a list. One instance per opening
 * (`useRecordEditing`): the page renders it while it is open, with a new `key` each time. So the fields, what is sent and
 * every answer belong to this one record; a late answer finds nothing left to change.
 */
export function useRecordDialog<R extends { id: number; version: number }, V extends object>(
  options: RecordDialogOptions<R, V>): RecordDialogState<R, V> {
  const { events } = options;
  const record = shallowRef<R>();
  /** Closing the dialog cancels what it still reads. */
  const closed = new AbortController();
  onScopeDispose(() => closed.abort());

  /** A save whose answer was lost; also when the next attempt was refused, perhaps because this one was saved. */
  let lostAnswer: unknown;
  async function noticingFailure<T>(save: () => Promise<T>): Promise<T> {
    try {
      return await save();
    } catch (error) {
      lostAnswer = isAnswerLost(error) ? error : lostAnswer;
      throw error;
    }
  }

  const form: Form<V, R> = useForm<V, R>({
    id: options.id,
    initial: options.initial,
    rules: options.rules,
    labels: options.labels,
    unordered: options.unordered,
    save: (values, { version }) => {
      const current = record.value;
      return noticingFailure(() => (current === undefined ? options.create(values)
        : noticingGone(() => options.update(current.id, values, version)) as Promise<R>));
    },
    reload: async () => {
      const id = record.value?.id;
      if (id !== undefined) {
        await noticingGone(async () => edit(await options.load(id, closed.signal)));
        events.changed();
      }
    },
  });
  if (options.record !== undefined) {
    edit(options.record);
  }

  function edit(current: R): void {
    record.value = current;
    form.load(options.values(current), current.version);
  }

  /** A 404 means that the record is gone: the page closes the dialog and says so. */
  async function noticingGone<T>(request: () => Promise<T>): Promise<T | undefined> {
    try {
      return await request();
    } catch (error) {
      if (!isApiError(error, ErrorCode.NOT_FOUND)) {
        throw error;
      }
      form.reset();
      events.gone();
      return undefined;
    }
  }

  async function confirmDiscard(): Promise<boolean> {
    if (!await form.confirmDiscard()) {
      return false;
    }
    readAgainAfterLostAnswer(lostAnswer, () => events.changed());
    lostAnswer = undefined;
    return true;
  }

  return {
    form,
    record,
    confirmDiscard,
    async close() {
      if (await confirmDiscard()) {
        events.close();
      }
    },
    async submit() {
      const saved = await form.submit();
      if (saved !== undefined) {
        events.saved(saved);
      }
    },
  };
}

/** What a page shows in its `useRecordDialog` dialog, if anything. */
export interface RecordEditing<E> {
  /** What the open dialog edits; it is open at once, so nothing else can be started while it loads its choices. */
  readonly entry: Readonly<ShallowRef<E | undefined>>;
  /** Counts the openings (`:key` of the dialog): an answer meant for one never reaches the next. */
  readonly opening: Readonly<Ref<number>>;
  /** Someone else deleted the record that was edited: the page says so until `dismiss`. */
  readonly gone: Readonly<Ref<boolean>>;
  open(entry: E): void;
  close(): void;
  dismiss(): void;
  /** For the events `saved` and `gone` of the dialog: closes it and reads the lists again. */
  saved(): Promise<unknown>;
  deleted(): Promise<unknown>;
}

export function useRecordEditing<E>(refresh: () => Promise<unknown>): RecordEditing<E> {
  const entry = shallowRef<E>();
  const opening = ref(0);
  const gone = ref(false);
  const close = (): void => {
    entry.value = undefined;
  };
  return {
    entry,
    opening: readonly(opening),
    gone: readonly(gone),
    open(next) {
      gone.value = false;
      opening.value += 1;
      entry.value = next;
    },
    close,
    dismiss() {
      gone.value = false;
    },
    saved() {
      close();
      return refresh();
    },
    deleted() {
      close();
      gone.value = true;
      return refresh();
    },
  };
}
