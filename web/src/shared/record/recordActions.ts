import { computed, ref, watch, type ComputedRef, type Ref } from 'vue';
import type { DeletionRequest } from '@/shared/composables/deletion';
import { useText } from '@/shared/i18n';
import type { MenuEntry } from '@/shared/ui';
import type { ChosenRecord } from './chosenRecord';
import type { RecordSection } from './recordSection';

export interface ActionableRecord {
  id: number;
  name: string;
  version: number;
  active: boolean;
}

export interface RecordActionsOptions<R extends ActionableRecord> {
  /** What shows one record of the list: the panel beside it, or the page of the record itself. */
  chosen: Pick<ChosenRecord<R>, 'dropDeleted' | 'takeOwnChanges'>;
  /** The list the menus belong to: its `changes` run and block them, its `refresh` follows. */
  section: Pick<RecordSection<R>, 'changes' | 'refresh'>;
  /** A record in use cannot be deleted, so its menu does not offer it (W07.4, W08.3). */
  isUsed: (record: R) => boolean;
  remove: (id: number, headers: Record<string, string>) => Promise<unknown>;
  /** With it the menu also activates and deactivates, and a deletion refused as "in use" offers to deactivate. */
  activation?: {
    /** The code of that refusal: `LOCATION_IN_USE`. */
    inUseCode: string;
    load: (id: number) => Promise<R>;
    /** Sends the record as it is, with its version, only `active` changed. */
    save: (record: R, active: boolean) => Promise<R>;
  };
}

export interface RecordActions<R> {
  /** The menu of a row (`rowActions`). */
  readonly entries: (record: R) => MenuEntry[];
  /** Deactivates the record whose deletion was just refused as "in use"; `undefined` when there is none. */
  readonly deactivateInstead: ComputedRef<(() => Promise<void>) | undefined>;
  /** One of these actions runs (the question before a deletion included): the button that started it is busy. */
  readonly running: Readonly<Ref<boolean>>;
}

/** W07.4, W08.3: deleting, deactivating and activating the records of a list from their row menus. */
export function useRecordActions<R extends ActionableRecord>(options: RecordActionsOptions<R>): RecordActions<R> {
  const { t } = useText();
  const { chosen, activation } = options;
  const { changes, refresh } = options.section;
  /** The record whose deletion was refused because it is in use; its id, as its state may be outdated. */
  const refusedId = ref<number>();
  /** The offer belongs to the message of that refusal, not to the next one (of another change of the section). */
  watch(changes.message, (message) => {
    if (message === undefined) {
      refusedId.value = undefined;
    }
  }, { flush: 'sync' });

  const running = ref(false);
  async function run(action: () => Promise<unknown>): Promise<void> {
    if (changes.busy.value) {
      return; // dropped by `changes` anyway, and it must not end what runs
    }
    running.value = true;
    try {
      await action();
    } finally {
      running.value = false;
    }
  }

  function setActive(read: () => R | Promise<R>, active: boolean): Promise<void> {
    return run(() => changes.run(async () => {
      const before = await read();
      const saved = await activation?.save(before, active);
      if (saved !== undefined) {
        chosen.takeOwnChanges([before], [saved]);
      }
      await refresh();
    }));
  }

  function deletionOf(record: R): DeletionRequest {
    return {
      name: record.name,
      version: record.version,
      send: (headers) => options.remove(record.id, headers),
      done: async () => {
        // the panel goes first: nothing asks about its input or reads the record again
        await chosen.dropDeleted(record.id);
        await refresh();
      },
      refused: (code) => {
        refusedId.value = code === activation?.inUseCode && record.active ? record.id : undefined;
      },
      refresh,
    };
  }

  function remove(record: R): void {
    void run(() => changes.remove(deletionOf(record)));
  }

  function entries(record: R): MenuEntry[] {
    const toggle: MenuEntry[] = activation === undefined ? [] : [record.active
      ? { kind: 'action', id: 'deactivate', label: t('web.record.deactivate'),
        select: () => void setActive(() => record, false) }
      : { kind: 'action', id: 'activate', label: t('web.record.activate'),
        select: () => void setActive(() => record, true) }];
    const deletion: MenuEntry[] = options.isUsed(record) ? [] : [{ kind: 'action', id: 'delete',
      label: t('web.record.delete'), icon: 'delete', select: () => remove(record) }];
    return toggle.length > 0 && deletion.length > 0 ? [...toggle, { kind: 'separator', id: 'separator' }, ...deletion]
      : [...toggle, ...deletion];
  }

  return {
    entries,
    running,
    deactivateInstead: computed(() => {
      const id = refusedId.value;
      return id === undefined || activation === undefined ? undefined
        : () => setActive(() => activation.load(id), false);
    }),
  };
}
