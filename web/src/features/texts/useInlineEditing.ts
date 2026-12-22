import { computed, onScopeDispose, reactive, type ComputedRef } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { serverFieldMessage, trackUnsavedChanges, type StoredFieldMessage, type Validator } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';

/**
 * W25.1, W00.7: editing single cells of a table in place, independent of the table's rows. An edit is opened for a
 * cell (`start`), holds its own copy of what it was opened with (`cell`: version, reference values), its draft and its
 * messages, and is saved or cancelled explicitly – never on blur. Because an edit does not live in the row, it survives
 * paging, filtering and sorting: a cell that is no longer shown keeps its edit (the page lists those, `pending`), and
 * the row shows it again when it comes back. Open edits with changes count as unsaved changes (leaving the page, the
 * tab or signing out asks first, `trackUnsavedChanges`).
 *
 * Saving checks the cell's rules first (as `useForm`), then sends; a server field error, a refusal or an unreachable
 * server is shown at the cell and the draft stays. While a save runs the cell is `busy` (the page makes its field
 * read-only); should the draft still differ from what was sent when the answer comes, the edit stays open on top of
 * the saved state instead of dropping the difference. A conflict (`isConflict`, by default 409
 * `CONCURRENT_MODIFICATION`) loads the cell's current state and keeps both: the user takes the current one
 * (`takeCurrent`) or keeps editing on top of it (`keepMine`, which adopts its version, so the next save overwrites
 * knowingly). Nothing is overwritten silently. `settled()` waits for the saves running now; it is registered with the
 * unsaved-changes tracking, so leaving the page or signing out never asks about a text that is being saved.
 *
 * Generic in the cell (`C`) and the save result (`R`), so it can move to the list building block unchanged.
 */
export interface InlineEditingOptions<C, R> {
  /** The rules of a cell's text (shared/form validators). */
  rules: (cell: C) => readonly Validator[];
  /** Sends the text; throws the `ApiError` of the call. */
  send: (cell: C, text: string) => Promise<R>;
  /** After a conflict: the cell as it is now on the server, `undefined` when it is gone. */
  current: (cell: C) => Promise<C | undefined>;
  /** The cell after a save (its new version): an edit that stays open continues from it. */
  adopt: (cell: C, result: R) => C;
  /** Whether a refusal means "changed by someone else meanwhile"; default: 409 `CONCURRENT_MODIFICATION`. */
  isConflict?: (error: ApiError) => boolean;
}

export interface CellEdit<C> {
  /** The cell as the edit was opened (or as adopted after a conflict): what `send` gets. */
  cell: C;
  /** The text when the edit was opened. */
  original: string;
  draft: string;
  /** Messages of the rules or of the server for this cell; the page draws them with `useStoredMessages`. */
  errors: StoredFieldMessage[];
  /** After a 409: the cell as someone else left it (`current: undefined` = it no longer exists). */
  conflict?: { current: C | undefined };
  busy: boolean;
}

export interface InlineEditing<C, R> {
  /** The open edits by cell id (reactive). */
  readonly edits: ReadonlyMap<string, Readonly<CellEdit<C>>>;
  /** At least one open edit differs from its original. */
  readonly dirty: ComputedRef<boolean>;
  edit(id: string): Readonly<CellEdit<C>> | undefined;
  start(id: string, cell: C, text: string): void;
  input(id: string, text: string): void;
  cancel(id: string): void;
  /** Checks and sends; the result, or `undefined` when it was not saved (the messages are at the cell). */
  save(id: string): Promise<R | undefined>;
  /** After a conflict: drop the own draft (the page shows the current state). */
  takeCurrent(id: string): void;
  /** After a conflict: keep the draft on top of the current state; the next save overwrites it. */
  keepMine(id: string): void;
  discardAll(): void;
  /** Resolves when every save running now has its answer (whatever it is). */
  settled(): Promise<void>;
}

/** Answers the application handles itself (cancelled, the session ended or needs a password change). */
const SESSION_CODES = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

