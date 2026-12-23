import { computed, watch, type ComputedRef } from 'vue';
import type { Ref as RecordRef } from '@/api';
import type { ReferenceList } from './referenceList';

/** What a record a form names is by now. */
export type RecordStatus = 'active' | 'inactive' | 'deleted';

/** A record in a choice of a form. */
export interface OfferedRecord {
  id: number;
  name: string;
  status: RecordStatus;
  /** Whether it may be saved; one that may not is named only while it is chosen. */
  choosable: boolean;
}

/**
 * The records a form offers: the active ones, and those the edited record has now (`saved`) even if inactive, as the
 * server allows; until the list is loaded only those can be named. A record chosen in the form (`chosen`, its id) and
 * then deactivated or deleted stays named, so that the message at the field has something to refer to, until another
 * one is chosen.
 */
export function useOfferedRecords(list: Pick<ReferenceList<RecordRef & { active: boolean }>, 'records'>,
  saved: () => readonly RecordRef[], chosen: () => readonly string[]): ComputedRef<OfferedRecord[]> {
  /** Every record read since the form is there: the last name of a deleted one. */
  const known = new Map<number, string>();
  watch(list.records, (records) => records?.forEach(({ id, name }) => known.set(id, name)),
    { immediate: true, flush: 'sync' });

  return computed(() => {
    const current = saved();
    const isSaved = (id: number): boolean => current.some((entry) => entry.id === id);
    const offered = (list.records.value ?? [])
      .filter(({ id, active }) => active || isSaved(id) || chosen().includes(String(id)))
      .map(({ id, name, active }): OfferedRecord => ({ id, name, status: active ? 'active' : 'inactive',
        choosable: active || isSaved(id) }));
    const isOffered = (id: number): boolean => offered.some((entry) => entry.id === id);
    for (const { id, name } of current.filter((entry) => !isOffered(entry.id))) {
      offered.push({ id, name, status: 'active', choosable: true });
    }
    for (const id of chosen().map(Number).filter((entry) => !isOffered(entry))) {
      const name = known.get(id);
      if (name !== undefined) {
        offered.push({ id, name, status: 'deleted', choosable: false });
      }
    }
    return offered;
  });
}
