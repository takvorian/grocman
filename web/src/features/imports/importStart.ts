import { computed, nextTick, ref, shallowRef, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, requestTimeout, type ImportAnswerRequest, type ImportRunResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { confirm } from '@/shared/composables/confirmation';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isAnswerLost, isSessionAnswer, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { isNotBefore } from '@/shared/composables/recordedSince';
import { enumKey, textKey, type TextKey } from '@/shared/i18n';
import { useAnswers } from './answers';
import { latestRun, type FollowedRun } from './followedRun';
import type { ImportPreview, ShownPreview } from './importPreview';
import type { AnswersByQuestion } from './questionMessages';
import { mayHaveSaved, sumOf } from './runTexts';

/** Another run is going on: only one does at a time. */
const IMPORT_RUNNING = 'IMPORT_RUNNING';
/** The server answers as soon as the run is noted down. */
const START_TIMEOUT_MS = 60_000;
export const START_NOTE_ID = 'import-start-note';
export const LOST_START_ID = 'import-start-lost';

/** A start that was sent: which preview it was about, and what tells its run from others. */
interface SentStart {
  readonly preview: ShownPreview;
  /** Its answers; after several lost starts those of each, because nobody knows which of them has arrived. */
  readonly answers: readonly AnswersByQuestion[];
  /** By the clock of the browser. */
  readonly sentAt: number;
  readonly userId: number | undefined;
  /** The newest run known before; `undefined` when there was none, or nobody knows. */
  readonly knownRunId: number | undefined;
}

/** The run a start of this page has led to, or may have led to (its answer was lost). */
interface StartedRun {
  readonly id: number;
  readonly origin: 'own' | 'maybeOwn';
  readonly preview: ShownPreview;
  readonly answers: readonly AnswersByQuestion[];
}

export interface ImportStartOptions {
  preview: ImportPreview;
  followed: FollowedRun;
  /** The newest run the page knows; a look for a lost start updates it. */
  lastRun: ShallowRef<ImportRunResponse | undefined>;
  /** The connection is being saved. */
  isSaving: () => boolean;
  focusOnRun: () => Promise<void>;
}

/**
 * W26.4: starts the import, with the answers of the preview. What is started is what the page showed at the press: nothing is
 * sent while the connection is saved or a preview is read, nor when the preview is another one, or out of date, once the
 * user has answered the question. After a lost answer the page looks for the run and says only what it knows: a run may be
 * the user's when it is new, was started in their name and not before the press; what cannot be read is not known.
 */
export function useImportStart({ preview, followed, lastRun, isSaving, focusOnRun }: ImportStartOptions) {
  const session = useSessionStore();
  const note = shallowRef<{ key: TextKey; runId?: number }>();
  const started = shallowRef<StartedRun>();
  /** The earliest start whose answer was lost and whose run was not found, as the latest one was sent. */
  const lost = shallowRef<SentStart>();
  const isLooking = ref(false);
  /** What is known while the runs cannot be read. */
  const undecided = shallowRef<TextKey>();
  /** The runs were read after a start: what a reading before could not tell is known now. */
  const hasRead = ref(false);
  /** Why the last start was refused is not said any more: a preview has been asked for since, or an import is shown. */
  const isRefusalOver = ref(false);
  let latest: SentStart | undefined;
  let failure: unknown;

  const isBlocked = computed(() => preview.busy.value || isSaving() || isLooking.value);

  const answers = useAnswers<ImportRunResponse>({
    ready,
    start: send,
    failureText: (error) => // The page says itself what became of the start
      (isAnswerLost(error) || isApiError(error, IMPORT_RUNNING) ? null : undefined),
  });

  async function ready(): Promise<boolean> {
    const asked = preview.shown.value;
    if (asked === undefined) {
      return false;
    }
    const { created, updated } = sumOf(asked.answer.stages.flatMap(({ counts }) => counts));
    const isWanted = await confirm({
      title: textKey('web.import.start.title'), message: textKey('web.import.start.question'),
      args: [{ number: created }, { number: updated }, { key: enumKey('ImportBehaviour', asked.request.behaviour) }],
      confirm: textKey('web.import.start.button'), cancel: textKey('web.import.start.cancel'),
    });
    if (!isWanted) {
      return false;
    }
    if (preview.shown.value !== asked || !preview.isCurrent.value || isBlocked.value) {
      note.value = { key: textKey('web.import.start.changed') };
      return false;
    }
    latest = { preview: asked, answers: [], sentAt: Date.now(), userId: session.user?.id, knownRunId: lastRun.value?.id };
    return true;
  }

  async function send(given: ImportAnswerRequest[]): Promise<ImportRunResponse> {
    preview.forgetRefusal(); // what the page says from now on is about this attempt
    latest = { ...latest!, answers: [new Map(given.map(({ key, answer }) => [key, answer.trim()]))] };
    try {
      return await call(api.runGrocyImport({ body: { ...latest.preview.request, answers: given },
        headers: requestTimeout(START_TIMEOUT_MS) }));
    } catch (error) {
      failure = error;
      throw error;
    }
  }

  async function start(): Promise<void> {
    if (answers.form.busy.value || isBlocked.value || !preview.isCurrent.value || undecided.value !== undefined) {
      return;
    }
    note.value = undefined;
    isRefusalOver.value = false;
    failure = undefined;
    const run = await answers.form.submit();
    if (run !== undefined && latest !== undefined) {
      lost.value = undefined;
      await show(run, { id: run.id, origin: 'own', preview: latest.preview, answers: latest.answers });
    } else if (note.value !== undefined) {
      await nextTick();
      document.getElementById(START_NOTE_ID)?.focus();
    } else if (isApiError(failure, IMPORT_RUNNING)) {
      await look(true);
    } else if (isAnswerLost(failure) && latest !== undefined) {
      const { sentAt, knownRunId } = lost.value ?? latest;
      lost.value = { ...latest, sentAt, knownRunId, answers: [...lost.value?.answers ?? [], ...latest.answers] };
      readAgainAfterLostAnswer(failure, () => look(false));
    }
  }

  /** `noteKey` stands beside it; the run may have ended already. */
  async function show(run: ImportRunResponse, from: StartedRun | undefined, noteKey?: TextKey): Promise<void> {
    started.value = from ?? started.value;
    followed.show(run);
    note.value = noteKey === undefined ? undefined : { key: noteKey, runId: run.id };
    await focusOnRun();
  }

  const mayBeFrom = (run: ImportRunResponse, sent: SentStart): boolean => run.id !== sent.knownRunId
    && sent.userId !== undefined && run.startedBy?.id === sent.userId && isNotBefore(run.startedAt, sent.sentAt);

  /** Shows a run that may come from the lost start. */
  async function showLost(run: ImportRunResponse | undefined): Promise<boolean> {
    const sent = lost.value;
    if (run === undefined || sent === undefined || !mayBeFrom(run, sent)) {
      return false;
    }
    lost.value = undefined;
    await show(run, { id: run.id, origin: 'maybeOwn', preview: sent.preview, answers: sent.answers }, textKey('web.import.start.found'));
    return true;
  }

  /**
   * What became of the start that was refused (409: a run was under way, and after a lost start it may be the user's), or
   * whose answer was lost. A first reading of the runs that failed leaves no run to compare with: after a lost start the preview may
   * then be called out of date without cause, which is the safe side.
   */
  async function findRun(isRefused: boolean): Promise<void> {
    const known = lastRun.value?.id;
    const newest = await latestRun();
    const sent = lost.value;
    if (newest !== undefined && newest.id !== known && newest.status !== 'RUNNING' && mayHaveSaved(newest)) {
      preview.outdate(); // also where the page does not show it
    }
    lastRun.value = newest;
    hasRead.value = true;
    undecided.value = undefined;
    if (await showLost(newest)) {
      return;
    }
    if (newest !== undefined && (newest.status === 'RUNNING' || (sent === undefined && newest.id !== known))) {
      await show(newest, undefined, sent === undefined ? textKey('web.import.start.other')
        : textKey('web.import.start.underWay'));
    } else if (sent !== undefined) {
      note.value = { key: newest === undefined || newest.id === sent.knownRunId ? textKey('web.import.start.notFound')
        : textKey('web.import.start.unknown') };
    } else if (isRefused) {
      note.value = { key: textKey('web.import.start.otherGone') };
    }
  }

  let wasRefused = false;
  async function look(isRefused: boolean): Promise<void> {
    if (isLooking.value) {
      return;
    }
    wasRefused = isRefused;
    await keepingFocus(async () => {
      isLooking.value = true;
      note.value = undecided.value !== undefined || isRefused ? undefined : { key: textKey('web.import.start.looking') };
      try {
        await findRun(isRefused);
      } catch (error) {
        if (!isApiError(error) || isSessionAnswer(error) || isApiError(error, ErrorCode.ABORTED)) {
          throw error;
        }
        note.value = undefined;
        undecided.value = !isRefused ? textKey('web.import.start.unread')
          : lost.value === undefined ? textKey('web.import.start.otherUnread') : textKey('web.import.start.refusedUnread');
      } finally {
        isLooking.value = false;
      }
    }, () => (undecided.value !== undefined ? LOST_START_ID : note.value === undefined ? undefined : START_NOTE_ID));
  }

  return {
    answers, start, isBlocked, isLooking,
    /** What the page says while it could not read what became of the start; it then offers to look again. */
    undecided,
    /** The runs have been read since a start: nothing says any more that they could not be. */
    hasRead,
    lookAgain: () => look(wasRefused),
    note: computed(() => note.value?.key),
    /** The note is about the run that is shown: it stands beside it. */
    isAboutRun: computed(() => note.value?.runId !== undefined),
    forgetNote(): void {
      note.value = undefined;
    },
    isRefusalOver,
    forgetRefusal(): void {
      isRefusalOver.value = true;
    },
    originOf: (runId: number): StartedRun['origin'] | 'other' =>
      (started.value?.id === runId ? started.value.origin : 'other'),
    /** The answers the run was sent with, as far as the page knows them. */
    answersOf: (runId: number): readonly AnswersByQuestion[] => (started.value?.id === runId ? started.value.answers : []),
    /**
     * That another run was in the way is over with that run, but nobody knows then what became of a lost start; that a run
     * may be the user's stays true of its result.
     */
    runEnded({ id }: ImportRunResponse): void {
      isRefusalOver.value = true;
      if (started.value?.id === id) {
        return;
      }
      undecided.value = undefined; // the runs could be read since: the note below says what is known now
      if (lost.value !== undefined) {
        note.value = { key: textKey('web.import.start.stillUnknown') };
      } else if (note.value?.runId === id) {
        note.value = undefined;
      }
    },
    /** The run of this page has read another Grocy than its preview was about. */
    otherAddress: computed(() => {
      const [run, from] = [followed.run.value, started.value];
      const previewed = from?.preview.answer.sourceAddress;
      return run === undefined || run.id !== from?.id || run.sourceAddress === undefined || previewed === undefined
        || run.sourceAddress === previewed ? undefined : { read: run.sourceAddress, previewed };
    }),
  };
}
