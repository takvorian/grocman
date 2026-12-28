import {
  computed, nextTick, onScopeDispose, reactive, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef, type VNode,
} from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { isFocusLost, keepingFocus } from '@/shared/composables/focusReturn';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';
import { copyValues, sameValues } from './equality';
import { rulePathOf, setValueAt, valueAt } from './paths';
import { afterPointerInteraction, watchPointerPresses } from './pointerInteraction';
import { serverFieldMessage, useStoredMessages, type StoredFieldMessage, type StoredText } from './storedMessages';
import { confirmDiscard, leaveRequestCount, trackUnsavedChanges } from './unsavedChanges';
import type { FormRules, ValidationMessage } from './validators';

/** What `save` gets besides the values: the version the form was loaded with and the changed fields. */
export interface SaveContext<T> {
  /** The version of the loaded entity (API-C-6); `undefined` for a new one. */
  version: number | undefined;
  /** The top-level fields that differ from the loaded state, with their new values (for PATCH). */
  changes: Partial<T>;
}

/** The new loaded state after a successful save: the saved entity as form values, and its new version. */
export interface FormState<T> {
  values: T;
  version?: number;
}

export interface FormOptions<T extends object, R> {
  /** Prefix of the field ids (`<id>-<path>`): unique on the page. */
  id: string;
  /** The values of a new entity, and the shape of the values. */
  initial: T;
  rules?: FormRules;
  /**
   * The field labels by rule path (`name`, `lines[].amount`): a server error of a field the page does not show is
   * shown in the form's message as "<label>: <message>".
   */
  labels?: Readonly<Record<string, TextKey>>;
  /** Arrays whose order is no change (rule paths: `roles`, `lines[].tags`). */
  unordered?: readonly string[];
  /** Sends the values; throw the `ApiError` of the call (field errors, 409) and the form shows it. */
  save: (values: T, context: SaveContext<T>) => Promise<R>;
  /** The loaded state after saving; without it the saved values stay as they are (same version). */
  saved?: (result: R) => FormState<T>;
  /** After a 409: loads the current state of the entity (the page calls `form.load(…)` with it). */
  reload?: () => Promise<void>;
  /**
   * An own message in place of the form's for a failure: what a lost answer or a conflict (409) means here (a booking,
   * whose repetition books nothing twice). `undefined`: the usual message.
   */
  failureText?: (error: ApiError) => TextKey | undefined;
}

/**
 * The properties a field component takes: `<UiTextField v-bind="form.bind('name')" :label="…" />`. The vnode hooks
 * tell the form which fields are on the page: an error of a field that is not shown goes to the form's message.
 */
export interface FieldBinding<V = unknown> {
  id: string;
  modelValue: V;
  'onUpdate:modelValue': (value: V) => void;
  onBlur: () => void;
  errors: readonly FieldMessage[];
  onVnodeMounted: (vnode: VNode) => void;
  onVnodeUpdated: (vnode: VNode) => void;
  onVnodeUnmounted: (vnode: VNode) => void;
}

/**
 * W00.7: the rows of an array field (`lines`): add, remove and move them through here, so that the errors of each row
 * move with it. `key(index)` is a stable key for `v-for` (a row keeps it when others are removed or moved).
 */
export interface FormRows<Item> {
  readonly items: readonly Item[];
  key(index: number): number;
  add(item: Item): void;
  remove(index: number): void;
  move(from: number, to: number): void;
}

/** The message of the whole form: errors without a field, failures, a conflict. */
export interface FormMessage {
  text: string;
  /** 409: the entity was changed meanwhile; the page offers "reload". */
  conflict: boolean;
}

