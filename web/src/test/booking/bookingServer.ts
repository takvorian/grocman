import type {
  BookingResponse, BookingTypeResponse, ConsumptionLineRequest, ConsumptionRequest, FieldError, ProductResponse, Shortage, StockBookingResponse,
  StockEntryResponse, StockTransactionResponse, UnitAmount, UnitRef, WithdrawalPreviewLineResponse, WithdrawalResponse,
} from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { stockOf } from '@/test/stock/figuresServer';
import { invalid, page, problem, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { GRAM, MILLILITRE, PIECE, removeEntry, type StockedProduct, type StockState } from '@/test/stock/stockServer';

/**
 * Test support only: withdrawals and their reversal as the backend answers them (WithdrawalService, BookingRequests,
 * ReversalService) as a stand-in for `FakeServer`: order of the entries (FM-S-4), preview, shortages, the stored answer of an
 * `Idempotency-Key`, the order of the checks and the texts with their arguments. Installed after the servers of the stock, the labels and the products, whose data it books on.
 */
export const CONSUMPTIONS = '/api/v1/stock/consumptions';
export const SPOILAGES = '/api/v1/stock/spoilages';
export const ENTRIES = '/api/v1/stock-entries';
export const BOOKING_TYPES = '/api/v1/booking-types';
export const reversalOf = (id: number): string => `/api/v1/stock-transactions/${id}/reversal`;

export const PACK: UnitRef = { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2, kind: 'PACKAGE' };
/** How much of the stock unit one of a unit is, by stock unit and unit. */
const FACTORS: Record<string, number> = { [`${MILLILITRE.id}/${PACK.id}`]: 1000 };
export const UNITS = [MILLILITRE, GRAM, PACK, PIECE];

const key = (id: number, name: string, isDefault = false) => ({ id, name, color: '#7A3E8E', isDefault });

export interface BookingState {
  stock: StockState;
  types: BookingTypeResponse[];
  /** What the server knows of a product beyond the household of the products. */
  details: Record<number, Partial<ProductResponse>>;
  /** What a product does not have, of what the server of the products says. */
  lacking?: Record<number, readonly (keyof ProductResponse)[]>;
  transactions: StockTransactionResponse[];
  /** The answers of the keys used so far (D54). */
  answers: Map<string, { request: string; body: unknown }>;
  /** The entries used up, which a reversal puts back. */
  closed: Map<number, { of: StockedProduct; entry: StockedProduct['entries'][number] }>;
  /** What an entry was before a booking that changed more than its amount, by transaction and entry: a reversal restores it. */
  contents: Map<string, StockEntryResponse>;
  /**
   * FM-P-4: the barcodes there are, each with how much of the stock unit one of the purchase unit is by it. One without that has
   * no conversion of its own (BarcodeConversions): its content is in the purchase unit (`inPurchaseUnit`), or it has none.
   */
  barcodes: { id: number; productId: number; code: string; content?: number; inPurchaseUnit?: { amount: number; unit: UnitRef } }[];
  /** FM-PR: the prices observed, each per stock unit. */
  prices: { productId: number; barcodeId?: number; store?: { id: number; name: string }; date: string; perUnit: number }[];
}

export function bookingHousehold(stock: StockState): BookingState {
  return {
    stock, transactions: [], answers: new Map(), closed: new Map(), contents: new Map(),
    barcodes: [{ id: 11, productId: 1, code: '4001234567893', content: 1000 }],
    prices: [{ productId: 1, barcodeId: 11, store: { id: 1, name: 'ALDI' }, date: '2026-12-14', perUnit: 0.00119 },
      { productId: 2, date: '2026-12-01', perUnit: 0.001 }],
    details: { 1: { quickConsumeAmount: 200, stockUnit: MILLILITRE, purchaseUnit: PACK, dueType: 'USE_BY' }, 2: { stockUnit: GRAM },
      7: { stockUnit: PIECE, purchaseUnit: undefined, consumeUnit: undefined, quickConsumeAmount: undefined } },
    types: [
      { bookingType: 'CONSUME', keyType: { id: 1, name: 'Use' }, required: false, keys: [key(91, 'Eaten', true), key(92, 'Baking')] },
      { bookingType: 'SPOIL', keyType: { id: 2, name: 'Reason' }, required: true, keys: [key(95, 'Mould'), key(96, 'Expired')] },
      { bookingType: 'PURCHASE', keyType: { id: 3, name: 'Kind' }, required: false, keys: [key(98, 'Weekly shopping', true), key(99, 'Gift')] },
      { bookingType: 'OPEN', required: false, keys: [] },
      { bookingType: 'TRANSFER', keyType: { id: 4, name: 'Transfer reason' }, required: false, keys: [key(88, 'Tidying up')] },
      { bookingType: 'SPLIT', keyType: { id: 4, name: 'Transfer reason' }, required: false, keys: [key(88, 'Tidying up')] },
      { bookingType: 'MERGE', required: false, keys: [] },
      { bookingType: 'STATE_CHANGE', keyType: { id: 6, name: 'State change reason' }, required: false, keys: [key(83, 'For the week')] },
      { bookingType: 'INVENTORY', keyType: { id: 5, name: 'Stocktaking reason' }, required: true, keys: [key(85, 'Counted'), key(86, 'Shrinkage')] },
      { bookingType: 'REVERSAL', required: false, keys: [] },
    ],
  };
}

export const entriesOf = (state: BookingState): StockEntryResponse[] =>
  state.stock.products.flatMap(({ entries }) => entries.map(({ entry }) => entry));

/** FM-S-4: opened, due date (none last), purchase date (none last), id. */
function byUse(left: StockEntryResponse, right: StockEntryResponse): number {
  const keyOf = (entry: StockEntryResponse): string => [entry.opened ? '0' : '1', entry.dueDate ?? '9999', entry.purchasedOn ?? '9999',
    String(entry.id).padStart(9, '0')].join();
  return keyOf(left) < keyOf(right) ? -1 : 1;
}

export function refusal(status: number, code: string, args: string[], more: object): Response {
  return jsonResponse({ type: 'about:blank', status, code, detail: serverText(`server.error.${code}`, ...args), instance: '/test', ...more },
    { status, headers: { 'Content-Type': 'application/problem+json' } });
}

export const factorOf = (stockUnit: UnitRef, unit: UnitRef): number | undefined =>
  (unit.id === stockUnit.id ? 1 : FACTORS[`${stockUnit.id}/${unit.id}`]);

/**
 * The barcode's own conversion of the purchase unit goes before the one of the product
 * (UnitConverter.chooseConversions).
 */
export const factorIn =
  ({ stockUnit, purchaseUnit }: Pick<ProductResponse, 'stockUnit' | 'purchaseUnit'>, unit: UnitRef,
  barcode?: { content?: number }): number | undefined =>
    (barcode?.content !== undefined && unit.id === purchaseUnit?.id && unit.id !== stockUnit.id
  ? barcode.content : factorOf(stockUnit, unit));

/** EnterableUnits.of: what converts, the stock unit first, then consume and purchase unit, then the others by name. */
function enterableUnits(product: ProductResponse, barcode: { content?: number } | undefined): UnitRef[] {
  const own = [product.stockUnit, product.consumeUnit, product.purchaseUnit].filter((unit) => unit !== undefined);
  const byName = [...UNITS].sort((left, right) => (comparisonKey(left.name) < comparisonKey(right.name) ? -1 : 1));
  return [...new Map([...own, ...byName].map((unit) => [unit.id, unit]))
    .values()].filter((unit) => factorIn(product, unit, barcode) !== undefined);
}

interface Planned {
  preview: WithdrawalPreviewLineResponse;
  field: string;
  /** Why the line cannot be booked when something is missing (PlannedWithdrawal.shortage). */
  shortage: FieldError;
  /** How much of the stock unit one of the unit entered is. */
  factor: number;
}

/** 400 with every violated rule of the head (BookingHeads); a preview does not ask for a key that is missing. */
export function headViolations(state: BookingState, type: BookingTypeResponse['bookingType'], body: { keyId?: number; occurredAt?: string },
  isPreview = false): Violation[] {
  const setup = state.types.find(({ bookingType }) => bookingType === type);
  const isUnknown = body.keyId !== undefined && setup?.keys.every(({ id }) => id !== body.keyId) !== false;
  return [
    ...(setup?.required === true && body.keyId === undefined && !isPreview ? [{ field: 'keyId', code: 'REQUIRED' }] : []),
    ...(isUnknown ? [{ field: 'keyId', code: 'UNKNOWN_ID' }] : []),
    ...(Date.parse(body.occurredAt ?? '') > Date.now() + 300_000 ? [{ field: 'occurredAt', code: 'DATE_IN_FUTURE' }] : []),
  ];
}

function shortageOf(field: string, line: ConsumptionLineRequest, named: StockEntryResponse | undefined, available: number,
  { unit, product, entries }: StockedProduct): FieldError {
  const state = entries.find(({ entry }) => entry.state?.id === line.stateId)?.entry.state?.name;
  const code = named !== undefined ? 'STOCK_AMOUNT_EXCEEDED'
    : line.stateId !== undefined ? 'INSUFFICIENT_STOCK_IN_STATE' : 'INSUFFICIENT_STOCK';
  return { field, code, message: serverText(`server.validation.${code}`, String(available), unit.abbreviation, product.name, state ?? '') };
}

/** The lines as the server serves them: those that name an entry first. */
function plan(state: BookingState, lines: readonly ConsumptionLineRequest[], isPreview: boolean, violations: Violation[]):
  Planned[] | Response {
  const all = entriesOf(state);
  const closed = lines.flatMap(({ stockEntryId }, index) => (stockEntryId !== undefined && !all.some(({ id }) => id === stockEntryId)
    ? [{ field: `lines[${index}].stockEntryId`, code: 'STOCK_ENTRY_CLOSED',
      message: serverText('server.error.STOCK_ENTRY_CLOSED') } satisfies FieldError] : []));
  if (closed.length > 0) {
    return refusal(422, 'STOCK_ENTRY_CLOSED', [], { errors: closed });
  }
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
        violations.push({ field: `lines[${index}].unit`, code: 'CONVERSION_NOT_FOUND',
          args: [unit?.name ?? '', stocked.unit.name, stocked.product.name] });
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
      const field = `lines[${index}].amount`;
      return { field, factor, shortage: shortageOf(field, line, named, available, stocked), preview: {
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
  const planned = plan(state, body.lines, isPreview, headViolations(state, type, body, isPreview));
  if (planned instanceof Response) {
    return planned;
  }
  const setup = state.types.find(({ bookingType }) => bookingType === type);
  const occurredAt = body.occurredAt ?? '2026-12-26T12:00:00Z';
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: setup?.required ?? false, occurredAt,
      lines: planned.map(({ preview }) => preview) } } satisfies WithdrawalResponse);
  }
  const short = planned.filter(({ preview }) => preview.missing !== undefined);
  const [first] = short;
  if (first !== undefined) {
    const shortages: Shortage[] = short.map(({ field, preview: { available, availableAsEntered, inOtherStates, missing, requested } }) => ({ field,
      available, requested: requested ?? available, missing: missing ?? available,
      ...(availableAsEntered === undefined ? {} : { availableAsEntered }), ...(inOtherStates === undefined ? {} : { inOtherStates }) }));
    // the problem speaks of the kind of the first line, each field of its own
    const code = first.shortage.code === 'STOCK_AMOUNT_EXCEEDED' ? 'STOCK_AMOUNT_EXCEEDED' : 'INSUFFICIENT_STOCK';
    return refusal(422, code, [], { shortages, errors: short.map(({ shortage }) => shortage) });
  }
  return jsonResponse(carryOut(state, type, body, planned, occurredAt));
}

