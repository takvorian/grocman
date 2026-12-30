import { computed, shallowRef, watch } from 'vue';
import { api, call } from '@/api';
import { useReading } from '@/shared/composables/useReading';
import type { StoredFieldMessage } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';

/** What a run said about the answers to its questions, by question. */
export type QuestionMessages = ReadonlyMap<string, readonly StoredFieldMessage[]>;

/**
 * W26.4: the messages of a run that name a question, so that they are said at its field as well as in the log; read again
 * after a language switch. If they cannot be read the log below says so, which reads the same.
 */
export function useQuestionMessages() {
  const { locale } = useText();
  const runId = shallowRef<number>();
  const read = useReading(async (signal) => {
    const [id, language] = [runId.value, locale.value];
    const all = id === undefined ? [] : await loadAllPages((paging) =>
      call(api.listImportRunMessages({ path: { id }, query: paging, signal })));
    const about = new Map<string, StoredFieldMessage[]>();
    for (const { questionKey, code, text } of all) {
      if (questionKey !== undefined) {
        about.set(questionKey, [...about.get(questionKey) ?? [], { code, text, language }]);
      }
    }
    return about;
  });
  watch(locale, () => {
    if (runId.value !== undefined) {
      void read.load({ background: true });
    }
  });
  return {
    messages: computed<QuestionMessages>(() => read.value.value ?? new Map()),
    /** `undefined`: none are shown any more. */
    follow(id: number | undefined): void {
      runId.value = id;
      void read.load();
    },
  };
}
