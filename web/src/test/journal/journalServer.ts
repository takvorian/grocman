import type {
  BookingTypeResponse, JournalRowResponse, JournalTotalResponse, JournalTotalsResponse, JournalUserResponse, Permission,
  StockBookingResponse, StockTransactionResponse, UnitRef,
} from '@/api';
import { BOOKING_SOURCES, BOOKING_TYPES } from '@/shared/i18n/dynamicKeys';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { invalid, problem, problemWith, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { COOKED, GRAM, MILLILITRE } from '@/test/stock/stockServer';

/**
 * Test support only: the journal of the backend (JournalListFilter, StockJournalImpl, JournalPart, JournalExportService,
 * ReversalService, BookingRequests) as a stand-in for `FakeServer`: which rows a filter leaves, what counts in the sums, the
 * form of the parameters, what can be reversed and the order of the refusals. Works on the products, keys and locations of
 * their servers, which are installed before it.
 */
export const JOURNAL_PATH = '/api/v1/stock-transactions';
export const TOTALS_PATH = `${JOURNAL_PATH}/totals`;
export const EXPORT_PATH = `${JOURNAL_PATH}/export`;
export const USERS_PATH = `${JOURNAL_PATH}/users`;
export const BOOKING_TYPES_PATH = '/api/v1/booking-types';
export const transactionPath = (id: number): string => `${JOURNAL_PATH}/${id}`;
export const reversalPath = (id: number): string => `${JOURNAL_PATH}/${id}/reversal`;

type Row = StockBookingResponse;
export interface JournalState {
  /** In the order in which they were booked. */
  transactions: StockTransactionResponse[];
  users: JournalUserResponse[];
  /** How reversals are set up (FM-BK-4). */
  reversal: BookingTypeResponse;
  /** Keys of the key type of reversals that are not active any more. */
  inactiveKeys: number[];
  /** `JournalExportService.MAX_ROWS`. */
  maxExportRows: number;
  /** The answers of the keys used so far (D54). */
  answers: Map<string, { request: string; body: unknown }>;
}

const MILK = { id: 1, name: 'Milk' };
const FLOUR = { id: 2, name: 'Flour' };
const CHEESE = { id: 3, name: 'Cheese' };
const FRIDGE = { id: 1, name: 'Fridge' };
const THAWED = { id: 8, name: 'thawed', color: '#2A7FB8' };
const PANTRY = { id: 3, name: 'Pantry' };
const MILK_DATES = { dueDateOld: '2026-12-29', dueDateNew: '2026-12-29' };
const PACK: UnitRef = { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2, kind: 'PACKAGE' };

export const bookedRow = (id: number, stockEntryId: number, product: Row['product'], unit: UnitRef, more: Partial<Row>): Row =>
  ({ id, stockEntryId, product, unit, entryCreated: false, amount: 0, amountNew: 0, locationTo: PANTRY, openedNew: false,
    ...(more.entryCreated === true ? {} : { openedOld: false, locationFrom: more.locationTo ?? PANTRY }), ...more });

/** StockViews.row: a part taken out of another entry; what it was before is what that entry was, but for the amount. */
const partOfEntry = (more: Partial<Row>): Partial<Row> => ({ entryCreated: true, openedOld: false, locationFrom: PANTRY, ...more });

export const booked = (id: number, type: StockTransactionResponse['type'], occurredAt: string, rows: Row[],
  more: Partial<StockTransactionResponse> = {}): StockTransactionResponse =>
  ({ id, type, source: 'WEB', occurredAt, createdAt: occurredAt, userId: 1, userName: 'Alex Example', rows, ...more });

/**
 * Nine bookings of December 2026: 503, 504 and 508 have two rows, 505 was reversed by 507, 502 is blocked by 509. The booking 502
 * happened on December 22nd in UTC and on the 23rd in Berlin.
 */
export function journalHousehold(): JournalState {
  return {
    transactions: [
      booked(501, 'PURCHASE', '2026-12-20T09:00:00Z', [bookedRow(1, 101, MILK, MILLILITRE, { entryCreated: true, amount: 1000,
        amountNew: 1000, enteredAmount: 1, enteredUnit: PACK, locationTo: FRIDGE, value: 1.19, dueDateNew: '2026-12-29' })],
      { key: { id: 11, name: 'Weekly shopping', color: '#2E7D32' }, createdAt: '2026-12-21T18:00:00Z', note: 'From the market' }),
      booked(502, 'CONSUME', '2026-12-22T23:30:00Z', [bookedRow(2, 101, MILK, MILLILITRE, { amount: -200, amountOld: 1000,
        amountNew: 800, enteredAmount: 0.2, enteredUnit: PACK, locationTo: FRIDGE, value: -0.24, ...MILK_DATES })], { userId: 2, userName: 'Kim' }),
      booked(503, 'TRANSFER', '2026-12-24T10:00:00Z', [
        bookedRow(3, 103, FLOUR, GRAM, { amount: -250, amountOld: 1250, amountNew: 1000 }),
        bookedRow(4, 104, FLOUR, GRAM, partOfEntry({ amount: 250, amountNew: 250, locationTo: FRIDGE, dueDateOld: '2027-01-17',
          dueDateNew: '2027-06-26', chillFromOld: '2027-01-10' }))]),
      booked(504, 'MERGE', '2026-12-24T11:00:00Z', [
        bookedRow(5, 105, CHEESE, GRAM, { amount: 300, amountOld: 200, amountNew: 500 }),
        bookedRow(6, 106, CHEESE, GRAM, { amount: -300, amountOld: 300, amountNew: 0 })]),
      booked(505, 'SPOIL', '2026-12-25T08:00:00Z', [bookedRow(7, 105, CHEESE, GRAM, { amount: -50, amountOld: 500, amountNew: 450 })],
        { key: { id: 32, name: 'Mould', color: '#6B8E23' }, reversedByTransactionId: 507 }),
      booked(506, 'INVENTORY', '2026-12-25T09:00:00Z', [bookedRow(8, 103, FLOUR, GRAM, { amount: 20, amountOld: 1000, amountNew: 1020,
        enteredAmount: 1.02, enteredUnit: { id: 2, name: 'Kilogram', namePlural: 'Kilograms', abbreviation: 'kg', decimals: 3, kind: 'WEIGHT' },
        dueDateOld: '2027-01-02' })], { source: 'API', referenceType: 'STOCKTAKING', referenceId: 4 }),
      booked(507, 'REVERSAL', '2026-12-25T10:00:00Z', [bookedRow(9, 105, CHEESE, GRAM, { amount: 50, amountOld: 450, amountNew: 500 })],
        { reversesTransactionId: 505 }),
      booked(508, 'STATE_CHANGE', '2026-12-26T12:00:00Z', [
        bookedRow(10, 104, FLOUR, GRAM, { amount: -100, amountOld: 250, amountNew: 150, enteredAmount: 100, enteredUnit: GRAM,
          locationTo: FRIDGE, stateFrom: THAWED, stateTo: THAWED, dueDateOld: '2027-06-26', dueDateNew: '2027-06-26' }),
        bookedRow(11, 107, FLOUR, GRAM, partOfEntry({ amount: 180, amountNew: 180, enteredAmount: 180, enteredUnit: GRAM, // the result, as `StateChangeService.Plan`
          locationFrom: FRIDGE, locationTo: FRIDGE, stateFrom: THAWED, stateTo: COOKED, dueDateOld: '2027-06-26' }))]),
      booked(509, 'CONSUME', '2026-12-27T07:15:30.123456Z', [bookedRow(12, 101, MILK, MILLILITRE, { amount: -100, amountOld: 800,
        amountNew: 700, locationTo: FRIDGE, ...MILK_DATES })], { source: 'ANDROID', userId: 9, referenceType: 'RECIPE_STEP', referenceId: 3 }),
    ].map((transaction) => {
      if (transaction.userId === 9) {
        delete transaction.userName; // the user was deleted
      }
      return transaction;
    }),
    users: [{ id: 1, name: 'Alex Example' }, { id: 2, name: 'Kim' }, { id: 9 }],
    reversal: { bookingType: 'REVERSAL', keyType: { id: 9, name: 'Reversal reason' }, required: false,
      keys: [{ id: 97, name: 'Typing error', color: '#112233', isDefault: true },
        { id: 98, name: 'Wrong product', color: '#445566', isDefault: false }] },
    inactiveKeys: [96], maxExportRows: 10_000, answers: new Map(),
  };
}

/** FM-BK-3 (StockTransactionRepository.findBlocking): the later bookings on the same entries that still count, oldest first. */
function blocking(state: JournalState, { id, rows }: StockTransactionResponse): StockTransactionResponse[] {
  const entries = new Set(rows.map(({ stockEntryId }) => stockEntryId));
  return state.transactions.filter((other) => other.id > id && other.type !== 'REVERSAL' && other.reversedByTransactionId === undefined
    && other.rows.some(({ stockEntryId }) => entries.has(stockEntryId)));
}

function rowsOf(state: JournalState): JournalRowResponse[] {
  return state.transactions.flatMap((transaction) => {
    const { id, rows, ...head } = transaction;
    const reversal = state.transactions.find((other) => other.id === head.reversedByTransactionId);
    return rows.map((booking): JournalRowResponse => ({ ...head, id: booking.id, transactionId: id, transactionRows: rows.length, booking,
      ...(reversal === undefined ? {} : { reversedAt: reversal.occurredAt }),
      reversible: !isImported(head.source) && head.type !== 'REVERSAL' && reversal === undefined && blocking(state, transaction).length === 0 }));
  });
}

const FILTERS = ['from', 'before', 'type', 'keyId', 'productId', 'locationId', 'userId', 'source', 'reversed',
  'reversal', 'transactionId'];
const PAGING = ['page', 'size', 'sort'];
const SCALE = 10_000;
const rounded = (value: number): number => Math.round(value * SCALE) / SCALE;
/** To the microsecond, which `Date` does not know. */
const instantKey = (instant: string): string => {
  const [seconds = '', fraction = ''] = new Date(instant).toISOString().split('.');
  return `${seconds}.${(/\.(\d+)/.exec(instant)?.[1] ?? fraction.replace('Z', '')).padEnd(6, '0')}`;
};

/**
 * JournalListFilter.requireUsable and Spring's conversions: 400 with every parameter in a form that is not read. Stricter than the
 * backend, which ignores a parameter it does not declare: a page that sent one would get other rows than it asked for.
 */
function violationsOf(params: URLSearchParams, allowed: readonly string[]): Violation[] {
  const isBad = (name: string): boolean => {
    const values = params.getAll(name);
    const [value = ''] = values;
    if (!allowed.includes(name) || values.some((one) => one.trim() !== one || one === '')) {
      return true;
    }
    if (name === 'type') {
      return values.flatMap((one) => one.split(',')).some((one) => !BOOKING_TYPES.some((type) => type === one));
    }
    return values.length > 1 || (name === 'source' && !BOOKING_SOURCES.some((source) => source === value))
      || (name.startsWith('revers') && !['true', 'false'].includes(value)) || (name.endsWith('Id') && !/^\d+$/.test(value))
      || ((name === 'from' || name === 'before') && Number.isNaN(Date.parse(value)));
  };
  const bad: Violation[] = [...new Set(params.keys())].filter((name) => name !== 'sort' || !allowed.includes(name)).filter(isBad)
    .map((field) => ({ field, code: 'INVALID' }));
  bad.push(...ordersOf(params).filter(({ field }) => !Object.hasOwn(SORT_KEYS, field))
    .map(({ field }) => ({ field: 'sort', code: 'NOT_SORTABLE', args: [field] })));
  const [from, before] = [params.get('from'), params.get('before')];
  return bad.length > 0 || from === null || before === null || instantKey(from) <= instantKey(before) ? bad
    : [{ field: 'before', code: 'PERIOD_REVERSED' }];
}

/** StockJournalImpl.matching. */
function matching(state: JournalState, params: URLSearchParams): JournalRowResponse[] {
  const types = params.getAll('type').flatMap((value) => value.split(','));
  const is = (name: string, value: unknown): boolean => !params.has(name) || params.get(name) === String(value);
  const [from, before] = [params.get('from'), params.get('before')];
  return rowsOf(state).filter((row) => (from === null || instantKey(row.occurredAt) >= instantKey(from))
    && (before === null || instantKey(row.occurredAt) < instantKey(before))
    && (types.length === 0 || types.includes(row.type))
    && is('keyId', row.key?.id) && is('userId', row.userId) && is('source', row.source) && is('productId', row.booking.product.id)
    && is('transactionId', row.transactionId)
    && (is('locationId', row.booking.locationFrom?.id) || is('locationId', row.booking.locationTo.id))
    && is('reversed', row.reversedByTransactionId !== undefined) && is('reversal', row.reversesTransactionId !== undefined));
}

type Part = 'receipts' | 'consumption' | 'spoilage' | 'increase' | 'decrease';
/** JournalPart.of. */
function partOf({ type, booking: { entryCreated, amount } }: JournalRowResponse): Part | undefined {
  switch (type) {
    case 'PURCHASE':
    case 'PRODUCE':
      return 'receipts';
    case 'CONSUME':
      return 'consumption';
    case 'SPOIL':
      return 'spoilage';
    case 'INVENTORY':
      return entryCreated ? 'receipts' : amount > 0 ? 'increase' : amount < 0 ? 'decrease' : undefined;
    default:
      return undefined;
  }
}

function totalOf(rows: readonly JournalRowResponse[], part: Part): JournalTotalResponse {
  const counted = rows.filter((row) => row.reversedByTransactionId === undefined && partOf(row) === part).map(({ booking }) => booking);
  const units = [...new Map(counted.map(({ unit }) => [unit.id, unit])).values()] // JournalService: the names as they are, then the ids
    .sort((left, right) => (left.name === right.name ? left.id - right.id : left.name < right.name ? -1 : 1));
  return {
    amounts: units.map((unit) => ({ unit, amount: rounded(Math.abs(counted.filter((row) => row.unit.id === unit.id)
      .reduce((sum, { amount }) => sum + amount, 0))) })),
    rowsWithoutPrice: counted.filter(({ value }) => value === undefined).length,
    value: rounded(Math.abs(counted.reduce((sum, { value = 0 }) => sum + value, 0))),
  };
}

function totalsOf(rows: readonly JournalRowResponse[]): JournalTotalsResponse {
  return { receipts: totalOf(rows, 'receipts'), consumption: totalOf(rows, 'consumption'), spoilage: totalOf(rows, 'spoilage'),
    corrections: { increase: totalOf(rows, 'increase'), decrease: totalOf(rows, 'decrease') } };
}

const SORT_KEYS = {
  occurredAt: ({ occurredAt }: JournalRowResponse) => instantKey(occurredAt),
  createdAt: ({ createdAt }: JournalRowResponse) => instantKey(createdAt),
  type: ({ type }: JournalRowResponse) => type,
  product: ({ booking }: JournalRowResponse) => comparisonKey(booking.product.name),
  amount: ({ booking }: JournalRowResponse) => booking.amount,
  location: ({ booking }: JournalRowResponse) => comparisonKey(booking.locationTo.name),
  source: ({ source }: JournalRowResponse) => source,
  id: ({ id }: JournalRowResponse) => id,
};
/** JournalController.LATEST_FIRST. */
const DEFAULT_SORT = ['occurredAt,desc', 'id,desc'];

/** Paging.toSort: every field asked for, each with its direction, and `id` last. */
function ordersOf(params: URLSearchParams): { field: string; sign: number }[] {
  const asked = params.getAll('sort');
  const tokens = (asked.length === 0 ? DEFAULT_SORT : asked).flatMap((value) => value.split(','));
  const orders = tokens.flatMap((field, index) => (['asc', 'desc'].includes(field) ? []
    : [{ field, sign: tokens[index + 1] === 'desc' ? -1 : 1 }]));
  return orders.some(({ field }) => field === 'id') ? orders : [...orders, { field: 'id', sign: 1 }];
}

function sorted(rows: readonly JournalRowResponse[], params: URLSearchParams): JournalRowResponse[] {
  const orders = ordersOf(params);
  return [...rows].sort((left, right) => orders.reduce((result, { field, sign }) => {
    const keyOf = SORT_KEYS[field as keyof typeof SORT_KEYS];
    const [a, b] = [keyOf(left), keyOf(right)];
    return result || (a < b ? -sign : a > b ? sign : 0);
  }, 0));
}

function pageOf(rows: readonly JournalRowResponse[], params: URLSearchParams): Response {
  const [number, size] = [Number(params.get('page') ?? 0), Number(params.get('size') ?? 50)];
  return jsonResponse({ content: sorted(rows, params).slice(number * size, (number + 1) * size), page: number, size,
    totalElements: rows.length });
}

/** FM-IMP-3: what an import booked is corrected, never reversed. */
const isImported = (source: JournalRowResponse['source']): boolean => source === 'IMPORT' || source === 'IMPORT_STOCK';

/** ReversalService: existence, key, then what cannot be reversed; the last says which later bookings are in the way. */
function reverse(state: JournalState, id: number, body: { keyId?: number; note?: string }): Response {
  const undone = state.transactions.find((transaction) => transaction.id === id);
  if (undone === undefined) {
    return problem(404, 'NOT_FOUND');
  }
  const key = state.reversal.keys.find((one) => one.id === body.keyId);
  if (key === undefined && (body.keyId !== undefined || state.reversal.required)) {
    return invalid({ field: 'keyId', code: body.keyId === undefined ? 'REQUIRED'
      : state.inactiveKeys.includes(body.keyId) ? 'REFERENCE_INACTIVE' : 'UNKNOWN_ID' });
  }
  if (isImported(undone.source)) {
    return problem(422, 'REVERSAL_IMPORTED');
  }
  if (undone.type === 'REVERSAL') {
    return problem(422, 'REVERSAL_NOT_REVERSIBLE');
  }
  if (undone.reversedByTransactionId !== undefined) {
    return problem(409, 'ALREADY_REVERSED');
  }
  const later = blocking(state, undone);
  if (later.length > 0) {
    return jsonResponse({ type: 'about:blank', status: 422, code: 'REVERSAL_BLOCKED', instance: '/test',
      detail: serverText('server.error.REVERSAL_BLOCKED'),
      blockedBy: later.map(({ id: other, type, occurredAt }) => ({ id: other, type, occurredAt })) },
    { status: 422, headers: { 'Content-Type': 'application/problem+json' } });
  }
  const now = new Date().toISOString();
  const reversal = booked(Math.max(...state.transactions.map((one) => one.id)) + 1, 'REVERSAL', now, undone.rows.map((row) => ({
    id: row.id + 1000, stockEntryId: row.stockEntryId, product: row.product, unit: row.unit, entryCreated: false, amount: 0 - row.amount,
    amountOld: row.amountNew, amountNew: row.amountOld ?? 0, openedOld: row.openedNew,
    locationFrom: row.locationTo, locationTo: row.locationFrom ?? row.locationTo, openedNew: row.openedOld ?? row.openedNew,
    ...(row.value === undefined ? {} : { value: 0 - row.value }),
  })), { reversesTransactionId: id, ...(key === undefined ? {} : { key: { id: key.id, name: key.name, color: key.color } }),
    ...(body.note === undefined ? {} : { note: body.note }) });
  undone.reversedByTransactionId = reversal.id;
  state.transactions.push(reversal);
  return jsonResponse({ transaction: reversal, entries: [] });
}

const NOTE_MAX_LENGTH = 500;
const UUID_FORMAT = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

/** D54: a key of its own for each request; the first answer again for the same one. */
async function once(state: JournalState, request: Request, answer: (body: never) => Response): Promise<Response> {
  const text = await request.text();
  const { note } = JSON.parse(text) as { note?: string };
  if (note !== undefined && note.length > NOTE_MAX_LENGTH) {
    return invalid({ field: 'note', code: 'SIZE', args: [String(NOTE_MAX_LENGTH), '0'] });
  }
  const used = (request.headers.get('Idempotency-Key') ?? '').trim().toLowerCase();
  if (!UUID_FORMAT.test(used)) {
    return invalid({ field: 'Idempotency-Key', code: used === '' ? 'REQUIRED' : 'INVALID' });
  }
  const sent = `${new URL(request.url).pathname} ${text}`;
  const before = state.answers.get(used);
  if (before !== undefined) {
    return before.request === sent ? jsonResponse(before.body) : problem(409, 'IDEMPOTENCY_KEY_REUSED');
  }
  const response = answer(JSON.parse(text) as never);
  if (response.ok) {
    state.answers.set(used, { request: sent, body: await response.clone().json() });
  }
  return response;
}

export function installJournalServer(server: FakeServer, state: JournalState): JournalState {
  const holds = (...permissions: Permission[]): boolean =>
    permissions.some((permission) => server.user?.permissions.includes(permission) === true);
  /** Read by who may see the stock or the journal, with parameters in the form the backend reads. */
  const read = (allowed: readonly string[], answer: (params: URLSearchParams) => Response) => (request: Request): Response => {
    if (!holds('STOCK_READ', 'JOURNAL_READ')) {
      return problem(403, 'FORBIDDEN');
    }
    const params = new URL(request.url).searchParams;
    const violations = violationsOf(params, allowed);
    return violations.length > 0 ? invalid(...violations) : answer(params);
  };
  server.on('GET', JOURNAL_PATH, read([...FILTERS, ...PAGING], (params) => pageOf(matching(state, params), params)));
  server.on('GET', TOTALS_PATH, read(FILTERS, (params) => jsonResponse(totalsOf(matching(state, params)))));
  server.on('GET', EXPORT_PATH, read([...FILTERS, 'sort'], (params) => {
    const rows = matching(state, params);
    if (rows.length > state.maxExportRows) {
      return problemWith(422, 'JOURNAL_EXPORT_TOO_LARGE', String(state.maxExportRows));
    }
    return new Response(sorted(rows, params).map(({ id, type }) => `${id};${type}\r\n`).join(''),
      { headers: { 'Content-Type': 'text/csv;charset=UTF-8' } });
  }));
  server.on('GET', USERS_PATH, read([], () => jsonResponse(state.users)));
  server.on('GET', /^\/api\/v1\/stock-transactions\/(\d+)$/, (request, match) => read([], () => {
    const found = state.transactions.find(({ id }) => id === Number(match[1]));
    return found === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(found);
  })(request));
  server.on('GET', BOOKING_TYPES_PATH, () => jsonResponse({ content: [state.reversal] }));
  server.on('POST', /^\/api\/v1\/stock-transactions\/(\d+)\/reversal$/, (request, match) => (holds('STOCK_REVERSE')
    ? once(state, request, (body: { keyId?: number; note?: string }) => reverse(state, Number(match[1]), body))
    : problem(403, 'FORBIDDEN')));
  // as the contract (D63): the journal alone does not open these
  for (const path of [LOCATIONS_PATH, PRODUCTS_PATH, ...[MILK, FLOUR, CHEESE].map(({ id }) => `${PRODUCTS_PATH}/${id}`)]) {
    const answer = server.handlerFor('GET', path);
    server.on('GET', path, (request) => (holds('MASTERDATA_READ', 'STOCK_READ') ? answer(request) : problem(403, 'FORBIDDEN')));
  }
  return state;
}