export interface Form<T extends object, R> {
  /** The values being edited (reactive); change them through `set` or a binding, so errors follow. */
  readonly values: T;
  readonly version: Readonly<Ref<number | undefined>>;
  readonly dirty: ComputedRef<boolean>;
  /** A save is running: the save button shows it, and another submit is ignored. */
  readonly busy: Readonly<Ref<boolean>>;
  readonly message: ComputedRef<FormMessage | undefined>;
  /** The binding of a field for the field components of the UI kit (the field counts as shown while mounted). */
  bind<V = string>(path: string): FieldBinding<V>;
  /** The rows of an array field; call it once in setup: `const lines = form.rows<Line>('lines')`. */
  rows<Item>(path: string): FormRows<Item>;
  idOf(path: string): string;
  /** The id of the form's message (`FormStatus`), which gets the focus when a refused save left it nowhere. */
  readonly statusId: string;
  errorsOf(path: string): readonly FieldMessage[];
  set(path: string, value: unknown): void;
  /** The field was left: check it (after the click when a pointer press left it, M1-W0 (2)). */
  touch(path: string): void;
  /** Takes a loaded entity as the state to edit (not dirty), clearing every message. */
  load(values: T, version?: number): void;
  /**
   * A newer state of the same entity arrived while the user edits (the session user after a language switch, a
   * password set beside the form): it becomes the loaded state and version. A field the user changed keeps the input
   * and its messages; the others take the new value (their messages are checked again). A conflict message goes (the
   * version is current now); other messages of the form stay.
   */
  rebase(values: T, version?: number): void;
  /**
   * A value the page works out for one field (a default, a date that follows another field), by its path, also inside a
   * row (`lines[0].dueDate`): a field that holds input keeps it, any other takes the value. Either way it becomes the
   * loaded state of this one field, so that a proposal is no change of the user, and what the user entered beside it
   * stays input. A field has input when it differs from its loaded state; in a row that was added, from the row as added.
   */
  propose(path: string, value: unknown): void;
  /** The state without any input: what was loaded, saved or proposed since. */
  readonly loaded: Readonly<ShallowRef<T>>;
  /** Back to the loaded state. */
  reset(): void;
  /** Checks every field, focuses the first invalid one, saves; the result, or `undefined` when it did not save. */
  submit(): Promise<R | undefined>;
  /**
   * M1-W0 (4): whether the user asked to leave (a link, Back, signing out) since the last `submit` began. Leaving
   * waits for the save, so the page's own way on after saving (to the list) would overtake the user's choice: use
   * `navigateAfterSave`, which asks this.
   */
  leaveRequested(): boolean;
  /**
   * Closing a dialog: asks when there are changes; on "discard" the values go back to the loaded state. While a save
   * runs the answer is "no": its result could no longer be shown, and a created record would go unnoticed.
   */
  confirmDiscard(): Promise<boolean>;
  /** The "reload" of the conflict message. */
  reload(): Promise<void>;
  /**
   * The error of a save whose answer was lost, if none has succeeded since: the server may have saved it, so whoever
   * gives up the input reads the records again (`readAgainAfterLostAnswer`). It is told once.
   */
  takeLostAnswer(): unknown;
}

/** The form's message: several when fields the page does not show have errors of their own. */
interface StoredFormMessage {
  parts: readonly StoredText[];
  conflict: boolean;
}

type ClientErrors = Map<string, ValidationMessage>;
type ServerErrors = Map<string, StoredFieldMessage[]>;

/** Answers that the application handles itself: cancelled, the session ended or needs a password change. */
const SESSION_CODES = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

/** The row index and the rest of a path inside an array field: `lines[2].amount` in `lines` → 2, `.amount`. */
function rowOf(arrayPath: string, path: string): { index: number; rest: string } | undefined {
  const prefix = `${arrayPath}[`;
  if (!path.startsWith(prefix)) {
    return undefined;
  }
  const match = /^(\d+)\](.*)$/.exec(path.substring(prefix.length));
  return match === null ? undefined : { index: Number(match[1]), rest: match[2] ?? '' };
}

function changedFields<T extends object>(values: T, loaded: T, unordered: ReadonlySet<string>): Partial<T> {
  return Object.fromEntries(Object.entries(values)
    .filter(([key, value]) => !sameValues(value, (loaded as Record<string, unknown>)[key], unordered, key))) as
    Partial<T>;
}

/**
 * W00.7: the state of an edit form – values, loaded state and version, validation on leaving a field and on save,
 * errors at the field (client rules and server field errors, also nested `lines[2].amount`), the form's message,
 * 409 handling, dirty tracking, the busy state and the question about unsaved changes. Call it in the setup of the
 * page or dialog component; see CLAUDE.md, "How to build an edit page".
 */
