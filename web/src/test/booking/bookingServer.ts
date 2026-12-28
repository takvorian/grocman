import type {
  BookingTypeResponse, ConsumptionLineRequest, ConsumptionRequest, FieldError, ProductResponse, Shortage, StockBookingResponse,
  StockEntryResponse, StockTransactionResponse, UnitAmount, UnitRef, WithdrawalPreviewLineResponse, WithdrawalResponse,
} from '@/api';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { invalid, page, problem, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { GRAM, MILLILITRE, PIECE, removeEntry, type StockState } from '@/test/stock/stockServer';

/**
 * Test support only: withdrawals and their reversal as the backend answers them (WithdrawalService, BookingRequests,
 * ReversalService) as a stand-in for `FakeServer`: order of the entries (FM-S-4), preview, shortages, the stored answer of an
 * `Idempotency-Key`. Installed after the servers of the stock, the labels and the products, whose data it books on.
 */
export const CONSUMPTIONS = '/api/v1/stock/consumptions';
export const SPOILAGES = '/api/v1/stock/spoilages';
export const ENTRIES = '/api/v1/stock-entries';
export const BOOKING_TYPES = '/api/v1/booking-types';
export const reversalOf = (id: number): string => `/api/v1/stock-transactions/${id}/reversal`;

export const PACK: UnitRef = { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2 };
/** How much of the stock unit one of a unit is, by stock unit and unit. */
const FACTORS: Record<string, number> = { [`${MILLILITRE.id}/${PACK.id}`]: 1000 };
const UNITS = [MILLILITRE, GRAM, PACK, PIECE];

const key = (id: number, name: string, isDefault = false) => ({ id, name, color: '#7A3E8E', isDefault });

export interface BookingState {
  stock: StockState;
  types: BookingTypeResponse[];
  /** What the server knows of a product beyond the household of the products. */
  details: Record<number, Partial<ProductResponse>>;
  transactions: StockTransactionResponse[];
  /** The answers of the keys used so far (D54). */
  answers: Map<string, { request: string; body: unknown }>;
}

export function bookingHousehold(stock: StockState): BookingState {
  return {
    stock, transactions: [], answers: new Map(),
    details: { 1: { quickConsumeAmount: 200, stockUnit: MILLILITRE, purchaseUnit: PACK, dueType: 'USE_BY' }, 2: { stockUnit: GRAM },
      7: { stockUnit: PIECE, purchaseUnit: undefined, consumeUnit: undefined, quickConsumeAmount: undefined } },
    types: [
      { bookingType: 'CONSUME', keyType: { id: 1, name: 'Use' }, required: false, keys: [key(91, 'Eaten', true), key(92, 'Baking')] },
      { bookingType: 'SPOIL', keyType: { id: 2, name: 'Reason' }, required: true, keys: [key(95, 'Mould'), key(96, 'Expired')] },
      { bookingType: 'OPEN', required: false, keys: [] },
    ],
  };
}

const entriesOf = (state: BookingState): StockEntryResponse[] =>
  state.stock.products.flatMap(({ entries }) => entries.map(({ entry }) => entry));

/** FM-S-4: opened, due date (none last), purchase date (none last), id. */
function byUse(left: StockEntryResponse, right: StockEntryResponse): number {
  const keyOf = (entry: StockEntryResponse): string => [entry.opened ? '0' : '1', entry.dueDate ?? '9999', entry.purchasedOn ?? '9999',
    String(entry.id).padStart(9, '0')].join();
  return keyOf(left) < keyOf(right) ? -1 : 1;
}

function refusal(status: number, code: string, args: string[], more: object): Response {
  return jsonResponse({ type: 'about:blank', status, code, detail: serverText(`server.error.${code}`, ...args), instance: '/test', ...more },
    { status, headers: { 'Content-Type': 'application/problem+json' } });
}

const factorOf = (stockUnit: UnitRef, unit: UnitRef): number | undefined =>
  (unit.id === stockUnit.id ? 1 : FACTORS[`${stockUnit.id}/${unit.id}`]);

interface Planned {
  preview: WithdrawalPreviewLineResponse;
  field: string;
}

/** The lines as the server serves them: those that name an entry first. */
function plan(state: BookingState, lines: readonly ConsumptionLineRequest[], isPreview: boolean): Planned[] | Response {
  const all = entriesOf(state);
  const closed = lines.flatMap(({ stockEntryId }, index) => (stockEntryId !== undefined && !all.some(({ id }) => id === stockEntryId)
    ? [{ field: `lines[${index}].stockEntryId`, code: 'STOCK_ENTRY_CLOSED',
      message: serverText('server.error.STOCK_ENTRY_CLOSED') } satisfies FieldError] : []));
  if (closed.length > 0) {
    return refusal(422, 'STOCK_ENTRY_CLOSED', [], { errors: closed });
  }
  const violations: Violation[] = [];
  const left = new Map(all.map((entry) => [entry.id, entry.stockAmount.amount]));
  const planned = lines.map((line, index) => ({ line, index }))
    .sort((a, b) => Number(a.line.stockEntryId === undefined) - Number(b.line.stockEntryId === undefined) || a.index - b.index)
    .map(({ line, index }): Planned | undefined => {
      const named = all.find(({ id }) => id === line.stockEntryId);
      const stocked = state.stock.products.find(({ product }) => product.id === (named?.product.id ?? line.productId));
      if (stocked === undefined) {
        violations.push({ field: `lines[${index}].productId`, code: 'UNKNOWN_ID' });
        return undefined;
      }
      const unit = UNITS.find(({ id, abbreviation }) => [String(id), abbreviation].includes(line.unit ?? ''))
        ?? (line.unit === undefined || line.unit === String(stocked.unit.id) ? stocked.unit : undefined);
      const factor = unit === undefined ? undefined : factorOf(stocked.unit, unit);
      if (factor === undefined || unit === undefined) {
        violations.push({ field: `lines[${index}].unit`, code: 'CONVERSION_NOT_FOUND' });
        return undefined;
      }
      if (named === undefined && line.amount === undefined && !isPreview) {
        violations.push({ field: `lines[${index}].amount`, code: 'REQUIRED' });
      }
      const inStock = (amount: number): UnitAmount => ({ amount, unit: stocked.unit });
      const sources = named !== undefined ? [named]
        : all.filter(({ product, state: of }) => product.id === line.productId && of?.id === line.stateId).sort(byUse);
      const available = sources.reduce((sum, { id }) => sum + (left.get(id) ?? 0), 0);
      const requested = line.amount !== undefined ? line.amount * factor : named?.stockAmount.amount;
      let wanted = requested ?? 0;
      const taken = sources.map((entry) => {
        const before = left.get(entry.id) ?? 0;
        const amount = Math.min(before, wanted);
        wanted -= amount;
        left.set(entry.id, before - amount);
        const { value } = entry;
        return { entry, rest: inStock(before - amount), ...(amount === 0 ? {} : { taken: inStock(amount),
          ...(value === undefined ? {} : { value: Number((value * amount / entry.stockAmount.amount).toFixed(4)) }) }) };
      });
      const elsewhere = named !== undefined ? 0 : all.filter(({ product, state: of }) => product.id === line.productId
        && of?.id !== line.stateId).reduce((sum, { stockAmount }) => sum + stockAmount.amount, 0);
      return { field: `lines[${index}].amount`, preview: {
        product: stocked.product, available: inStock(available), entries: taken,
        ...(line.unit === undefined ? {} : { unit, availableAsEntered: { amount: Number((available / factor).toFixed(4)), unit } }),
        ...(named === undefined ? {} : { stockEntryId: named.id }),
        ...(requested === undefined ? {} : { requested: inStock(requested) }),
        ...(wanted > 0 ? { missing: inStock(wanted) } : {}),
        ...(elsewhere > 0 ? { inOtherStates: inStock(elsewhere) } : {}),
      } };
    });
  return violations.length > 0 ? invalid(...violations) : planned.filter((line) => line !== undefined);
}

function book(state: BookingState, type: 'CONSUME' | 'SPOIL', body: ConsumptionRequest, isPreview: boolean): Response {
  const planned = plan(state, body.lines, isPreview);
  if (planned instanceof Response) {
    return planned;
  }
  const setup = state.types.find(({ bookingType }) => bookingType === type);
  const occurredAt = body.occurredAt ?? '2026-12-26T12:00:00Z';
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: setup?.required ?? false, occurredAt,
      lines: planned.map(({ preview }) => preview) } } satisfies WithdrawalResponse);
  }
  if (setup?.required === true && body.keyId === undefined) {
    return invalid({ field: 'keyId', code: 'REQUIRED' });
  }
  if (Date.parse(occurredAt) > Date.now() + 300_000) {
    return invalid({ field: 'occurredAt', code: 'DATE_IN_FUTURE' });
  }
  const short = planned.filter(({ preview }) => preview.missing !== undefined);
  if (short.length > 0) {
    const code = body.lines.some(({ stockEntryId }) => stockEntryId !== undefined) ? 'STOCK_AMOUNT_EXCEEDED' : 'INSUFFICIENT_STOCK';
    const shortages: Shortage[] = short.map(({ field, preview }) => ({ field, available: preview.available,
      requested: preview.requested ?? preview.available }));
    return refusal(422, code, [], { shortages,
      errors: shortages.map(({ field }) => ({ field, code, message: serverText(`server.validation.${code}`) })) });
  }
  return jsonResponse(carryOut(state, type, body, planned, occurredAt));
}

