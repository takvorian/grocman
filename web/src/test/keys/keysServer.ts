import type {
  BookingTypeResponse, KeyCreateRequest, KeyOrderRequest, KeyResponse, KeyTypeCreateRequest, KeyTypeResponse,
  KeyTypeUpdateRequest, KeyUpdateRequest,
} from '@/api';
import { BOOKING_TYPES } from '@/shared/i18n/dynamicKeys';
import { jsonResponse, noContent, problemResponse, type FakeServer } from '@/test/fakeServer';
import { replaceProperties } from '@/test/masterData/masterDataServer';
import { shippedTexts } from '@/test/shippedTexts';

/**
 * Test support only (imported by the specs of this feature, never by the page): the keys API of the backend as a
 * stand-in for `FakeServer`, with its rules (FM-K-2, FM-K-3, D18, versions), so the page tests see the answers the
 * real server gives. The state is plain data the tests read and change.
 */
export const KEYS_PATH = '/api/v1/key-types';

export interface KeysState {
  types: KeyTypeResponse[];
  keys: KeyResponse[];
  /** The ids of the shipped keys, whatever they are called now; one that is not among `keys` any more was deleted. */
  shipped: Partial<Record<ShippedKey, number>>;
  nextId: number;
}

type BookingType = BookingTypeResponse['bookingType'];
type InitialStockKey = NonNullable<BookingTypeResponse['initialStockKey']>;
type ShippedKey = InitialStockKey['shippedKey'];

/** `ShippedKey.ofInitialStock`. */
const INITIAL_STOCK_KEYS: Partial<Record<BookingType, ShippedKey>> = {
  PURCHASE: 'PURCHASE_KIND_INITIAL_STOCK', INVENTORY: 'INVENTORY_REASON_INITIAL_STOCK',
};

/** `InitialStockKey.State` (FM-P-6): the key the first stock of a new product gets without a choice, if it still can. */
export function initialStockKey({ types, keys, shipped }: KeysState, bookingType: BookingType): InitialStockKey | undefined {
  const shippedKey = INITIAL_STOCK_KEYS[bookingType];
  if (shippedKey === undefined) {
    return undefined;
  }
  const found = keys.find(({ id }) => id === shipped[shippedKey]);
  if (found === undefined) {
    return { shippedKey, state: 'DELETED' };
  }
  const isOfType = types.find(({ id }) => id === found.keyType.id)?.bookingTypes.includes(bookingType) === true;
  return { shippedKey, state: !isOfType ? 'OTHER_BOOKING_TYPE' : found.active ? 'OFFERED' : 'INACTIVE',
    key: { id: found.id, name: found.name } };
}

function keyType(id: number, name: string, extra: Partial<KeyTypeResponse> = {}): KeyTypeResponse {
  return { id, version: 0, name, usage: 'BOOKING', system: true, required: false, bookingTypes: [], keyCount: 0,
    usageCount: 0, ...extra };
}

function key(type: KeyTypeResponse, id: number, name: string, color: string, extra: Partial<KeyResponse> = {}):
  KeyResponse {
  return { id, version: 0, keyType: { id: type.id, name: type.name }, name, color, sortOrder: id % 10, isDefault: false,
    active: true, usageCount: 0, ...extra };
}

