import { computed, ref, type ComputedRef } from 'vue';
import type { DeletionRequest } from '@/shared/composables/deletion';
import { useText } from '@/shared/i18n';
import type { MenuEntry } from '@/shared/ui';
import type { ChosenRecord } from './chosenRecord';
import { useRecordChanges, type RecordChanges } from './recordChanges';

export interface ActionableRecord {
  id: number;
  name: string;
  version: number;
  active: boolean;
}

export interface RecordActionsOptions<R extends ActionableRecord> {
  chosen: ChosenRecord<R>;
  /** Reads the lists of the page again. */
  refresh: () => Promise<void>;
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

export interface RecordActions<R> extends Pick<RecordChanges, 'busy' | 'message' | 'dismiss'> {
  /** The menu of a row (`rowActions`). */
  readonly entries: (record: R) => MenuEntry[];
  /** Deactivates the record whose deletion was just refused as "in use"; `undefined` when there is none. */
  readonly deactivateInstead: ComputedRef<(() => Promise<void>) | undefined>;
}

/** W07.4, W08.3: deleting, deactivating and activating the records of a list from their row menus. */
export function useRecordActions<R extends ActionableRecord>(options: RecordActionsOptions<R>): RecordActions<R> {
  const { t } = useText();
  const { chosen, activation } = options;
  const changes = useRecordChanges({ refresh: () => options.refresh() });
  /** The record whose deletion was refused because it is in use; its id, as its state may be outdated. */
  const refusedId = ref<number>();

  function setActive(read: () => R | Promise<R>, active: boolean): Promise<void> {
    return changes.run(async () => {
      refusedId.value = undefined;
      const before = await read();
      const saved = await activation?.save(before, active);
      if (saved !== undefined) {
        chosen.takeOwnChanges([before], [saved]);
      }
      await options.refresh();
    });
  }

  function deletionOf(record: R): DeletionRequest {
    return {
      name: record.name,
      version: record.version,
      send: (headers) => options.remove(record.id, headers),
      done: async () => {
        // the panel goes first: nothing asks about its input or reads the record again
        await chosen.dropDeleted(record.id);
        await options.refresh();
      },
      refused: (code) => {
        refusedId.value = code === activation?.inUseCode && record.active ? record.id : undefined;
      },
      refresh: () => options.refresh(),
    };
  }

  function remove(record: R): void {
    refusedId.value = undefined;
    void changes.remove(deletionOf(record));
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
    busy: changes.busy,
    message: changes.message,
    dismiss: () => changes.dismiss(),
    entries,
    deactivateInstead: computed(() => {
      const id = refusedId.value;
      return id === undefined || activation === undefined || changes.message.value === undefined ? undefined
        : () => setActive(() => activation.load(id), false);
    }),
  };
}
