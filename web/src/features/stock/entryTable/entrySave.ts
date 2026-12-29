import { computed, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { isApiError, type ApiError } from '@/api';
import { bookingDone, stockChanged } from '@/shared/booking';
import { confirm, type ConfirmationRequest } from '@/shared/composables/confirmation';
import { isAnswerLost, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import type { GridEdits, RowState } from '@/shared/list/grid';
import { MAX_ENTRIES, readCurrent, type EntriesPreview, type Entry, type SavedEntries } from './entryApi';
import type { EntryChoices } from './entryChoices';
import { holdsSent, refusalOf, savedValues } from './entryRequest';
import { useOwnReversals } from './ownReversal';

export type SaveOutcome =
  | { kind: 'saved'; entries: number; left: number }
  /**
   * The answer to a save was lost, and the entries hold everything that was sent, whoever did it. `isBooked`: such a save is in the journal.
   * `isRefused`: sending it again was refused, since the entries had already changed.
   */
  | { kind: 'arrived'; isBooked: boolean; isRefused: boolean; left: number }
  /** Nothing was saved. `stepwise`: the server found it, and may find more once this is corrected. */
  | { kind: 'refused'; reasons: readonly StoredText[]; stepwise: boolean;
    /** The table shows the present state of entries that were changed: by `others`, or, since a save got no answer, nobody knows by whom. */
    outdated?: 'others' | 'unknown';
    /** Entries that were changed and whose present state could not be read; what else was refused. */
    unread?: { ids: readonly number[]; others: readonly StoredText[] } };

/** What the view before saving is about: the changes as they were when "Save" was pressed. */
export interface EntryReview {
  readonly states: readonly RowState<Entry>[];
  /** All changed entries; more than `states` when one save cannot take them all. */
  readonly changed: number;
}

export interface EntrySave {
  /** The view is open, or what came of it is being read. */
  readonly busy: Readonly<Ref<boolean>>;
  readonly outcome: ShallowRef<SaveOutcome | undefined>;
  readonly unsavable: ComputedRef<boolean>;
  readonly review: Readonly<ShallowRef<EntryReview | undefined>>;
  /** The save of the view got no answer, and its entries were found to hold everything that was sent. */
  readonly arrived: Readonly<Ref<boolean>>;
  /** The reading after a refusal, for `trackUnsavedChanges`; the save itself is that of the form in the view. */
  running: () => Promise<unknown> | undefined;
  /** Opens the view and answers once it is closed and the table shows what came of it. */
  save(): Promise<void>;
  /** Reads the entries again that could not be read after a conflict. */
  readUnread(): Promise<void>;
  /** Of the view: sends the save, and tells the table what became of it before anybody hears the answer. */
  sent(review: EntryReview, shown: EntriesPreview | undefined, send: () => Promise<SavedEntries>): Promise<SavedEntries>;
  /** Of the view: it was booked. */
  booked(review: EntryReview, answer: SavedEntries): void;
  /** Of the view: the server refuses what stands in the table, which is corrected there. */
  refused(review: EntryReview, error: ApiError, language: string): void;
  /** Of the view: given up. */
  close(): void;
}

const DETAILS = ['containerTypeId', 'tareWeight', 'note'];

/**
 * W06.4, W06.6: what the table does before and after a save. Nothing is sent without the view that shows what would be booked
 * (`SaveEntriesDialog.vue`). A refusal changes nothing: its messages go to their cells, entries someone else has changed are read again
 * and keep the input on top of their newest state (D51).
 */
export function useEntrySave(edits: GridEdits<Entry>, choices: EntryChoices, shownRows: () => readonly Entry[]): EntrySave {
  const busy = ref(false);
  const outcome = shallowRef<SaveOutcome>();
  const review = shallowRef<EntryReview>();
  const unsavable = computed(() => edits.changed.value.some(({ invalid, gone }) => invalid || gone));
  let finish: () => void = () => undefined;
  let running: Promise<unknown> | undefined;
  /** The last save whose answer was lost, until it is known what became of it. */
  let lost: { about: EntryReview; isBooked: boolean } | undefined;
  const arrived = ref(false);

  /** The state the input of an entry is based on, else the newest the page has. */
  function known(id: number): Entry | undefined {
    const [based, listed] = [edits.rowOf(id), shownRows().find((entry) => entry.id === id)];
    const hasInput = edits.withInput.value.some(({ row }) => row.id === id);
    return hasInput || (based?.version ?? -1) >= (listed?.version ?? -1) ? based : listed;
  }
  const { mayBeUndone, isUndone } = useOwnReversals(edits, known);

  /** Answers how many of them nobody else need have changed: a save or an undo of the user that got no answer may have. */
  async function readAgain(ids: readonly number[]): Promise<number> {
    const { entries, gone } = await readCurrent(ids);
    const perhapsOwn = entries.filter((entry) => edits.mayBeOwnSave(entry) || mayBeUndone(entry)).length;
    edits.rebase(entries);
    edits.markGone(gone);
    return perhapsOwn;
  }

  /** Whether every entry of the lost save holds what was sent: a save is carried out as a whole. Somebody else may have made the same change. */
  function hasArrived({ about }: { about: EntryReview }): boolean {
    if (!about.states.every((state) => holdsSent(state, edits.rowOf(state.row.id)))) {
      return false;
    }
    const open = new Set(edits.changed.value.map(({ row }) => row.id));
    edits.accept(about.states.map(({ row }) => edits.rowOf(row.id)).filter((row) => row !== undefined && !open.has(row.id)) as Entry[]);
    return true;
  }

  function settled(): void {
    lost = undefined;
    arrived.value = false;
  }

  function arrival({ isBooked }: { isBooked: boolean }): SaveOutcome {
    settled();
    return { kind: 'arrived', isBooked, isRefused: false, left: edits.changed.value.length };
  }

  /** Nobody knows whether the save went through: the entries say it, in the view as long as it is open, else on the page. */
  async function readAfterLostAnswer(about: EntryReview): Promise<void> {
    await readAgain(about.states.map(({ row }) => row.id));
    if (lost?.about !== about || !hasArrived(lost)) {
      return;
    }
    if (review.value === about) {
      arrived.value = true;
    } else {
      outcome.value = arrival(lost);
    }
  }

  /** Says what a conflict means now; the failure to read belongs to it, or nothing would say that nothing was saved. */
  async function conflictWith(ids: readonly number[], others: readonly StoredText[]): Promise<SaveOutcome> {
    const reasons = (perhapsOwn: number, theirs: TextKey, unknown: TextKey): StoredText[] => [
      ...perhapsOwn === ids.length ? [] : [{ key: theirs, args: [{ number: ids.length - perhapsOwn }] }],
      ...perhapsOwn === 0 ? [] : [{ key: unknown, args: [{ number: perhapsOwn }] }], ...others];
    try {
      const perhapsOwn = await readAgain(ids);
      const sentBefore = new Set(lost?.about.states.map(({ row }) => row.id));
      if (lost !== undefined && others.length === 0 && ids.every((id) => sentBefore.has(id)) && hasArrived(lost)) {
        return arrival(lost); // the reading right after the lost answer had failed, or came too early
      }
      return { kind: 'refused', stepwise: true, outdated: perhapsOwn === ids.length ? 'unknown' : 'others',
        reasons: reasons(perhapsOwn, textKey('web.stockEntries.conflict'), textKey('web.stockEntries.conflictUnsure')) };
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return { kind: 'refused', stepwise: false, unread: { ids, others },
        reasons: reasons(ids.filter((id) => edits.isUnanswered(id)).length, textKey('web.stockEntries.conflictUnread'),
          textKey('web.stockEntries.conflictUnreadUnsure')) };
    }
  }

  async function handleRefusal(sent: readonly Entry[], error: ApiError, language: string): Promise<void> {
    const { cells, stale, others } = refusalOf(error, sent, language);
    edits.answered(cells);
    for (const [column, { list }] of [['locationId', choices.locations], ['containerTypeId', choices.containerTypes]] as const) {
      if (cells.some((cell) => cell.column === column)) {
        void list.refresh();
      }
    }
    // the user has undone a booking since the view opened
    const followed = new Set(sent.filter(isUndone).map(({ id }) => id));
    const [own, unknown] = [stale.filter((id) => followed.has(id)), stale.filter((id) => !followed.has(id))];
    const reasons = own.length === 0 ? others : [{ key: textKey('web.stockEntries.undone'), args: [{ number: own.length }] }, ...others];
    outcome.value = unknown.length > 0 ? await conflictWith(unknown, reasons)
      : { kind: 'refused', stepwise: true, reasons, ...(own.length === 0 ? {} : { outdated: 'unknown' }) };
  }

  /** Whose values are at stake: those of others, and those of which nobody knows since a save got no answer. */
  function overwriteQuestion(overwritten: number, unsure: number): Pick<ConfirmationRequest, 'title' | 'message' | 'args'> {
    const theirs = { number: overwritten - unsure };
    const title = theirs.number === 0 ? textKey('web.products.bulk.overwrite.unsureTitle') : textKey('web.products.bulk.overwrite.title');
    return unsure === 0 ? { title, message: textKey('web.stockEntries.overwrite.message'), args: [theirs] }
      : theirs.number === 0 ? { title, message: textKey('web.stockEntries.overwrite.unsure'), args: [{ number: unsure }] }
        : { title, message: textKey('web.stockEntries.overwrite.both'), args: [theirs, { number: unsure }] };
  }

  async function mayOverwrite(states: readonly RowState<Entry>[]): Promise<boolean> {
    const overwritten = states.reduce((sum, { conflicts }) => sum + conflicts.size, 0);
    const unsure = states.reduce((sum, { doubts }) => sum + doubts.size, 0);
    return overwritten === 0 || confirm({ ...overwriteQuestion(overwritten, unsure),
      confirm: textKey('web.stockEntries.overwrite.confirm'), cancel: textKey('web.form.keepEditing'), destructive: true });
  }

  function close(): void {
    review.value = undefined;
    if (arrived.value && lost !== undefined) {
      outcome.value = arrival(lost);
    }
    finish();
  }

  /** Keeps the table locked until `work` is done; leaving waits for it. */
  async function whileBusy(work: () => Promise<void>): Promise<void> {
    busy.value = true;
    try {
      await work();
    } finally {
      busy.value = false;
      running = undefined;
    }
  }

  return {
    busy, outcome, unsavable, review, close, arrived: readonly(arrived),
    running: () => running,
    async save() {
      if (busy.value) {
        return;
      }
      const states = edits.changed.value;
      if (unsavable.value) {
        outcome.value = { kind: 'refused', stepwise: false, reasons: [{ key: textKey('web.products.bulk.invalid') }] };
        return;
      }
      const first = states.slice(0, MAX_ENTRIES);
      if (first.length === 0 || !await mayOverwrite(first)) {
        return; // what the last save said still holds
      }
      outcome.value = undefined;
      await whileBusy(async () => {
        await new Promise<void>((resolve) => {
          finish = resolve;
          review.value = { states: first, changed: states.length };
        });
        await running;
      });
    },
    async readUnread() {
      const now = outcome.value;
      if (busy.value || now?.kind !== 'refused' || now.unread === undefined) {
        return;
      }
      const { ids, others } = now.unread;
      await whileBusy(async () => {
        const reading = conflictWith(ids, others);
        running = reading;
        outcome.value = await reading;
      });
    },
    async sent(about, shown, send) {
      const { states } = about;
      try {
        const answer = await send();
        settled();
        edits.accept(answer.entries);
        outcome.value = { kind: 'saved', entries: answer.entries.length, left: edits.changed.value.length };
        return answer;
      } catch (error) {
        if (isAnswerLost(error)) {
          // the save changes more than the cells entered (a freezer, a container): that would be the user's own as well
          const planned = new Map(shown?.entries.map((entry) => [entry.stockEntryId, savedValues(entry)]));
          edits.unanswered(states.map((state) => ({ ...state, changes: new Map([...planned.get(state.row.id) ?? [], ...state.changes]) })));
          lost = { about, isBooked: shown?.transfer !== undefined || shown?.correction !== undefined };
        }
        readAgainAfterLostAnswer(error, () => {
          const reading = readAfterLostAnswer(about);
          running = reading.catch(() => undefined); // the table stays locked until then; who asked for the reading reports its failure
          return reading;
        });
        throw error;
      }
    },
    booked({ states }, { transactions: [transaction, ...later] }) {
      if (transaction === undefined) {
        stockChanged();
      } else {
        bookingDone('entries', { transaction, later, detailsChanged: states.some(({ changes }) => DETAILS.some((field) => changes.has(field))) });
      }
      close();
    },
    refused(about, error, language) {
      if (review.value === about) { // the preview and the save can be refused for the same reason
        const wasThere = arrived.value;
        if (lost?.about === about) {
          settled(); // the repetition was refused, so the first was not carried out
        }
        if (wasThere) { // somebody else has made the same change: nothing is left to save, and nothing is missing
          outcome.value = { kind: 'arrived', isBooked: false, isRefused: true, left: edits.changed.value.length };
        } else {
          running = handleRefusal(about.states.map(({ row }) => row), error, language);
        }
        close();
      }
    },
  };
}
