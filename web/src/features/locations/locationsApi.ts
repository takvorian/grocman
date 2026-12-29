import {
  api, call, type ContainerTareUseResponse, type ContainerTypeCreateRequest, type ContainerTypeResponse, type ContainerTypeUpdateRequest,
  type LocationCreateRequest, type LocationResponse, type LocationUpdateRequest,
} from '@/api';
import { loadAllPages } from '@/shared/list';

/** The resources of W08 under the names the page uses. */
export type Location = LocationResponse;
export type LocationType = LocationResponse['type'];
export type ContainerType = ContainerTypeResponse;

/** What the order endpoints take of every record: which one, as it was read. */
const versionsOf = (records: readonly { id: number; version: number }[]) =>
  records.map(({ id, version }) => ({ id, version }));

export function loadLocation(id: number, signal?: AbortSignal): Promise<Location> {
  return call(api.getLocation({ path: { id }, signal }));
}

/** Every location in the user's order, active or not. */
export function loadAllLocations(signal?: AbortSignal): Promise<Location[]> {
  return loadAllPages((paging) => call(api.listLocations({ query: { ...paging, sort: ['sortOrder,asc'] }, signal })));
}

export function createLocation(body: LocationCreateRequest): Promise<Location> {
  return call(api.createLocation({ body }));
}

export function updateLocation(id: number, body: LocationUpdateRequest): Promise<Location> {
  return call(api.updateLocation({ path: { id }, body }));
}

export function deleteLocation(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteLocation({ path: { id }, headers }));
}

/** W08.1: the complete new order. */
export async function reorderLocations(reordered: readonly Location[]): Promise<Location[]> {
  return (await call(api.reorderLocations({ body: { locations: versionsOf(reordered) } }))).content;
}

export function loadContainerType(id: number, signal?: AbortSignal): Promise<ContainerType> {
  return call(api.getContainerType({ path: { id }, signal }));
}

/** Every container type in the user's order, active or not. */
export function loadAllContainerTypes(signal?: AbortSignal, headers?: Record<string, string>): Promise<ContainerType[]> {
  return loadAllPages((paging) => call(api.listContainerTypes({ query: { ...paging, sort: ['sortOrder,asc'] }, signal,
    headers })));
}

export function createContainerType(body: ContainerTypeCreateRequest): Promise<ContainerType> {
  return call(api.createContainerType({ body }));
}

/** FM-CT-2: how many stock entries have the present tare of the type, and how many one of their own. */
export function loadTareUse(id: number): Promise<ContainerTareUseResponse> {
  return call(api.getContainerTypeTareUse({ path: { id } }));
}

export function updateContainerType(id: number, body: ContainerTypeUpdateRequest): Promise<ContainerType> {
  return call(api.updateContainerType({ path: { id }, body }));
}

export function deleteContainerType(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteContainerType({ path: { id }, headers }));
}

/** W08.4: the complete new order. */
export async function reorderContainerTypes(reordered: readonly ContainerType[]): Promise<ContainerType[]> {
  return (await call(api.reorderContainerTypes({ body: { containerTypes: versionsOf(reordered) } }))).content;
}