interface Portion {
  entry: StockEntryResponse;
  amount: number;
  entered?: UnitAmount | undefined;
}

/** What is taken from each entry, once per entry, with its share of the amount entered (PlannedWithdrawal.portions). */
function portionsOf(planned: readonly Planned[]): Portion[] {
  const portions = new Map<number, Portion>();
  for (const { preview, factor } of planned) {
    const { unit } = preview;
    for (const { entry, taken } of preview.entries) {
      if (taken === undefined) {
        continue;
      }
      const entered = unit === undefined ? undefined : { amount: Number((taken.amount / factor).toFixed(4)), unit };
      const before = portions.get(entry.id);
      portions.set(entry.id, before === undefined ? { entry, amount: taken.amount, entered }
        : { entry, amount: before.amount + taken.amount, entered: before.entered !== undefined && before.entered.unit.id === entered?.unit.id
          ? { amount: before.entered.amount + entered.amount, unit: entered.unit } : undefined });
    }
  }
  return [...portions.values()];
}

export function setAmount(state: BookingState, entry: StockEntryResponse, amount: number): void {
  const of = state.stock.products.find(({ entries }) => entries.some((stocked) => stocked.entry.id === entry.id));
  const stocked = of?.entries.find((one) => one.entry.id === entry.id);
  entry.stockAmount = { amount, unit: entry.stockAmount.unit };
  entry.version += 1;
  if (amount === 0 && of !== undefined && stocked !== undefined) {
    state.closed.set(entry.id, { of, entry: stocked });
    removeEntry(state.stock, entry.id);
  }
}

