import { computed, reactive, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, ifMatch, isApiError, type ApiError, type LabelItemRequest } from '@/api';
import { isRefusal, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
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
  /** The names of the products whose number of labels, as typed, cannot be saved; by the id of the entry. */
  readonly invalid: Map<number, string>;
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
 * again and says so; nothing is overwritten.
 */
export function usePrintList(): PrintList {
  const { locale } = useText();
  const entries = shallowRef<readonly PrintListEntry[]>([]);
  const loaded = ref(false);
  const message = shallowRef<StoredText>();
  const running = ref(0);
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

  /** The list is out of date; if it cannot be read either, the change is what the user hears about. */
  async function readAgain(): Promise<void> {
    try {
      await readNow();
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  const read = (): Promise<void> => inTurn(readNow);

  function change(send: () => Promise<void>): Promise<ChangeResult> {
    return inTurn(async (): Promise<ChangeResult> => {
      message.value = undefined;
      const language = locale.value;
      try {
        await send();
        return { done: true };
      } catch (error) {
        if (!isRefusal(error)) {
          readAgainAfterLostAnswer(error, read);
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

  /** Says what a refused change of one entry means, unless its field does (400). */
  function explain(result: ChangeResult, name: string): ChangeResult {
    if (!result.done && isApiError(result.error, ErrorCode.CONCURRENT_MODIFICATION)) {
      message.value = { key: textKey('web.labels.list.conflict'), args: [name] };
    } else if (!result.done && isApiError(result.error, ErrorCode.NOT_FOUND)) {
      message.value = { key: textKey('web.labels.list.gone'), args: [name] };
    }
    return result;
  }

  async function clearNow(): Promise<boolean> {
    for (let attempt = 1; attempt <= CLEAR_ATTEMPTS; attempt += 1) {
      try {
        await clearPrintList();
        entries.value = [];
        return true;
      } catch (error) {
        if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
          throw error;
        }
      }
    }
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
    invalid: reactive(new Map<number, string>()),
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
      }), name);
    },
    async remove(entryId) {
      const name = find(entryId)?.product.name ?? '';
      const result = await change(async () => {
        const entry = find(entryId);
        if (entry !== undefined) {
          await removeEntry(entryId, ifMatch(entry.version));
          entries.value = entries.value.filter(({ id }) => id !== entryId);
        }
      });
      // removed elsewhere already: that is what the user wanted
      return !result.done && isApiError(result.error, ErrorCode.NOT_FOUND) ? { done: true } : explain(result, name);
    },
    async clear(expected) {
      let cleared = false;
      const result = await change(async () => {
        await readNow();
        if (!isSame(entries.value, expected)) {
          message.value = { key: textKey('web.labels.list.changedBeforeClear') };
          return;
        }
        cleared = await clearNow();
        if (!cleared) {
          message.value = { key: textKey('web.labels.list.clearConflict') };
          await readAgain();
        }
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
