import { computed, nextTick, onBeforeUnmount, ref, shallowRef, useId } from 'vue';
import {
  api, call, ErrorCode, isApiError, type ApiError, type SettingChangeRequest, type SettingResponse,
} from '@/api';
import { isFocusLost, keepingFocus, rememberFocus } from '@/shared/composables/focusReturn';
import { developerLog } from '@/shared/composables/developerLog';
import { confirm } from '@/shared/composables/confirmation';
import {
  serverFieldMessage, trackUnsavedChanges, useStoredMessages, type StoredArgument, type StoredFieldMessage,
} from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { ChoiceOption, FieldMessage } from '@/shared/ui';
import { knowsValues } from './settingDisplay';
import type { SettingText, SettingTexts } from './settingTexts';
import {
  changeOf, currentEditorValue, editorProblem, keptEditorValue, MAX_INTEGER_DIGITS, sameEditorValue, toApiValue,
  toEditor, type EditorProblem, type EditorValue, type SettingEditing,
} from './settingValues';

/** Where the settings of a page are read and saved. */
export interface SettingSource {
  read(): Promise<SettingResponse[]>;
  change(settings: SettingChangeRequest[]): Promise<SettingResponse[]>;
}

/** `/settings`: the settings of the installation. */
const INSTALLATION_SETTINGS: SettingSource = {
  read: () => call(api.getSettings()),
  change: (settings) => call(api.changeSettings({ body: { settings } })),
};

/** W23.5, `/me/settings`: the signed-in user's own settings. */
export const OWN_SETTINGS: SettingSource = {
  read: () => call(api.getMySettings()),
  change: (settings) => call(api.changeMySettings({ body: { settings } })),
};

/**
 * One setting on the page: the state the server sent with it (value, default, version) and what the user did.
 * A secret's typed value lives only here, in the page's own state: never in a store, the URL, a log or a remembered
 * view, and it is dropped once saved or cancelled (Q-SEC-9).
 */
export interface SettingEntry {
  /** As last read from the server; its version is sent with a change (API-C-6). */
  readonly setting: SettingResponse;
  readonly texts: SettingText;
  readonly editing: SettingEditing;
  /** The records a setting that names one or several offers (`SettingEntriesOptions.choices`). */
  readonly choices?: readonly ChoiceOption[] | undefined;
  /** The field's value; for a secret unused (see `secretInput`). */
  readonly input: EditorValue;
  /** "Reset to default" was chosen for a stored value: saving sends `null`. */
  readonly resetRequested: boolean;
  /** A secret being changed: the typed new value; `undefined` while the stored secret is kept. */
  readonly secretInput: string | undefined;
  /** The stored secret is deleted with the next save, together with the change of its destination. */
  readonly removalRequested: boolean;
  /**
   * D56 (b): the settings that say where the stored secret is sent are being changed; the server takes that only
   * together with a new secret or its deletion.
   */
  readonly isLedElsewhere: boolean;
  readonly errors: readonly FieldMessage[];
}

interface MutableEntry {
  setting: SettingResponse;
  texts: SettingText;
  editing: SettingEditing;
  input: EditorValue;
  resetRequested: boolean;
  secretInput: string | undefined;
  removalRequested: boolean;
  /** Resolved when drawn, so they follow a language switch (Q-I18N-3). */
  errors: StoredFieldMessage[];
}

/** The message of the settings as a whole (below the fields, above the buttons). */
export interface SettingsMessage {
  tone: 'error' | 'info';
  key: TextKey;
  args?: readonly StoredArgument[];
  /** The language of a server text among the arguments (`StoredText`). */
  language?: string;
}

