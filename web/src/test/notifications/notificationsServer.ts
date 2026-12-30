import type {
  BookingTypeResponse, DivisionResponse, NotificationResponse, StockedEntryResponse, StockTransactionResponse, TransferRequest,
} from '@/api';
import { reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { jsonResponse, noContent, problemResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, page, problem, serverText, type Violation } from '@/test/masterData/masterDataServer';
import type { StockedProduct } from '@/test/stock/stockServer';

/**
 * Test support only: the notifications of the backend (NotificationRun, NotificationService, NotificationViews) and the
 * transfers their quick action books (TransferService), as a stand-in for `FakeServer`. As there, a booking changes no
 * notification: `run` compares the stock with them, when the test says so. Installed after the server of the bookings, on whose
 * stock and transactions it works.
 *
 * Not as there: a transfer changes no due date and marks nothing as frozen or thawed (`useDefaults` has no effect), and the
 * `amount`, `unit` and `dueDate` of a line are ignored: it always moves the whole entry, as the quick action does.
 */
export const NOTIFICATIONS = '/api/v1/notifications';
export const TRANSFERS = '/api/v1/stock/transfers';
export const READ = `${NOTIFICATIONS}/read`;
/** NotificationReadRequest. */
export const MAX_READ = 500;

type Type = NotificationResponse['type'];
const TYPES: readonly Type[] = ['TO_CHILL', 'EXPIRING', 'EXPIRED', 'BELOW_MIN'];

interface Stored {
  id: number;
  type: Type;
  productId: number;
  entryId?: number;
  createdAt: string;
  resolvedAt?: string;
}

interface Place {
  id: number;
  name: string;
  type: StockedEntryResponse['locationType'];
  isInactive?: boolean;
}

export interface NotificationState {
  booking: BookingState;
  stored: Stored[];
  read: Set<number>;
  /** Events that no setting switches on for the web, or that the user does not want. */
  off: Set<Type>;
  locations: Place[];
  /** Consume locations by product (FM-CH-4). */
  chillAt: Record<number, number>;
  /** Products that must not be frozen (FM-BK-12). */
  notFreezable: Set<number>;
  /** Keys of the key type of transfers that are not offered any more. */
  inactiveKeys: Set<number>;
  /** The time of the next run. */
  now: string;
}

export function notificationState(booking: BookingState): NotificationState {
  const transfer: BookingTypeResponse = { bookingType: 'TRANSFER', required: false, keys: [] };
  booking.types.push(transfer);
  return { booking, stored: [], read: new Set(), off: new Set(), chillAt: { 3: 1 }, notFreezable: new Set(), inactiveKeys: new Set(),
    now: '2026-12-26T08:00:00Z',
    locations: [{ id: 1, name: 'Fridge', type: 'COOLING' }, { id: 2, name: 'Freezer', type: 'FREEZER' }, { id: 3, name: 'Pantry', type: 'NORMAL' }] };
}

const keyOf = ({ type, productId, entryId }: Pick<Stored, 'type' | 'productId' | 'entryId'>): string => `${type}:${entryId ?? productId}`;

function findEntry({ booking }: NotificationState, id: number | undefined):
  { of: StockedProduct; stocked: StockedEntryResponse; isClosed: boolean } | undefined {
  for (const of of booking.stock.products) {
    const stocked = of.entries.find(({ entry }) => entry.id === id);
    if (stocked !== undefined) {
      return { of, stocked, isClosed: false };
    }
  }
  const closed = booking.closed.get(id ?? 0);
  return closed === undefined ? undefined : { of: closed.of, stocked: closed.entry, isClosed: true };
}

/** NotificationRun: creates what is new and resolves what is no longer so; at the first call everything there is. */
export function run(state: NotificationState): void {
  const events = state.booking.stock.products.flatMap(({ product, statuses, entries }) => [
    ...entries.flatMap(({ entry, statuses: ofEntry }) => TYPES.filter((type) => (ofEntry as string[]).includes(type))
      .map((type) => ({ type, productId: product.id, entryId: entry.id }))),
    ...(statuses.includes('BELOW_MIN') ? [{ type: 'BELOW_MIN' as const, productId: product.id }] : [])]);
  const open = state.stored.filter(({ resolvedAt }) => resolvedAt === undefined);
  open.filter((stored) => !events.some((event) => keyOf(event) === keyOf(stored))).forEach((stored) => {
    stored.resolvedAt = state.now;
  });
  events.filter((event) => !open.some((stored) => keyOf(stored) === keyOf(event))).forEach((event) => {
    state.stored.push({ ...event, id: 1 + state.stored.length, createdAt: state.now });
  });
}

/** NotificationViews: as product and entry are now; without them an open one is `undefined`, a resolved one names neither. */
function view(state: NotificationState, stored: Stored): NotificationResponse | undefined {
  const { id, type, createdAt, resolvedAt, productId, entryId } = stored;
  const of = state.booking.stock.products.find(({ product }) => product.id === productId);
  const found = findEntry(state, entryId);
  if (resolvedAt === undefined && (of === undefined || (entryId !== undefined && found === undefined))) {
    return undefined;
  }
  if (of === undefined) {
    return { id, type, createdAt, read: state.read.has(id), ...(resolvedAt === undefined ? {} : { resolvedAt }) };
  }
  const target = state.locations.find((location) => location.id === state.chillAt[productId] && location.type === 'COOLING');
  const low = of.statuses.includes('BELOW_MIN') ? of.minimumStock : undefined;
  return { id, type, createdAt, read: state.read.has(id), ...(resolvedAt === undefined ? {} : { resolvedAt }),
    product: of.product,
    ...(found === undefined ? {} : { stockEntry: notifiedEntry(found) }),
    ...(type !== 'BELOW_MIN' || low === undefined ? {} : { minimumStock: { ...low, unit: of.unit } }),
    ...(type !== 'TO_CHILL' || resolvedAt !== undefined || target === undefined ? {}
      : { targetLocation: { id: target.id, name: target.name } }) };
}

function notifiedEntry({ stocked: { entry, dueType }, isClosed }: { stocked: StockedEntryResponse; isClosed: boolean }):
  NonNullable<NotificationResponse['stockEntry']> {
  return { id: entry.id, version: entry.version, amount: isClosed ? 0 : entry.stockAmount.amount, unit: entry.stockAmount.unit,
    location: entry.location, ...(entry.dueDate === undefined ? {} : { dueDate: entry.dueDate }), dueType,
    ...(entry.chillFrom === undefined ? {} : { chillFrom: entry.chillFrom }),
    ...(isClosed ? { closedAt: '2026-12-26T12:00:00Z' } : {}) };
}

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

/** BookingRequests: the first answer again for the same request; a refused request leaves nothing behind. */
async function once({ answers }: BookingState, request: Request, answer: (body: TransferRequest) => Response): Promise<Response> {
  const key = (request.headers.get('Idempotency-Key') ?? '').trim().toLowerCase();
  const text = await request.text();
  if (!UUID.test(key)) {
    return invalid({ field: 'Idempotency-Key', code: key === '' ? 'REQUIRED' : 'INVALID' });
  }
  const before = answers.get(key);
  const sentRequest = `${TRANSFERS} ${text}`;
  if (before !== undefined) {
    return before.request === sentRequest ? jsonResponse(before.body) : problem(409, 'IDEMPOTENCY_KEY_REUSED');
  }
  const response = answer(JSON.parse(text) as TransferRequest);
  if (response.ok) {
    answers.set(key, { request: sentRequest, body: await response.clone().json() });
  }
  return response;
}

/** TransferService for whole entries: entries used up, then every other rule together. */
function transfer(state: NotificationState, body: TransferRequest): Response {
  const lines = body.lines.map((line, index) => ({ line, path: `lines[${index}]`, found: findEntry(state, line.stockEntryId) }));
  const closed = lines.filter(({ found }) => found?.isClosed === true);
  if (closed.length > 0) {
    const message = serverText('server.error.STOCK_ENTRY_CLOSED');
    return problemResponse(422, 'STOCK_ENTRY_CLOSED', message, {
      errors: closed.map(({ path }) => ({ field: `${path}.stockEntryId`, code: 'STOCK_ENTRY_CLOSED', message })) });
  }
  const setup = state.booking.types.find(({ bookingType }) => bookingType === 'TRANSFER');
  const violations: Violation[] = [
    ...(setup?.required === true && body.keyId === undefined ? [{ field: 'keyId', code: 'REQUIRED' }] : []),
    ...(body.keyId !== undefined && setup?.keys.some(({ id }) => id === body.keyId) !== true ? [{ field: 'keyId', code: state.inactiveKeys.has(body.keyId) ? 'REFERENCE_INACTIVE' : 'UNKNOWN_ID' }] : []),
    ...lines.filter(({ line, found }, index) => found !== undefined
      && body.lines.findIndex(({ stockEntryId }) => stockEntryId === line.stockEntryId) < index)
      .map(({ path }) => ({ field: `${path}.stockEntryId`, code: 'DUPLICATE' })),
    ...lines.flatMap(({ line, path, found }): Violation[] => {
      const target = state.locations.find(({ id }) => id === line.locationId);
      if (found === undefined) {
        return [{ field: `${path}.stockEntryId`, code: 'UNKNOWN_ID' }];
      }
      if (found.stocked.entry.location.id === line.locationId) {
        return [{ field: `${path}.locationId`, code: 'SAME_LOCATION' }];
      }
      if (target === undefined) {
        return [{ field: `${path}.locationId`, code: 'UNKNOWN_ID' }];
      }
      if (target.isInactive === true) {
        return [{ field: `${path}.locationId`, code: 'REFERENCE_INACTIVE' }];
      }
      return target.type === 'FREEZER' && state.notFreezable.has(found.of.product.id) && line.confirmNotFreezable !== true
        ? [{ field: `${path}.confirmNotFreezable`, code: 'NOT_FREEZABLE' }] : [];
    })];
  if (violations.length > 0) {
    return invalid(...violations);
  }
  const id = 501 + state.booking.transactions.length;
  const time = '2026-12-26T12:00:00Z';
  const transaction: StockTransactionResponse = { id, type: 'TRANSFER', source: 'WEB', occurredAt: time, createdAt: time,
    rows: lines.flatMap(({ line, found }, index) => {
      const target = state.locations.find((location) => location.id === line.locationId);
      if (found === undefined || target === undefined) {
        return [];
      }
      const { entry } = found.stocked;
      const from = entry.location;
      move(state, entry.id, target.id);
      return [{ id: id * 10 + index, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, entryCreated: false,
        amount: 0, amountOld: entry.stockAmount.amount, amountNew: entry.stockAmount.amount, locationFrom: from,
        locationTo: { id: target.id, name: target.name }, openedOld: entry.opened, openedNew: entry.opened }];
    }) };
  state.booking.transactions.push(transaction);
  return jsonResponse({ transaction, entries: lines.flatMap(({ found }) => (found === undefined ? [] : [found.stocked.entry])) } satisfies
    DivisionResponse);
}

/** Another place; whether the entry is to be chilled follows from it (FM-CH-3). */
export function move(state: NotificationState, entryId: number, locationId: number): void {
  const found = findEntry(state, entryId);
  const place = state.locations.find(({ id }) => id === locationId);
  if (found === undefined || place === undefined) {
    throw new Error(`no entry ${entryId} or location ${locationId}`);
  }
  const { stocked } = found;
  stocked.entry.location = { id: place.id, name: place.name };
  stocked.entry.version += 1;
  stocked.locationType = place.type;
  stocked.statuses = [...stocked.statuses.filter((status) => status !== 'TO_CHILL'),
    ...(place.type === 'NORMAL' && stocked.entry.chillFrom !== undefined && stocked.entry.chillFrom <= '2026-12-26'
      ? ['TO_CHILL' as const] : [])];
}

/** NotificationService.markRead: one that does not exist, is read already or is named twice is no error. */
function markRead(state: NotificationState, { ids }: { ids?: (number | null)[] }): Response {
  if (ids === undefined) {
    return invalid({ field: 'ids', code: 'NOT_NULL' });
  }
  const violations: Violation[] = [...(ids.length > MAX_READ ? [{ field: 'ids', code: 'SIZE', args: [String(MAX_READ), '0'] }] : []),
    ...ids.flatMap((id, index) => (id === null ? [{ field: `ids[${index}]`, code: 'NOT_NULL' }] : []))];
  if (violations.length > 0) {
    return invalid(...violations);
  }
  state.stored.filter(({ id }) => ids.includes(id)).forEach(({ id }) => state.read.add(id));
  return noContent();
}

export function installNotificationServer(server: FakeServer, state: NotificationState): NotificationState {
  server.on('GET', NOTIFICATIONS, (request) => {
    const params = new URL(request.url).searchParams;
    const since = params.get('since');
    const shown = state.stored.filter(({ type, id, createdAt, resolvedAt }) => !state.off.has(type)
      && (since === null ? resolvedAt === undefined : createdAt >= since || (resolvedAt ?? '') >= since)
      && (params.get('unread') !== 'true' || !state.read.has(id)))
      .flatMap((stored) => view(state, stored) ?? []);
    if (!params.has('sort')) {
      params.set('sort', 'createdAt,desc');
    }
    // newest first; those of one run in the order of their ids, which the server appends
    return page(shown, params, { createdAt: ({ createdAt }) => createdAt, type: ({ type }) => type }, (shownOne) => shownOne);
  });
  server.on('POST', READ, async (request) => {
    if (server.user?.permissions.includes('STOCK_READ') === false) {
      return problem(403, 'FORBIDDEN');
    }
    return markRead(state, await request.json() as { ids?: (number | null)[] });
  });
  server.on('POST', TRANSFERS, (request) => once(state.booking, request, (body) => transfer(state, body)));
  installReversal(server, state);
  return state;
}

/** ReversalService restores where an entry lay, too; the rest of a reversal is that of the bookings. */
function installReversal(server: FakeServer, state: NotificationState): void {
  const ids = Array.from({ length: 20 }, (_, index) => 501 + index);
  const others = new Map(ids.map((id) => [id, server.handlerFor('POST', reversalOf(id))]));
  server.on('POST', /^\/api\/v1\/stock-transactions\/(\d+)\/reversal$/, async (request, match) => {
    const id = Number(match[1]);
    const undone = state.booking.transactions.find((transaction) => transaction.id === id);
    const wasReversed = undone?.reversedByTransactionId !== undefined;
    const answer = await others.get(id)?.(request) ?? problem(404, 'NOT_FOUND');
    if (answer.ok && !wasReversed) {
      undone?.rows.forEach(({ stockEntryId, locationFrom, locationTo }) => {
        if (locationFrom !== undefined && locationFrom.id !== locationTo.id) {
          move(state, stockEntryId, locationFrom.id);
        }
      });
    }
    return answer;
  });
}
