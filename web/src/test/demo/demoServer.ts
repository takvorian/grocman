import { call, callForText } from '@/api';
import { client } from '@/api/generated/client.gen';
import type { Page } from '@/shared/list';
import { jsonResponse, problemResponse, type FakeServer } from '../fakeServer';

/**
 * A resource that exists only in tests (`/api/v1/demo/items`), served by the FakeServer like a real list endpoint
 * (API-C-4: page, size, sort, filters; API-C-6: version; API-C-5: field errors), so the building blocks of W00.6 and
 * W00.7 can be exercised through the whole application without a real dialog.
 */
export interface DemoItem {
  id: number;
  version: number;
  name: string;
  category: string;
  /** DECIMAL(15,4) as the API sends it: a JSON number. */
  quantity: number;
  price: number;
  bestBefore?: string;
  updatedAt: string;
  active: boolean;
  note?: string;
  lines: { amount: number }[];
  /** The context of the demo list (`?group=`): `a` or `b`. */
  group: string;
}

export const DEMO_PATH = '/api/v1/demo/items';
export const DEMO_EXPORT_PATH = '/api/v1/demo/export';
export const DEMO_FIELDS_PATH = '/api/v1/demo/fields';
export const DEMO_CATEGORIES_PATH = '/api/v1/demo/categories';
export const CATEGORIES = ['Dairy', 'Fruit', 'Bakery'] as const;
/** Field the server reports although no form shows it (goes to the form's message). */
export const UNSHOWN_FIELD_TRIGGER = 'server-only';
export const TAKEN_NAME = 'Taken';
/** An item the server refuses to delete (422, like a key in use). */
export const IN_USE_NAME = 'In use';

export function demoItem(id: number, overrides: Partial<DemoItem> = {}): DemoItem {
  return {
    id, version: 0, name: `Item ${String(id).padStart(2, '0')}`, category: CATEGORIES[id % CATEGORIES.length] as string,
    quantity: id * 1.5, price: id + 0.99, bestBefore: `2026-12-${String((id % 28) + 1).padStart(2, '0')}`,
    updatedAt: '2026-12-18T09:05:00Z', active: id % 2 === 0, note: '', lines: [{ amount: 1 }, { amount: 2 }],
    group: 'a', ...overrides,
  };
}

/** German and English texts of the demo feature (delivered by the FakeServer like shipped texts). */
export const DEMO_TEXTS = {
  en: {
    'web.demo.title': 'Demo items', 'web.demo.search': 'Search items', 'web.demo.name': 'Name',
    'web.demo.category': 'Category', 'web.demo.quantity': 'Quantity', 'web.demo.price': 'Price',
    'web.demo.bestBefore': 'Best before', 'web.demo.updatedAt': 'Changed', 'web.demo.active': 'Active',
    'web.demo.activeYes': 'Active only', 'web.demo.activeNo': 'Inactive only', 'web.demo.note': 'Note',
    'web.demo.new': 'New item', 'web.demo.edit': 'Edit item', 'web.demo.amount': 'Amount {0}',
    'web.demo.delete': 'Delete', 'web.demo.lines': 'Amounts', 'web.demo.addLine': 'Add amount',
    'web.demo.removeLine': 'Remove amount {0}', 'web.demo.moveUp': 'Move amount {0} up',
    'web.demo.categories': 'Categories', 'web.demo.quantityRange': 'Quantity range',
    'web.demo.storeOrder': 'Order of the store', 'web.demo.otherStore': 'Other store',
    'web.demo.resetOrder': 'Back to the default order', 'web.demo.logo': 'New logo',
  },
  de: {
    'web.demo.title': 'Demo-Einträge', 'web.demo.search': 'Einträge suchen', 'web.demo.name': 'Name',
    'web.demo.category': 'Kategorie', 'web.demo.quantity': 'Menge', 'web.demo.price': 'Preis',
    'web.demo.bestBefore': 'Mindestens haltbar bis', 'web.demo.updatedAt': 'Geändert', 'web.demo.active': 'Aktiv',
    'web.demo.activeYes': 'Nur aktive', 'web.demo.activeNo': 'Nur inaktive', 'web.demo.note': 'Notiz',
    'web.demo.new': 'Neuer Eintrag', 'web.demo.edit': 'Eintrag bearbeiten', 'web.demo.amount': 'Menge {0}',
    'web.demo.delete': 'Löschen', 'web.demo.lines': 'Mengen', 'web.demo.addLine': 'Menge hinzufügen',
    'web.demo.removeLine': 'Menge {0} entfernen', 'web.demo.moveUp': 'Menge {0} nach oben',
    'web.demo.categories': 'Kategorien', 'web.demo.quantityRange': 'Mengenbereich',
    'web.demo.storeOrder': 'Reihenfolge des Ladens', 'web.demo.otherStore': 'Anderer Laden',
    'web.demo.resetOrder': 'Zurück zur Standardreihenfolge', 'web.demo.logo': 'Neues Logo',
  },
};

