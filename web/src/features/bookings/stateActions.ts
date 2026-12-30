import { watch } from 'vue';
import { api, call, type StateActionResponse, type StockEntryResponse, type TransitionResponse } from '@/api';
import type { BookedEntry } from '@/shared/booking';
import { useReading, type Reading } from '@/shared/composables/useReading';
import { loadAllPages } from '@/shared/list';

/** An action that is maintained for a product in a state, and what comes out of it; that is unknown until it has been read. */
export interface StateAction extends StateActionResponse {
  readonly toState?: TransitionResponse['toState'];
  readonly dueMode?: TransitionResponse['dueMode'];
  /** D61 (k): what is no longer used and gets no new stock, so the action cannot be booked. */
  readonly inactive?: 'action' | 'toState';
  /** The place the transition leads to, no longer in use: it is not proposed, the stock stays where it is. */
  readonly withoutTarget?: string;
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

async function read(productId: number | undefined, signal: AbortSignal): Promise<Maintained> {
  if (productId === undefined) {
    return { productId, transitions: [] };
  }
  return { productId, transitions: await loadAllPages((paging) =>
    call(api.listProductTransitions({ query: { ...paging, productId, sort: ['action,asc'] }, signal }))) };
}

function actionOf({ action, toState, dueMode, targetLocation }: TransitionResponse): StateAction {
  const inactive = action.active ? toState.active ? undefined : 'toState' : 'action';
  return { ...action, toState, dueMode, ...(inactive === undefined ? {} : { inactive }),
    ...(targetLocation?.active === false ? { withoutTarget: targetLocation.name } : {}) };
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
        return known.transitions.filter(({ fromState }) => fromState?.id === entry.state?.id).map(actionOf);
      }
      const isAsHandedOver = handedOver?.entry.id === entry.id && handedOver.entry.state?.id === entry.state?.id;
      return isAsHandedOver ? handedOver.stateActions : undefined;
    },
  };
}
