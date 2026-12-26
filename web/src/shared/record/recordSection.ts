import {
  getCurrentInstance, inject, provide, readonly, ref, type ComponentInternalInstance, type InjectionKey, type Ref,
} from 'vue';
import type { LeaveRequests } from '@/shared/form';
import type { ChosenRecord } from './chosenRecord';
import { useRecordChanges, type RecordChanges } from './recordChanges';

const REFRESH: InjectionKey<() => Promise<void>> = Symbol('refresh of the record section');

/** The components that have their section. */
const owners = new WeakSet<ComponentInternalInstance>();

/** A second section would take over the create dialog of the first, which would then read the wrong list again. */
function requireOnlySection(): void {
  const owner = getCurrentInstance();
  if (owner === null || owners.has(owner)) {
    throw new Error('useRecordSection: one per component; a page with two lists has a component for each');
  }
  owners.add(owner);
}

/** For the create dialog in the component of a section: reads its records again. */
export function useSectionRefresh(): (() => Promise<void>) | undefined {
  return inject(REFRESH, undefined);
}

export interface RecordSectionOptions<R> {
  chosen: ChosenRecord<R>;
  /**
   * Reads the table again: `(options) => list.reload(options)`. After creating, `toFirstPage` is set. A list shown in
   * its own order (locations) ignores it, `() => list.reload()`: the new record is the last one, so the first page
   * would show it no sooner, and the panel shows it in any case.
   */
  reload: (options?: { toFirstPage?: boolean }) => Promise<void>;
}

/** What changes the records of one list on the page, and what follows from it. */
export interface RecordSection<R> {
  /** Counts the changes: `:revision` of the panel, the order list and the lists that depend on the records. */
  readonly revision: Readonly<Ref<number>>;
  /**
   * The changes outside a form: for `RecordOrderList`, `useRecordActions` and changes of the page's own, with one
   * `RecordMessage`. A refusal runs `refresh`. The panel takes them too (`:changes`): while it saves they are blocked,
   * and its save waits for the one that runs.
   */
  readonly changes: RecordChanges;
  /** The dialog of a new record is open. */
  readonly creating: Ref<boolean>;
  /** The order is shown in place of the table (`OrderToggle`). */
  readonly ordering: Ref<boolean>;
  /** Everything that shows the records reads them again; done when the table is up to date. */
  readonly refresh: () => Promise<void>;
  /** `@created` of the dialog: closes it and chooses the record, unless the user went elsewhere meanwhile. */
  created(record: R, save: LeaveRequests): Promise<void>;
  /**
   * `:saved` of a `RecordOrderList` whose order is that of the records themselves (their versions are sent and raised):
   * the panel goes on with the new version, the table shows the new order. Never for an order with versions of its own
   * (a store's order of the product groups): its numbers say nothing about the records.
   */
  orderSaved(before: readonly R[], saved: readonly R[]): void;
}

/**
 * W07.1, W08.1: the state a list, its panel, its order and its create dialog share. The page keeps its columns, its
 * template and its actions; a page with two lists has a component with its own section for each.
 */
export function useRecordSection<R extends { id: number }>({ chosen, reload }: RecordSectionOptions<R>):
  RecordSection<R> {
  requireOnlySection();
  const revision = ref(0);
  const creating = ref(false);
  const changes = useRecordChanges({ refresh });
  const reading = ref(0);
  changes.blockedBy(() => reading.value > 0);

  /** Until the table is up to date its rows have outdated versions, so their menus and the order are blocked. */
  async function readTable(options?: { toFirstPage?: boolean }): Promise<void> {
    reading.value += 1;
    try {
      await reload(options);
    } finally {
      reading.value -= 1;
    }
  }

  function refresh(): Promise<void> {
    revision.value += 1;
    return readTable();
  }
  provide(REFRESH, refresh);

  return {
    revision: readonly(revision),
    changes,
    creating,
    ordering: ref(false),
    refresh,
    async created(record, save) {
      creating.value = false;
      await chosen.showCreated(record.id, save);
      revision.value += 1;
      await readTable({ toFirstPage: true });
    },
    orderSaved(before, saved) {
      chosen.takeOwnChanges(before, saved);
      void readTable();
    },
  };
}