/** Shipped data as a fresh installation has it (FM-K-2), plus a default and use counts to show them. */
export function shippedKeys(): KeysState {
  const purchase = keyType(1, 'Purchase kind', { bookingTypes: ['PURCHASE'] });
  const spoilage = keyType(3, 'Spoilage reason', { bookingTypes: ['SPOIL'], required: true });
  const transfer = keyType(5, 'Transfer reason', { bookingTypes: ['OPEN', 'TRANSFER', 'SPLIT', 'MERGE'] });
  const tags = keyType(8, 'Tags', { usage: 'PRODUCT', system: false });
  return {
    types: [purchase, spoilage, transfer, tags],
    keys: [
      key(purchase, 11, 'Weekly shopping', '#2E7D32'),
      key(purchase, 12, 'Gift', '#AD1457'),
      key(spoilage, 31, 'Expired', '#C0392B', { isDefault: true, usageCount: 14 }),
      key(spoilage, 32, 'Mould', '#6B8E23', { usageCount: 6 }),
      key(spoilage, 33, 'Dropped', '#D98200'),
      key(tags, 81, 'Organic', '#2E7D32', { usageCount: 3 }),
      key(tags, 82, 'Basic supply', '#1565C0'),
    ],
    shipped: { PURCHASE_KIND_WEEKLY_SHOPPING: 11, PURCHASE_KIND_GIFT: 12, SPOILAGE_REASON_EXPIRED: 31, SPOILAGE_REASON_MOULD: 32,
      SPOILAGE_REASON_DROPPED: 33, PRODUCT_TAGS_ORGANIC: 81, PRODUCT_TAGS_BASIC_SUPPLY: 82 },
    nextId: 100,
  };
}

function comparable(name: string): string {
  return name.trim().toLowerCase();
}

function page<T>(content: T[]): Response {
  return jsonResponse({ content, page: 0, size: content.length, totalElements: content.length });
}

function versionOf(request: Request): number | undefined {
  const header = request.headers.get('If-Match');
  return header === null ? undefined : Number(header.replaceAll('"', ''));
}

const TAKEN = 'This name is already used (capitalisation and accents are ignored).';
/** As the server: 409 with the code, and the name as the field that caused it (M1-B0). */
const NOT_UNIQUE = (): Response => problemResponse(409, 'NAME_NOT_UNIQUE', TAKEN,
  { errors: [{ field: 'name', code: 'NAME_NOT_UNIQUE', message: TAKEN }] });
const CHANGED = (): Response => problemResponse(409, 'CONCURRENT_MODIFICATION',
  'The data was changed in the meantime. Please reload it.');
/** The field error as the server words it: its shipped English text. */
const DEFAULT_INACTIVE = (): Response => problemResponse(400, 'VALIDATION_FAILED', 'The request contains invalid values.',
  { errors: [{ field: 'isDefault', code: 'DEFAULT_KEY_INACTIVE',
    message: shippedTexts('en').get('server.validation.DEFAULT_KEY_INACTIVE') ?? '' }] });
const LAST_ACTIVE = (): Response => problemResponse(422, 'LAST_ACTIVE_KEY_OF_REQUIRED_TYPE',
  'This is the last active key of a required key type. Add or activate another key first, or make the key type '
  + 'optional.');

