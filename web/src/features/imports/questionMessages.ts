import { shallowRef, watch } from 'vue';
import { api, call, type ImportQuestionResponse } from '@/api';
import { useReading } from '@/shared/composables/useReading';
import type { StoredFieldMessage } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { comparisonKey, loadAllPages } from '@/shared/list';

/**
 * A message belongs to the question about the same record: the number can mean another one in a later preview. Names are
 * compared as the server compares them (`ImportQuestion.subject()`).
 */
const placeOf = (key: string, recordName = ''): string => JSON.stringify([key, comparisonKey(recordName)]);

/** Answers by the key of their question; one that is empty is not there. */
export type AnswersByQuestion = ReadonlyMap<string, string>;

/** What a run said about the answer to a question. */
export interface QuestionMessage {
  readonly messages: readonly StoredFieldMessage[];
  /** It is about the answer that is in the field. */
  readonly isPresent: boolean;
  /** The answer it is about, where the page knows it. */
  readonly sent: string | undefined;
}

/** What is known about the answers of a run. */
export interface AboutRun {
  /** What it was sent with: several where the page does not know which of its starts has led to the run. */
  readonly sent: readonly AnswersByQuestion[];
  /** What the fields held when the run ended. */
  readonly held: AnswersByQuestion;
}

/**
 * W26.4: the messages of a run that name a question, so that they are said at its field as well as in the log; read again
 * after a language switch. They are about the answer that was sent, so each goes as soon as the user enters another one, and
 * one that did not find its answer in the field says so. If they cannot be read the log below says so, which reads the same.
 */
export function useQuestionMessages() {
  const { locale } = useText();
  const runId = shallowRef<number>();
  const about = shallowRef<AboutRun>({ sent: [], held: new Map() });
  const read = useReading(async (signal) => {
    const [id, language] = [runId.value, locale.value];
    const all = id === undefined ? [] : await loadAllPages((paging) =>
      call(api.listImportRunMessages({ path: { id }, query: paging, signal })));
    const found = new Map<string, StoredFieldMessage[]>();
    for (const { questionKey, recordName, code, text } of all) {
      if (questionKey !== undefined) {
        const place = placeOf(questionKey, recordName);
        found.set(place, [...found.get(place) ?? [], { code, text, language }]);
      }
    }
    return found;
  });
  watch(locale, () => {
    if (runId.value !== undefined) {
      void read.load({ background: true });
    }
  });
  return {
    /** What is to be said at this question while its field holds this answer. */
    at({ key, recordName }: Pick<ImportQuestionResponse, 'key' | 'recordName'>, answer: string | undefined): QuestionMessage | undefined {
      const messages = read.value.value?.get(placeOf(key, recordName));
      if (messages === undefined || about.value.held.get(key) !== answer) {
        return undefined;
      }
      const [first, ...others] = about.value.sent.map((sent) => sent.get(key));
      const isKnown = others.every((other) => other === first);
      return { messages, isPresent: isKnown && first === answer, sent: isKnown ? first : undefined };
    },
    follow(id: number, run: AboutRun): void {
      about.value = run;
      runId.value = id;
      void read.load();
    },
    /** None are shown any more. */
    clear(): void {
      runId.value = undefined;
      void read.load();
    },
  };
}
export type QuestionMessages = ReturnType<typeof useQuestionMessages>;
