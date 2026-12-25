import {
  api, call, requestTimeout, type LookupPictureResponse, type LookupResponse, type ProductSuggestionResponse,
} from '@/api';
import { comparisonKey } from '@/shared/list';
import { PICTURE_TIMEOUT_MS } from './limits';
import { loadProduct, type Product } from './productsApi';

/** W05, FM-BC: what a barcode is, and what the services know about it. */
export type LookupAnswer = LookupResponse;
export type Suggestion = ProductSuggestionResponse;

/** The services are asked one after the other, each with its own time limit; the user can stop waiting at any time. */
const LOOKUP_TIMEOUT_MS = 90_000;
/** Products the search for a name can answer; the one with exactly this name is among them. */
const SEARCH_SIZE = 100;

/** `code` is a barcode (`isBarcode`; the client percent-encodes it). `refresh`: ask even if the answer is known. */
export function lookUpBarcode(code: string, refresh: boolean, signal: AbortSignal): Promise<LookupAnswer> {
  return call(api.lookUpBarcode({ path: { code }, query: refresh ? { refresh } : {}, signal,
    headers: requestTimeout(LOOKUP_TIMEOUT_MS) }));
}

/** FM-P-9: the server copies the picture the service has for the barcode of the product. */
export function takeLookupPicture(id: number, code: string, version: number): Promise<LookupPictureResponse> {
  return call(api.takeLookupPicture({ path: { id }, body: { code, version }, headers: requestTimeout(PICTURE_TIMEOUT_MS) }));
}

/** D34 (b): the data of the product come from the service that knows the barcode; saying it again changes nothing. */
export function recordLookupSource(id: number, code: string): Promise<unknown> {
  return call(api.recordLookupSource({ path: { id }, body: { code }, headers: requestTimeout(LOOKUP_TIMEOUT_MS) }));
}

/** W05.2: the product created last in a group (ids only grow); `undefined` when it has none. */
export async function loadLatestOfGroup(productGroupId: number, signal: AbortSignal): Promise<Product | undefined> {
  return (await call(api.listProducts({ query: { productGroupId, size: 1, sort: ['id,desc'] }, signal }))).content[0];
}

/** W05.5: the product of this name if it was created on `day` or later: whether a save whose answer was lost worked. */
export async function findCreated(name: string, day: string): Promise<Product | undefined> {
  const { content } = await call(api.listProducts({ query: { q: name, createdSince: day, size: SEARCH_SIZE } }));
  const found = content.find((product) => comparisonKey(product.name) === comparisonKey(name));
  return found === undefined ? undefined : loadProduct(found.id);
}
