import { computed, ref, shallowRef, watch } from 'vue';
import type { ApiError, ImportAnswerRequest, ImportQuestionResponse } from '@/api';
import {
  maxLength, required, useForm, wholeNumber, type ValidationMessage, type Validator,
} from '@/shared/form';
import type { TextKey } from '@/shared/i18n';
import { comparisonKey } from '@/shared/list';

export interface AnswerForm {
  answers: { key: string; answer: string }[];
}

/** An answer of the user belongs to the question as it was asked. */
interface GivenAnswer {
  /** Empty: the user has emptied the field. */
  answer: string;
  /** The comparison key of the record's name: the server, too, takes "Milch" and "MILCH" for the same record. */
  subject: string;
  source: string;
}

export interface AnswerOptions<R> {
  /** Asked once all answers are usable: whether the user really wants to start. */
  ready: () => Promise<boolean>;
  start: (answers: ImportAnswerRequest[]) => Promise<R>;
  failureText: (error: ApiError) => TextKey | null | undefined;
}

/** The answers of one record of the source stand together (W26.3). */
export interface AskedRecord {
  key: string;
  name: string;
  /** Where its questions stand among all. */
  indexes: number[];
}

export interface AskedEntity {
  entity: ImportQuestionResponse['entity'];
  records: AskedRecord[];
}

export const pathOf = (index: number): string => `answers[${index}].answer`;
const PATH = /^answers\[(\d+)\]/;

const rulesOf = (question: ImportQuestionResponse): Validator[] => [
  ...(question.required ? [required()] : []),
  ...(question.form === 'WHOLE_NUMBER' ? [wholeNumber({ min: question.minimum ?? 0,
    ...(question.maximum === undefined ? {} : { max: question.maximum }) })] : []),
  ...(question.maxLength === undefined ? [] : [maxLength(question.maxLength)]),
];

function problemOf(question: ImportQuestionResponse, answer: unknown): ValidationMessage | undefined {
  return rulesOf(question).map((rule) => rule(answer, { values: undefined })).find((message) => message !== undefined);
}

/** Whether the question takes this answer: a choice can be gone. */
const takes = ({ form, choices }: ImportQuestionResponse, answer: string): boolean =>
  form !== 'CHOICE' || choices.some(({ choice }) => choice === answer);

/** A proposal that is not among the choices is none: the field could not show it, so the user would send it unseen. */
function withUsableProposal(question: ImportQuestionResponse): ImportQuestionResponse {
  if (question.proposal === undefined || takes(question, question.proposal)) {
    return question;
  }
  const unanswered = { ...question, answeredBefore: false };
  delete unanswered.proposal;
  return unanswered;
}

/**
 * W26.3: the questions of a preview as a form. Every field starts with the proposal; what the user has answered is their
 * unsaved input and stays for a preview read again as long as the question is about the same record of the same source: a
 * number means another record in another Grocy, and may in the same one. The language does not matter. A field the user has
 * emptied stays empty in the same way, whatever the next preview proposes. The form is sent by starting the import,
 * with every answer it shows: what is imported is what the page says, not what somebody else has answered meanwhile.
 */
