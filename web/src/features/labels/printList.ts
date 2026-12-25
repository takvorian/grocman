import { computed, reactive, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, ifMatch, isApiError, type ApiError, type LabelItemRequest } from '@/api';
import { isAnswerLost, isRefusal, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import {
  addToPrintList, changeCopies, clearPrintList, loadPrintList, removeEntry, type PrintListEntry,
} from './labelsApi';

/** What came of a change; a refusal with the language of the server's texts in it. */
export type ChangeResult = { done: true } | { done: false; error: ApiError; language: string };

const ITEM_FIELD = /^items\[(\d+)\]\./;

/** The reason of a refused addition or print: the first field error, with the name of the product it is about. */
export function reasonOf(error: ApiError, language: string, names: readonly string[]): StoredText {
  const [first] = error.fieldErrors;
  if (first === undefined) {
    return { text: error.detail, language };
  }
  const index = ITEM_FIELD.exec(first.field)?.[1];
  const name = index === undefined ? undefined : names[Number(index)];
  return name === undefined ? { text: first.message, language }
    : { key: textKey('web.labels.refusedItem'), args: [name, first.message], language };
}

export interface PrintList {
  /** In the order they were added; empty until loaded. */
  readonly entries: Readonly<ShallowRef<readonly PrintListEntry[]>>;
  readonly loaded: Readonly<Ref<boolean>>;
  readonly total: ComputedRef<number>;
  /** Why the last change of the list did not happen. */
  readonly message: Readonly<ShallowRef<StoredText | undefined>>;
  dismiss(): void;
  /** The numbers of labels as typed, by the id of the entry; none for an entry whose field shows the saved number. */
  readonly drafts: Map<number, string>;
  /** The names of the products whose field shows another number than the one that is saved. */
  unsavedCopies(): string[];
  /** How many changes were refused or lost their answer so far. */
  readonly failures: Readonly<Ref<number>>;
  /** The entries, read first if they were not yet; throws the `ApiError` when that fails. */
  rows(): Promise<readonly PrintListEntry[]>;
  /** Reads the list again: it may have been changed in another tab. */
  read(): Promise<void>;
  add(items: LabelItemRequest[]): Promise<ChangeResult>;
  setCopies(entryId: number, copies: number): Promise<ChangeResult>;
  remove(entryId: number): Promise<ChangeResult>;
  /** W27.6: empties the list if it is still `expected`, or what someone just added in another tab would be lost. */
  clear(expected: readonly PrintListEntry[]): Promise<boolean>;
  /** A label text was saved: the product has a new version. */
  productSaved(product: PrintListEntry['product']): void;
  /** `undefined` while nothing runs, else resolves (never rejects) once everything asked for so far is done. */
  settling(): Promise<void> | undefined;
}

function isSame(left: readonly PrintListEntry[], right: readonly PrintListEntry[]): boolean {
  const facts = (entries: readonly PrintListEntry[]) => entries.map(({ id, copies }) => `${id}:${copies}`).sort().join();
  return facts(left) === facts(right);
}

/**
 * W27.1, W27.6: the print list of the user as the server has it. Everything that reads or changes it runs one after the
 * other, in the order it was asked for, so that quick scans and numbers never overtake each other and each change sends
 * the version its predecessor left. A change refused because the list was changed elsewhere (409, 404) reads the list
 * again and says so; nothing is overwritten. After a lost answer (network, timeout, 5xx) it is read again too, before the
 * next change, and the error goes on to the global handler.
 */
export function usePrintList(): PrintList {
  const { locale } = useText();
  const entries = shallowRef<readonly PrintListEntry[]>([]);
  const loaded = ref(false);
  const message = shallowRef<StoredText>();
  /** What is said of a change of one entry, until a later change of the same entry is saved. */
  let said: { entryId: number; message: StoredText } | undefined;
  const running = ref(0);
  const failures = ref(0);
  const drafts = reactive(new Map<number, string>());
  let last: Promise<unknown> = Promise.resolve();

  function inTurn<T>(action: () => Promise<T>): Promise<T> {
    running.value += 1;
    const result = last.then(action).finally(() => {
      running.value -= 1;
    });
    last = result.catch(() => undefined);
    return result;
  }

  async function readNow(): Promise<void> {
    entries.value = await loadPrintList();
    loaded.value = true;
  }

  /** The list is out of date; if it cannot be read either (false), the change is what the user hears about. */
  async function readAgain(): Promise<boolean> {
    try {
      await readNow();
      return true;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return false;
    }
  }

  /** The shared rule for a lost answer, but before the next change; whether the list is up to date. */
  async function readAfterLostAnswer(error: unknown): Promise<boolean> {
    let reading: Promise<boolean> | undefined;
    readAgainAfterLostAnswer(error, () => (reading = readAgain()));
    return await reading ?? false;
  }

  const read = (): Promise<void> => inTurn(readNow);

  /** `lost`: says what a lost answer means; `isRead`: the list could be read afterwards. */
  function change(send: () => Promise<void>, lost?: (isRead: boolean) => void): Promise<ChangeResult> {
    message.value = undefined; // not when its turn comes: that would hide why the change before it failed
    return inTurn(async (): Promise<ChangeResult> => {
      const language = locale.value;
      try {
        await send();
        return { done: true };
      } catch (error) {
        failures.value += 1;
        if (!isRefusal(error)) {
          const isRead = await readAfterLostAnswer(error);
          if (isAnswerLost(error)) {
            lost?.(isRead);
          }
          throw error;
        }
        await readAgain();
        return { done: false, error, language };
      }
    });
  }

  function find(entryId: number): PrintListEntry | undefined {
    return entries.value.find(({ id }) => id === entryId);
  }

  function sayOf(entryId: number, key: TextKey, name: string): void {
    message.value = { key, args: [name] };
    said = { entryId, message: message.value };
  }

  /** Says what a refused change of one entry means, unless its field does (400). */
  function explain(result: ChangeResult, entryId: number, name: string): ChangeResult {
    if (result.done) {
      if (said?.entryId === entryId && message.value === said.message) {
        message.value = undefined;
      }
    } else if (isApiError(result.error, ErrorCode.CONCURRENT_MODIFICATION)) {
      sayOf(entryId, textKey('web.labels.list.conflict'), name);
    } else if (isApiError(result.error, ErrorCode.NOT_FOUND)) {
      sayOf(entryId, textKey('web.labels.list.gone'), name);
    }
    return result;
  }

  /** Says whether the number was saved after all; the field shows the one of the list. */
  function explainLostCopies(entryId: number, copies: number, name: string, isRead: boolean): void {
    const saved = find(entryId)?.copies;
    if (!isRead) {
      sayOf(entryId, textKey('web.labels.list.copiesUnknown'), name);
    } else if (saved === undefined) {
      sayOf(entryId, textKey('web.labels.list.gone'), name);
    } else if (saved !== copies) {
      sayOf(entryId, textKey('web.labels.list.copiesNotSaved'), name);
    }
  }

  /** False when products were being added at the same moment. */
  async function clearOnce(): Promise<boolean> {
    try {
      await clearPrintList();
      entries.value = [];
      return true;
    } catch (error) {
      if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        throw error;
      }
      return false;
    }
  }

  /** Each attempt empties only a list that is still `expected`: a conflict means that someone is changing it. */
  async function clearUnchanged(expected: readonly PrintListEntry[]): Promise<boolean> {
    for (let attempt = 1; attempt <= CLEAR_ATTEMPTS; attempt += 1) {
      await readNow();
      if (!isSame(entries.value, expected)) {
        message.value = { key: textKey('web.labels.list.changedBeforeClear') };
        return false;
      }
      if (await clearOnce()) {
        return true;
      }
    }
    message.value = { key: textKey('web.labels.list.clearConflict') };
    await readAgain();
    return false;
  }

  return {
    entries,
    loaded: readonly(loaded),
    total: computed(() => entries.value.reduce((sum, { copies }) => sum + copies, 0)),
    message,
    dismiss() {
      message.value = undefined;
    },
    drafts,
    unsavedCopies: () => entries.value.filter(({ id, copies }) => drafts.has(id) && Number(drafts.get(id)) !== copies)
      .map(({ product }) => product.name),
    failures: readonly(failures),
    async rows() {
      if (!loaded.value) {
        await inTurn(async () => {
          if (!loaded.value) {
            await readNow();
          }
        });
      }
      return entries.value;
    },
    read,
    add: (items) => change(async () => {
      entries.value = await addToPrintList(items);
      loaded.value = true;
    }),
    async setCopies(entryId, copies) {
      const name = find(entryId)?.product.name ?? '';
      return explain(await change(async () => {
        const entry = find(entryId);
        if (entry !== undefined) {
          const saved = await changeCopies(entry, copies);
          entries.value = entries.value.map((other) => (other.id === entryId ? saved : other));
        }
      }, (isRead) => explainLostCopies(entryId, copies, name, isRead)), entryId, name);
    },
    async remove(entryId) {
      const name = find(entryId)?.product.name ?? '';
      return explain(await change(async () => {
        const entry = find(entryId);
        if (entry === undefined) {
          return;
        }
        try {
          await removeEntry(entryId, ifMatch(entry.version));
          entries.value = entries.value.filter(({ id }) => id !== entryId);
        } catch (error) {
          if (!isApiError(error, ErrorCode.NOT_FOUND)) {
            throw error;
          }
          await readAgain(); // removed elsewhere already: that is what the user wanted
        }
      }), entryId, name);
    },
    async clear(expected) {
      let cleared = false;
      const result = await change(async () => {
        cleared = await clearUnchanged(expected);
      });
      if (!result.done) {
        message.value = { text: result.error.detail, language: result.language };
      }
      return cleared;
    },
    productSaved(product) {
      entries.value = entries.value.map((entry) => (entry.product.id === product.id ? { ...entry, product } : entry));
    },
    settling: () => (running.value > 0 ? last.then(() => undefined) : undefined),
  };
}

/** D42 n: a list that got new products at the very same moment is emptied with the second attempt. */
const CLEAR_ATTEMPTS = 2;
