import { computed, onMounted, onScopeDispose, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue';
import { revealHeading } from '@/shared/composables/revealHeading';
import { useForm, useRoutedRecord, type Form, type FormRules, type RoutedRecord, type SaveContext } from '@/shared/form';

/** The props every panel takes: `defineProps<RecordPanelProps>()`. */
export interface RecordPanelProps {
  /** The record as the address names it (`ChosenRecord.param`); the page gives the panel the same `:key`. */
  idParam: string;
  canWrite: boolean;
  /** Counts the changes on the page: the record is read again. */
  revision: number;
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
  /** The use counts: taken from the current state also while the form has input. */
  counts(current: R): Partial<R>;
  /** The record was saved or is gone: the lists of the page read again. */
  changed(): void;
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
  /** A save or a change beside the form runs: block the controls beside the form. */
  readonly busy: ComputedRef<boolean>;
  /**
   * Changes a part of the record that has a request of its own (the logo of a store), given in the slot `beside`:
   * `request` gets the record, sends its version and answers it as saved. The form goes on with the new version and
   * keeps its input, as the user changed both; the lists read again. Answers the saved record, or `undefined` when it
   * was not sent (`busy`). A refusal is thrown on: run it in `RecordChanges.run`, which says why. After a conflict a form
   * with input keeps the version it was loaded with, so changes beside it are refused, too, until the user saves
   * (and is offered "reload") or takes the input back.
   */
  change(request: (record: R) => Promise<R>): Promise<R | undefined>;
  /** Saves the form, after a running change beside it: it has the new version then. */
  submit(): Promise<void>;
}

/**
 * W07.1, W08.1: the chosen record beside its list: loading (gone, failed, "try again"), the form, saving, and following
 * the changes made elsewhere on the page. One instance per record.
 */
export function useRecordPanel<R extends { version: number }, V extends object>(props: Readonly<RecordPanelProps>,
  options: RecordPanelOptions<R, V>): RecordPanelState<R, V> {
  const record = shallowRef<R>();
  const heading = ref<HTMLElement | null>(null);
  /** Leaving the record cancels its requests, so a page left behind reports no failure. */
  const leaving = new AbortController();
  onScopeDispose(() => leaving.abort());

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
      options.changed();
      return { values: options.values(saved), version: saved.version };
    },
    reload: load,
  });

  async function load(): Promise<void> {
    const loaded = await routed.load(() => options.load(routed.id, leaving.signal));
    if (loaded !== undefined) {
      record.value = loaded;
      form.load(options.values(loaded), loaded.version);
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
      record.value = { ...record.value, ...options.counts(current) };
      return;
    }
    record.value = current;
    form.rebase(options.values(current), current.version);
  }

  function takeOwnChange(before: R, saved: R): void {
    if (!form.busy.value && form.version.value === before.version) {
      record.value = saved;
      form.rebase(options.values(saved), saved.version);
    }
  }

  const changing = shallowRef<Promise<R>>();
  const busy = computed(() => form.busy.value || changing.value !== undefined);

  async function change(request: (current: R) => Promise<R>): Promise<R | undefined> {
    const before = record.value;
    if (before === undefined || busy.value) {
      return undefined;
    }
    const running = routed.guard(() => request(before));
    changing.value = running;
    try {
      const saved = await running;
      takeOwnChange(before, saved);
      options.changed();
      return saved;
    } finally {
      changing.value = undefined;
    }
  }

  async function submit(): Promise<void> {
    await changing.value?.catch(() => undefined); // who started it handles the failure
    await form.submit();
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
      discardInput: () => form.reset(),
      takeOwnChange,
    },
    busy,
    change,
    submit,
  };
}
