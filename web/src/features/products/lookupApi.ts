import {
  api, call, requestTimeout, type LookupPictureResponse, type LookupResponse, type ProductSuggestionResponse,
} from '@/api';
import { PICTURE_TIMEOUT_MS } from './limits';
import type { Product } from './productsApi';

/** W05, FM-BC: what a barcode is, and what the services know about it. */
export type LookupAnswer = LookupResponse;
export type Suggestion = ProductSuggestionResponse;

/** The services are asked one after the other, each with its own time limit; the user can stop waiting at any time. */
const LOOKUP_TIMEOUT_MS = 90_000;
/** The most the search for a part of a name can answer at once. */
const SEARCH_SIZE = 500;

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

/** W05.2: the active food created last in a group (ids only grow), never a dish; `undefined` when it has none. */
export async function loadLatestOfGroup(productGroupId: number, signal: AbortSignal): Promise<Product | undefined> {
  return (await call(api.listProducts({ query: { productGroupId, active: true, kind: 'FOOD', size: 1, sort: ['id,desc'] },
    signal }))).content[0];
}

/** W05.5: the product of exactly this name. */
export async function findProductNamed(name: string): Promise<Product | undefined> {
  const { content } = await call(api.listProducts({ query: { q: name, size: SEARCH_SIZE } }));
  return content.find((product) => product.name === name);
}
