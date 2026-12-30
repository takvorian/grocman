import {
  api, call, type KeyResponse, type LocationResponse, type ProductGroupResponse, type StateResponse,
  type StockedEntryResponse, type StockOverviewResponse, type StockOverviewRowResponse, type StoreResponse,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** The resources of W03 under the names the page uses. */
export type StockOverview = StockOverviewResponse;
export type StockRow = StockOverviewRowResponse;
export type StockedEntry = StockedEntryResponse;
export type StockAmount = StockRow['stockAmount'];
export type StockStatus = StockRow['statuses'][number];

/** What the filters choose from: every record, active or not, as stock may still have it. */
export function loadLocations(signal?: AbortSignal): Promise<LocationResponse[]> {
  return loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadProductGroups(signal?: AbortSignal): Promise<ProductGroupResponse[]> {
  return loadAllPages((paging) => call(api.listProductGroups({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadStores(signal?: AbortSignal): Promise<StoreResponse[]> {
  return loadAllPages((paging) => call(api.listStores({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadStates(signal?: AbortSignal): Promise<StateResponse[]> {
  return loadAllPages((paging) => call(api.listStates({ query: { ...paging, sort: ['name,asc'] }, signal })));
}

/** FM-K-4: the keys of every key type for products; the API lists the keys of one type. */
export async function loadTags(signal?: AbortSignal): Promise<KeyResponse[]> {
  const types = await loadAllPages((paging) => call(api.listKeyTypes({ query: { ...paging, usage: 'PRODUCT' }, signal })));
  const keys = await Promise.all(types.map(({ id }) =>
    loadAllPages((paging) => call(api.listKeys({ path: { keyTypeId: id }, query: paging, signal })))));
  return keys.flat();
}