function carryOut(state: BookingState, type: 'CONSUME' | 'SPOIL', body: ConsumptionRequest, planned: Planned[], occurredAt: string):
  WithdrawalResponse {
  const id = 501 + state.transactions.length;
  const taken = planned.flatMap(({ preview }) => preview.entries).filter((entry) => entry.taken !== undefined);
  const rows = taken.map(({ entry, taken: part, rest }, index): StockBookingResponse => ({
    id: id * 10 + index, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, entryCreated: false,
    amount: -(part?.amount ?? 0), amountOld: entry.stockAmount.amount, amountNew: rest.amount, locationTo: entry.location,
    openedNew: entry.opened,
  }));
  const [only] = body.lines;
  if (rows.length === 1 && body.lines.length === 1 && only?.amount !== undefined) {
    const enteredUnit = UNITS.find((unit) => String(unit.id) === only.unit);
    Object.assign(rows[0] as StockBookingResponse, { enteredAmount: only.amount, ...(enteredUnit === undefined ? {} : { enteredUnit }) });
  }
  const chosen = state.types.flatMap(({ keys }) => keys).find((one) => one.id === body.keyId);
  const transaction: StockTransactionResponse = { id, type, source: 'WEB', occurredAt, createdAt: occurredAt, rows,
    ...(chosen === undefined ? {} : { key: { id: chosen.id, name: chosen.name, color: chosen.color } }),
    ...(body.note === undefined ? {} : { note: body.note }) };
  state.transactions.push(transaction);
  for (const { entry, rest } of taken) {
    if (rest.amount === 0) {
      removeEntry(state.stock, entry.id);
    } else {
      entry.stockAmount = { amount: rest.amount, unit: entry.stockAmount.unit };
      entry.version += 1;
    }
  }
  return { entries: taken.map(({ entry }) => entry), transaction };
}

