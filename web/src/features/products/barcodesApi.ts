import {
  api, call, isApiError, type BarcodeCreateRequest, type BarcodeLookupResponse, type BarcodeResponse,
  type BarcodeUpdateRequest,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** W04.4, FM-P-4: the barcodes of a product. */
export type Barcode = BarcodeResponse;
export type BarcodeOwner = BarcodeLookupResponse;

/** 404 of the search for a code: no product has it. */
const BARCODE_NOT_FOUND = 'BARCODE_NOT_FOUND';
/** 409: a product, this or another one, has the code already. */
export const BARCODE_NOT_UNIQUE = 'BARCODE_NOT_UNIQUE';

export async function countBarcodes(productId: number, signal: AbortSignal): Promise<number> {
  return (await call(api.listProductBarcodes({ path: { productId }, query: { size: 1 }, signal }))).totalElements;
}

export function loadBarcodes(productId: number, signal: AbortSignal): Promise<Barcode[]> {
  return loadAllPages((paging) => call(api.listProductBarcodes({ path: { productId }, query: { ...paging, sort: ['barcode,asc'] },
    signal })));
}

export function loadBarcode(productId: number, id: number, signal?: AbortSignal): Promise<Barcode> {
  return call(api.getProductBarcode({ path: { productId, id }, signal }));
}

export function createBarcode(productId: number, body: BarcodeCreateRequest): Promise<Barcode> {
  return call(api.createProductBarcode({ path: { productId }, body }));
}

export function updateBarcode(productId: number, id: number, body: BarcodeUpdateRequest): Promise<Barcode> {
  return call(api.updateProductBarcode({ path: { productId, id }, body }));
}

export function deleteBarcode(productId: number, id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteProductBarcode({ path: { productId, id }, headers }));
}

/** The product that has a code (`isBarcode`; the client percent-encodes it); `undefined` when none has. */
export async function findBarcode(code: string, signal?: AbortSignal): Promise<BarcodeOwner | undefined> {
  try {
    return await call(api.findBarcode({ path: { code }, signal }));
  } catch (error) {
    if (isApiError(error, BARCODE_NOT_FOUND)) {
      return undefined;
    }
    throw error;
  }
}