export interface SettingEntriesOptions {
  /** Where the settings come from; by default those of the installation, `OWN_SETTINGS` for the user's own. */
  source?: SettingSource;
  /** Which of the settings belong on this page (a group: `(setting) => setting.key.startsWith('general.')`). */
  include: (setting: SettingResponse) => boolean;
  /** The texts of the settings, by key (the rule of `settingTexts.ts`); a setting without texts is not shown. */
  texts: SettingTexts;
  /**
   * W27.5: for a setting whose value is the id of a record (`labels.defaultFormatId`, 0 = none), by its key: the records
   * as choices, `'0'` among them; read reactively. `named`: the ids the setting has and the field shows, to be named also
   * when they are inactive or deleted. The setting is then a choice, also in its default and when it is only shown,
   * never a number. A TEXT setting with choices lists the ids of several records (`notifications.mailRecipients`) and is
   * a multiple choice.
   */
  choices?: Readonly<Record<string, (named: readonly string[]) => readonly ChoiceOption[]>>;
  /** W23.5: sets of enum values that name what is not wanted, by key; the page shows and asks what is wanted. */
  inverted?: readonly string[];
  /**
   * D56 (b): the settings that say where a secret is sent, by the key of the secret. While one of them differs from what
   * is saved, a stored secret has to be entered again or deleted with the same save (the contract does not name them).
   */
  secretDestinations?: Readonly<Record<string, readonly string[]>>;
  /**
   * Called with every list of settings the server answered after a save or a conflict, so that the running UI follows
   * (the settings pages pass `usePreferencesStore().applySettings`: time zone, currency, week start, Q-NF-5).
   */
  applied: (settings: readonly SettingResponse[]) => void;
}

const PROBLEM_TEXTS: Record<EditorProblem, TextKey> = {
  required: textKey('web.settings.invalid.required'),
  number: textKey('web.settings.invalid.number'),
  wholeNumber: textKey('web.settings.invalid.wholeNumber'),
  tooManyDigits: textKey('web.settings.invalid.tooManyDigits'),
  notExact: textKey('web.settings.invalid.notExact'),
};
const CONFLICT_CODE = 'CONFLICT';
/** D56 (b): the server's code for a stored secret that would go somewhere else; also of the page's own check. */
const SECRET_BOUND_CODE = 'STORED_SECRET_BOUND';
/** Field errors of `PUT /settings` name the entry by its position: `settings[2].value`. */
const ENTRY_FIELD = /^settings\[(\d+)\]\./;

/** The id of a setting's field (also the anchor the focus moves to). */
export function settingFieldId(key: string): string {
  return `setting-${key.replaceAll('.', '-')}`;
}

/**
 * FM-SET, W23.1, W23.4: the settings of one page with a version per entry. Only changed entries are sent, each with the
 * version read with it; a 409 is resolved per entry (the entries someone else changed meanwhile show the current
 * value with a message, the user's other changes stay); field errors land at their entry. After saving, the answer
 * goes to `options.applied`, so that time zone, currency and week start apply at once. A setting the user may not
 * change (`changeable` of the contract) is shown read-only, so it never differs from the
 * stored value and is never sent. A setting without texts, or
 * with an enum the web app does not declare (`shared/i18n/dynamicKeys.ts`), is not shown (never a raw key).
 */