export interface DemoQuery {
  page: number;
  size: number;
  sort: string[];
  q?: string;
  category?: string;
  active?: boolean;
  from?: string;
  to?: string;
  note?: string;
  categories?: string[];
  minQuantity?: string;
  maxQuantity?: string;
  group?: string;
  id?: string;
}

export type DemoChange = Partial<Omit<DemoItem, 'id' | 'version' | 'updatedAt'>> & { version?: number };

/** The demo feature's client: the generated client's transport (cookies, CSRF, Accept-Language) with own paths. */
export const demoApi = {
  list: (query: DemoQuery, signal?: AbortSignal, headers: Record<string, string> = {}) =>
    call(client.get<{ 200: Page<DemoItem> }>({ url: DEMO_PATH, query: { ...query }, signal, headers })),
  /** The server's own export (W21.1): a text. */
  file: async (query: DemoQuery, signal?: AbortSignal, headers: Record<string, string> = {}) =>
    (await callForText(client.get<{ 200: string }>({ url: DEMO_EXPORT_PATH, query: { ...query }, signal, headers,
      parseAs: 'text' }))).text,
  categories: () => call(client.get<{ 200: string[] }>({ url: DEMO_CATEGORIES_PATH })),
  get: (id: number) => call(client.get<{ 200: DemoItem }>({ url: `${DEMO_PATH}/${id}` })),
  patch: (id: number, body: DemoChange) => call(client.patch<{ 200: DemoItem }>({
    url: `${DEMO_PATH}/${id}`, body, headers: { 'Content-Type': 'application/json' },
  })),
  /** The server rejects every field it gets (`/demo/fields`): proves that each field component shows an error. */
  checkFields: (body: Record<string, unknown>) => call(client.post<{ 200: unknown }>({
    url: DEMO_FIELDS_PATH, body, headers: { 'Content-Type': 'application/json' },
  })),
  remove: (id: number, headers: Record<string, string>) => call(client.delete<{ 204: undefined }>({
    url: `${DEMO_PATH}/${id}`, headers,
  })),
  create: (body: DemoChange) => call(client.post<{ 201: DemoItem }>({
    url: DEMO_PATH, body, headers: { 'Content-Type': 'application/json' },
  })),
};

type Comparable = string | number | boolean;

function compare(left: Comparable | undefined, right: Comparable | undefined): number {
  if (left === right) {
    return 0;
  }
  if (left === undefined) {
    return -1;
  }
  if (right === undefined) {
    return 1;
  }
  return left < right ? -1 : 1;
}

function filtered(items: readonly DemoItem[], params: URLSearchParams): DemoItem[] {
  const q = params.get('q')?.toLowerCase();
  const category = params.get('category');
  const active = params.get('active');
  const from = params.get('from');
  const to = params.get('to');
  const categories = params.getAll('categories');
  const min = params.get('minQuantity');
  const max = params.get('maxQuantity');
  const group = params.get('group');
  const id = params.get('id');
  return items.filter((item) => (q === undefined || item.name.toLowerCase().includes(q))
    && (categories.length === 0 || categories.includes(item.category))
    && (min === null || item.quantity >= Number(min)) && (max === null || item.quantity <= Number(max))
    && (group === null || item.group === group)
    && (id === null || String(item.id) === id)
    && (category === null || item.category === category)
    && (active === null || String(item.active) === active)
    && (from === null || (item.bestBefore ?? '') >= from)
    && (to === null || (item.bestBefore !== undefined && item.bestBefore <= to)));
}

