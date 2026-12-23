import {
  api, call, ifMatch, requestTimeout, type ProductGroupCreateRequest, type ProductGroupOrderResponse,
  type ProductGroupResponse, type ProductGroupUpdateRequest, type StoreCreateRequest, type StoreResponse,
  type StoreUpdateRequest,
} from '@/api';
import { loadAllPages } from '@/shared/list';
import { LOGO_TIMEOUT_MS } from './limits';

/** The resources of W10 under the names the page uses. */
export type Store = StoreResponse;
export type ProductGroup = ProductGroupResponse;

/** The place of a product group in the order shown (W10.3), under the id and the name of the group. */
export interface GroupPlace {
  id: number;
  name: string;
  /**
   * The version the order sends: that of the group itself in the default order, that of its place in the order of a
   * store. Absent for a group the store has not placed.
   */
  version?: number;
  group: ProductGroup;
}

/** An order of the product groups: the default one, or the one in force for a store. */
export interface GroupOrder {
  /** The store has an order of its own; `false` for the default order and for a store that follows it. */
  own: boolean;
  places: GroupPlace[];
}

export function loadStore(id: number, signal?: AbortSignal): Promise<Store> {
  return call(api.getStore({ path: { id }, signal }));
}

/** Every store in the user's order, active or not. */
export function loadAllStores(signal?: AbortSignal): Promise<Store[]> {
  return loadAllPages((paging) => call(api.listStores({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function createStore(body: StoreCreateRequest): Promise<Store> {
  return call(api.createStore({ body }));
}

export function updateStore(id: number, body: StoreUpdateRequest): Promise<Store> {
  return call(api.updateStore({ path: { id }, body }));
}

export function deleteStore(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteStore({ path: { id }, headers }));
}

/** W10.1: the complete new order of the stores. */
export async function reorderStores(reordered: readonly Store[]): Promise<Store[]> {
  const stores = reordered.map(({ id, version }) => ({ id, version }));
  return (await call(api.reorderStores({ body: { stores } }))).content;
}

/** FM-L-2: the file replaces the logo; the server scales it down. */
export function uploadLogo({ id, version }: Store, file: File): Promise<Store> {
  return call(api.replaceStoreLogo({ path: { id }, body: { file },
    headers: { ...ifMatch(version), ...requestTimeout(LOGO_TIMEOUT_MS) } }));
}

export function removeLogo({ id, version }: Store): Promise<Store> {
  return call(api.removeStoreLogo({ path: { id }, headers: ifMatch(version) }));
}

export function loadProductGroup(id: number, signal?: AbortSignal): Promise<ProductGroup> {
  return call(api.getProductGroup({ path: { id }, signal }));
}

export function createProductGroup(body: ProductGroupCreateRequest): Promise<ProductGroup> {
  return call(api.createProductGroup({ body }));
}

export function updateProductGroup(id: number, body: ProductGroupUpdateRequest): Promise<ProductGroup> {
  return call(api.updateProductGroup({ path: { id }, body }));
}

export function deleteProductGroup(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteProductGroup({ path: { id }, headers }));
}

function groupOrder({ own, productGroups }: ProductGroupOrderResponse): GroupOrder {
  return { own, places: productGroups.map(({ productGroup, version }) =>
    ({ id: productGroup.id, name: productGroup.name, version, group: productGroup })) };
}

/** W10.3: the order that applies to a store, or without `storeId` the default order; every product group. */
export async function loadGroupOrder(storeId?: number, signal?: AbortSignal): Promise<GroupOrder> {
  return groupOrder(await call(api.getProductGroupOrder({ query: { storeId }, signal })));
}

/** W10.3: the complete new order of a store, or the default one; a group not placed yet goes without version. */
export async function saveGroupOrder(storeId: number | undefined,
  reordered: readonly GroupPlace[]): Promise<GroupOrder> {
  const productGroups = reordered.map(({ id, version }) => ({ id, version }));
  return groupOrder(await call(api.saveProductGroupOrder({ query: { storeId }, body: { productGroups } })));
}

/** W10.3: the store follows the default order again. */
export function resetGroupOrder(storeId: number): Promise<unknown> {
  return call(api.resetProductGroupOrder({ query: { storeId } }));
}
