import {
  api, call, type ActionCreateRequest, type ActionResponse, type ActionUpdateRequest, type StateCreateRequest,
  type StateResponse, type StateUpdateRequest,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** The resources of W09 under the names the page uses. */
export type State = StateResponse;
export type Action = ActionResponse;
export type ActionIcon = ActionResponse['icon'];

export function loadState(id: number, signal?: AbortSignal): Promise<State> {
  return call(api.getState({ path: { id }, signal }));
}

/** Every state by name, active or not. */
export function loadAllStates(signal?: AbortSignal): Promise<State[]> {
  return loadAllPages((paging) => call(api.listStates({ query: { ...paging, sort: ['name,asc'] }, signal })));
}

export function createState(body: StateCreateRequest): Promise<State> {
  return call(api.createState({ body }));
}

export function updateState(id: number, body: StateUpdateRequest): Promise<State> {
  return call(api.updateState({ path: { id }, body }));
}

export function deleteState(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteState({ path: { id }, headers }));
}

export function loadAction(id: number, signal?: AbortSignal): Promise<Action> {
  return call(api.getAction({ path: { id }, signal }));
}

export function createAction(body: ActionCreateRequest): Promise<Action> {
  return call(api.createAction({ body }));
}

export function updateAction(id: number, body: ActionUpdateRequest): Promise<Action> {
  return call(api.updateAction({ path: { id }, body }));
}

export function deleteAction(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteAction({ path: { id }, headers }));
}
