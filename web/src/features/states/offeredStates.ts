import type { ComputedRef } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { useText } from '@/shared/i18n';
import { useOfferedRecords, type OfferedRecord, type RecordStatus, type ReferenceList } from '@/shared/record';
import type { State } from './statesApi';

/** What a proposed state is by now. */
export type StateStatus = RecordStatus;
/** A state in the choice of the proposed state. */
export type OfferedState = OfferedRecord;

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

/** The states an action can propose (`useOfferedRecords`): the active ones, and the one it has now even if inactive. */
export function useOfferedStates(states: ReferenceList<State>, saved: () => RecordRef | undefined, chosen: () => string):
  ComputedRef<OfferedState[]> {
  return useOfferedRecords(states, () => {
    const current = saved();
    return current === undefined ? [] : [current];
  }, () => (chosen() === '' ? [] : [chosen()]));
}