/** D54: the first answer again for the same request, a refusal for another one; a refused request leaves nothing behind. */
async function once(state: BookingState, request: Request, answer: (body: never) => Response): Promise<Response> {
  const used = request.headers.get('Idempotency-Key');
  const text = await request.text();
  if (used === null) {
    return invalid({ field: 'Idempotency-Key', code: 'REQUIRED' });
  }
  const sentRequest = `${new URL(request.url).pathname} ${text}`;
  const before = state.answers.get(used);
  if (before !== undefined) {
    return before.request === sentRequest ? jsonResponse(before.body) : problem(409, 'IDEMPOTENCY_KEY_REUSED');
  }
  const response = answer(JSON.parse(text) as never);
  if (response.ok) {
    state.answers.set(used, { request: sentRequest, body: await response.clone().json() });
  }
  return response;
}

export function installBookingServer(server: FakeServer, state: BookingState): BookingState {
  server.on('GET', BOOKING_TYPES, () => jsonResponse({ content: state.types }));
  server.on('GET', ENTRIES, (request) => {
    const params = new URL(request.url).searchParams;
    return page(entriesOf(state).filter(({ product }) => String(product.id) === params.get('productId')), params, {
      dueDate: ({ dueDate }) => dueDate ?? '9999' }, (entry) => entry, 'dueDate');
  });
  const products = /^\/api\/v1\/products\/(\d+)$/;
  const detailsOf = async (id: number): Promise<ProductResponse> => ({
    ...await (await original(id)).json() as ProductResponse, ...state.details[id] });
  const read = [1, 2, 3, 4, 5, 6, 7].map((id) => server.handlerFor('GET', `/api/v1/products/${id}`));
  const original = async (id: number): Promise<Response> =>
    read[id - 1]?.(new Request(`http://localhost/api/v1/products/${id}`)) ?? problem(404, 'NOT_FOUND');
  server.on('GET', products, async (_request, match) => {
    const answer = await original(Number(match[1]));
    return answer.ok ? jsonResponse(await detailsOf(Number(match[1]))) : answer;
  });
  const list = server.handlerFor('GET', PRODUCTS_PATH);
  server.on('GET', PRODUCTS_PATH, async (request) => {
    const answer = await (await list(request)).json() as { content: ProductResponse[] };
    return jsonResponse({ ...answer, content: answer.content.map((of) => ({ ...of, ...state.details[of.id] })) });
  });
  const scan = server.handlerFor('GET', SCAN_PATH);
  server.on('GET', SCAN_PATH, async (request) => {
    const answer = await scan(request);
    if (!answer.ok) {
      return answer;
    }
    const { product } = await answer.json() as { product: { id: number } };
    const { id, name, active, stockTracked, stockUnit } = await detailsOf(product.id);
    const isMilk = new URL(request.url).searchParams.get('code') === '4001234567893';
    return jsonResponse({ product: { id, name, active, stockTracked, stockUnit },
      ...(isMilk ? { packageContent: { barcodeId: 11, amount: 1000, unit: MILLILITRE } } : {}) });
  });
  for (const [path, type] of [[CONSUMPTIONS, 'CONSUME'], [SPOILAGES, 'SPOIL']] as const) {
    server.on('POST', path, async (request) => (new URL(request.url).searchParams.get('preview') === 'true'
      ? book(state, type, await request.json() as ConsumptionRequest, true)
      : once(state, request, (body: ConsumptionRequest) => book(state, type, body, false))));
  }
  server.on('POST', /^\/api\/v1\/stock-transactions\/(\d+)\/reversal$/, (request, match) => once(state, request, () => {
    const undone = state.transactions.find(({ id }) => id === Number(match[1]));
    if (undone === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (undone.reversedByTransactionId !== undefined) {
      return problem(409, 'ALREADY_REVERSED');
    }
    const later = state.transactions.filter(({ id, rows }) => id > undone.id
      && rows.some(({ stockEntryId }) => undone.rows.some((row) => row.stockEntryId === stockEntryId)));
    if (later.length > 0) {
      return refusal(422, 'REVERSAL_BLOCKED', [], { blockedBy: later.map(({ id, type, occurredAt }) => ({ id, type, occurredAt })) });
    }
    const id = 501 + state.transactions.length;
    const reversal: StockTransactionResponse = { ...undone, id, type: 'REVERSAL', reversesTransactionId: undone.id };
    undone.reversedByTransactionId = id;
    state.transactions.push(reversal);
    return jsonResponse(reversal);
  }));
  return state;
}

/** Loses the answers to the next requests of a path: the server carries them out, but the connection breaks. */
export function loseAnswers(server: FakeServer, path: string, count = 1, only: (request: Request) => boolean = isBooking): void {
  const answer = server.handlerFor('POST', path);
  let left = count;
  server.on('POST', path, async (request) => {
    const response = await answer(request);
    if (left > 0 && only(request)) {
      left -= 1;
      throw new TypeError('connection lost');
    }
    return response;
  });
}

export const isBooking = (request: Request): boolean => new URL(request.url).searchParams.get('preview') !== 'true';

/** The bookings sent to a path, without the previews. */
export const bookingsTo = (server: FakeServer, path: string): Request[] => server.requestsTo('POST', path).filter(isBooking);
