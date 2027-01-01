import { computed, onScopeDispose, readonly, ref, shallowRef, watch } from 'vue';
import {
  api, call, ErrorCode, isApiError, requestTimeout, type ImportPreviewRequest, type ImportPreviewResponse,
} from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isRefusal, isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';

/** Reading a large Grocy takes a while (contract of `previewGrocyImport`). */
const TIMEOUT_MS = 300_000;

/** A preview with what it was asked for and in which language: its texts are the server's. */
export interface ShownPreview {
  readonly answer: ImportPreviewResponse;
  readonly request: ImportPreviewRequest;
  readonly language: string;
}

export interface PreviewOptions {
  request: () => ImportPreviewRequest;
  /** Changes whenever the connection is saved. */
  savedState: () => string;
  /** The id of the element around the reason of a refusal. */
  messageId: string;
  /** A preview is asked for: what is said from now on is about this attempt. */
  asking: () => void;
  /** A preview was read; the one before is still there. */
  arrived: (preview: ShownPreview) => void;
}

/**
 * W26.3: the preview of an import, read only when the user asks for it. It is outdated as soon as the connection, the
 * scope or the behaviour changes, also when they change back, and when an import has saved something. One that could not
 * be read again leaves the one before in place.
 */
export function useImportPreview(options: PreviewOptions) {
  const { locale } = useText();
  const shown = shallowRef<ShownPreview>();
  const refusal = shallowRef<StoredText>();
  const busy = ref(false);
  /** Raised by everything that makes a preview outdated, also one that is still being read. */
  const revision = ref(0);
  const readAt = ref(0);
  const left = new AbortController();
  onScopeDispose(() => left.abort());

  function outdate(): void {
    revision.value += 1;
  }
  watch([options.savedState, () => JSON.stringify(options.request())], outdate, { flush: 'sync' });

  async function ask(): Promise<void> {
    const askedAt = revision.value;
    const language = locale.value;
    const request = options.request();
    refusal.value = undefined;
    options.asking();
    try {
      const answer = await call(api.previewGrocyImport({ body: request, headers: requestTimeout(TIMEOUT_MS),
        signal: left.signal }));
      const preview = { answer, request, language };
      options.arrived(preview);
      shown.value = preview;
      readAt.value = askedAt;
    } catch (error) {
      if (!isApiError(error) || isSessionAnswer(error)) {
        throw error;
      }
      if (error.code !== ErrorCode.ABORTED) {
        refusal.value = isRefusal(error) && error.detail !== '' ? { text: error.detail, language }
          : { key: textKey('web.import.preview.failed') };
      }
    }
  }

  async function read(): Promise<void> {
    if (busy.value) {
      return;
    }
    await keepingFocus(async () => {
      busy.value = true;
      try {
        await ask();
      } finally {
        busy.value = false;
      }
    }, () => (refusal.value === undefined ? undefined : options.messageId));
  }

  const outdated = computed(() => shown.value !== undefined && readAt.value !== revision.value);
  return {
    shown: readonly(shown) as Readonly<typeof shown>,
    refusal: readonly(refusal) as Readonly<typeof refusal>,
    busy: readonly(busy),
    outdated,
    /** One is shown, and nothing has changed since it was asked for. */
    isCurrent: computed(() => shown.value !== undefined && !outdated.value),
    /** Its texts are in another language than the page (Q-I18N-3). */
    foreign: computed(() => shown.value !== undefined && shown.value.language !== locale.value),
    read,
    outdate,
    /** Something newer is said in its place. */
    forgetRefusal(): void {
      refusal.value = undefined;
    },
    clear(): void {
      shown.value = undefined;
      refusal.value = undefined;
    },
  };
}
export type ImportPreview = ReturnType<typeof useImportPreview>;
