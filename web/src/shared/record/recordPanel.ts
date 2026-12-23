import { computed, onMounted, onScopeDispose, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue';
import { isApiError } from '@/api';
import { revealHeading } from '@/shared/composables/revealHeading';
import { showPageNotice } from '@/shared/composables/pageNotices';
import {
  leaveRequestCount, TRY_AGAIN, trackUnsavedChanges, useForm, useRoutedRecord, type Form, type FormRules, type RoutedRecord,
  type SaveContext, type StoredText,
} from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import {
  isRefusal, isSessionAnswer, useRecordChanges, type FieldChange, type RecordChanges,
} from './recordChanges';

/** A refused change of a record the user has left: its name and the reason. */
const LEFT = textKey('web.record.change.left');

/** The props every panel takes: `defineProps<RecordPanelProps>()`. */
export interface RecordPanelProps {
  /** The record as the address names it (`ChosenRecord.param`); the page gives the panel the same `:key`. */
  idParam: string;
  canWrite: boolean;
  /** Counts the changes on the page: the record is read again. */
  revision: number;
  /**
   * The changes of the list beside it (`RecordSection.changes`). They and the panel send the version of the same
   * record, so they never overlap: while the panel saves they are blocked, and the panel's save waits for the one running.
   */
  changes: RecordChanges;
  /** The user chose the record on the page: its heading takes the focus once it is shown (Q-UX-1). */
  chosenHere: boolean;
}

/** What the page may do with a panel: `defineExpose(panel.handle)`. */
export interface RecordPanelHandle<R> {
  /** Puts the focus on the heading and brings it into view. */
  reveal(): void;
  /** The record was deleted: its input is no change to ask about. */
  discardInput(): void;
  /**
   * The user changed the record beside the panel (its place in the order, active), from `before` to `saved`: a form of
   * the state `before` goes on with the new one and keeps its input. One of another state stays as it is: someone else
   * changed the record too, and saving it is answered with the conflict.
   */
  takeOwnChange(before: R, saved: R): void;
}

export interface RecordPanelOptions<R, V extends object> {
  /** Prefix of the field ids, unique on the page. */
  id: string;
  /** The values of the form before the record is loaded. */
  initial: V;
  rules: FormRules;
  load(id: number, signal: AbortSignal): Promise<R>;
  /** Sends the values; `context.version` is the version to send, `context.changes` what the user changed. */
  save(id: number, values: V, context: SaveContext<V>): Promise<R>;
  /** The values of a record as the form edits them. */
  values(record: R): V;
  /** What the form does not edit (use counts, the logo): taken from the current state also while the form has input. */
  counts(current: R): Partial<R>;
  /** The record was saved or is gone: the lists of the page read again. */
  changed(): void;
  /** What is said when someone else changed the record before a `change` beside the form; default: a text for any record. */
  conflict?: TextKey;
}

/** The state of a panel, for `<RecordPanel :panel>`. */
export interface RecordPanelState<R, V extends object> {
  /** The record as last read; `undefined` until it is loaded. */
  readonly record: Readonly<Ref<R | undefined>>;
  readonly routed: RoutedRecord;
  readonly form: Form<V, R>;
  /** The heading (`tabindex="-1"`), set by `RecordPanel`. */
  readonly heading: Ref<HTMLElement | null>;
  readonly handle: RecordPanelHandle<R>;
  /** A save, a change beside the form or one of the list runs: block the controls beside the form. */
  readonly busy: ComputedRef<boolean>;
  /** Why the last `change` was refused, shown by `RecordPanel` above the slot `beside`. */
  readonly besideMessage: Pick<RecordChanges, 'busy' | 'message' | 'dismiss'>;
  /**
   * Changes a part of the record that has a request of its own (the logo of a store), given in the slot `beside`:
   * `request` gets the record, sends its version and answers it as saved. The form goes on with the new version and
   * keeps its input, as the user changed both; the lists read again. Answers the saved record, or `undefined` when it
   * was not sent (`busy`) or refused. The panel says why it was refused; a failure (network, 5xx) is thrown on to the
   * global handler, and the record is read again, as the server may have saved the change all the same. After a conflict a form with input keeps the version it was loaded with, so changes beside it are
   * refused, too, until the user saves (and is offered "reload") or takes the input back; "reload" takes the message
   * away.
   *
   * Leaving the record or the page waits for the answer, as for a save. If the user has left when it is a refusal, the
   * notice area says so with the name of the record: it is there on every page, the panel and its list are not.
   *
   * `field`: the field the change takes its value from (the file of a logo); a refusal of that value is said there.
   */
  change(request: (record: R) => Promise<R>, field?: FieldChange): Promise<R | undefined>;
  /** Saves the form, after a running change beside it or of the list: it has the new version then. */
  submit(): Promise<void>;
}

/**
 * W07.1, W08.1: the chosen record beside its list: loading (gone, failed, "try again"), the form, saving, and following
 * the changes made elsewhere on the page. One instance per record.
 */
export function useRecordPanel<R extends { name: string; version: number }, V extends object>(props: Readonly<RecordPanelProps>,
  options: RecordPanelOptions<R, V>): RecordPanelState<R, V> {
  const record = shallowRef<R>();
  const heading = ref<HTMLElement | null>(null);
  /** Leaving the record cancels its requests, so a page left behind reports no failure. */
  const leaving = new AbortController();
  onScopeDispose(() => leaving.abort());

  /** Someone else changed the record while the form has input: its state is read once the input is gone. */
  let outdated = false;

  const routed = useRoutedRecord({
    idParam: props.idParam,
    reload: load,
    onGone: () => {
      form.reset();
      options.changed();
    },
  });

  const form: Form<V, R> = useForm<V, R>({
    id: options.id,
    initial: options.initial,
    rules: options.rules,
    save: (values, context) => routed.guard(() => options.save(routed.id, values, context)),
    saved: (saved) => {
      record.value = saved;
      outdated = false;
      options.changed();
      return { values: options.values(saved), version: saved.version };
    },
    reload: load,
  });

  async function load(): Promise<void> {
    const loaded = await routed.load(() => options.load(routed.id, leaving.signal));
    if (loaded !== undefined) {
      record.value = loaded;
      outdated = false;
      form.load(options.values(loaded), loaded.version);
      beside.dismiss(); // a refusal beside the form spoke of the state before
    }
  }

  /**
   * The current state after a change on the page. A form without input follows what someone else changed meanwhile. One
   * with input keeps its values and its version, so that saving it is answered with the conflict instead of replacing
   * the other change unseen; only the counts are taken. An answer older than the state shown changes nothing.
   */
  async function refresh(): Promise<void> {
    if (routed.state.value !== 'ready') {
      return;
    }
    const current = await routed.run(() => options.load(routed.id, leaving.signal));
    if (current === undefined || record.value === undefined || current.version < record.value.version) {
      return;
    }
    if (form.dirty.value) {
      outdated = current.version > record.value.version;
      record.value = { ...record.value, ...options.counts(current) };
      return;
    }
    record.value = current;
    outdated = false;
    form.rebase(options.values(current), current.version);
  }
  watch(() => form.dirty.value, async (dirty) => {
    if (!dirty && outdated) {
      await refresh();
    }
  });

  function takeOwnChange(before: R, saved: R): void {
    if (!form.busy.value && form.version.value === before.version) {
      record.value = saved;
      form.rebase(options.values(saved), saved.version);
    }
  }

  /** The last refusal whose reason the user may not have seen, as leaving waited for it; and the requests to leave then. */
  let unread: { message: StoredText; name: string; leaveRequests: number } | undefined;
  const beside = useRecordChanges({
    refresh: () => Promise.resolve(options.changed()),
    conflict: options.conflict ?? textKey('web.record.change.besideConflict'),
    refused: (message) => {
      unread = { message, name: record.value?.name ?? '', leaveRequests: leaveRequestCount() };
    },
  });
  const submitting = ref(false);
  let saving: Promise<void> = Promise.resolve();
  const writing = computed(() => form.busy.value || submitting.value || beside.running.value);
  onScopeDispose(props.changes.blockedBy(() => writing.value));
  /** The record was deleted. The deletion then leaves the panel: that must not wait for a save which waits for it. */
  let discarded = false;
  onScopeDispose(trackUnsavedChanges(() => false, () => (!discarded && (submitting.value || beside.running.value)
    ? Promise.all([beside.settled(), saving]) : undefined)));

  /**
   * The answer to a change was lost (network, timeout, 5xx): whether it was saved, only the record says. Nothing is
   * reported when it cannot be read either: the failure of the change already is.
   */
  async function readAfterFailure(before: R): Promise<void> {
    try {
      const current = await routed.run(() => options.load(routed.id, leaving.signal));
      if (current !== undefined && current.version !== before.version) {
        options.changed(); // the lists read again, and with them this panel
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  async function change(request: (current: R) => Promise<R>, field?: FieldChange): Promise<R | undefined> {
    const before = record.value;
    if (before === undefined || busy.value) {
      return undefined;
    }
    let saved: R | undefined;
    const leaveRequests = leaveRequestCount();
    try {
      await beside.run(async () => {
        saved = await routed.guard(() => request(before));
        takeOwnChange(before, saved);
        options.changed();
      }, field);
    } catch (error) {
      if (isApiError(error) && !isRefusal(error) && !isSessionAnswer(error)) {
        void readAfterFailure(before);
      }
      throw error;
    }
    if (unread?.leaveRequests === leaveRequests) {
      unread = undefined; // nobody asked to leave meanwhile: the user reads it here
    }
    return saved;
  }

  /** The panel goes with its message. A later request to leave means that the user had stayed and read it. */
  onScopeDispose(() => {
    if (unread?.leaveRequests === leaveRequestCount()) {
      const { message, name } = unread;
      showPageNotice('key' in message ? { key: LEFT, args: [name, { key: message.key }] }
        : { key: LEFT, args: [name, message.text], server: { language: message.language, foreign: TRY_AGAIN } });
    }
  });

  const busy = computed(() => writing.value || props.changes.running.value);

  async function sendWhenFree(): Promise<void> {
    await beside.settled();
    await props.changes.settled();
    if (!discarded && !leaving.signal.aborted && !routed.unavailable.value) { // it may have deleted the record
      await form.submit();
    }
  }

  async function submit(): Promise<void> {
    if (submitting.value) {
      return;
    }
    submitting.value = true;
    const sending = sendWhenFree();
    saving = sending.catch(() => undefined);
    try {
      await sending;
    } finally {
      submitting.value = false;
    }
  }

  function reveal(focusBefore: Element | null = document.activeElement): void {
    revealHeading(heading.value, focusBefore);
  }

  onMounted(async () => {
    const focusBefore = document.activeElement;
    await load();
    if (props.chosenHere) {
      reveal(focusBefore);
    }
  });
  watch(() => props.revision, refresh);

  return {
    record,
    routed,
    form,
    heading,
    handle: {
      reveal: () => reveal(),
      discardInput() {
        discarded = true;
        form.reset();
      },
      takeOwnChange,
    },
    busy,
    besideMessage: beside,
    change,
    submit,
  };
}