export function useForm<T extends object, R = unknown>(options: FormOptions<T, R>): Form<T, R> {
  const { locale } = useText();
  const unordered = new Set(options.unordered ?? []);
  /** Plain data (no refs inside), so the reactive proxy has the type of the values. */
  const values = reactive(copyValues(options.initial)) as T;
  const loaded = shallowRef<T>(copyValues(options.initial));
  const version = ref<number | undefined>();
  const busy = ref(false);
  const clientErrors = reactive<ClientErrors>(new Map());
  const serverErrors = reactive<ServerErrors>(new Map());
  /** A form-level message, own or of the server (`detail`); like the field messages it follows the language. */
  const formMessage = shallowRef<StoredFormMessage>();
  const stored = useStoredMessages();
  /** Fields on the page now (mounted field component → its path); errors of other fields go to the form's message. */
  const mountedFields = new Map<object, string>();
  /** Stable `v-for` keys of the rows of each array field. */
  const rowKeys = new Map<string, number[]>();
  let nextRowKey = 0;
  /**
   * The rows of an array field without input, as `loaded` holds them, once rows were added, removed or moved: from then on
   * the index of a row leads to another one in `loaded`.
   */
  const rowBases = new Map<string, unknown[]>();

  function isShown(path: string): boolean {
    return [...mountedFields.values()].includes(path);
  }

  watchPointerPresses();
  const dirty = computed(() => !sameValues(values, loaded.value, unordered));
  /** The save running now (`submit`), so that leaving waits for its answer before it asks (W00.7). */
  let saving: Promise<unknown> | undefined;
  onScopeDispose(trackUnsavedChanges(() => dirty.value, () => saving));
  let lostAnswer: unknown;
  /** The requests to leave before the last save began (M1-W0 (4)). */
  let leaveRequestsAtSave: number | undefined;

  const statusId = `${options.id}-status`;

  function idOf(path: string): string {
    return `${options.id}-${path.replace(/[[\].]+/g, '-').replace(/-$/, '')}`;
  }

  function validate(path: string): boolean {
    const rules = options.rules?.[rulePathOf(path)] ?? [];
    const context = { values };
    const failure = rules.map((rule) => rule(valueAt(values, path), context)).find((message) => message !== undefined);
    if (failure === undefined) {
      clientErrors.delete(path);
      return true;
    }
    clientErrors.set(path, failure);
    return false;
  }

  function errorsOf(path: string): readonly FieldMessage[] {
    const client = clientErrors.get(path);
    const own = client === undefined ? [] : [{ code: client.code, message: stored.text(client) }];
    return [...own, ...stored.fieldMessages(serverErrors.get(path) ?? [])];
  }

  function set(path: string, value: unknown): void {
    setValueAt(values, path, value);
    serverErrors.delete(path);
    if (clientErrors.has(path)) {
      validate(path); // an error shown goes away as soon as the input is right
    }
  }

  /** M1-W0 (2): checked once a press that left the field has become a click, so a message cannot move its target. */
  function touch(path: string): void {
    afterPointerInteraction(() => {
      validate(path);
    });
  }

  function register(vnode: VNode, path: string): void {
    mountedFields.set(vnode.component ?? vnode.el as object, path);
  }

  function bind<V = string>(path: string): FieldBinding<V> {
    return {
      id: idOf(path),
      modelValue: valueAt(values, path) as V,
      'onUpdate:modelValue': (value: V) => set(path, value),
      onBlur: () => touch(path),
      errors: errorsOf(path),
      onVnodeMounted: (vnode) => register(vnode, path),
      onVnodeUpdated: (vnode) => register(vnode, path),
      onVnodeUnmounted: (vnode) => {
        mountedFields.delete(vnode.component ?? vnode.el as object);
      },
    };
  }

  /** Moves the messages of the rows of `arrayPath` to their new index (`undefined`: the row is gone). */
  function moveMessages(arrayPath: string, newIndex: (old: number) => number | undefined): void {
    for (const map of [clientErrors, serverErrors] as Map<string, unknown>[]) {
      const moved: [string, unknown][] = [];
      for (const [path, message] of [...map.entries()]) {
        const row = rowOf(arrayPath, path);
        if (row !== undefined) {
          map.delete(path);
          const target = newIndex(row.index);
          if (target !== undefined) {
            moved.push([`${arrayPath}[${target}]${row.rest}`, message]);
          }
        }
      }
      moved.forEach(([path, message]) => map.set(path, message));
    }
  }

  function keysOf(path: string): number[] {
    const length = (valueAt(values, path) as unknown[] | undefined)?.length ?? 0;
    let keys = rowKeys.get(path);
    if (keys === undefined || keys.length !== length) {
      keys = Array.from({ length }, () => (nextRowKey += 1));
      rowKeys.set(path, keys);
    }
    return keys;
  }

  /** Call it before every change of the rows of `path`. */
  function basesOf(path: string): unknown[] {
    const bases = rowBases.get(path) ?? copyValues(valueAt(loaded.value, path) as unknown[]);
    rowBases.set(path, bases);
    return bases;
  }

  function rows<Item>(path: string): FormRows<Item> {
    const list = (): Item[] => valueAt(values, path) as Item[];
    return {
      get items() {
        return list();
      },
      key: (index) => keysOf(path)[index] ?? -1,
      add(item) {
        const keys = keysOf(path);
        basesOf(path).push(copyValues(item));
        list().push(item);
        keys.push((nextRowKey += 1));
      },
      remove(index) {
        const keys = keysOf(path);
        basesOf(path).splice(index, 1);
        list().splice(index, 1);
        keys.splice(index, 1);
        moveMessages(path, (old) => (old === index ? undefined : old > index ? old - 1 : old));
      },
      move(from, to) {
        const keys = keysOf(path);
        const bases = basesOf(path);
        bases.splice(to, 0, ...bases.splice(from, 1));
        const order = list().map((_, index) => index);
        const [item] = list().splice(from, 1);
        const [key] = keys.splice(from, 1);
        const [moved] = order.splice(from, 1);
        list().splice(to, 0, item as Item);
        keys.splice(to, 0, key as number);
        order.splice(to, 0, moved as number);
        moveMessages(path, (old) => order.indexOf(old));
      },
    };
  }

  function clearMessages(): void {
    clientErrors.clear();
    serverErrors.clear();
    formMessage.value = undefined;
  }

  /** Replaces the values (a property the new state lacks is removed, never kept from before). */
  function load(next: T, nextVersion?: number): void {
    loaded.value = copyValues(next);
    const target = values as Record<string, unknown>;
    Object.keys(target).filter((key) => !Object.hasOwn(next, key)).forEach((key) => {
      delete target[key];
    });
    Object.assign(values, copyValues(next));
    rowKeys.clear();
    rowBases.clear();
    version.value = nextVersion;
    clearMessages();
  }

  /** Drops the messages inside a field (`lines[2].amount` of `lines`): its value is replaced as a whole. */
  function forgetNestedMessages(field: string): void {
    for (const map of [clientErrors, serverErrors] as Map<string, unknown>[]) {
      [...map.keys()].filter((path) => path.startsWith(`${field}[`) || path.startsWith(`${field}.`))
        .forEach((path) => map.delete(path));
    }
  }

  function rebase(next: T, nextVersion?: number): void {
    const before = loaded.value as Record<string, unknown>;
    const target = values as Record<string, unknown>;
    loaded.value = copyValues(next);
    for (const [key, value] of Object.entries(copyValues(next))) {
      if (sameValues(target[key], before[key], unordered, key)) {
        forgetNestedMessages(key);
        rowBases.delete(key);
        set(key, value);
      }
    }
    version.value = nextVersion;
    if (formMessage.value?.conflict === true) {
      formMessage.value = undefined; // the version is current now: "reload" is no longer needed
    }
  }

  function propose(path: string, value: unknown): void {
    const inRow = [...rowBases].flatMap(([array, bases]) => {
      const row = rowOf(array, path);
      return row === undefined ? [] : [{ base: bases, at: `[${row.index}]${row.rest}` }];
    })[0];
    const { base, at } = inRow ?? { base: copyValues(loaded.value), at: path };
    const hasInput = !sameValues(valueAt(values, path), valueAt(base, at), unordered, path);
    setValueAt(base, at, copyValues(value));
    if (inRow === undefined) {
      loaded.value = base as T;
    }
    if (!hasInput) {
      forgetNestedMessages(path);
      set(path, copyValues(value));
    }
  }

  /**
   * Every field on the page. A field the page does not show (a conditional field that is hidden) is not checked: the
   * user could not correct it; the server stays the judge, and its errors of such fields go to the form's message.
   */
  function validateAll(): string[] {
    clientErrors.clear();
    return [...new Set(mountedFields.values())].filter((path) => !validate(path));
  }

  /** A message of a field the page does not show, with the field's label when the form knows it. */
  function named({ field, message }: ApiError['fieldErrors'][number], language: string): StoredText {
    const label = options.labels?.[rulePathOf(field)];
    return label === undefined ? { text: message, language }
      : { key: textKey('web.form.fieldMessage'), args: [{ key: label }, message], language };
  }

  function showMessage(key: TextKey, conflict = false): void {
    formMessage.value = { parts: [{ key }], conflict };
  }

  /** The invalid field that comes first on the page gets the focus. */
  function focusFirst(paths: readonly string[]): void {
    const elements = paths.map((path) => document.getElementById(idOf(path)))
      .filter((element): element is HTMLElement => element !== null);
    elements.sort((left, right) => (left.compareDocumentPosition(right) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1));
    elements[0]?.focus();
  }

  function showFailure(error: ApiError, language: string): void {
    const own = options.failureText?.(error);
    if (error.code === ErrorCode.CONCURRENT_MODIFICATION) {
      showMessage(own ?? textKey('web.form.conflict'), true);
      return;
    }
    if (own !== undefined) {
      showMessage(own);
      return;
    }
    for (const fieldError of error.fieldErrors) {
      const messages = serverErrors.get(fieldError.field) ?? [];
      serverErrors.set(fieldError.field, [...messages, serverFieldMessage(fieldError, language)]);
    }
    const unshown = error.fieldErrors.filter((fieldError) => !isShown(fieldError.field));
    if (error.code === ErrorCode.NETWORK || error.code === ErrorCode.TIMEOUT) {
      showMessage(textKey('web.form.unreachable'));
    } else if (error.fieldErrors.length === 0 || unshown.length > 0) {
      const failure = error.detail === '' ? { key: textKey('web.form.failed') } : { text: error.detail, language };
      const parts = error.fieldErrors.length === 0 ? [failure]
        : unshown.map((fieldError) => named(fieldError, language));
      formMessage.value = { parts, conflict: false };
    } else {
      showMessage(textKey('web.form.invalid'));
    }
    focusFirst(error.fieldErrors.map((fieldError) => fieldError.field).filter(isShown));
  }

  /** After any save the focus is never on `body` (`keepingFocus`): the save button was disabled while it ran. */
  async function submit(): Promise<R | undefined> {
    if (busy.value) {
      return undefined;
    }
    leaveRequestsAtSave = leaveRequestCount();
    return keepingFocus(async () => {
      const running = attemptSave();
      saving = running.catch(() => undefined);
      try {
        return await running;
      } finally {
        saving = undefined;
      }
    }, () => (formMessage.value === undefined ? undefined : statusId));
  }

  async function attemptSave(): Promise<R | undefined> {
    formMessage.value = undefined;
    const invalid = validateAll();
    if (invalid.length > 0) {
      showMessage(textKey('web.form.invalid'));
      focusFirst(invalid);
      return undefined;
    }
    busy.value = true;
    serverErrors.clear();
    const submitted = copyValues<T>(values);
    const language = locale.value;
    try {
      const result = await options.save(submitted, {
        version: version.value, changes: changedFields(submitted, loaded.value, unordered),
      });
      const state = options.saved?.(result) ?? { values: submitted, version: version.value };
      load(state.values, state.version);
      lostAnswer = undefined;
      return result;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      lostAnswer = isAnswerLost(error) ? error : lostAnswer; // a refusal afterwards may come from what was saved
      if (!SESSION_CODES.some((code) => isApiError(error, code))) {
        showFailure(error, language);
      }
      return undefined;
    } finally {
      busy.value = false;
    }
  }

  const message = computed<FormMessage | undefined>(() => {
    const current = formMessage.value;
    // server texts in another language all become the same sentence, which is said once
    return current === undefined ? undefined
      : { text: [...new Set(current.parts.map((part) => stored.text(part)))].join(' '), conflict: current.conflict };
  });

  /** The button of the conflict message goes with it: the focus moves to the first field, now showing the new state. */
  async function reload(): Promise<void> {
    await options.reload?.();
    await nextTick();
    if (isFocusLost()) {
      focusFirst([...mountedFields.values()]);
    }
  }

  return {
    values,
    version: readonly(version),
    dirty,
    busy: readonly(busy),
    message,
    bind,
    rows,
    idOf,
    statusId,
    errorsOf,
    set,
    touch,
    load,
    rebase,
    propose,
    loaded: loaded as Readonly<ShallowRef<T>>,
    reset: () => load(loaded.value, version.value),
    submit,
    leaveRequested: () => leaveRequestsAtSave !== undefined && leaveRequestCount() !== leaveRequestsAtSave,
    async confirmDiscard() {
      if (busy.value) {
        return false;
      }
      if (!dirty.value) {
        return true;
      }
      const discard = await confirmDiscard();
      if (discard) {
        load(loaded.value, version.value);
      }
      return discard;
    },
    reload,
    takeLostAnswer() {
      const error = lostAnswer;
      lostAnswer = undefined;
      return error;
    },
  };
}