function carryOut(state: BookingState, type: 'CONSUME' | 'SPOIL', body: ConsumptionRequest, planned: Planned[], occurredAt: string):
  WithdrawalResponse {
  const id = 501 + state.transactions.length;
  const portions = portionsOf(planned);
  const rows = portions.map(({ entry, amount, entered }, index): StockBookingResponse => ({
    id: id * 10 + index, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, entryCreated: false,
    amount: -amount, amountOld: entry.stockAmount.amount, amountNew: entry.stockAmount.amount - amount, locationTo: entry.location,
    openedNew: entry.opened, ...(entered === undefined ? {} : { enteredAmount: entered.amount, enteredUnit: entered.unit }),
  }));
  const chosen = state.types.flatMap(({ keys }) => keys).find((one) => one.id === body.keyId);
  const transaction: StockTransactionResponse = { id, type, source: 'WEB', occurredAt, createdAt: occurredAt, rows,
    ...(chosen === undefined ? {} : { key: { id: chosen.id, name: chosen.name, color: chosen.color } }),
    ...(body.note === undefined ? {} : { note: body.note }) };
  state.transactions.push(transaction);
  portions.forEach(({ entry, amount }) => setAmount(state, entry, entry.stockAmount.amount - amount));
  return { entries: portions.map(({ entry }) => entry), transaction };
}

