import { computed, onScopeDispose, readonly, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { isRefusal, isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { useStockRevision } from '../stockRevision';

/** How long the input rests before the server is asked, as for a search. */
export const PREVIEW_DELAY_MS = 300;

/** What a booking would do, as the server says; usable as the `list` of `<ReferenceFailure>`. */
export interface BookingPreview<T> {
  /** Of the subject now; what was said of an input before only as long as `outdated` says so. */
  readonly value: ComputedRef<T | undefined>;
  /** The input has changed since `value` was asked for: a page never shows its amounts unmarked then. */
  readonly outdated: ComputedRef<boolean>;
  /** The server has not yet said anything about this input: it is about to be asked, or has been. */
  readonly pending: ComputedRef<boolean>;
  readonly loading: Readonly<Ref<boolean>>;
  /** The server could not be asked. That blocks no booking for good: see `useProposals` for one that sends proposals. */
  readonly failed: Readonly<Ref<boolean>>;
  /** Why the server refuses this input already now (a unit that does not convert, an entry that is used up). */
  readonly refusal: ComputedRef<readonly StoredText[]>;
  load(): Promise<void>;
  /**
   * The answer to the present input: the one that is there, else the server is asked now, without waiting for the input to rest.
   * What it says is in `value` then, too. For the check before a booking (`useProposals`). Throws what the server refuses.
   */
  answer(): Promise<PreviewAnswer<T>>;
}

/** `none`: there is nothing to ask (no subject); `failed`: the server could not be asked. */
export type PreviewAnswer<T> = { readonly state: 'answered'; readonly value: T } | { readonly state: 'none' | 'failed' };

/** What a question led to: the last one counts, whether it was answered, refused or not heard. */
interface Asked<T> {
  readonly subject: string;
  readonly input: string;
  readonly answered?: { readonly value: T };
  /** The refusal itself, for whoever wanted to book, and its texts. */
  readonly refused?: ApiError;
  readonly refusal: readonly StoredText[];
}

export interface BookingPreviewOptions<T> {
  /** What the preview is about (the product): that of another subject is never shown. `undefined`: there is nothing to ask. */
  subject: () => string | undefined;
  /** Everything the answer depends on but the stock, as one text: when it changes the server is asked again, once. */
  input: () => string;
  /** Asks with `preview=true`; changes nothing and needs no key. */
  read: (signal: AbortSignal) => Promise<T>;
}

/**
 * W19, D58: asks the server what a booking would do, when the input has rested for a moment, and at once when the subject
 * alone or the stock has changed. One change of the user is one question, also when it changes both subject and input. Only the
 * answer to the latest question counts.
 */
export function useBookingPreview<T>({ subject, input, read }: BookingPreviewOptions<T>): BookingPreview<T> {
  const { locale } = useText();
  const answer = shallowRef<Asked<T>>();
  const loading = ref(false);
  const failed = ref(false);
  let latest = new AbortController();
  /** The question that is on its way, or was last; it fails only with what is no answer to it (the session has ended). */
  let running: { subject: string; input: string; done: Promise<void> } | undefined;
  let timer: ReturnType<typeof setTimeout> | undefined;
  onScopeDispose(() => {
    clearTimeout(timer);
    latest.abort();
  });

  async function ask(about: { subject: string; input: string }, current: AbortController): Promise<void> {
    const language = locale.value;
    try {
      const value = await read(current.signal);
      if (latest === current) {
        answer.value = { ...about, answered: { value }, refusal: [] };
        failed.value = false;
      }
    } catch (error) {
      if (latest !== current && isApiError(error)) {
        return; // nobody waits for this one any more
      }
      if (!isApiError(error) || error.code === ErrorCode.ABORTED || isSessionAnswer(error)) {
        throw error;
      }
      const texts = error.fieldErrors.length > 0 ? new Set(error.fieldErrors.map(({ message }) => message)) : [error.detail];
      answer.value = { ...about, ...(isRefusal(error) ? { refused: error, refusal: [...texts].map((text) => ({ text, language })) } : { refusal: [] }) };
      failed.value = !isRefusal(error);
    } finally {
      if (latest === current) {
        loading.value = false;
      }
    }
  }

  function start(): Promise<void> {
    clearTimeout(timer);
    latest.abort();
    const about = subject();
    if (about === undefined) {
      answer.value = undefined;
      failed.value = false;
      loading.value = false;
      running = undefined;
      return Promise.resolve();
    }
    latest = new AbortController();
    loading.value = true;
    const question = { subject: about, input: input() };
    const done = ask(question, latest);
    running = { ...question, done };
    return done;
  }

  async function load(): Promise<void> {
    try {
      await start();
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  watch([input, subject, useStockRevision()], ([text], [before]) => {
    clearTimeout(timer);
    if (before === undefined || text === before || subject() === undefined) {
      void load();
    } else {
      timer = setTimeout(() => void load(), PREVIEW_DELAY_MS);
    }
  }, { immediate: true });

  const current = computed(() => (answer.value?.subject === subject() ? answer.value : undefined));
  const isCurrent = computed(() => current.value?.input === input());
  const answered = (): { readonly value: T } | undefined => (isCurrent.value ? current.value?.answered : undefined);

  async function answerNow(): Promise<PreviewAnswer<T>> {
    if (subject() === undefined) {
      return { state: 'none' };
    }
    const isAsked = loading.value && running?.subject === subject() && running?.input === input();
    if (answered() === undefined && !isAsked) {
      void start().catch(() => undefined); // heard below
    }
    let heard: typeof running;
    while (answered() === undefined && running !== heard) { // the stock may have changed meanwhile: then the newer question counts
      heard = running;
      await heard?.done;
    }
    const known = answered();
    if (known === undefined && isCurrent.value && current.value?.refused !== undefined) {
      throw current.value.refused;
    }
    return known === undefined ? { state: 'failed' } : { state: 'answered', value: known.value };
  }

  const pending = computed(() => subject() !== undefined && !isCurrent.value);
  return {
    pending,
    value: computed(() => current.value?.answered?.value), loading: readonly(loading), failed: readonly(failed),
    outdated: computed(() => current.value?.answered?.value !== undefined && pending.value),
    refusal: computed(() => (isCurrent.value ? current.value?.refusal ?? [] : [])), load, answer: answerNow,
  };
}