export function useAnswers<R>(options: AnswerOptions<R>) {
  const asked = shallowRef<readonly ImportQuestionResponse[]>([]);
  /** The address the present questions come from. */
  let source = '';
  /** The user's answers by question, with what it was about; also to questions the present preview does not ask. */
  const given = new Map<string, GivenAnswer>();
  /** How many answers the last preview did not take over. */
  const removed = ref(0);
  /** The questions the last start of this page has sent answers to, in this order. */
  let sentKeys: readonly string[] = [];

  const form = useForm<AnswerForm, R>({
    id: 'import-answers',
    initial: { answers: [] },
    rules: { 'answers[].answer': [(answer, { path }) => {
      const question = asked.value[Number(PATH.exec(path ?? '')?.[1])];
      return question === undefined ? undefined : problemOf(question, answer);
    }] },
    ready: options.ready,
    save: ({ answers }) => {
      remember();
      const sending = answers.filter(({ answer }) => answer.trim() !== '');
      sentKeys = sending.map(({ key }) => key);
      return options.start(sending);
    },
    failureText: options.failureText,
    fieldOf,
  });

  /**
   * The field of a refused answer: the server counts the answers that were sent, which leave out the empty ones, and names
   * their question (`answers[2].key`); the page has only the field of the answer.
   */
  function fieldOf(field: string): string {
    const place = PATH.exec(field)?.[1];
    const key = place === undefined ? undefined : sentKeys[Number(place)];
    const index = asked.value.findIndex((question) => question.key === key);
    return index < 0 ? field : pathOf(index);
  }

  const answerOf = (index: number): string => form.values.answers[index]?.answer ?? '';

  /** The questions whose field the user has changed at some time, by their key: one that is empty now was emptied by them. */
  const touched = new Set<string>();
  let isShowing = false;
  watch(() => asked.value.map((_question, index) => answerOf(index)), (now, before) => {
    if (!isShowing) {
      asked.value.filter((_question, index) => now[index] !== before[index]).forEach(({ key }) => touched.add(key));
    }
  }, { flush: 'sync' });

  function remember(): void {
    asked.value.forEach(({ key, recordName }, index) => {
      if (form.holdsInput(pathOf(index)) || (touched.has(key) && answerOf(index) === '')) {
        given.set(key, { answer: answerOf(index), subject: comparisonKey(recordName), source });
      } else {
        given.delete(key);
        touched.delete(key);
      }
    });
  }

  function show(questions: readonly ImportQuestionResponse[]): void {
    isShowing = true;
    asked.value = questions;
    form.load({ answers: questions.map(({ key, proposal }) => ({ key, answer: proposal ?? '' })) });
    questions.forEach((question, index) => {
      const earlier = given.get(question.key);
      if (earlier === undefined) {
        return;
      }
      const isSameQuestion = earlier.subject === comparisonKey(question.recordName) && earlier.source === source;
      if (isSameQuestion && (earlier.answer === '' || takes(question, earlier.answer))) {
        form.set(pathOf(index), earlier.answer);
      } else {
        given.delete(question.key);
        touched.delete(question.key);
        removed.value += earlier.answer === '' ? 0 : 1; // nothing the user entered is lost with an empty field
      }
    });
    isShowing = false;
  }

  const groups = computed<AskedEntity[]>(() => {
    const found = new Map<string, AskedEntity>();
    asked.value.forEach(({ entity, externalId, recordName }, index) => {
      const group = found.get(entity) ?? { entity, records: [] };
      found.set(entity, group);
      const record = group.records.find(({ key }) => key === externalId);
      if (record === undefined) {
        group.records.push({ key: externalId, name: recordName, indexes: [index] });
      } else {
        record.indexes.push(index);
      }
    });
    return [...found.values()];
  });

  /** The questions whose answer is missing or not usable, by their place. */
  const open = computed(() => asked.value.flatMap((question, index) =>
    (problemOf(question, answerOf(index)) === undefined ? [] : [index])));

  return {
    form, asked, groups, open, answerOf, removed,
    /** The questions of a new preview of the source at this address, with the answers given so far that still fit. */
    take(questions: readonly ImportQuestionResponse[], sourceAddress: string): void {
      remember();
      source = sourceAddress;
      removed.value = 0;
      show(questions.map(withUsableProposal));
    },
    /** What the fields hold now, by question; an empty one is left out. */
    shown: (): ReadonlyMap<string, string> => new Map(asked.value.map(({ key }, index): [string, string] =>
      [key, answerOf(index).trim()]).filter(([, answer]) => answer !== '')),
    /** The import sent with them saved nothing of them: they are unsaved input again. */
    restore: () => show(asked.value),
    /** They were imported, and the server remembers them. */
    clear(): void {
      given.clear();
      touched.clear();
      removed.value = 0;
      show([]);
    },
  };
}
export type Answers = ReturnType<typeof useAnswers>;
