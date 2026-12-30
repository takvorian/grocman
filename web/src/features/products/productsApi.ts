import {
  api, call, ifMatch, requestTimeout, type ContainerTypeResponse, type KeyResponse, type LocationResponse,
  type ProductCreateRequest, type ProductGroupResponse, type ProductResponse, type ProductUpdateRequest,
  type SettingResponse, type StoreResponse,
} from '@/api';
import { loadAllPages } from '@/shared/list';
import { PICTURE_TIMEOUT_MS } from './limits';

/** The resource of W04 under the name the pages use. */
export type Product = ProductResponse;
export type ProductTag = Product['keys'][number];

export function loadProduct(id: number, signal?: AbortSignal): Promise<Product> {
  return call(api.getProduct({ path: { id }, signal }));
}

export function createProduct(body: ProductCreateRequest): Promise<Product> {
  return call(api.createProduct({ body }));
}

export function updateProduct(id: number, body: ProductUpdateRequest): Promise<Product> {
  return call(api.updateProduct({ path: { id }, body }));
}

export function deleteProduct(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteProduct({ path: { id }, headers }));
}

/** FM-P-9: the file replaces the picture; the server scales it down. */
export function uploadPicture({ id, version }: Product, file: File): Promise<Product> {
  return call(api.replaceProductPicture({ path: { id }, body: { file },
    headers: { ...ifMatch(version), ...requestTimeout(PICTURE_TIMEOUT_MS) } }));
}

export function removePicture({ id, version }: Product): Promise<Product> {
  return call(api.removeProductPicture({ path: { id }, headers: ifMatch(version) }));
}

/** FM-P-2: every product that can be a parent (it has none itself), active or not. */
export function loadParentProducts(signal?: AbortSignal): Promise<Product[]> {
  return loadAllPages((paging) => call(api.listProducts({
    query: { ...paging, topLevel: true, sort: ['name,asc'] }, signal })));
}

/** FM-P-2: the products below this one, active or not. */
export function loadChildProducts(id: number, signal: AbortSignal): Promise<Product[]> {
  return loadAllPages((paging) => call(api.listProducts({
    query: { ...paging, parentProductId: id, sort: ['name,asc'] }, signal })));
}

export function loadProductGroups(signal?: AbortSignal): Promise<ProductGroupResponse[]> {
  return loadAllPages((paging) => call(api.listProductGroups({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadLocations(signal?: AbortSignal): Promise<LocationResponse[]> {
  return loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadContainerTypes(signal?: AbortSignal): Promise<ContainerTypeResponse[]> {
  return loadAllPages((paging) => call(api.listContainerTypes({
    query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadStores(signal?: AbortSignal): Promise<StoreResponse[]> {
  return loadAllPages((paging) => call(api.listStores({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

/** FM-K-4: the tags, i.e. the keys of every key type for products, active or not; the API lists keys per type. */
export async function loadTags(signal?: AbortSignal): Promise<KeyResponse[]> {
  const types = await loadAllPages((paging) => call(api.listKeyTypes({ query: { ...paging, usage: 'PRODUCT' }, signal })));
  const keys = await Promise.all(types.map(({ id }) =>
    loadAllPages((paging) => call(api.listKeys({ path: { keyTypeId: id }, query: paging, signal })))));
  return keys.flat();
}

export function loadSettings(signal?: AbortSignal): Promise<SettingResponse[]> {
  return call(api.getSettings({ signal }));
}
