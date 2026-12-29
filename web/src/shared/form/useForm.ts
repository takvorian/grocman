import {
  computed, nextTick, onScopeDispose, reactive, readonly, ref, shallowReactive, shallowRef, type ComputedRef, type Ref, type ShallowRef, type VNode,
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
  /**
   * Asked when the fields are right, with the values `save` would get and while the form is `busy` already: `false` ends the
   * attempt, nothing is saved and the input stays. Whoever answers so says why. What it throws is shown like a failure of `save`.
   */
  ready?: (values: T) => Promise<boolean>;
  /** Sends the values; throw the `ApiError` of the call (field errors, 409) and the form shows it. */
  save: (values: T, context: SaveContext<T>) => Promise<R>;
  /** The loaded state after saving; without it the saved values stay as they are (same version). */
  saved?: (result: R) => FormState<T>;
  /** After a 409: loads the current state of the entity (the page calls `form.load(…)` with it). */
  reload?: () => Promise<void>;
  /**
   * An own message in place of the form's for a failure: what a lost answer or a conflict (409) means here (a booking,
   * whose repetition books nothing twice). `undefined`: the usual message; `null`: none, because the page says it itself.
   */
  failureText?: (error: ApiError) => TextKey | null | undefined;
  /** `false` for a conflict (409) that is not about the entity: saving again is enough, and "reload", which discards the input, is not offered. */
  offersReload?: () => boolean;
  /**
   * The field of this form that a field of the server is entered in, where they differ: one that the page offers once for
   * all lines while the server takes it per line (`lines[1].storeId` → `storeId`). Several errors of it with the same text
   * are said once. Without it, and for every other field: the same path.
   */
  fieldOf?: (serverField: string) => string;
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
  /**
   * The fields on the page that would keep the form from being saved now, by their paths; nothing is said at them. For a page that
   * asks the server about the input before it is saved. Reactive, so `isMeant` leaves out the fields whose rules depend on that answer.
   */
  invalidFields(isMeant: (path: string) => boolean): readonly string[];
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
   * Whatever happens to the rows before or after it, a proposal never makes the form dirty and never makes it clean: adding,
   * removing and moving a row are changes of the user until they are taken back.
   */
  propose(path: string, value: unknown): void;
  /**
   * Whether the user has entered something in the field, also inside a row: its value is not the one loaded or proposed. An
   * emptied field holds input, too. Reactive.
   */
  holdsInput(path: string): boolean;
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

/** Where a row of an array field comes from: its index in the loaded state, or the row as the user added it. */
type RowOrigin = { readonly loaded: number } | { readonly added: unknown };

/** The property of the form a path leads into: `lines[2].amount` → `lines`. */
const propertyOf = (path: string): string => path.replace(/[.[].*$/s, '');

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
  const mountedFields = shallowReactive(new Map<object, string>());
  /** Stable `v-for` keys of the rows of each array field. */
  const rowKeys = new Map<string, number[]>();
  let nextRowKey = 0;
  /**
   * Where the rows of an array field come from, once rows were added, removed or moved: from then on the index of a row leads
   * to another one in `loaded`. The state of a loaded row without input is only ever in `loaded`.
   */
  const rowOrigins = shallowReactive(new Map<string, readonly RowOrigin[]>());

  function isShown(path: string): boolean {
    return [...mountedFields.values()].includes(path);
  }

  watchPointerPresses();
  /** Rows were added, removed or moved and not put back; their values may well be the same (empty lines, proposals). */
  const isRearranged = (path: string, origins: readonly RowOrigin[]): boolean =>
    origins.length !== ((valueAt(loaded.value, path) as unknown[] | undefined)?.length ?? 0)
    || origins.some((origin, index) => !('loaded' in origin) || origin.loaded !== index);
  const changedKeys = computed<ReadonlySet<string>>(() => new Set([
    ...Object.keys({ ...loaded.value, ...values }).filter((key) => !sameValues((values as Record<string, unknown>)[key],
      (loaded.value as Record<string, unknown>)[key], unordered, key)),
    ...[...rowOrigins].filter(([path, origins]) => isRearranged(path, origins)).map(([path]) => propertyOf(path)),
  ]));
  const dirty = computed(() => changedKeys.value.size > 0);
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

  function failureOf(path: string): ValidationMessage | undefined {
    const context = { values, path };
    return (options.rules?.[rulePathOf(path)] ?? []).map((rule) => rule(valueAt(values, path), context)).find((message) => message !== undefined);
  }

  function validate(path: string): boolean {
    const failure = failureOf(path);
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
    rowOrigins.delete(path); // other rows altogether: they are compared as they are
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

  /** Call it before every change of the rows of `path`: `change` does to their origins what is done to the rows. */
  function rearrange(path: string, change: (origins: RowOrigin[]) => void): void {
    const loadedRows = (valueAt(loaded.value, path) as unknown[] | undefined)?.length ?? 0;
    const origins = [...rowOrigins.get(path) ?? (valueAt(values, path) as unknown[])
      .map((row, index): RowOrigin => (index < loadedRows ? { loaded: index } : { added: copyValues(row) }))];
    change(origins);
    rowOrigins.set(path, origins);
  }

  /** Replaces the loaded state while rows are kept: one that is not in it any more counts as added by the user. */
  function replaceLoaded(next: T): void {
    const before = loaded.value;
    loaded.value = copyValues(next);
    for (const [path, origins] of [...rowOrigins]) {
      const rowsNow = (valueAt(next, path) as unknown[] | undefined)?.length ?? 0;
      rowOrigins.set(path, origins.map((origin) => (!('loaded' in origin) || origin.loaded < rowsNow ? origin
        : { added: copyValues(valueAt(before, `${path}[${origin.loaded}]`)) })));
    }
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
        rearrange(path, (origins) => origins.push({ added: copyValues(item) }));
        list().push(copyValues(item)); // never the caller's own object, often the one empty line of all
        keys.push((nextRowKey += 1));
      },
      remove(index) {
        const keys = keysOf(path);
        rearrange(path, (origins) => origins.splice(index, 1));
        list().splice(index, 1);
        keys.splice(index, 1);
        moveMessages(path, (old) => (old === index ? undefined : old > index ? old - 1 : old));
      },
      move(from, to) {
        const keys = keysOf(path);
        rearrange(path, (origins) => origins.splice(to, 0, ...origins.splice(from, 1)));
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
    rowOrigins.clear();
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
    const changed = changedKeys.value;
    replaceLoaded(next);
    for (const [key, value] of Object.entries(copyValues(next))) {
      if (!changed.has(key)) {
        forgetNestedMessages(key);
        [...rowOrigins.keys()].filter((path) => propertyOf(path) === key).forEach((path) => rowOrigins.delete(path));
        set(key, value);
      }
    }
    version.value = nextVersion;
    if (formMessage.value?.conflict === true) {
      formMessage.value = undefined; // the version is current now: "reload" is no longer needed
    }
  }

  /** The state without input that the field at `path` belongs to, how it is reached there, and how a new one is kept. */
  function baseOf(path: string): { base: object; at: string; keep: (base: object) => void } {
    for (const [array, origins] of rowOrigins) {
      const row = rowOf(array, path);
      const origin = row === undefined ? undefined : origins[row.index];
      if (row !== undefined && origin !== undefined) {
        return 'loaded' in origin
          ? { base: loaded.value, at: `${array}[${origin.loaded}]${row.rest}`, keep: (base) => replaceLoaded(base as T) }
          : { base: { row: origin.added }, at: `row${row.rest}`, keep: (base) => rowOrigins.set(array,
            origins.map((other) => (other === origin ? { added: (base as { row: unknown }).row } : other))) };
      }
    }
    return { base: loaded.value, at: path, keep: (base) => replaceLoaded(base as T) };
  }

  function holdsInput(path: string): boolean {
    const { base, at } = baseOf(path);
    const origins = rowOrigins.get(path);
    return !sameValues(valueAt(values, path), valueAt(base, at), unordered, path)
      || (origins !== undefined && isRearranged(path, origins));
  }

  function propose(path: string, value: unknown): void {
    const { base, at, keep } = baseOf(path);
    const hasInput = holdsInput(path);
    const next = copyValues(base);
    setValueAt(next, at, copyValues(value));
    keep(next);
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
  const invalidFields = (isMeant: (path: string) => boolean): string[] => [...new Set(mountedFields.values())]
    .filter((path) => isMeant(path) && failureOf(path) !== undefined);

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

  /** The errors by the fields of this form; what the server says of every line of a field offered once is said once. */
  function fieldErrorsOf(error: ApiError): ApiError['fieldErrors'] {
    const { fieldOf } = options;
    if (fieldOf === undefined) {
      return error.fieldErrors;
    }
    const mapped = error.fieldErrors.map((fieldError) => ({ ...fieldError, field: fieldOf(fieldError.field) }));
    return mapped.filter(({ field, message }, index) =>
      mapped.findIndex((other) => other.field === field && other.message === message) === index);
  }

  function showFailure(error: ApiError, language: string): void {
    const own = options.failureText?.(error);
    if (own === null) {
      return;
    }
    if (error.code === ErrorCode.CONCURRENT_MODIFICATION) {
      showMessage(own ?? textKey('web.form.conflict'), options.offersReload?.() ?? true);
      return;
    }
    if (own !== undefined) {
      showMessage(own);
      return;
    }
    const fieldErrors = fieldErrorsOf(error);
    for (const fieldError of fieldErrors) {
      const messages = serverErrors.get(fieldError.field) ?? [];
      serverErrors.set(fieldError.field, [...messages, serverFieldMessage(fieldError, language)]);
    }
    const unshown = fieldErrors.filter((fieldError) => !isShown(fieldError.field));
    if (error.code === ErrorCode.NETWORK || error.code === ErrorCode.TIMEOUT) {
      showMessage(textKey('web.form.unreachable'));
    } else if (fieldErrors.length === 0 || unshown.length > 0) {
      const failure = error.detail === '' ? { key: textKey('web.form.failed') } : { text: error.detail, language };
      const parts = fieldErrors.length === 0 ? [failure]
        : unshown.map((fieldError) => named(fieldError, language));
      formMessage.value = { parts, conflict: false };
    } else {
      showMessage(textKey('web.form.invalid'));
    }
    focusFirst(fieldErrors.map((fieldError) => fieldError.field).filter(isShown));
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
      if (await options.ready?.(submitted) === false) {
        return undefined;
      }
      const result = await options.save(submitted, {
        version: version.value, changes: Object.fromEntries(Object.entries(submitted)
          .filter(([key]) => changedKeys.value.has(key))) as Partial<T>,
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
    invalidFields,
    statusId,
    errorsOf,
    set,
    touch,
    load,
    rebase,
    propose,
    holdsInput,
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