export function useInlineEditing<C, R>(options: InlineEditingOptions<C, R>): InlineEditing<C, R> {
  const { locale } = useText();
  const edits = reactive(new Map<string, CellEdit<C>>()) as Map<string, CellEdit<C>>;
  const dirty = computed(() => [...edits.values()].some((edit) => edit.draft !== edit.original));
  const isConflict = options.isConflict ?? ((error: ApiError) => error.code === ErrorCode.CONCURRENT_MODIFICATION);
  const running = new Set<Promise<unknown>>();
  const settled = async (): Promise<void> => {
    await Promise.allSettled([...running]);
  };
  // leaving (route change, sign-out) waits for running saves before it asks (W00.7)
  onScopeDispose(trackUnsavedChanges(() => dirty.value, () => (running.size > 0 ? settled() : undefined)));

  function check(edit: CellEdit<C>): boolean {
    const context = { locale: locale.value, values: { text: edit.draft } };
    const failure = options.rules(edit.cell).map((rule) => rule(edit.draft, context))
      .find((message) => message !== undefined);
    edit.errors = failure === undefined ? [] : [failure];
    return failure === undefined;
  }

  function messagesOf(error: ApiError, language: string): StoredFieldMessage[] {
    if (error.code === ErrorCode.NETWORK || error.code === ErrorCode.TIMEOUT) {
      return [{ code: error.code, key: textKey('web.form.unreachable') }];
    }
    // One cell is one entry of the request: every field error of it concerns this cell.
    return error.fieldErrors.length > 0
      ? error.fieldErrors.map((fieldError) => serverFieldMessage(fieldError, language))
      : [{ code: error.code, text: error.detail, language }];
  }

  async function conflicted(edit: CellEdit<C>): Promise<void> {
    edit.errors = [];
    edit.conflict = { current: await options.current(edit.cell) };
  }

  /** Saved: done, unless the draft changed meanwhile – then it stays open on top of the saved state. */
  function succeeded(id: string, edit: CellEdit<C>, sent: string, result: R): void {
    if (edit.draft === sent) {
      edits.delete(id);
      return;
    }
    edit.cell = options.adopt(edit.cell, result);
    edit.original = sent;
  }

  function save(id: string): Promise<R | undefined> {
    const edit = edits.get(id);
    if (edit === undefined || edit.busy || edit.conflict !== undefined || !check(edit)) {
      return Promise.resolve(undefined);
    }
    const saving = send(id, edit);
    running.add(saving);
    void saving.finally(() => running.delete(saving)).catch(() => undefined);
    return saving;
  }

  async function send(id: string, edit: CellEdit<C>): Promise<R | undefined> {
    edit.busy = true;
    const sent = edit.draft;
    const language = locale.value; // of the server's messages in the answer
    try {
      const result = await options.send(edit.cell, sent);
      succeeded(id, edit, sent, result);
      return result;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (isConflict(error)) {
        await conflicted(edit);
      } else if (!SESSION_CODES.some((code) => error.code === code)) {
        edit.errors = messagesOf(error, language);
      }
      return undefined;
    } finally {
      edit.busy = false;
    }
  }

  return {
    edits,
    dirty,
    edit: (id) => edits.get(id),
    start(id, cell, text) {
      if (!edits.has(id)) {
        edits.set(id, { cell, original: text, draft: text, errors: [], busy: false });
      }
    },
    input(id, text) {
      const edit = edits.get(id);
      if (edit !== undefined) {
        edit.draft = text;
        if (edit.errors.length > 0) {
          check(edit); // a message shown goes away as soon as the input is right
        }
      }
    },
    cancel(id) {
      edits.delete(id);
    },
    save,
    takeCurrent(id) {
      edits.delete(id);
    },
    keepMine(id) {
      const edit = edits.get(id);
      if (edit?.conflict?.current !== undefined) {
        edit.cell = edit.conflict.current;
      }
      if (edit !== undefined) {
        edit.conflict = undefined;
      }
    },
    discardAll() {
      edits.clear();
    },
    settled,
  };
}
