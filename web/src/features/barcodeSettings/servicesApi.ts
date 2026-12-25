import {
  api, call, type BarcodeProviderCreateRequest, type BarcodeProviderResponse, type BarcodeProviderUpdateRequest,
  type ProviderPathResponse, type ProviderTestResponse,
} from '@/api';

/** The resources of W23.3 under the names the page uses. */
export type BarcodeService = BarcodeProviderResponse;
export type ServiceTest = ProviderTestResponse;
/** What a service can tell about a product (FM-BC-2). */
export type LookupField = ProviderPathResponse['lookupField'];

/** Every service in the order they are asked; the endpoint has no pages. */
export async function loadServices(signal?: AbortSignal): Promise<BarcodeService[]> {
  return (await call(api.listBarcodeProviders({ signal }))).content;
}

export function loadService(id: number, signal?: AbortSignal): Promise<BarcodeService> {
  return call(api.getBarcodeProvider({ path: { id }, signal }));
}

export function createService(body: BarcodeProviderCreateRequest): Promise<BarcodeService> {
  return call(api.createBarcodeProvider({ body }));
}

export function updateService(id: number, body: BarcodeProviderUpdateRequest): Promise<BarcodeService> {
  return call(api.updateBarcodeProvider({ path: { id }, body }));
}

export function deleteService(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteBarcodeProvider({ path: { id }, headers }));
}

/** The complete new order (W23.3). */
export async function reorderServices(reordered: readonly BarcodeService[]): Promise<BarcodeService[]> {
  const providers = reordered.map(({ id, version }) => ({ id, version }));
  return (await call(api.reorderBarcodeProviders({ body: { providers } }))).content;
}

/**
 * Asks the service with its stored settings. Its own time limit (at most 10 seconds) ends well before that of the
 * request, so a service that does not answer is a result (`TIMEOUT`), not a failed request.
 */
export function testService(id: number, barcode: string, signal: AbortSignal): Promise<ServiceTest> {
  return call(api.testBarcodeProvider({ path: { id }, body: { barcode }, signal }));
}