/** Installs the keys API on the fake server; returns the state it works on. */
export function installKeysServer(server: FakeServer, state: KeysState): KeysState {
  const typeOf = (id: number) => state.types.find((type) => type.id === id);
  const keysOf = (typeId: number) => state.keys.filter((entry) => entry.keyType.id === typeId)
    .sort((left, right) => left.sortOrder - right.sortOrder);
  const withCount = (type: KeyTypeResponse): KeyTypeResponse => ({ ...type, keyCount: keysOf(type.id).length,
    usageCount: keysOf(type.id).reduce((sum, entry) => sum + entry.usageCount, 0) });
  const owner = (bookingType: BookingType, except: number) => state.types
    .find((type) => type.id !== except && type.bookingTypes.includes(bookingType));
  const nameTaken = (name: string, except: number) => state.types
    .some((type) => type.id !== except && comparable(type.name) === comparable(name));
  const keyNameTaken = (typeId: number, name: string, except: number) => keysOf(typeId)
    .some((entry) => entry.id !== except && comparable(entry.name) === comparable(name));
  /** FM-BK-4: the key is the only active one of a required key type. */
  const lastActive = (type: KeyTypeResponse, entry: KeyResponse) => type.required
    && !keysOf(type.id).some((other) => other.id !== entry.id && other.active);
  const takeDefault = (typeId: number) => keysOf(typeId).filter((entry) => entry.isDefault).forEach((entry) => {
    entry.isDefault = false;
    entry.version += 1;
  });

  server.on('GET', KEYS_PATH, (request) => {
    const usage = new URL(request.url).searchParams.get('usage');
    return page(state.types.filter((type) => usage === null || type.usage === usage).map(withCount));
  });
  const shippedAs = (id: number) => (Object.entries(state.shipped) as [ShippedKey, number][]).find(([, known]) => known === id)?.[0];
  server.on('GET', '/api/v1/booking-types', () => page(BOOKING_TYPES.map((bookingType): BookingTypeResponse => {
    const type = owner(bookingType, -1);
    const ofInitialStock = initialStockKey(state, bookingType);
    return { bookingType, required: type?.required ?? false,
      keys: type === undefined ? [] : keysOf(type.id).filter(({ active }) => active)
        .map(({ id, name, color, isDefault }) => ({ id, name, color, isDefault, ...(shippedAs(id) === undefined ? {} : { shippedKey: shippedAs(id) }) })),
      ...(ofInitialStock === undefined ? {} : { initialStockKey: ofInitialStock }),
      ...(type === undefined ? {} : { keyType: { id: type.id, name: type.name } }) };
  })));
  server.on('GET', /^\/api\/v1\/key-types\/(\d+)$/, (_request, match) => {
    const type = typeOf(Number(match[1]));
    return type === undefined ? problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.') : jsonResponse(withCount(type));
  });
  server.on('POST', KEYS_PATH, async (request) => {
    const body = await request.json() as KeyTypeCreateRequest;
    if (body.required) {
      return problemResponse(422, 'REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY', 'A key type can only be required when it '
        + 'has an active key. Add or activate a key first.');
    }
    if (nameTaken(body.name, -1)) {
      return NOT_UNIQUE();
    }
    const type = keyType(state.nextId, body.name, { usage: body.usage, system: false, bookingTypes: body.bookingTypes });
    state.nextId += 1;
    state.types.push(type);
    return jsonResponse(withCount(type), { status: 201 });
  });
  server.on('PUT', /^\/api\/v1\/key-types\/(\d+)$/, async (request, match) => {
    const type = typeOf(Number(match[1]));
    const body = await request.json() as KeyTypeUpdateRequest;
    if (type === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    if (body.version !== type.version) {
      return CHANGED();
    }
    if (body.required && !keysOf(type.id).some((entry) => entry.active)) {
      return problemResponse(422, 'REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY', 'A key type can only be required when it '
        + 'has an active key. Add or activate a key first.');
    }
    if (nameTaken(body.name, type.id)) {
      return NOT_UNIQUE();
    }
    if (body.bookingTypes.some((bookingType) => owner(bookingType, type.id) !== undefined)) {
      return problemResponse(409, 'BOOKING_TYPE_ALREADY_ASSIGNED', 'One of the booking types already belongs to '
        + 'another key type. Remove it there first.');
    }
    replaceProperties(type, { name: body.name, required: body.required, bookingTypes:
      BOOKING_TYPES.filter((bookingType) => body.bookingTypes.includes(bookingType)) });
    return jsonResponse(withCount(type));
  });
  server.on('DELETE', /^\/api\/v1\/key-types\/(\d+)$/, (request, match) => {
    const type = typeOf(Number(match[1]));
    if (type === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    if (versionOf(request) !== type.version) {
      return CHANGED();
    }
    if (type.system) {
      return problemResponse(422, 'SYSTEM_KEY_TYPE_NOT_DELETABLE', 'Shipped key types can be renamed but not deleted.');
    }
    if (keysOf(type.id).some((entry) => entry.usageCount > 0)) {
      return problemResponse(409, 'KEY_TYPE_IN_USE', 'The key type cannot be deleted because some of its keys are in '
        + 'use.');
    }
    state.types = state.types.filter((entry) => entry !== type);
    state.keys = state.keys.filter((entry) => entry.keyType.id !== type.id);
    return noContent();
  });

  server.on('GET', /^\/api\/v1\/key-types\/(\d+)\/keys$/, (_request, match) => (typeOf(Number(match[1])) === undefined
    ? problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.') : page(keysOf(Number(match[1])))));
  server.on('POST', /^\/api\/v1\/key-types\/(\d+)\/keys$/, async (request, match) => {
    const type = typeOf(Number(match[1]));
    const body = await request.json() as KeyCreateRequest;
    if (type === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    if (body.isDefault && !body.active) {
      return DEFAULT_INACTIVE();
    }
    if (keyNameTaken(type.id, body.name, -1)) {
      return NOT_UNIQUE();
    }
    if (body.isDefault) {
      takeDefault(type.id);
    }
    const created = key(type, state.nextId, body.name, body.color, { isDefault: body.isDefault, active: body.active,
      sortOrder: Math.max(0, ...keysOf(type.id).map((entry) => entry.sortOrder)) + 1 });
    state.nextId += 1;
    state.keys.push(created);
    return jsonResponse(created, { status: 201 });
  });
  server.on('PUT', /^\/api\/v1\/key-types\/(\d+)\/keys\/order$/, async (request, match) => {
    const typeId = Number(match[1]);
    const body = await request.json() as KeyOrderRequest;
    if (typeOf(typeId) === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    const current = keysOf(typeId);
    if (body.keys.length !== current.length || !current.every((entry) => body.keys.some((named) => named.id === entry.id))) {
      return problemResponse(409, 'KEY_ORDER_MISMATCH', 'The keys of this key type have changed in the meantime. '
        + 'Please reload them and try again.');
    }
    if (body.keys.some((named) => current.find((entry) => entry.id === named.id)?.version !== named.version)) {
      return CHANGED();
    }
    body.keys.forEach((named, index) => {
      const entry = current.find((candidate) => candidate.id === named.id);
      if (entry !== undefined && entry.sortOrder !== index + 1) {
        entry.sortOrder = index + 1;
        entry.version += 1;
      }
    });
    return page(keysOf(typeId));
  });
  server.on('PUT', /^\/api\/v1\/key-types\/(\d+)\/keys\/(\d+)$/, async (request, match) => {
    const type = typeOf(Number(match[1]));
    const entry = state.keys.find((candidate) => candidate.id === Number(match[2]));
    const body = await request.json() as KeyUpdateRequest;
    if (type === undefined || entry === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    if (body.version !== entry.version) {
      return CHANGED();
    }
    // the order of the backend's checks (BookingKeyService.update): values, the last active key, the name
    if (body.isDefault && !body.active) {
      return DEFAULT_INACTIVE();
    }
    if (entry.active && !body.active && lastActive(type, entry)) {
      return LAST_ACTIVE();
    }
    if (keyNameTaken(type.id, body.name, entry.id)) {
      return NOT_UNIQUE();
    }
    if (body.isDefault && !entry.isDefault) {
      takeDefault(type.id);
    }
    replaceProperties(entry, { name: body.name, color: body.color, isDefault: body.isDefault, active: body.active });
    return jsonResponse(entry);
  });
  server.on('DELETE', /^\/api\/v1\/key-types\/(\d+)\/keys\/(\d+)$/, (request, match) => {
    const type = typeOf(Number(match[1]));
    const entry = state.keys.find((candidate) => candidate.id === Number(match[2]));
    if (type === undefined || entry === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'The requested resource does not exist.');
    }
    if (versionOf(request) !== entry.version) {
      return CHANGED();
    }
    // the order of the backend's checks (BookingKeyService.delete): the last active key before its use
    if (entry.active && lastActive(type, entry)) {
      return LAST_ACTIVE();
    }
    if (entry.usageCount > 0) {
      return problemResponse(409, 'KEY_IN_USE', 'The key is in use and cannot be deleted. Deactivate it instead.');
    }
    state.keys = state.keys.filter((candidate) => candidate !== entry);
    return noContent();
  });
  return state;
}
