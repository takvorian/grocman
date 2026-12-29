import { watch } from 'vue';
import { api, call, type StateActionResponse, type StockEntryResponse, type TransitionResponse } from '@/api';
import type { BookedEntry } from '@/shared/booking';
import { useReading, type Reading } from '@/shared/composables/useReading';
import { loadAllPages } from '@/shared/list';

/** An action that is maintained for a product in a state, and what comes out of it; that is unknown until it has been read. */
export interface StateAction extends StateActionResponse {
  readonly toState?: TransitionResponse['toState'];
  readonly dueMode?: TransitionResponse['dueMode'];
}

export interface StateActions {
  /** For `<ReferenceFailure>`. */
  readonly list: Reading<unknown>;
  /** FM-ST-3: those for the entry in its present state; `undefined`: not known. */
  of(entry: StockEntryResponse): readonly StateAction[] | undefined;
}

interface Maintained {
  readonly productId: number | undefined;
  readonly transitions: readonly TransitionResponse[];
}

/** Neither an action nor a state that is no longer used gets new stock (D61 k); a transition does not say whether they are. */
async function read(productId: number | undefined, signal: AbortSignal): Promise<Maintained> {
  if (productId === undefined) {
    return { productId, transitions: [] };
  }
  const active = { active: true };
  const [transitions, actions, states] = await Promise.all([
    loadAllPages((paging) => call(api.listProductTransitions({ query: { ...paging, productId, sort: ['action,asc'] }, signal }))),
    loadAllPages((paging) => call(api.listActions({ query: { ...paging, ...active }, signal }))),
    loadAllPages((paging) => call(api.listStates({ query: { ...paging, ...active }, signal }))),
  ]);
  const isIn = (records: readonly { id: number }[], { id }: { id: number }): boolean => records.some((record) => record.id === id);
  return { productId, transitions: transitions.filter(({ action, toState }) => isIn(actions, action) && isIn(states, toState)) };
}

/** W20.4, FM-ST-3: the state changes maintained for a product; until they are read, the actions the page has handed over with its entry. */
export function useStateActions(productId: () => number | undefined, handedOver: BookedEntry | undefined): StateActions {
  const list = useReading((signal) => read(productId(), signal));
  watch(productId, () => void list.load(), { immediate: true });
  return {
    list,
    of(entry) {
      const known = list.value.value;
      if (known?.productId === entry.product.id) {
        return known.transitions.filter(({ fromState }) => fromState?.id === entry.state?.id).map(({ action, toState, dueMode }) => ({ ...action, toState, dueMode }));
      }
      const isAsHandedOver = handedOver?.entry.id === entry.id && handedOver.entry.state?.id === entry.state?.id;
      return isAsHandedOver ? handedOver.stateActions : undefined;
    },
  };
}
