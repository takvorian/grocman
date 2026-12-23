import type {
  ProductGroupCreateRequest, ProductGroupOrderEntry, ProductGroupOrderResponse, ProductGroupPositionResponse,
  ProductGroupResponse, ProductGroupUpdateRequest, StoreCreateRequest, StoreResponse, StoreUpdateRequest,
} from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, page, problem, refusedVersion, reorder, replaceProperties, tooLong, versionOf, type Violation,
} from '@/test/masterData/masterDataServer';
import { bySortOrder, installRecords, refusedName } from '@/test/masterData/recordsServer';

/**
 * Test support only: the stores and product groups API of the backend (StoreController, ProductGroupController and
 * their services) as a stand-in for `FakeServer`. Codes and the order of the checks are those of the backend. The state is
 * plain data the tests read and change.
 */
export const STORES_PATH = '/api/v1/stores';
export const PRODUCT_GROUPS_PATH = '/api/v1/product-groups';
export const GROUP_ORDER_PATH = `${PRODUCT_GROUPS_PATH}/order`;

export type StoredStore = Omit<StoreResponse, 'usage'> & { products: number };
export type StoredGroup = Omit<ProductGroupResponse, 'usage'> & { products: number };
/** The place of a group in the own order of a store, with its own version. */
export interface StoredPlace {
  id: number;
  version: number;
  sortOrder: number;
}

export interface StoresState {
  stores: StoredStore[];
  groups: StoredGroup[];
  /** The own orders by the id of their store; a store without one follows the default order. */
  orders: Record<number, StoredPlace[]>;
  nextId: number;
}

function store(id: number, name: string, color: string, products: number, extra: Partial<StoredStore> = {}): StoredStore {
  return { id, version: 0, name, color, sortOrder: id, active: true, products, ...extra };
}

function group(id: number, name: string, products: number, extra: Partial<StoredGroup> = {}): StoredGroup {
  return { id, version: 0, name, sortOrder: id, active: true, products, ...extra };
}

/** A household: stores 1–4 and product groups 1–4, each in this order; ALDI (1) has an own order without group 4. */
export function household(): StoresState {
  return {
    stores: [
      store(1, 'ALDI', '#00529B', 48, { description: 'Main street', logoFileId: 7 }),
      store(2, 'REWE', '#CC071E', 17, { receiptText: 'REWE Markt' }),
      store(3, 'Market', '#2E8B57', 0),
      store(4, 'Café', '#E0B000', 0, { active: false }),
    ],
    groups: [
      group(1, 'Fruit', 21, { description: 'At the entrance' }),
      group(2, 'Bread', 3),
      group(3, 'Frozen', 0),
      group(4, 'Household', 0, { active: false }),
    ],
    orders: { 1: [{ id: 3, version: 0, sortOrder: 1 }, { id: 1, version: 0, sortOrder: 2 },
      { id: 2, version: 0, sortOrder: 3 }] },
    nextId: 100,
  };
}

const COLOR = /^#[0-9A-Fa-f]{6}$/;
const RECEIPT_TEXT_LENGTH = 100;
const LINE_BREAK = /[\t\n\v\f\r\u2028\u2029]/;
/** What a test file contains in place of a picture: the formats the server takes, and why it refuses the others. */
const PICTURES = ['PNG', 'JPEG', 'GIF'];
const REFUSED_PICTURES: Record<string, Violation> = {
  '': { field: 'file', code: 'FILE_EMPTY' },
  COMPLEX: { field: 'file', code: 'IMAGE_TOO_COMPLEX' },
  HUGE: { field: 'file', code: 'IMAGE_TOO_LARGE', args: ['16,384', '50,000,000'] },
  BROKEN: { field: 'file', code: 'IMAGE_UNREADABLE' },
};

function storeViolations(body: StoreCreateRequest): Violation[] {
  return [
    ...missing(body, 'name', 'color', 'active'),
    ...(COLOR.test(body.color) ? [] : [{ field: 'color', code: 'PATTERN' }]),
    ...tooLong('description', body.description),
  ];
}

