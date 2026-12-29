import { onScopeDispose, shallowRef, type ShallowRef } from 'vue';
import { ErrorCode, isApiError, type ContainerTareUseResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { toApiNumber } from '@/shared/format';
import { containerTypeBody, type ContainerTypeForm } from './containerTypeForm';
import { loadContainerType, loadTareUse, updateContainerType, type ContainerType } from './locationsApi';

/** What becomes of the stock entries with the present tare: they follow, they keep it, or nothing is saved at all. */
export type TareAnswer = 'follow' | 'keep' | 'cancel';

export interface OpenTareQuestion {
  /** How many entries have the present tare, and how many have one of their own. */
  use: ContainerTareUseResponse;
  before: number;
  after: number;
  answer: (answer: TareAnswer) => void;
}

export interface TareQuestion {
  readonly open: Readonly<ShallowRef<OpenTareQuestion | undefined>>;
  /** Asks when the save changes a tare that stock entries have; `false`: nothing is saved. */
  ready: (saved: ContainerType | undefined, values: ContainerTypeForm) => Promise<boolean>;
  /** Saves the type as answered. */
  save: (id: number, values: ContainerTypeForm, version: number | undefined) => Promise<ContainerType>;
  /** The last save was refused because of the stock entries, not because somebody changed the type. */
  hasMoreEntries: () => boolean;
}

/**
 * W08.4, FM-CT-2: a changed tare counts for new assignments; whether the stock entries with the old one follow is the user's to say. The
 * numbers are read at every save that changes the tare, so a repeated save asks with the present ones. Whoever may not book is not asked: the
 * entries keep their tare, which the field says.
 */
export function useTareQuestion(mayBook: () => boolean): TareQuestion {
  const open = shallowRef<OpenTareQuestion>();
  let follows = false;
  let moreEntries = false;
  onScopeDispose(() => open.value?.answer('cancel'));

  function ask(use: ContainerTareUseResponse, before: number, after: number): Promise<TareAnswer> {
    return new Promise((resolve) => {
      open.value = { use, before, after, answer: (answer) => {
        open.value = undefined;
        resolve(answer);
      } };
    });
  }

  async function ready(saved: ContainerType | undefined, values: ContainerTypeForm): Promise<boolean> {
    follows = moreEntries = false;
    const after = toApiNumber(values.tareWeight);
    if (saved === undefined || typeof after !== 'number' || after === saved.tareWeight || !mayBook()) {
      return true;
    }
    const use = await loadTareUse(saved.id);
    const answer = use.following === 0 ? 'keep' : await ask(use, saved.tareWeight, after);
    follows = answer === 'follow';
    return answer !== 'cancel';
  }

  async function save(id: number, values: ContainerTypeForm, version: number | undefined): Promise<ContainerType> {
    const isFollowed = follows;
    try {
      const saved = await updateContainerType(id, { ...containerTypeBody(values), version, ...(isFollowed ? { stockEntriesFollow: true } : {}) });
      if (isFollowed) {
        stockChanged();
      }
      return saved;
    } catch (error) {
      if (isFollowed && isAnswerLost(error)) {
        stockChanged(); // they may have followed
      } else if (isFollowed && isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        // the type is as it was: an entry with its tare turned up, or a lock on one was waited for in vain; the next press asks again
        moreEntries = await loadContainerType(id).then((type) => type.version === version, () => false);
      }
      throw error;
    }
  }

  return { open, ready, save, hasMoreEntries: () => moreEntries };
}