function sorted(items: DemoItem[], params: URLSearchParams): DemoItem[] {
  const [field, direction] = (params.get('sort') ?? 'id,asc').split(',') as [keyof DemoItem, string];
  const sign = direction === 'desc' ? -1 : 1;
  return items.sort((left, right) => sign * compare(left[field] as Comparable, right[field] as Comparable)
    || left.id - right.id);
}

function fieldErrors(change: DemoChange): { field: string; code: string; message: string }[] {
  const errors = [];
  if (change.name === TAKEN_NAME) {
    errors.push({ field: 'name', code: 'NAME_NOT_UNIQUE', message: 'This name is already taken.' });
  }
  (change.lines ?? []).forEach((line, index) => {
    if (line.amount < 0) {
      errors.push({ field: `lines[${index}].amount`, code: 'MIN', message: 'Must not be negative.' });
    }
  });
  if (change.note === UNSHOWN_FIELD_TRIGGER) {
    errors.push({ field: 'internalCode', code: 'INVALID', message: 'The internal code is invalid.' });
  }
  return errors;
}

/** Installs the demo resource on a fake server; the returned list is the server's data (tests may change it). */
export function installDemoServer(server: FakeServer, items: DemoItem[]): DemoItem[] {
  server.extraTexts = DEMO_TEXTS;
  const byId = (match: RegExpExecArray) => items.find((item) => item.id === Number(match[1]));
  server.on('GET', DEMO_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const page = Number(params.get('page') ?? 0);
    const size = Number(params.get('size') ?? 50);
    const all = sorted(filtered(items, params), params);
    return jsonResponse({ content: all.slice(page * size, (page + 1) * size), page, size, totalElements: all.length });
  });
  server.on('GET', DEMO_EXPORT_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    return new Response(sorted(filtered(items, params), params).map(({ name }) => `${name}\r\n`).join(''),
      { headers: { 'Content-Type': 'text/csv;charset=UTF-8' } });
  });
  server.on('GET', DEMO_CATEGORIES_PATH, () => jsonResponse([...CATEGORIES]));
  const ITEM = /^\/api\/v1\/demo\/items\/(\d+)$/;
  server.on('GET', ITEM, (_request, match) => {
    const item = byId(match);
    return item === undefined ? problemResponse(404, 'NOT_FOUND', 'Not found') : jsonResponse(item);
  });
  server.on('PATCH', ITEM, async (request, match) => {
    const item = byId(match);
    const change = await request.json() as DemoChange;
    if (item === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (change.version !== item.version) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
    }
    const errors = fieldErrors(change);
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    Object.assign(item, change, { version: item.version + 1 });
    return jsonResponse(item);
  });
  server.on('DELETE', ITEM, (request, match) => {
    const item = byId(match);
    if (item === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (request.headers.get('If-Match') !== `"${item.version}"`) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
    }
    if (item.name === IN_USE_NAME) {
      return problemResponse(422, 'ITEM_IN_USE', `“${item.name}” is still used by 3 bookings.`);
    }
    items.splice(items.indexOf(item), 1);
    return new Response(null, { status: 204 });
  });
  server.on('POST', DEMO_FIELDS_PATH, async (request) => {
    const body = await request.json() as Record<string, unknown>;
    return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: Object.keys(body)
      .map((field) => ({ field, code: 'INVALID', message: `Rejected: ${field}` })) });
  });
  server.on('POST', DEMO_PATH, async (request) => {
    const change = await request.json() as DemoChange;
    const errors = fieldErrors(change);
    if (errors.length > 0) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors });
    }
    const created = demoItem(Math.max(0, ...items.map((item) => item.id)) + 1, { ...change, version: 0 });
    items.push(created);
    return jsonResponse(created, { status: 201 });
  });
  return items;
}