const groupViolations = (body: ProductGroupCreateRequest): Violation[] =>
  [...missing(body, 'name', 'active'), ...tooLong('description', body.description)];

/** `StoreService.validate`, then the name. */
function refusedStore({ name, receiptText = '' }: StoreCreateRequest): Response | undefined {
  const text = receiptText.trim();
  if (LINE_BREAK.test(text)) {
    return invalid({ field: 'receiptText', code: 'TEXT_NOT_SINGLE_LINE' });
  }
  return text.length > RECEIPT_TEXT_LENGTH ? invalid({ field: 'receiptText', code: 'TEXT_TOO_LONG', args: ['100'] })
    : refusedName(name);
}

const storeProperties = ({ name, color, description, receiptText, active }: StoreCreateRequest) =>
  ({ name, color: color.toUpperCase(), description, receiptText, active });
const usageOf = (products: number) => ({ usage: { products, total: products } });
const storeResponse = ({ products, ...entry }: StoredStore): StoreResponse => ({ ...entry, ...usageOf(products) });
const groupResponse = ({ products, ...entry }: StoredGroup): ProductGroupResponse => ({ ...entry, ...usageOf(products) });

function installLists(server: FakeServer, state: StoresState): void {
  function list<T extends StoredStore | StoredGroup>(path: string, records: readonly T[], response: (record: T) => unknown) {
    server.on('GET', path, (request) => {
      const params = new URL(request.url).searchParams;
      const search = comparisonKey(params.get('q') ?? '');
      const active = params.get('active');
      return page(records.filter((entry) => (active === null || String(entry.active) === active)
        && comparisonKey(entry.name).includes(search)), params, {
        name: (entry) => comparisonKey(entry.name), sortOrder: (entry) => entry.sortOrder, active: (entry) => entry.active,
      }, response, 'sortOrder');
    });
  }
  list(STORES_PATH, state.stores, storeResponse);
  list(PRODUCT_GROUPS_PATH, state.groups, groupResponse);
}

/** `StoreLogoService`: the picture is checked first, then the store and its version. */
function installLogos(server: FakeServer, state: StoresState, nextId: () => number): void {
  const LOGO = new RegExp(`^${STORES_PATH}/(\\d+)/logo$`);
  const find = (match: RegExpExecArray) => state.stores.find(({ id }) => id === Number(match[1]));
  function setLogo(request: Request, found: StoredStore | undefined, fileId: () => number | undefined): Response {
    const refusal = refusedVersion(versionOf(request), found);
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(found, { logoFileId: fileId() });
    return jsonResponse(storeResponse(found));
  }
  server.on('PUT', LOGO, async (request, match) => {
    const content = await ((await request.formData()).get('file') as File).text();
    if (!PICTURES.includes(content)) {
      return invalid(REFUSED_PICTURES[content] ?? { field: 'file', code: 'FILE_TYPE_NOT_ALLOWED', args: ['image/png, image/jpeg, image/gif'] });
    }
    return setLogo(request, find(match), nextId);
  });
  server.on('DELETE', LOGO, (request, match) => setLogo(request, find(match), () => undefined));
}

/**
 * `ProductGroupOrderService`: the default order (versions of the groups) and that of a store (versions of its places).
 */
