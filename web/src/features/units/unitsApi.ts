import { api, call, type UnitCreateRequest, type UnitResponse, type UnitUpdateRequest } from '@/api';

/** The resources of W07 under the names the page uses. */
export type Unit = UnitResponse;
export type UnitKind = UnitResponse['kind'];

export function loadUnit(id: number, signal?: AbortSignal): Promise<Unit> {
  return call(api.getUnit({ path: { id }, signal }));
}

export function createUnit(body: UnitCreateRequest): Promise<Unit> {
  return call(api.createUnit({ body }));
}

export function updateUnit(id: number, body: UnitUpdateRequest): Promise<Unit> {
  return call(api.updateUnit({ path: { id }, body }));
}

export function deleteUnit(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteUnit({ path: { id }, headers }));
}
