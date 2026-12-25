import { api, call, type UnitResponse } from '@/api';
import { loadAllPages } from '@/shared/list';

/** All units by name, active or not. */
export function loadAllUnits(signal?: AbortSignal): Promise<UnitResponse[]> {
  return loadAllPages((paging) => call(api.listUnits({ query: { ...paging, sort: ['name,asc'] }, signal })));
}
