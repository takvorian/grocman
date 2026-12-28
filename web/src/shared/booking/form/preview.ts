import { computed, onScopeDispose, readonly, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue';
import { ErrorCode, isApiError } from '@/api';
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
  /** The server could not be asked. The booking itself does not need the preview. */
  readonly failed: Readonly<Ref<boolean>>;
  /** Why the server refuses this input already now (a unit that does not convert, an entry that is used up). */
  readonly refusal: ComputedRef<readonly StoredText[]>;
  load(): Promise<void>;
  /**
   * The answer to the present input: the one that is there, else the server is asked now. For a booking that sends what the
   * preview proposes (`useProposals`): it never sends what was said of an input before. Throws what the server refuses.
   */
  answer(): Promise<T>;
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
  const answer = shallowRef<{ subject: string; input: string; value?: T; refusal: readonly StoredText[] }>();
  const loading = ref(false);
  const failed = ref(false);
  let latest = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  onScopeDispose(() => {
    clearTimeout(timer);
    latest.abort();
  });

  async function load(): Promise<void> {
    clearTimeout(timer);
    latest.abort();
    const about = subject();
    if (about === undefined) {
      answer.value = undefined;
      failed.value = false;
      loading.value = false;
      return;
    }
    const asked = { subject: about, input: input() };
    const current = new AbortController();
    latest = current;
    loading.value = true;
    const language = locale.value;
    try {
      const value = await read(current.signal);
      if (latest === current) {
        answer.value = { ...asked, value, refusal: [] };
        failed.value = false;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (latest === current && error.code !== ErrorCode.ABORTED && !isSessionAnswer(error)) {
        const texts = error.fieldErrors.length > 0 ? new Set(error.fieldErrors.map(({ message }) => message)) : [error.detail];
        answer.value = { ...asked, refusal: isRefusal(error) ? [...texts].map((text) => ({ text, language })) : [] };
        failed.value = !isRefusal(error);
      }
    } finally {
      if (latest === current) {
        loading.value = false;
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
  async function answerNow(): Promise<T> {
    const known = isCurrent.value ? current.value?.value : undefined;
    return known ?? read(new AbortController().signal);
  }

  const pending = computed(() => subject() !== undefined && !isCurrent.value);
  return {
    pending,
    value: computed(() => current.value?.value), loading: readonly(loading), failed: readonly(failed),
    outdated: computed(() => current.value?.value !== undefined && pending.value),
    refusal: computed(() => (isCurrent.value ? current.value?.refusal ?? [] : [])), load, answer: answerNow,
  };
}