/** The content of an entry as another one; what the other lacks is gone. */
export function replaceContent(entry: StockEntryResponse, content: StockEntryResponse): void {
  const version = entry.version + 1;
  Object.keys(entry).forEach((field) => {
    delete (entry as unknown as Record<string, unknown>)[field];
  });
  Object.assign(entry, structuredClone(content), { version });
}

/** ReversalService: existence, key, what cannot be reversed; what blocks are later bookings that still count (FM-BK-3). */
function reverse(state: BookingState, id: number, body: { keyId?: number; note?: string }): Response {
  const undone = state.transactions.find((transaction) => transaction.id === id);
  if (undone === undefined) {
    return problem(404, 'NOT_FOUND');
  }
  const violations = headViolations(state, 'REVERSAL', body.keyId === undefined ? {} : { keyId: body.keyId });
  if (violations.length > 0) {
    return invalid(...violations);
  }
  if (undone.type === 'REVERSAL') {
    return problem(422, 'REVERSAL_NOT_REVERSIBLE');
  }
  if (undone.reversedByTransactionId !== undefined) {
    return problem(409, 'ALREADY_REVERSED');
  }
  const changed = new Set(undone.rows.map(({ stockEntryId }) => stockEntryId));
  const later = state.transactions.filter((other) => other.id > id && other.type !== 'REVERSAL'
    && other.reversedByTransactionId === undefined && other.rows.some(({ stockEntryId }) => changed.has(stockEntryId)));
  if (later.length > 0) {
    return refusal(422, 'REVERSAL_BLOCKED', [], { blockedBy: later.map(({ id, type, occurredAt }) => ({ id, type, occurredAt })) });
  }
  const reversal: StockTransactionResponse = { ...undone, id: 501 + state.transactions.length, type: 'REVERSAL', reversesTransactionId: id,
    rows: undone.rows.map((row) => ({ ...row, amount: 0 - row.amount, amountOld: row.amountNew, amountNew: row.amountOld ?? 0 })) };
  undone.reversedByTransactionId = reversal.id;
  state.transactions.push(reversal);
  for (const { stockEntryId, amountOld } of undone.rows) {
    const used = state.closed.get(stockEntryId);
    if (used !== undefined) {
      used.of.entries.push(used.entry);
      state.closed.delete(stockEntryId);
    }
    const entry = entriesOf(state).find((one) => one.id === stockEntryId);
    if (entry !== undefined) {
      setAmount(state, entry, amountOld ?? 0); // none: the booking had made the entry
      const content = state.contents.get(`${id}/${stockEntryId}`);
      if (content !== undefined) {
        replaceContent(entry, content);
        entry.version -= 1; // Hibernate counts one change of a record, however much of it differs
      }
    }
  }
  return jsonResponse({ transaction: reversal, entries: entriesOf(state).filter(({ id: of }) => changed.has(of)) } satisfies BookingResponse);
}

