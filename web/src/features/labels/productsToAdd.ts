import { api, call, type LabelItemRequest, type ProductResponse } from '@/api';
import { loadAllPages } from '@/shared/list';
import type { PrintListEntry } from './labelsApi';
import { MAX_LIST_PRODUCTS } from './limits';

type Named = { id: number; name: string; active: boolean };

export function loadProductGroups(signal?: AbortSignal): Promise<Named[]> {
  return loadAllPages((paging) => call(api.listProductGroups({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function loadLocations(signal?: AbortSignal): Promise<Named[]> {
  return loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

/** FM-K-4: the tags are the keys of the key types for products; the API lists the keys of one type. */
export async function loadTags(signal?: AbortSignal): Promise<Named[]> {
  const types = await loadAllPages((paging) => call(api.listKeyTypes({ query: { ...paging, usage: 'PRODUCT' }, signal })));
  const keys = await Promise.all(types.map(({ id }) =>
    loadAllPages((paging) => call(api.listKeys({ path: { keyTypeId: id }, query: paging, signal })))));
  return keys.flat();
}

/** W27.1 "add by …": what the products have in common; every criterion that is set applies. */
export interface Criteria {
  productGroupId: string;
  locationId: string;
  keyId: string;
  withoutBarcode: boolean;
  /** `YYYY-MM-DD`: created on this day or later. */
  createdSince: string;
}

export const NO_CRITERIA: Criteria = { productGroupId: '', locationId: '', keyId: '', withoutBarcode: false,
  createdSince: '' };

export function isEmpty(criteria: Criteria): boolean {
  // the values of a form have more properties than these
  return Object.keys(NO_CRITERIA).every((key) => ['', false].includes(criteria[key as keyof Criteria]));
}

/** The active products of the criteria: their number, and as many of them as `size`. */
export async function findProducts(criteria: Criteria, size: number, signal?: AbortSignal):
  Promise<{ products: ProductResponse[]; total: number }> {
  const id = (value: string): number | undefined => (value === '' ? undefined : Number(value));
  const { content, totalElements } = await call(api.listProducts({ query: {
    active: true, productGroupId: id(criteria.productGroupId), locationId: id(criteria.locationId),
    keyId: id(criteria.keyId), hasBarcode: criteria.withoutBarcode ? false : undefined,
    createdSince: criteria.createdSince || undefined, size, sort: ['name,asc'],
  }, signal }));
  return { products: content, total: totalElements };
}

/** The most products one search by name shows. */
export const SEARCH_SIZE = 20;

export async function searchProducts(name: string, signal?: AbortSignal):
  Promise<{ products: ProductResponse[]; total: number }> {
  const { content, totalElements } = await call(api.listProducts({ query: { q: name, size: SEARCH_SIZE,
    sort: ['name,asc'] }, signal }));
  return { products: content, total: totalElements };
}

/** More products match than a print list holds: the user narrows the criteria. */
export const isTooMany = (total: number): boolean => total > MAX_LIST_PRODUCTS;

/** The products that are not on the list yet: their labels would be added to those already asked for. */
export function newItems(products: readonly { id: number }[], entries: readonly PrintListEntry[], copies: number):
  LabelItemRequest[] {
  const listed = new Set(entries.map(({ product }) => product.id));
  return products.filter(({ id }) => !listed.has(id)).map(({ id }) => ({ productId: id, copies }));
}
