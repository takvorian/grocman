import { api, call, type UnitResponse } from '@/api';
import { loadAllPages } from '@/shared/list';

/** FM-U: the units as other pages need them, for choices; the page of the units is `features/units`. */

/** All units by name, active or not. */
export function loadAllUnits(signal?: AbortSignal): Promise<UnitResponse[]> {
  return loadAllPages((paging) => call(api.listUnits({ query: { ...paging, sort: ['name,asc'] }, signal })));
}
