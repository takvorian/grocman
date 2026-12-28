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
  /** Of the subject now; while a newer input is asked for, what was said of the one before. */
  readonly value: ComputedRef<T | undefined>;
  readonly loading: Readonly<Ref<boolean>>;
  /** The server could not be asked. The booking itself does not need the preview. */
  readonly failed: Readonly<Ref<boolean>>;
  /** Why the server refuses this input already now (a unit that does not convert, an entry that is used up). */
  readonly refusal: ComputedRef<readonly StoredText[]>;
  load(): Promise<void>;
}

export interface BookingPreviewOptions<T> {
  /** What the preview is about (the product): that of another subject is never shown. `undefined`: there is nothing to ask. */
  subject: () => string | undefined;
  /** Everything the answer depends on, as one text: when it changes the server is asked again. */
  input: () => string;
  /** Asks with `preview=true`; changes nothing and needs no key. */
  read: (signal: AbortSignal) => Promise<T>;
}

/**
 * W19, D58: asks the server what a booking would do, whenever the input has rested for a moment and whenever the stock has
 * changed. Only the answer to the latest question counts.
 */
export function useBookingPreview<T>({ subject, input, read }: BookingPreviewOptions<T>): BookingPreview<T> {
  const { locale } = useText();
  const answer = shallowRef<{ subject: string; value?: T; refusal: readonly StoredText[] }>();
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
    const current = new AbortController();
    latest = current;
    loading.value = true;
    const language = locale.value;
    try {
      const value = await read(current.signal);
      if (latest === current) {
        answer.value = { subject: about, value, refusal: [] };
        failed.value = false;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (latest === current && error.code !== ErrorCode.ABORTED && !isSessionAnswer(error)) {
        const texts = error.fieldErrors.length > 0 ? error.fieldErrors.map(({ message }) => message) : [error.detail];
        answer.value = { subject: about, refusal: isRefusal(error) ? texts.map((text) => ({ text, language })) : [] };
        failed.value = !isRefusal(error);
      }
    } finally {
      if (latest === current) {
        loading.value = false;
      }
    }
  }

  watch([subject, useStockRevision()], () => void load(), { immediate: true });
  watch(input, () => {
    clearTimeout(timer);
    timer = setTimeout(() => void load(), PREVIEW_DELAY_MS);
  });

  const current = computed(() => (answer.value?.subject === subject() ? answer.value : undefined));
  return {
    value: computed(() => current.value?.value), loading: readonly(loading), failed: readonly(failed),
    refusal: computed(() => current.value?.refusal ?? []), load,
  };
}