export function useSettingEntries(options: SettingEntriesOptions) {
  const { t, locale } = useText();
  const source = options.source ?? INSTALLATION_SETTINGS;
  const stored = useStoredMessages();
  const entries = ref<MutableEntry[]>([]);
  const loading = ref(true);
  /** The settings could not be read: nothing is there to show. Stays set while they are read again (`ReferenceFailure`). */
  const failed = ref(false);
  const busy = ref(false);
  const message = shallowRef<SettingsMessage | undefined>();
  /** The id of the element around the message; it has the focus after a refusal that belongs to no entry. */
  const statusId = useId();

  /** Whether the value that applies would be another one (a reset to the same value changes nothing). */
  function hasOtherValue(entry: Omit<MutableEntry, 'errors'>): boolean {
    return !sameEditorValue(entry.input, currentEditorValue(entry));
  }

  function changed(entry: Omit<MutableEntry, 'errors'>): boolean {
    if (entry.setting.secret) {
      return entry.removalRequested || isEntered(entry);
    }
    return entry.resetRequested || hasOtherValue(entry);
  }

  function isEntered(entry: Pick<MutableEntry, 'secretInput'>): boolean {
    return entry.secretInput !== undefined && entry.secretInput !== '';
  }

  function isLedElsewhere({ setting }: Pick<MutableEntry, 'setting'>): boolean {
    return setting.secret && setting.stored && (options.secretDestinations?.[setting.key] ?? []).some((key) => {
      const destination = find(key);
      return destination !== undefined && hasOtherValue(destination);
    });
  }

  const dirty = computed(() => entries.value.some(changed));
  /** The save running now, so that leaving waits for its answer before it asks (W00.7). */
  let saving: Promise<unknown> | undefined;
  onBeforeUnmount(trackUnsavedChanges(() => dirty.value, () => saving));

  function editingOf({ key, type }: SettingResponse): SettingEditing {
    if (type === 'TEXT' && options.choices?.[key] !== undefined) {
      return 'ids';
    }
    return type === 'ENUM_SET' && options.inverted?.includes(key) === true ? 'inverted' : 'plain';
  }

  function fresh(setting: SettingResponse, texts: SettingText): MutableEntry {
    const editing = editingOf(setting);
    return { setting, texts, editing, input: currentEditorValue({ setting, editing }), resetRequested: false,
      secretInput: undefined, removalRequested: false, errors: [] };
  }

  /** The settings of the page in the order of the texts table (the order of FM-SET), not the server's (by key). */
  const order = Object.keys(options.texts);

  function withTexts(settings: readonly SettingResponse[]): { setting: SettingResponse; texts: SettingText }[] {
    const sorted = settings.filter(options.include)
      .toSorted((left, right) => order.indexOf(left.key) - order.indexOf(right.key));
    return sorted.flatMap((setting) => {
      const texts = options.texts[setting.key];
      if (texts === undefined) {
        developerLog('Setting without texts (settingTexts.ts), not shown:', setting.key);
        return [];
      }
      if (!knowsValues(setting)) {
        developerLog('Setting with an enum not declared in dynamicKeys.ts, not shown:', setting.key);
        return [];
      }
      return [{ setting, texts }];
    });
  }

  /**
   * Takes over what the server sent. `replaced` entries (just saved, or someone else's change won) start anew, without
   * messages; unchanged entries follow the server; an entry with the user's unsaved change keeps it and the version it
   * was read with, so that a later save cannot silently overwrite a change made meanwhile.
   */
  function adopt(
    settings: readonly SettingResponse[],
    replaced: (entry: MutableEntry, next: SettingResponse) => boolean,
  ): void {
    const previous = new Map(entries.value.map((entry) => [entry.setting.key, entry]));
    entries.value = withTexts(settings).map(({ setting, texts }) => {
      const entry = previous.get(setting.key);
      if (entry === undefined || replaced(entry, setting) || !changed(entry)) {
        return fresh(setting, texts);
      }
      return entry;
    });
  }

  /** Reads the settings; the form says when that fails and offers to try again. */
  async function load(): Promise<void> {
    loading.value = true;
    try {
      const settings = await source.read();
      entries.value = withTexts(settings).map(({ setting, texts }) => fresh(setting, texts));
      failed.value = false;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      failed.value = true;
    } finally {
      loading.value = false;
    }
  }

  function find(key: string): MutableEntry | undefined {
    return entries.value.find((entry) => entry.setting.key === key);
  }

  function edited(entry: MutableEntry): void {
    entry.errors = [];
    message.value = undefined;
    // D56 (b): a secret whose destination is the saved one again need not be entered any more
    for (const secret of entries.value.filter(({ setting }) => setting.secret)) {
      if (!isLedElsewhere(secret)) {
        secret.errors = secret.errors.filter(({ code }) => code !== SECRET_BOUND_CODE);
      }
    }
  }

  function setInput(key: string, value: EditorValue): void {
    const entry = find(key);
    if (entry !== undefined) {
      entry.input = keptEditorValue(entry, value);
      entry.resetRequested = false;
      edited(entry);
    }
  }

  /**
   * Back to the default: a stored value is removed on save (`null`); else the field just shows the default. The pressed
   * button goes then: the focus is in the field (Q-UX-1).
   */
  async function resetToDefault(key: string): Promise<void> {
    const entry = find(key);
    if (entry !== undefined) {
      entry.input = toEditor(entry, entry.setting.defaultValue);
      entry.resetRequested = entry.setting.value !== undefined;
      edited(entry);
      await nextTick();
      if (isFocusLost()) {
        document.getElementById(settingFieldId(key))?.focus();
      }
    }
  }

  /** W23.4: opens (`''`), fills or closes (`undefined`: keep the stored secret) the input of a new secret. */
  function setSecretInput(key: string, value: string | undefined): void {
    const entry = find(key);
    if (entry !== undefined) {
      entry.secretInput = value;
      entry.removalRequested = false;
      edited(entry);
    }
  }

  /** The "discard" button is disabled now: the focus goes to the first field the user may change (Q-UX-1). */
  async function discard(): Promise<void> {
    const restoreFocus = rememberFocus();
    entries.value = entries.value.map((entry) => fresh(entry.setting, entry.texts));
    message.value = undefined;
    await nextTick();
    if (isFocusLost()) {
      entries.value.filter((entry) => entry.setting.changeable)
        .map((entry) => document.getElementById(settingFieldId(entry.setting.key)))
        .find((field) => field !== null)?.focus();
    }
    await restoreFocus();
  }

  function changeFor(entry: MutableEntry): SettingChangeRequest {
    if (entry.setting.secret) {
      return changeOf(entry.setting, entry.secretInput ?? null);
    }
    return changeOf(entry.setting, entry.resetRequested ? null : toApiValue(entry, entry.input));
  }

  async function focusFirstError(): Promise<void> {
    await nextTick();
    const first = entries.value.find((entry) => entry.errors.length > 0);
    if (first !== undefined) {
      document.getElementById(settingFieldId(first.setting.key))?.focus();
    }
  }

  function problemMessage(problem: EditorProblem): StoredFieldMessage {
    return { code: problem, key: PROBLEM_TEXTS[problem], args: [{ number: MAX_INTEGER_DIGITS }] };
  }

  /**
   * Checks what cannot be sent at all (also a number a JSON number would change: never rounded); the server checks
   * the rest (ranges, known zones and currencies). The messages of an earlier save (a conflict) go: a new save
   * answers anew.
   */
  function checkInputs(toSend: readonly MutableEntry[]): boolean {
    for (const entry of entries.value) {
      entry.errors = [];
    }
    for (const entry of toSend) {
      const problem = entry.setting.secret || entry.resetRequested ? undefined
        : editorProblem(entry.setting.type, entry.input);
      entry.errors = problem === undefined ? [] : [problemMessage(problem)];
    }
    const unresolved = entries.value.filter((entry) => entry.setting.changeable && isLedElsewhere(entry)
      && !changed(entry));
    for (const entry of unresolved) {
      entry.secretInput = ''; // the field to enter it opens, with the reason
      entry.errors = [{ code: SECRET_BOUND_CODE, key: textKey('web.settings.secret.enterAgain') }];
    }
    return unresolved.length === 0 && toSend.every((entry) => entry.errors.length === 0);
  }

  /** The sent entry a field error names: `settings[i].…` is the i-th one. */
  function entryOf(field: string, sent: readonly MutableEntry[]): MutableEntry | undefined {
    const index = ENTRY_FIELD.exec(field)?.[1];
    return index === undefined ? undefined : sent[Number(index)];
  }

  /** 400, 422: the errors of an entry are shown there; others are the message of the page. */
  function showFieldErrors(error: ApiError, sent: readonly MutableEntry[], language: string): void {
    let unplaced = error.fieldErrors.length === 0;
    for (const fieldError of error.fieldErrors) {
      const entry = entryOf(fieldError.field, sent);
      if (entry === undefined) {
        unplaced = true;
      } else {
        entry.errors = [...entry.errors, serverFieldMessage(fieldError, language)];
      }
    }
    message.value = { tone: 'error', key: unplaced ? textKey('web.settings.invalid.other')
      : textKey('web.settings.invalid.fields') };
  }

  /**
   * D56 (b): the server knows of a stored secret this page does not (stored meanwhile): the settings are read again, so
   * that the page asks for the secret. Input and messages stay; if they cannot be read, the server's reason has to do.
   */
  async function readSecretsAgain(): Promise<void> {
    try {
      const current = await source.read();
      adopt(current, () => false);
      options.applied(current);
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  function conflictText(isSecret: boolean, wasEntered: boolean): TextKey {
    if (!isSecret) {
      return textKey('web.settings.conflict.field');
    }
    return wasEntered ? textKey('web.settings.conflict.secret') : textKey('web.settings.conflict.secretDeletion');
  }

  /**
   * 409: someone else saved meanwhile. The settings are read again; every sent entry whose version moved shows the
   * current value with a message. An entry the server names although its version is still the one sent (both saved at
   * the same moment) keeps the input and shows the server's reason; every other change stays to be saved again.
   */
  async function resolveConflict(error: ApiError, sent: readonly MutableEntry[], language: string): Promise<void> {
    const current = await source.read();
    const sentKeys = new Set(sent.map((entry) => entry.setting.key));
    const conflicting = new Set(current.filter((setting) => sentKeys.has(setting.key)
      && setting.version !== find(setting.key)?.setting.version).map((setting) => setting.key));
    adopt(current, (entry) => conflicting.has(entry.setting.key));
    for (const { setting, secretInput } of sent.filter((entry) => conflicting.has(entry.setting.key))) {
      const entry = find(setting.key);
      if (entry !== undefined) {
        entry.errors = [{ code: CONFLICT_CODE, key: conflictText(setting.secret, isEntered({ secretInput })) }];
      }
    }
    let marked = conflicting.size > 0;
    for (const fieldError of error.fieldErrors) {
      const key = entryOf(fieldError.field, sent)?.setting.key;
      const entry = key === undefined || conflicting.has(key) ? undefined : find(key);
      if (entry !== undefined) {
        entry.errors = [...entry.errors, serverFieldMessage(fieldError, language)];
        marked = true;
      }
    }
    options.applied(current);
    message.value = { tone: 'error', key: marked ? textKey('web.settings.conflict.some')
      : textKey('web.settings.conflict.retry') };
  }

  /** After any save the focus is never on `body` (`keepingFocus`): the pressed button was disabled while it ran. */
  function send(sent: MutableEntry[]): Promise<boolean> {
    return keepingFocus(async () => {
      const running = sendNow(sent);
      saving = running.catch(() => undefined);
      try {
        return await running;
      } finally {
        saving = undefined;
      }
    }, () => (message.value?.tone === 'error' ? statusId : undefined));
  }

  async function sendNow(sent: MutableEntry[]): Promise<boolean> {
    busy.value = true;
    message.value = undefined;
    const language = locale.value; // of the server's messages in the answer
    try {
      const answer = await source.change(sent.map(changeFor));
      adopt(answer, (entry) => sent.includes(entry));
      options.applied(answer);
      message.value = { tone: 'info', key: textKey('web.settings.saved') };
      return true;
    } catch (error) {
      if (isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        await resolveConflict(error, sent, language);
      } else if (isApiError(error) && (error.status === BAD_REQUEST
        || (error.status === UNPROCESSABLE && error.fieldErrors.length > 0))) {
        showFieldErrors(error, sent, language);
        if (error.fieldErrors.some(({ code }) => code === SECRET_BOUND_CODE)) {
          await readSecretsAgain();
        }
      } else if (isApiError(error) && error.status === UNPROCESSABLE) {
        // M1-W0 (9): a business rule refused the change; the server says which (plain text, shown literally)
        message.value = { tone: 'error', key: textKey('web.settings.refused'), args: [error.detail], language };
      } else {
        throw error;
      }
      await focusFirstError();
      return false;
    } finally {
      busy.value = false;
    }
  }

  /** Saves the changed entries; `true` when there was nothing to save or everything was saved. */
  async function save(): Promise<boolean> {
    if (busy.value) {
      return false;
    }
    const toSend = entries.value.filter(changed);
    if (!checkInputs(toSend)) {
      message.value = { tone: 'error', key: textKey('web.settings.invalid.fields') };
      await focusFirstError();
      return false;
    }
    return toSend.length === 0 || send(toSend);
  }

  /**
   * W23.4, Q-SEC-9: deletes a stored secret (`null`) after the user confirmed; nothing else is sent. While its
   * destination is being changed (D56 (b)) it is deleted together with that change instead, by saving the page.
   */
  async function deleteSecret(key: string): Promise<void> {
    const entry = find(key);
    if (entry === undefined || busy.value) {
      return;
    }
    if (isLedElsewhere(entry)) {
      setSecretInput(key, undefined);
      entry.removalRequested = true;
      return;
    }
    const confirmed = await confirm({
      title: textKey('web.settings.secret.deleteTitle'), message: textKey('web.settings.secret.deleteMessage'),
      args: [t(entry.texts.label)], confirm: textKey('web.settings.secret.delete'),
      cancel: textKey('web.settings.secret.keep'), destructive: true,
    });
    if (confirmed) {
      entry.secretInput = undefined;
      await send([entry]);
    }
  }

  return {
    entries: computed<readonly SettingEntry[]>(() => entries.value
      .map((entry) => ({ ...entry, isLedElsewhere: isLedElsewhere(entry),
        choices: options.choices?.[entry.setting.key]?.([...new Set([currentEditorValue(entry), entry.input].flat())]
          .filter((value) => typeof value === 'string')),
        errors: stored.fieldMessages(entry.errors) }))),
    loading, failed, busy, message, statusId, dirty, load, setInput, resetToDefault, setSecretInput, discard, save, deleteSecret, changed,
  };
}

const BAD_REQUEST = 400;
const UNPROCESSABLE = 422;

export type SettingEntries = ReturnType<typeof useSettingEntries>;