/** D54: the first answer again for the same request, a refusal for another one; a refused request leaves nothing behind. */
export async function once(state: BookingState, request: Request, answer: (body: never) => Response): Promise<Response> {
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
  const detailsOf = async (id: number): Promise<ProductResponse> => {
    const product = { ...await (await original(id)).json() as ProductResponse, ...state.details[id] };
    state.lacking?.[id]?.forEach((field) => Reflect.deleteProperty(product, field));
    return product;
  };
  const read = [1, 2, 3, 4, 5, 6, 7].map((id) => server.handlerFor('GET', `/api/v1/products/${id}`));
  const original = async (id: number): Promise<Response> =>
    read[id - 1]?.(new Request(`http://localhost/api/v1/products/${id}`)) ?? problem(404, 'NOT_FOUND');
  server.on('GET', products, async (_request, match) => {
    const answer = await original(Number(match[1]));
    return answer.ok ? jsonResponse(await detailsOf(Number(match[1]))) : answer;
  });
  server.on('GET', /^\/api\/v1\/products\/(\d+)\/units$/, async (request, match) => {
    const id = Number(match[1]);
    if (!(await original(id)).ok) {
      return problem(404, 'NOT_FOUND');
    }
    const asked = new URL(request.url).searchParams.get('productBarcodeId');
    const barcode = state.barcodes.find((one) => String(one.id) === asked);
    return asked !== null && barcode?.productId !== id
      ? invalid({ field: 'productBarcodeId', code: barcode === undefined ? 'UNKNOWN_ID' : 'BARCODE_NOT_OF_PRODUCT' })
      : jsonResponse(enterableUnits(await detailsOf(id), barcode));
  });
  const list = server.handlerFor('GET', PRODUCTS_PATH);
  server.on('GET', PRODUCTS_PATH, async (request) => {
    const answer = await (await list(request)).json() as { content: ProductResponse[] };
    return jsonResponse({ ...answer, content: answer.content.map((of) => ({ ...of, ...state.details[of.id] })) });
  });
  const scan = server.handlerFor('GET', SCAN_PATH);
  server.on('GET', SCAN_PATH, async (request) => {
    const scanned = new URL(request.url).searchParams.get('code') ?? '';
    const barcode = state.barcodes.find(({ code }) => code === scanned);
    let productId = barcode?.productId;
    if (barcode === undefined) {
      if (!scanned.includes(':')) {
        return problem(404, 'BARCODE_NOT_FOUND');
      }
      const answer = await scan(request); // a label
      if (!answer.ok) {
        return answer;
      }
      productId = (await answer.json() as { product: { id: number } }).product.id;
    }
    const { id, name, active, stockTracked, stockUnit } = await detailsOf(productId ?? 0);
    const stocked = state.stock.products.find(({ product }) => product.id === id);
    // StockOfProducts: absent without the permission, the amount 0 when there is nothing
    const stock = server.user?.permissions.includes('STOCK_READ') !== true ? {}
      : { stock: stocked === undefined ? { stockAmount: { amount: 0, unit: stockUnit }, amountsByState: [] }
        : stockOf(stocked) };
    const content = barcode?.content === undefined ? barcode?.inPurchaseUnit : { amount: barcode.content, unit: stockUnit };
    return jsonResponse({ product: { id, name, active, stockTracked, stockUnit, ...stock },
      ...(barcode === undefined ? {} : { packageContent: { barcodeId: barcode.id, ...content } }) });
  });
  for (const [path, type] of [[CONSUMPTIONS, 'CONSUME'], [SPOILAGES, 'SPOIL']] as const) {
    server.on('POST', path, async (request) => (new URL(request.url).searchParams.get('preview') === 'true'
      ? book(state, type, await request.json() as ConsumptionRequest, true)
      : once(state, request, (body: ConsumptionRequest) => book(state, type, body, false))));
  }
  server.on('POST', /^\/api\/v1\/stock-transactions\/(\d+)\/reversal$/, (request, match) =>
    once(state, request, (body: { keyId?: number; note?: string }) => reverse(state, Number(match[1]), body)));
  return state;
}

/** Loses the answers to the next requests of a path: the server carries them out, but the connection breaks. */
export function loseAnswers(server: FakeServer, path: string, count = 1, only: (request: Request) => boolean = isBooking,
  method = 'POST'): void {
  const answer = server.handlerFor(method, path);
  let left = count;
  server.on(method, path, async (request) => {
    const response = await answer(request);
    if (left > 0 && only(request)) {
      left -= 1;
      throw new TypeError('connection lost');
    }
    return response;
  });
}

/** Someone uses the entry up while a form is open. */
export function useUp(state: BookingState, id: number): void {
  for (const of of state.stock.products) {
    of.entries.filter(({ entry }) => entry.id === id).forEach((one) => {
      of.entries.splice(of.entries.indexOf(one), 1);
      state.closed.set(id, { of, entry: one });
    });
  }
}

export const isBooking = (request: Request): boolean => new URL(request.url).searchParams.get('preview') !== 'true';

/** The bookings sent to a path, without the previews. */
export const bookingsTo = (server: FakeServer, path: string, method = 'POST'): Request[] => server.requestsTo(method, path).filter(isBooking);