function installOrders(server: FakeServer, state: StoresState): void {
  const storeOf = (request: Request) => new URL(request.url).searchParams.get('storeId');
  const isUnknown = (id: string | null) => id !== null && !state.stores.some((entry) => String(entry.id) === id);

  function orderInForce(id: string | null): ProductGroupOrderResponse {
    const own = state.orders[Number(id)] ?? [];
    const placed = bySortOrder(own);
    const groups = bySortOrder(state.groups);
    const position = (entry: StoredGroup, version: number | undefined): Omit<ProductGroupPositionResponse, 'position'> =>
      ({ productGroup: groupResponse(entry), version });
    const ordered = id === null ? groups.map((entry) => position(entry, entry.version)) : [
      ...placed.flatMap((place) => groups.filter((entry) => entry.id === place.id).map((entry) => position(entry, place.version))),
      ...groups.filter((entry) => !own.some((place) => place.id === entry.id)).map((entry) => position(entry, undefined)),
    ];
    return { own: own.length > 0, productGroups: ordered.map((entry, index) => ({ ...entry, position: index + 1 })) };
  }

  function saveStoreOrder(id: number, order: readonly ProductGroupOrderEntry[]): Response | undefined {
    const ids = new Set(order.map((entry) => entry.id));
    if (ids.size !== order.length) {
      return invalid({ field: 'productGroups', code: 'DUPLICATE' });
    }
    if (ids.size !== state.groups.length || state.groups.some((entry) => !ids.has(entry.id))) {
      return problem(409, 'ORDER_MISMATCH');
    }
    const own = state.orders[id] ?? [];
    const placeOf = (entry: ProductGroupOrderEntry) => own.find((place) => place.id === entry.id);
    if (order.some((entry) => placeOf(entry)?.version !== entry.version)) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    state.orders[id] = order.map((entry, index) => {
      const place = placeOf(entry) ?? { id: entry.id, version: 0, sortOrder: index + 1 };
      replaceProperties(place, { sortOrder: index + 1 });
      return place;
    });
    return undefined;
  }

  server.on('GET', GROUP_ORDER_PATH, (request) => (isUnknown(storeOf(request)) ? problem(404, 'NOT_FOUND')
    : jsonResponse(orderInForce(storeOf(request)))));
  server.on('PUT', GROUP_ORDER_PATH, async (request) => {
    const { productGroups: order } = await request.json() as { productGroups: ProductGroupOrderEntry[] };
    const id = storeOf(request);
    if (isUnknown(id)) {
      return problem(404, 'NOT_FOUND');
    }
    const unversioned = id !== null ? [] : order.flatMap((entry, index) => (entry.version === undefined
      ? [{ field: `productGroups[${index}].version`, code: 'NOT_NULL' }] : []));
    if (unversioned.length > 0) {
      return invalid(...unversioned);
    }
    return (id === null ? reorder('productGroups', state.groups, order as { id: number; version: number }[])
      : saveStoreOrder(Number(id), order)) ?? jsonResponse(orderInForce(id));
  });
  server.on('DELETE', GROUP_ORDER_PATH, (request) => {
    const id = storeOf(request);
    if (id === null) {
      return invalid({ field: 'storeId', code: 'REQUIRED' }); // the default order cannot be reset
    }
    if (isUnknown(id)) {
      return problem(404, 'NOT_FOUND');
    }
    delete state.orders[Number(id)];
    return noContent();
  });
}

/** Installs both APIs on the fake server; returns the state they work on. */
export function installStoresServer(server: FakeServer, state: StoresState): StoresState {
  const nextId = () => {
    state.nextId += 1;
    return state.nextId - 1;
  };
  installLists(server, state);
  installRecords<StoredStore, StoreCreateRequest | StoreUpdateRequest>(server, {
    path: STORES_PATH, orderField: 'stores', records: state.stores, inUseCode: 'STORE_IN_USE',
    violations: storeViolations, refused: refusedStore, store: storeProperties, uses: ({ products }) => products,
    response: storeResponse, nextId,
    created: (id, sortOrder, body) => ({ id, version: 0, sortOrder, products: 0, ...storeProperties(body) }),
  });
  installLogos(server, state, nextId);
  installRecords<StoredGroup, ProductGroupCreateRequest | ProductGroupUpdateRequest>(server, {
    path: PRODUCT_GROUPS_PATH, orderField: 'productGroups', records: state.groups, inUseCode: 'PRODUCT_GROUP_IN_USE',
    violations: groupViolations, refused: ({ name }) => refusedName(name),
    store: ({ name, description, active }) => ({ name, description, active }), uses: ({ products }) => products,
    response: groupResponse, nextId,
    created: (id, sortOrder, { name, description, active }) =>
      ({ id, version: 0, sortOrder, products: 0, name, description, active }),
  });
  installOrders(server, state); // after the records: its order endpoint also knows the orders of the stores
  return state;
}
