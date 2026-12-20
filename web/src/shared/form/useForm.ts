import {
  computed, onScopeDispose, reactive, readonly, ref, shallowRef, type ComputedRef, type Ref,
} from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { textKey, useText, type TextArgument, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';
import { copyValues, sameValues } from './equality';
import { expandRulePath, rulePathOf, setValueAt, valueAt } from './paths';
import { confirmDiscard, trackUnsavedChanges } from './unsavedChanges';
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
  /** Arrays whose order is no change (rule paths: `roles`, `lines[].tags`). */
  unordered?: readonly string[];
  /** Sends the values; throw the `ApiError` of the call (field errors, 409) and the form shows it. */
  save: (values: T, context: SaveContext<T>) => Promise<R>;
  /** The loaded state after saving; without it the saved values stay as they are (same version). */
  saved?: (result: R) => FormState<T>;
  /** After a 409: loads the current state of the entity (the page calls `form.load(…)` with it). */
  reload?: () => Promise<void>;
}

/** The properties a field component takes: `<UiTextField v-bind="form.bind('name')" :label="…" />`. */
export interface FieldBinding<V = unknown> {
  id: string;
  modelValue: V;
  'onUpdate:modelValue': (value: V) => void;
  onBlur: () => void;
  errors: readonly FieldMessage[];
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
  /** The binding of a field for the field components of the UI kit (registers the field for errors). */
  bind<V = string>(path: string): FieldBinding<V>;
  idOf(path: string): string;
  errorsOf(path: string): readonly FieldMessage[];
  set(path: string, value: unknown): void;
  /** The field was left: check it. */
  touch(path: string): void;
  /** Takes a loaded entity as the state to edit (not dirty), clearing every message. */
  load(values: T, version?: number): void;
  /** Back to the loaded state. */
  reset(): void;
  /** Checks every field, focuses the first invalid one, saves; the result, or `undefined` when it did not save. */
  submit(): Promise<R | undefined>;
  /** Closing a dialog: asks when there are changes; on "discard" the values go back to the loaded state. */
  confirmDiscard(): Promise<boolean>;
  /** The "reload" of the conflict message. */
  reload(): Promise<void>;
}

type ClientErrors = Map<string, ValidationMessage>;
type ServerErrors = Map<string, FieldMessage[]>;

