import {
  api, call, type ActionResponse, type LocationResponse, type ProductResponse, type StateResponse,
  type TransitionCreateRequest, type TransitionResponse, type TransitionUpdateRequest,
} from '@/api';
import { loadAllPages } from '@/shared/list';
import { useReferenceList, type ReferenceList } from '@/shared/record';

/** W09.2, FM-ST-1: what an action makes of one product in one state. */
export type Transition = TransitionResponse;

export function loadTransition(id: number, signal?: AbortSignal): Promise<Transition> {
  return call(api.getProductTransition({ path: { id }, signal }));
}

export function createTransition(body: TransitionCreateRequest): Promise<Transition> {
  return call(api.createProductTransition({ body }));
}

export function updateTransition(id: number, body: TransitionUpdateRequest): Promise<Transition> {
  return call(api.updateProductTransition({ path: { id }, body }));
}

export function deleteTransition(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteProductTransition({ path: { id }, headers }));
}

/** W09.3: the same state change for further products, all of them or none. */
export async function copyTransition(id: number, productIds: number[]): Promise<Transition[]> {
  return (await call(api.copyProductTransition({ path: { id }, body: { productIds } }))).transitions;
}

/** Every state change with an action, of whatever product. */
export function loadTransitionsOf(actionId: number, signal?: AbortSignal): Promise<Transition[]> {
  return loadAllPages((paging) => call(api.listProductTransitions({ query: { ...paging, actionId, sort: ['product,asc'] },
    signal })));
}

export async function countTransitions(productId: number, signal?: AbortSignal): Promise<number> {
  return (await call(api.listProductTransitions({ query: { productId, size: 1 }, signal }))).totalElements;
}

/** The records a state change names, active or not: the choices of its form and the filters of its list. */
export interface TransitionLists {
  readonly products: ReferenceList<ProductResponse>;
  readonly actions: ReferenceList<ActionResponse>;
  readonly states: ReferenceList<StateResponse>;
  readonly locations: ReferenceList<LocationResponse>;
}

/** Reads them all at once; `states`: those the page has already. */
export function useTransitionLists(states?: ReferenceList<StateResponse>): TransitionLists {
  return {
    products: useReferenceList((signal) => loadAllPages((paging) => call(api.listProducts({
      query: { ...paging, sort: ['name,asc'] }, signal })))),
    actions: useReferenceList((signal) => loadAllPages((paging) => call(api.listActions({
      query: { ...paging, sort: ['name,asc'] }, signal })))),
    states: states ?? useReferenceList((signal) => loadAllPages((paging) => call(api.listStates({
      query: { ...paging, sort: ['name,asc'] }, signal })))),
    locations: useReferenceList((signal) => loadAllPages((paging) => call(api.listLocations({
      query: { ...paging, sort: ['sortOrder,asc'] }, signal })))),
  };
}
