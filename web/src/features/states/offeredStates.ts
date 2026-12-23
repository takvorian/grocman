import { computed, watch, type ComputedRef } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { useText } from '@/shared/i18n';
import type { ReferenceList } from '@/shared/record';
import type { State } from './statesApi';

/** What a proposed state is by now. */
export type StateStatus = 'active' | 'inactive' | 'deleted';

/** A state in the choice of the proposed state. */
export interface OfferedState {
  id: number;
  name: string;
  status: StateStatus;
  /** Whether the action may propose it; one that may not is named only while it is chosen. */
  choosable: boolean;
}

/** How a state is named: "x", "x (inactive)", "x (deleted)"; the same in the list, the panel and the choice. */
export function useStateLabel(): (name: string, status: StateStatus) => string {
  const { t } = useText();
  return (name, status) => {
    if (status === 'active') {
      return name;
    }
    return status === 'inactive' ? t('web.states.action.stateInactive', [name])
      : t('web.states.action.stateDeleted', [name]);
  };
}

/** The state an action names, as it is now. */
export interface ProposedStateNow {
  name: string;
  /** Empty until the states are loaded: the action names the state only. */
  color: string;
  status: StateStatus;
}

/**
 * The state an action names, as the page knows it now: name, colour and status all come from `states`, which may be
 * newer than the action. Until the states are loaded it counts as active under the name the action gives.
 */
export function proposedStateNow(states: readonly State[] | undefined, { id, name }: RecordRef): ProposedStateNow {
  const state = states?.find((entry) => entry.id === id);
  return state === undefined ? { name, color: '', status: 'active' }
    : { name: state.name, color: state.color, status: state.active ? 'active' : 'inactive' };
}

/**
 * The states an action can propose: the active ones, and the one it has now (`saved`) even if inactive, as the server
 * allows; until the states are loaded only that one can be named. A state chosen in the form (`chosen`, its id) and
 * then deactivated or deleted stays named, so that the message at the field has something to refer to, until another
 * one is chosen.
 */
export function useOfferedStates(states: ReferenceList<State>, saved: () => RecordRef | undefined, chosen: () => string):
  ComputedRef<OfferedState[]> {
  /** Every state read since the form is there: the last name of a deleted one. */
  const known = new Map<number, string>();
  watch(states.records, (records) => records?.forEach(({ id, name }) => known.set(id, name)),
    { immediate: true, flush: 'sync' });

  return computed(() => {
    const records = states.records.value;
    const current = saved();
    const offered = (records ?? [])
      .filter((state) => state.active || state.id === current?.id || String(state.id) === chosen())
      .map(({ id, name, active }): OfferedState => ({ id, name, status: active ? 'active' : 'inactive',
        choosable: active || id === current?.id }));
    if (current !== undefined && !offered.some(({ id }) => id === current.id)) {
      offered.push({ id: current.id, name: current.name, status: 'active', choosable: true });
    }
    const chosenId = Number(chosen());
    const name = known.get(chosenId);
    if (name !== undefined && !offered.some(({ id }) => id === chosenId)) {
      offered.push({ id: chosenId, name, status: 'deleted', choosable: false });
    }
    return offered;
  });
}
