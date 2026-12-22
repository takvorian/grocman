import {
  api, ApiError, call, ErrorCode, type BookingTypeResponse, type KeyCreateRequest, type KeyResponse,
  type KeyTypeCreateRequest, type KeyTypeResponse, type KeyTypeUpdateRequest, type KeyUpdateRequest,
} from '@/api';
import { MAX_PAGE_SIZE } from '@/shared/list';

/** The resources of W22 under the names the page uses. */
export type KeyType = KeyTypeResponse;
export type Key = KeyResponse;
export type BookingType = BookingTypeResponse['bookingType'];
export type KeyUsage = KeyTypeResponse['usage'];

/** The code of a name that another key type (or key of the type) already has (D18 e). */
const NAME_NOT_UNIQUE = 'NAME_NOT_UNIQUE';
const NAME_FIELD = 'name';
/** The keys of the type are no longer those the order named (one was added or deleted meanwhile). */
const KEY_ORDER_MISMATCH = 'KEY_ORDER_MISMATCH';

/**
 * The server answers a taken name with a 409 without field (D18 e); the form shows it at the name field (W00.7), as
 * it would show a field error.
 */
async function nameAtField<T>(request: Promise<T>): Promise<T> {
  try {
    return await request;
  } catch (error) {
    if (error instanceof ApiError && error.code === NAME_NOT_UNIQUE && error.fieldErrors.length === 0) {
      throw new ApiError(error.status, error.code, error.detail,
        [{ field: NAME_FIELD, code: NAME_NOT_UNIQUE, message: error.detail }]);
    }
    throw error;
  }
}

/** All key types: a handful (FM-K-2), so one page of the largest size holds them; the list pages them locally. */
export async function loadKeyTypes(signal?: AbortSignal, headers?: Record<string, string>): Promise<KeyType[]> {
  return (await call(api.listKeyTypes({ query: { size: MAX_PAGE_SIZE }, signal, headers }))).content;
}

export function loadKeyType(id: number): Promise<KeyType> {
  return call(api.getKeyType({ path: { id } }));
}

/** Per booking type its key type, if any (W22.3: only free booking types can be assigned). */
export async function loadBookingTypes(signal?: AbortSignal): Promise<BookingTypeResponse[]> {
  return (await call(api.listBookingTypes({ signal }))).content;
}

export function createKeyType(body: KeyTypeCreateRequest): Promise<KeyType> {
  return nameAtField(call(api.createKeyType({ body })));
}

export function updateKeyType(id: number, body: KeyTypeUpdateRequest): Promise<KeyType> {
  return nameAtField(call(api.updateKeyType({ path: { id }, body })));
}

export function deleteKeyType(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteKeyType({ path: { id }, headers }));
}

/** All keys of a type in their order (a key type has a handful; one page of the largest size). */
export async function loadKeys(keyTypeId: number): Promise<Key[]> {
  return (await call(api.listKeys({ path: { keyTypeId }, query: { size: MAX_PAGE_SIZE } }))).content;
}

export function createKey(keyTypeId: number, body: KeyCreateRequest): Promise<Key> {
  return nameAtField(call(api.createKey({ path: { keyTypeId }, body })));
}

export function updateKey(key: Key, body: KeyUpdateRequest): Promise<Key> {
  return nameAtField(call(api.updateKey({ path: { keyTypeId: key.keyType.id, id: key.id }, body })));
}

export function deleteKey(key: Key, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteKey({ path: { keyTypeId: key.keyType.id, id: key.id }, headers }));
}

/** W22.2: the order of all keys of the type, each with the version read; answers all keys in the new order. */
export async function reorderKeys(keyTypeId: number, keys: readonly Key[]): Promise<Key[]> {
  const body = { keys: keys.map((key) => ({ id: key.id, version: key.version })) };
  return (await call(api.reorderKeys({ path: { keyTypeId }, body }))).content;
}

/** The changed key as the full replacement the API takes (PUT): name, colour, default and active, with its version. */
export function keyChange(key: Key, change: Partial<KeyUpdateRequest>): KeyUpdateRequest {
  return { name: key.name, color: key.color, isDefault: key.isDefault, active: key.active, version: key.version,
    ...change };
}

/** Answers that say someone else changed the keys meanwhile: the page shows the current state again. */
export function isConflict(error: unknown): boolean {
  return error instanceof ApiError && (error.code === ErrorCode.CONCURRENT_MODIFICATION
    || error.code === KEY_ORDER_MISMATCH);
}

/** The key type or the key named by the request does not exist (any more): someone else deleted it. */
export function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.code === ErrorCode.NOT_FOUND;
}

/** Runs `request`; a 404 also calls `gone` before the error goes on (the form still shows its own message). */
export async function noticingNotFound<T>(request: () => Promise<T>, gone: () => void): Promise<T> {
  try {
    return await request();
  } catch (error) {
    if (isNotFound(error)) {
      gone();
    }
    throw error;
  }
}
