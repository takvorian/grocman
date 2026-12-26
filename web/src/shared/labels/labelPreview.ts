import { onScopeDispose, watch } from 'vue';
import type { ApiError } from '@/api';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { useReading, type Reading } from '@/shared/composables/useReading';
import { useText } from '@/shared/i18n';
import { SEARCH_DELAY_MS } from '@/shared/list';
import { loadPreview, type LabelFormat, type LabelPreview, type PrintItem } from './labels';

/** What the preview shows: `format` and `start` are those it was asked for. */
export interface PreviewJob {
  format: LabelFormat;
  start: number;
  items: PrintItem[];
  /** What the server prints but the items do not name (the saved text of a product): a change is read, too. */
  saved?: readonly unknown[];
}

export interface PreviewAnswer extends PreviewJob {
  /** Absent without items, and when the server refused them. */
  preview?: LabelPreview;
  refused?: { error: ApiError; language: string };
}

/**
 * W27.3: the preview of the labels as they would be printed now, read again after every change; while a label text is
 * being typed, after a pause. `job`: `undefined` while there is no format or no valid start position.
 */
export function useLabelPreview(job: () => PreviewJob | undefined,
  refused: (error: ApiError) => void): Reading<PreviewAnswer | undefined> {
  const { locale } = useText();
  const reading = useReading(async (signal): Promise<PreviewAnswer | undefined> => {
    const asked = job();
    if (asked === undefined || asked.items.length === 0) {
      return asked;
    }
    const { format, start, items } = asked;
    const language = locale.value;
    try {
      return { ...asked, preview: await loadPreview({ formatId: format.id, startPosition: start, items }, signal) };
    } catch (error) {
      if (!isRefusal(error)) {
        throw error;
      }
      refused(error);
      return { ...asked, refused: { error, language } };
    }
  });

  let timer: ReturnType<typeof setTimeout> | undefined;
  onScopeDispose(() => clearTimeout(timer));
  function load(delay: number): void {
    clearTimeout(timer);
    timer = setTimeout(() => void reading.load(), delay);
  }

  const known = (current: PreviewJob | undefined): string => JSON.stringify([current?.format, current?.start,
    current?.saved, current?.items.map(({ productId, copies }) => [productId, copies])]);
  const typed = (current: PreviewJob | undefined): string => JSON.stringify(current?.items
    .map(({ labelText }) => labelText));
  watch(() => [known(job()), typed(job())] as const, ([facts], previous) => {
    load(previous?.[0] === facts ? SEARCH_DELAY_MS : 0);
  }, { immediate: true });
  return reading;
}