/** Answers that the application handles itself: cancelled, the session ended or needs a password change. */
const SESSION_CODES = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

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
  const { t, locale } = useText();
  const unordered = new Set(options.unordered ?? []);
  /** Plain data (no refs inside), so the reactive proxy has the type of the values. */
  const values = reactive(copyValues(options.initial)) as T;
  const loaded = shallowRef<T>(copyValues(options.initial));
  const version = ref<number | undefined>();
  const busy = ref(false);
  const clientErrors = reactive<ClientErrors>(new Map());
  const serverErrors = reactive<ServerErrors>(new Map());
  /** A form-level message: a text key (own) or a text of the server (`detail`, plain text). */
  const formMessage = shallowRef<{ key?: TextKey; args?: readonly TextArgument[]; text?: string; conflict: boolean }>();
  /** Fields shown by the page; server errors of other fields go to the form's message. */
  const shownFields = new Set<string>();

  const dirty = computed(() => !sameValues(values, loaded.value, unordered));
  onScopeDispose(trackUnsavedChanges(() => dirty.value));

  function idOf(path: string): string {
    return `${options.id}-${path.replace(/[[\].]+/g, '-').replace(/-$/, '')}`;
  }

  function validate(path: string): boolean {
    const rules = options.rules?.[rulePathOf(path)] ?? [];
    const context = { locale: locale.value, values };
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
    const own = client === undefined ? [] : [{ code: client.code, message: t(client.key, client.args) }];
    return [...own, ...(serverErrors.get(path) ?? [])];
  }

  function set(path: string, value: unknown): void {
    setValueAt(values, path, value);
    serverErrors.delete(path);
    if (clientErrors.has(path)) {
      validate(path); // an error shown goes away as soon as the input is right
    }
  }

  function bind<V = string>(path: string): FieldBinding<V> {
    shownFields.add(path);
    return {
      id: idOf(path),
      modelValue: valueAt(values, path) as V,
      'onUpdate:modelValue': (value: V) => set(path, value),
      onBlur: () => {
        validate(path);
      },
      errors: errorsOf(path),
    };
  }

  function clearMessages(): void {
    clientErrors.clear();
    serverErrors.clear();
    formMessage.value = undefined;
  }

  function load(next: T, nextVersion?: number): void {
    loaded.value = copyValues(next);
    Object.assign(values, copyValues(next));
    version.value = nextVersion;
    clearMessages();
  }

  /** Every field with rules (array rules for each element) and every shown field. */
  function validateAll(): string[] {
    const paths = new Set([...shownFields,
      ...Object.keys(options.rules ?? {}).flatMap((rulePath) => expandRulePath(values, rulePath))]);
    return [...paths].filter((path) => !validate(path));
  }

  /** The invalid field that comes first on the page gets the focus. */
  function focusFirst(paths: readonly string[]): void {
    const elements = paths.map((path) => document.getElementById(idOf(path)))
      .filter((element): element is HTMLElement => element !== null);
    elements.sort((left, right) => (left.compareDocumentPosition(right) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1));
    elements[0]?.focus();
  }

  function showFailure(error: ApiError): void {
    if (error.code === ErrorCode.CONCURRENT_MODIFICATION) {
      formMessage.value = { key: textKey('web.form.conflict'), conflict: true };
      return;
    }
    for (const fieldError of error.fieldErrors) {
      const messages = serverErrors.get(fieldError.field) ?? [];
      serverErrors.set(fieldError.field, [...messages, { code: fieldError.code, message: fieldError.message }]);
    }
    const unshown = error.fieldErrors.filter((fieldError) => !shownFields.has(fieldError.field));
    if (error.code === ErrorCode.NETWORK) {
      formMessage.value = { key: textKey('web.form.unreachable'), conflict: false };
    } else if (error.fieldErrors.length === 0 || unshown.length > 0) {
      const texts = error.fieldErrors.length === 0 ? [error.detail] : unshown.map((fieldError) => fieldError.message);
      formMessage.value = { text: texts.join(' '), conflict: false };
    } else {
      formMessage.value = { key: textKey('web.form.invalid'), conflict: false };
    }
    focusFirst(error.fieldErrors.map((fieldError) => fieldError.field).filter((field) => shownFields.has(field)));
  }

  async function submit(): Promise<R | undefined> {
    if (busy.value) {
      return undefined;
    }
    formMessage.value = undefined;
    const invalid = validateAll();
    if (invalid.length > 0) {
      formMessage.value = { key: textKey('web.form.invalid'), conflict: false };
      focusFirst(invalid);
      return undefined;
    }
    busy.value = true;
    serverErrors.clear();
    const submitted = copyValues<T>(values);
    try {
      const result = await options.save(submitted, {
        version: version.value, changes: changedFields(submitted, loaded.value, unordered),
      });
      const state = options.saved?.(result) ?? { values: submitted, version: version.value };
      load(state.values, state.version);
      return result;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (!SESSION_CODES.some((code) => isApiError(error, code))) {
        showFailure(error);
      }
      return undefined;
    } finally {
      busy.value = false;
    }
  }

  const message = computed<FormMessage | undefined>(() => {
    const current = formMessage.value;
    if (current === undefined) {
      return undefined;
    }
    return { text: current.key === undefined ? current.text ?? '' : t(current.key, current.args),
      conflict: current.conflict };
  });

  return {
    values,
    version: readonly(version),
    dirty,
    busy: readonly(busy),
    message,
    bind,
    idOf,
    errorsOf,
    set,
    touch: (path) => {
      validate(path);
    },
    load,
    reset: () => load(loaded.value, version.value),
    submit,
    async confirmDiscard() {
      if (!dirty.value) {
        return true;
      }
      const discard = await confirmDiscard();
      if (discard) {
        load(loaded.value, version.value);
      }
      return discard;
    },
    async reload() {
      await options.reload?.();
    },
  };
}
