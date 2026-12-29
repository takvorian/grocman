import type {
  ContainerTypeResponse, CorrectedContentResponse, CorrectionLineRequest, CorrectionRequest, CorrectionResponse, DivisionPreviewPartResponse,
  DivisionResponse, FieldError, LocationResponse, ProductResponse, Shortage, SplitRequest, SplitRestRequest, StockBookingResponse,
  StockEntryPatchRequest, StockEntryResponse, TransferRequest, UnitRef,
} from '@/api';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, problem, refusedVersion, serverText, versionOf, type Violation } from '@/test/masterData/masterDataServer';
import {
  ENTRIES, entriesOf, factorOf, headViolations, refusal, replaceContent, setAmount, type BookingState,
} from './bookingServer';
import {
  bookingInstaller, chillDay, converted, dayOf, dueProposal, find, isKeyRequired, leftEmpty, nextEntryId, passageOf, plusDays, priced, putEntry, recordsReader, refOf, round,
  transactionOf, unitNamed, without, withoutUndefined, type EmptyField, type Records,
} from './stockInServer';

/**
 * Test support only: what concerns single entries, as the backend answers it (TransferService, SplitService, EntryBookings, PartChange,
 * EntryDivision, CorrectionLines, CorrectionPlanner, StockEntryDetails), beside `installStockInServer`: the order of the
 * refusals (closed entries first, then the stale version of a transfer or split or the shape of a correction, then every 400 together,
 * then the stale version of a correction or stock that is not there), the dates of divided stock, and the versions.
 */
export const TRANSFERS = '/api/v1/stock/transfers';
export const SPLITS = '/api/v1/stock/splits';
export const CORRECTIONS = '/api/v1/stock/corrections';
export const entryPath = (id: number): string => `${ENTRIES}/${id}`;
export const NOTE_MAX_LENGTH = 500;

type Content = Pick<StockEntryResponse, 'location' | 'dueDate' | 'chillFrom' | 'frozenOn' | 'opened' | 'openedOn' | 'containerType' | 'tareWeight'>;

/** What a part is to be (PartChange); what is absent is inherited. */
export interface PartChange extends Pick<SplitRestRequest, 'dueDate' | 'chillFrom' | 'opened' | 'confirmNotFreezable'> {
  path: string;
  /** What is left empty on purpose (`leftEmpty`). */
  isEmpty?: (field: EmptyField) => boolean;
  location?: LocationResponse | undefined;
  container?: { type?: ContainerTypeResponse | undefined; tareWeight?: number | undefined };
}

interface Rules {
  day: string;
  useDefaults: boolean;
  isPreview: boolean;
}

export interface Part {
  content: Content;
  freezing: boolean;
  thawing: boolean;
  notFreezable: boolean;
}

/** ChillDates.following: only with DAYS_BEFORE_DUE, and only if the due date changes. */
export const chillFollowing = (product: ProductResponse, entry: StockEntryResponse, dueDate: string | undefined): string | undefined =>
  (product.chillMode !== 'DAYS_BEFORE_DUE' || dueDate === entry.dueDate ? entry.chillFrom : chillDay(product, dueDate, entry.purchasedOn));

/** PartChange.appliedTo */
export function applied(change: PartChange, entry: StockEntryResponse, { products, locations }: Records, { day, useDefaults, isPreview }: Rules,
  violations: Violation[]): Part {
  const product = products.get(entry.product.id) as ProductResponse;
  const from = locations.find(({ id }) => id === entry.location.id);
  const passage = passageOf(from, change.location ?? from);
  const notFreezable = passage === 'FREEZING' && !product.freezable;
  if (change.dueDate !== undefined && product.neverExpires && change.dueDate !== entry.dueDate) {
    violations.push({ field: `${change.path}dueDate`, code: 'NEVER_EXPIRES' });
  }
  if (notFreezable && !isPreview && change.confirmNotFreezable !== true) {
    violations.push({ field: `${change.path}confirmNotFreezable`, code: 'NOT_FREEZABLE', args: [product.name] });
  }
  const opened = change.opened ?? entry.opened;
  const openedNow = opened && !entry.opened ? day : undefined;
  const dueDate = change.dueDate ?? (change.isEmpty?.('DUE_DATE') === true ? undefined
    : useDefaults ? dueProposal(product, entry.dueDate, passage, opened, openedNow, day) : entry.dueDate);
  const chillFrom = change.chillFrom ?? (change.isEmpty?.('CHILL_FROM') === true ? undefined : chillFollowing(product, entry, dueDate));
  const { container } = change;
  const containerType = container === undefined ? entry.containerType : container.type === undefined ? undefined : refOf(container.type);
  const tareWeight = container === undefined ? entry.tareWeight : container.tareWeight ?? container.type?.tareWeight;
  return { notFreezable, freezing: passage === 'FREEZING', thawing: passage === 'THAWING', content: {
    location: change.location === undefined ? entry.location : refOf(change.location), opened,
    ...withoutUndefined({ dueDate, chillFrom, containerType, tareWeight,
      openedOn: opened ? openedNow ?? entry.openedOn : undefined,
      frozenOn: passage === 'FREEZING' ? day : passage === 'THAWING' ? undefined : entry.frozenOn }) } };
}

export interface Taken {
  stockAmount: number;
  entered?: { amount: number; unit: UnitRef };
}

/** EntryAmounts.take: amount and unit of the parts, then what is there; the parts of one entry are served one after another. */
export function take(state: BookingState, asked: readonly { path: string; entry: StockEntryResponse; amount?: number | undefined; unit?: string | undefined }[],
  records: Records, violations: Violation[]): Taken[] | Response {
  const units = asked.map(({ path, entry, amount, unit }) => {
    if ((amount === undefined) !== (unit === undefined)) {
      violations.push({ field: path + (amount === undefined ? 'amount' : 'unit'), code: 'REQUIRED' });
    }
    return unitNamed(unit, records.products.get(entry.product.id) as ProductResponse, `${path}unit`, violations);
  });
  const taken = asked.map(({ path, entry, amount }, index): Taken => {
    const unit = units[index];
    const barcode = state.barcodes.find(({ id }) => id === entry.productBarcodeId);
    return amount === undefined || unit === undefined ? { stockAmount: entry.stockAmount.amount }
      : { entered: { amount, unit }, stockAmount: converted(amount, unit, records.products.get(entry.product.id) as ProductResponse,
        `${path}unit`, violations, barcode) ?? 0 };
  });
  if (violations.length > 0) {
    return invalid(...violations);
  }
  const left = new Map(asked.map(({ entry }) => [entry.id, entry.stockAmount.amount]));
  const short: { error: FieldError; shortage: Shortage }[] = [];
  asked.forEach(({ path, entry: { id, stockAmount: { unit } } }, index) => {
    const available = left.get(id) ?? 0;
    const { stockAmount, entered } = taken[index] as Taken;
    left.set(id, Math.max(0, round(available - stockAmount)));
    if (stockAmount > available) {
      const field = `${path}amount`;
      short.push({ error: { field, code: 'STOCK_AMOUNT_EXCEEDED',
        message: serverText('server.validation.STOCK_AMOUNT_EXCEEDED', String(available), unit.abbreviation) },
      shortage: { field, available: { amount: available, unit }, requested: { amount: stockAmount, unit },
        missing: { amount: round(stockAmount - available), unit },
        ...(entered === undefined ? {}
          : { availableAsEntered: { amount: round(available / (factorOf(unit, entered.unit) ?? 1)), unit: entered.unit } }) } });
    }
  });
  return short.length === 0 ? taken
    : refusal(422, 'STOCK_AMOUNT_EXCEEDED', [], { errors: short.map(({ error }) => error), shortages: short.map(({ shortage }) => shortage) });
}

interface Division {
  entry: StockEntryResponse;
  parts: (Part & Taken)[];
  rest?: Part & Taken;
}

export const valueOf = (entry: StockEntryResponse, amount: number): { value?: number } =>
  (entry.value === undefined ? {} : { value: round(entry.value * amount / entry.stockAmount.amount) });

/** EntryBookings.part */
export function previewed(entry: StockEntryResponse, { content, stockAmount, freezing, thawing, notFreezable }: Part & Taken, newEntry: boolean):
  DivisionPreviewPartResponse {
  return { ...content, newEntry, stockAmount: { amount: stockAmount, unit: entry.stockAmount.unit },
    ...priced(entry.value === undefined ? undefined : entry.value * stockAmount / entry.stockAmount.amount, stockAmount), locationFrom: entry.location, freezing, thawing, notFreezable, ...withoutUndefined({ dueDateOld: entry.dueDate, chillFromOld: entry.chillFrom }) };
}

/** The entry with another content; what this one lacks is gone. */
export function withContent(entry: StockEntryResponse, { content, stockAmount }: Part & Taken): StockEntryResponse {
  return { ...structuredClone(without(entry, 'dueDate', 'chillFrom', 'frozenOn', 'openedOn', 'containerType', 'tareWeight')), ...structuredClone(content), stockAmount: { amount: stockAmount, unit: entry.stockAmount.unit },
    ...valueOf(entry, stockAmount) };
}

/** Previews divisions, or carries them out: a whole entry changes itself, a part becomes an entry of its own without external reference. */
function divide(state: BookingState, records: Records, type: 'TRANSFER' | 'SPLIT', body: TransferRequest | SplitRequest, isPreview: boolean,
  divisions: readonly Division[]): Response {
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, type), occurredAt: body.occurredAt ?? new Date().toISOString(),
      lines: divisions.map(({ entry, parts, rest }) => ({ product: entry.product, stockEntryId: entry.id,
        ...withoutUndefined({ state: entry.state }), parts: parts.map((part) => previewed(entry, part, rest !== undefined)),
        ...(rest === undefined ? {} : { rest: previewed(entry, rest, false) }) })) } } satisfies DivisionResponse);
  }
  const transaction = transactionOf(state, type, body);
  const rows: StockBookingResponse[] = [];
  const entries: StockEntryResponse[] = [];
  const add = (entry: StockEntryResponse, before: StockEntryResponse, amount: number, more: Partial<StockBookingResponse>, entered?: Taken['entered']): void => {
    rows.push({ id: transaction.id * 10 + rows.length, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, entryCreated: false,
      amount, amountNew: entry.stockAmount.amount, locationFrom: before.location, locationTo: entry.location, openedOld: before.opened,
      openedNew: entry.opened, ...(entered === undefined ? {} : { enteredAmount: entered.amount, enteredUnit: entered.unit }), ...more });
    entries.push(entry);
  };
  for (const { entry, parts, rest } of divisions) {
    const before = structuredClone(entry);
    state.contents.set(`${transaction.id}/${entry.id}`, before);
    const kept = rest ?? parts[0];
    if (kept === undefined) {
      continue;
    }
    replaceContent(entry, withContent(before, kept));
    add(entry, before, round(kept.stockAmount - before.stockAmount.amount), { amountOld: before.stockAmount.amount },
      rest === undefined ? kept.entered : undefined);
    for (const part of rest === undefined ? [] : parts) {
      const made = { ...without(withContent(before, part), 'externalRef'), id: nextEntryId(state), version: 0 };
      putEntry(state, made, records);
      add(made, before, part.stockAmount, { entryCreated: true }, part.entered);
    }
  }
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries, transaction: { ...transaction, rows } } satisfies DivisionResponse);
}

/** EntryBookings.requireNoneUsedUp, before anything else. */
export function refusedClosed(state: BookingState, named: readonly { path: string; id: number }[]): Response | undefined {
  const errors = named.filter(({ id }) => state.closed.has(id)).map(({ path }): FieldError => ({ field: `${path}stockEntryId`,
    code: 'STOCK_ENTRY_CLOSED', message: serverText('server.validation.STOCK_ENTRY_CLOSED') }));
  return errors.length === 0 ? undefined : refusal(422, 'STOCK_ENTRY_CLOSED', [], { errors });
}

/** EntryBookings.requireUnchanged, before every 400: the versions sent must be the present ones; one that is absent claims nothing. */
export function refusedStale(state: BookingState, named: readonly { path: string; id: number; version?: number | undefined }[]): Response | undefined {
  const errors = named.filter(({ id, version }) => version !== undefined && (entriesOf(state).find((entry) => entry.id === id)?.version ?? version) !== version)
    .map(({ path }): FieldError => ({ field: `${path}version`, code: 'CONCURRENT_MODIFICATION', message: serverText('server.validation.CONCURRENT_MODIFICATION') }));
  return errors.length === 0 ? undefined : refusal(409, 'CONCURRENT_MODIFICATION', [], { errors });
}

export function found(state: BookingState, named: readonly { path: string; id: number }[], violations: Violation[]): (StockEntryResponse | undefined)[] {
  return named.map(({ path, id }, index) => {
    const entry = entriesOf(state).find((one) => one.id === id);
    const isRepeated = named.findIndex((other) => other.id === id) < index;
    if (entry === undefined || isRepeated) {
      violations.push({ field: `${path}stockEntryId`, code: entry === undefined ? 'UNKNOWN_ID' : 'DUPLICATE' });
    }
    return isRepeated ? undefined : entry;
  });
}

const rulesOf = ({ occurredAt, useDefaults }: TransferRequest | SplitRequest, isPreview: boolean): Rules =>
  ({ day: dayOf(occurredAt), useDefaults: useDefaults !== false, isPreview });

function transfer(state: BookingState, records: Records, body: TransferRequest, isPreview: boolean): Response {
  const named = body.lines.map(({ stockEntryId, version }, index) => ({ path: `lines[${index}].`, id: stockEntryId, version }));
  const refused = refusedClosed(state, named) ?? refusedStale(state, named);
  if (refused !== undefined) {
    return refused;
  }
  const violations = headViolations(state, 'TRANSFER', body, isPreview);
  const lines = found(state, named, violations).flatMap((entry, index) => {
    const line = body.lines[index] as TransferRequest['lines'][number];
    const { locationId, dueDate, chillFrom, confirmNotFreezable, amount, unit } = line;
    const path = `lines[${index}].`;
    if (entry === undefined) {
      return [];
    }
    const isEmpty = leftEmpty(line, ['CHILL_FROM'], path, violations);
    if (locationId === entry.location.id) {
      violations.push({ field: `${path}locationId`, code: 'SAME_LOCATION' });
    }
    const location = locationId === entry.location.id ? undefined : find(records.locations, locationId, `${path}locationId`, violations);
    return [{ path, entry, amount, unit, part: applied({ path, location, isEmpty, ...withoutUndefined({ dueDate, chillFrom, confirmNotFreezable }) }, entry, records,
      rulesOf(body, isPreview), violations) }];
  });
  const taken = take(state, lines, records, violations);
  return taken instanceof Response ? taken : divide(state, records, 'TRANSFER', body, isPreview, lines.map(({ entry, part }, index) => {
    const amount = taken[index] as Taken;
    const left = round(entry.stockAmount.amount - amount.stockAmount);
    const unchanged = { content: entry, freezing: false, thawing: false, notFreezable: false, stockAmount: left };
    return { entry, parts: [{ ...part, ...amount }], ...(left === 0 ? {} : { rest: { ...unchanged, content: contentOf(entry) } }) };
  }));
}

export const contentOf = ({ location, opened, dueDate, chillFrom, frozenOn, openedOn, containerType, tareWeight }: StockEntryResponse): Content =>
  ({ location, opened, ...withoutUndefined({ dueDate, chillFrom, frozenOn, openedOn, containerType, tareWeight }) });

function split(state: BookingState, records: Records, body: SplitRequest, isPreview: boolean): Response {
  const named = [{ path: '', id: body.stockEntryId, version: body.version }];
  const refused = refusedClosed(state, named) ?? refusedStale(state, named);
  if (refused !== undefined) {
    return refused;
  }
  const violations = headViolations(state, 'SPLIT', body, isPreview);
  const [entry] = found(state, named, violations);
  if (entry === undefined) {
    return invalid(...violations);
  }
  const changed = (path: string, given: SplitRestRequest): Part => {
    const { locationId, container, dueDate, chillFrom, opened, confirmNotFreezable } = given;
    const isEmpty = leftEmpty(given, ['DUE_DATE', 'CHILL_FROM'], path, violations);
    const from = records.locations.find(({ id }) => id === entry.location.id);
    const location = locationId === from?.id ? from : find(records.locations, locationId, `${path}locationId`, violations);
    const typeId = container?.containerTypeId;
    const type = typeId === entry.containerType?.id ? records.containerTypes.find(({ id }) => id === typeId)
      : find(records.containerTypes, typeId, `${path}container.containerTypeId`, violations);
    return applied({ path, location, isEmpty, ...(container === undefined ? {} : { container: { type, tareWeight: container.tareWeight } }),
      ...withoutUndefined({ dueDate, chillFrom, opened, confirmNotFreezable }) }, entry, records, rulesOf(body, isPreview), violations);
  };
  const parts = body.parts.map((part, index) => changed(`parts[${index}].`, part));
  const rest = changed('rest.', body.rest ?? {});
  const taken = take(state, body.parts.map(({ amount, unit }, index) => ({ path: `parts[${index}].`, entry, amount, unit })), records, violations);
  if (taken instanceof Response) {
    return taken;
  }
  const left = round(taken.reduce((sum, { stockAmount }) => sum - stockAmount, entry.stockAmount.amount));
  return left === 0 ? problem(422, 'SPLIT_NOTHING_LEFT') : divide(state, records, 'SPLIT', body, isPreview,
    [{ entry, parts: parts.map((part, index) => ({ ...part, ...taken[index] as Taken })), rest: { ...rest, stockAmount: left } }]);
}

/** CorrectionLines.violationsOf for a line about an entry (found stock is not faked). */
function shapeViolations(line: CorrectionLineRequest, path: string): Violation[] {
  const [amount, unit] = [line.amount === undefined, line.unit === undefined];
  return [
    ...(line.stockEntryId === undefined ? [{ field: `${path}stockEntryId`, code: 'REQUIRED' }] : []),
    ...(line.version === undefined ? [{ field: `${path}version`, code: 'REQUIRED' }] : []),
    ...(amount === unit ? [] : [{ field: path + (amount ? 'amount' : 'unit'), code: 'REQUIRED' }]),
    ...(line.clearDueDate === true && line.dueDate !== undefined ? [{ field: `${path}clearDueDate`, code: 'NOT_APPLICABLE' }] : []),
    ...(line.clearChillFrom === true && line.chillFrom !== undefined ? [{ field: `${path}clearChillFrom`, code: 'NOT_APPLICABLE' }] : []),
  ];
}

/** CorrectionPlanner.firstGiven */
const firstGiven = (line: CorrectionLineRequest): string => (line.amount !== undefined ? 'amount'
  : line.dueDate !== undefined || line.clearDueDate === true ? 'dueDate' : line.chillFrom !== undefined || line.clearChillFrom === true ? 'chillFrom' : 'stockEntryId');

function correct(state: BookingState, records: Records, body: CorrectionRequest, isPreview: boolean): Response {
  const named = body.lines.map(({ stockEntryId = 0 }, index) => ({ path: `lines[${index}].`, id: stockEntryId }));
  const closed = refusedClosed(state, named);
  if (closed !== undefined) {
    return closed;
  }
  const shape = body.lines.flatMap((line, index) => shapeViolations(line, `lines[${index}].`));
  if (shape.length > 0) {
    return invalid(...shape);
  }
  const violations = headViolations(state, 'INVENTORY', body, isPreview);
  const stale: FieldError[] = [];
  const changes = found(state, named, violations).flatMap((entry, index) => {
    const path = `lines[${index}].`;
    const line = body.lines[index] as CorrectionLineRequest;
    if (entry === undefined) {
      return [];
    }
    if (line.version !== entry.version) {
      stale.push({ field: `${path}version`, code: 'CONCURRENT_MODIFICATION', message: serverText('server.validation.CONCURRENT_MODIFICATION') });
      return [];
    }
    const product = records.products.get(entry.product.id) as ProductResponse;
    const unit = unitNamed(line.unit, product, `${path}unit`, violations);
    const barcode = state.barcodes.find(({ id }) => id === entry.productBarcodeId);
    const amount = line.amount === undefined ? entry.stockAmount.amount
      : unit === undefined ? undefined : converted(line.amount, unit, product, `${path}unit`, violations, barcode);
    if (line.dueDate !== undefined && product.neverExpires) {
      violations.push({ field: `${path}dueDate`, code: 'NEVER_EXPIRES' });
    }
    if (amount === undefined) {
      return [];
    }
    const dueDate = line.clearDueDate === true ? undefined : line.dueDate ?? entry.dueDate;
    const chillFrom = line.clearChillFrom === true ? undefined : line.chillFrom ?? chillFollowing(product, entry, dueDate);
    if (amount === entry.stockAmount.amount && dueDate === entry.dueDate && chillFrom === entry.chillFrom) {
      violations.push({ field: path + firstGiven(line), code: 'NOTHING_CHANGED' });
    }
    return [{ entry, amount, dueDate, chillFrom, entered: line.amount === undefined || unit === undefined ? undefined : { amount: line.amount, unit } }];
  });
  if (violations.length > 0) {
    return invalid(...violations);
  }
  if (stale.length > 0) {
    return refusal(409, 'CONCURRENT_MODIFICATION', [], { errors: stale });
  }
  return isPreview ? previewCorrection(state, records, body, changes) : carryOutCorrection(state, body, changes);
}

interface Corrected {
  entry: StockEntryResponse;
  amount: number;
  dueDate: string | undefined;
  chillFrom: string | undefined;
  entered: { amount: number; unit: UnitRef } | undefined;
}

/** StatusRules.of for today, with the shipped lead times of StatusSettings. */
function statusesOf(content: Omit<CorrectedContentResponse, 'statuses'>, records: Records, productId: number): CorrectedContentResponse['statuses'] {
  if (content.stockAmount?.amount === 0) {
    return [];
  }
  const day = dayOf(undefined);
  const { dueDate, chillFrom, opened, location } = content;
  const isUncooled = records.locations.find(({ id }) => id === location?.id)?.type === 'NORMAL';
  const leadDays = records.products.get(productId)?.dueType === 'USE_BY' ? 2 : 5;
  return [
    ...(dueDate !== undefined && dueDate < day ? ['EXPIRED' as const] : []),
    ...(dueDate !== undefined && dueDate >= day && dueDate <= plusDays(day, leadDays) ? ['EXPIRING' as const] : []),
    ...(isUncooled && chillFrom !== undefined && chillFrom <= plusDays(day, 2) ? ['TO_CHILL' as const] : []),
    ...(opened ? ['OPENED' as const] : []),
  ];
}

/** CorrectionPreviews.of */
function previewCorrection(state: BookingState, records: Records, body: CorrectionRequest, changes: readonly Corrected[]): Response {
  return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, 'INVENTORY'), occurredAt: body.occurredAt ?? new Date().toISOString(),
    lines: changes.map(({ entry, amount, dueDate, chillFrom, entered }) => {
      const { unit } = entry.stockAmount;
      const difference = round(amount - entry.stockAmount.amount);
      const { id, product, purchasedOn } = entry;
      const same = { ...contentOf(entry), ...withoutUndefined({ state: entry.state, purchasedOn }) };
      const before = { ...same, stockAmount: entry.stockAmount, ...valueOf(entry, entry.stockAmount.amount) };
      const after = { ...without(same, 'dueDate', 'chillFrom'), ...withoutUndefined({ dueDate, chillFrom }), stockAmount: { amount, unit }, ...valueOf(entry, amount) };
      return { stockEntryId: id, product, before: { ...before, statuses: statusesOf(before, records, product.id) },
        after: { ...after, statuses: statusesOf(after, records, product.id) }, difference, unit, ...valueOf(entry, difference), notFreezable: false,
        ...(entered === undefined ? {} : { enteredUnit: entered.unit, enteredDifference: round(difference / (factorOf(unit, entered.unit) ?? 1)) }),
        warnings: amount === 0 ? ['CLOSES_ENTRY' as const] : [] };
    }) } } satisfies CorrectionResponse);
}

function carryOutCorrection(state: BookingState, body: CorrectionRequest, changes: readonly Corrected[]): Response {
  const transaction = transactionOf(state, 'INVENTORY', body);
  const rows = changes.map(({ entry, amount, entered }, index): StockBookingResponse => ({ id: transaction.id * 10 + index, stockEntryId: entry.id,
    product: entry.product, unit: entry.stockAmount.unit, entryCreated: false, amount: round(amount - entry.stockAmount.amount),
    amountOld: entry.stockAmount.amount, amountNew: amount, locationFrom: entry.location, locationTo: entry.location, openedOld: entry.opened, openedNew: entry.opened,
    ...(entered === undefined ? {} : { enteredAmount: entered.amount, enteredUnit: entered.unit }) }));
  for (const { entry, amount, dueDate, chillFrom } of changes) {
    state.contents.set(`${transaction.id}/${entry.id}`, structuredClone(entry));
    const value = valueOf(entry, amount);
    replaceContent(entry, { ...without(entry, 'dueDate', 'chillFrom'), ...withoutUndefined({ dueDate, chillFrom }), ...value });
    entry.version -= 1; // `setAmount` counts the version, too
    setAmount(state, entry, amount);
  }
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries: changes.map(({ entry }) => withClosing(state, entry)), transaction: { ...transaction, rows } } satisfies CorrectionResponse);
}

export const withClosing = (state: BookingState, entry: StockEntryResponse): StockEntryResponse =>
  (state.closed.has(entry.id) ? { ...entry, stockAmount: { ...entry.stockAmount, amount: 0 }, closedAt: '2026-12-26T12:00:00Z' } : entry);

const tooLongNote = (note: string | null | undefined): Response | undefined =>
  ((note ?? '').length > NOTE_MAX_LENGTH ? invalid({ field: 'note', code: 'SIZE', args: ['0', String(NOTE_MAX_LENGTH)] }) : undefined);

type DetailsChange = Pick<StockEntryPatchRequest, 'containerTypeId' | 'tareWeight' | 'note'>;

/**
 * StockEntryDetails.plan: a type sets its tare unless one is sent; without a type the tare stays, and so it does with the type the entry
 * has already; the note is trimmed (Notes.stored). What is refused goes into `violations`.
 */
export function withDetails(entry: StockEntryResponse, { containerTypeId, tareWeight, note }: DetailsChange, types: readonly ContainerTypeResponse[],
  path: string, violations: Violation[]): StockEntryResponse {
  const type = containerTypeId === null || containerTypeId === undefined ? undefined
    : containerTypeId === entry.containerType?.id ? types.find(({ id }) => id === containerTypeId)
      : find(types, containerTypeId, `${path}containerTypeId`, violations);
  const ownTare = type === undefined || type.id === entry.containerType?.id ? entry.tareWeight : type.tareWeight;
  return { ...without(entry, 'containerType', 'tareWeight', 'note'), ...withoutUndefined({
    containerType: containerTypeId === undefined ? entry.containerType : type === undefined ? undefined : refOf(type),
    tareWeight: tareWeight === undefined ? ownTare : tareWeight ?? undefined,
    note: note === undefined ? entry.note : note === null || note.trim() === '' ? undefined : note.trim() }) };
}

/** StockEntryDetails.change: version, then the container type. */
function changeDetails(entry: StockEntryResponse, body: StockEntryPatchRequest, types: readonly ContainerTypeResponse[]): Response | StockEntryResponse {
  const violations: Violation[] = [];
  const changed = withDetails(entry, body, types, '', violations);
  return violations.length > 0 ? invalid(...violations) : changed;
}

export function installEntryServer(server: FakeServer, state: BookingState): void {
  const install = bookingInstaller(server, state);
  const recordsOf = recordsReader(server);
  const productsOf = (ids: readonly (number | undefined)[]): number[] => entriesOf(state).filter(({ id }) => ids.includes(id)).map(({ product }) => product.id);
  install<TransferRequest>(TRANSFERS, ({ lines }) => productsOf(lines.map(({ stockEntryId }) => stockEntryId)), (...of) => transfer(state, ...of));
  install<SplitRequest>(SPLITS, ({ stockEntryId }) => productsOf([stockEntryId]), (...of) => split(state, ...of));
  install<CorrectionRequest>(CORRECTIONS, ({ lines }) => productsOf(lines.map(({ stockEntryId }) => stockEntryId)), (...of) => correct(state, ...of));

  const one = new RegExp(`^${ENTRIES}/(\\d+)$`);
  const entryOf = (id: number): StockEntryResponse | undefined =>
    entriesOf(state).find((entry) => entry.id === id) ?? state.closed.get(id)?.entry.entry;
  server.on('GET', one, (_request, match) => {
    const entry = entryOf(Number(match[1]));
    return entry === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(withClosing(state, entry));
  });
  server.on('PATCH', one, async (request, match) => {
    const body = await request.json() as StockEntryPatchRequest;
    const { containerTypes } = await recordsOf([]);
    const long = tooLongNote(body.note);
    const entry = entryOf(Number(match[1]));
    const refused = long ?? refusedVersion(body.version ?? versionOf(request), entry);
    if (refused !== undefined || entry === undefined) {
      return refused ?? problem(404, 'NOT_FOUND');
    }
    const changed = changeDetails(entry, body, containerTypes);
    if (changed instanceof Response) {
      return changed;
    }
    if (['containerType', 'tareWeight', 'note'].some((field) => // Hibernate counts only a record that differs
      JSON.stringify(entry[field as keyof StockEntryResponse]) !== JSON.stringify(changed[field as keyof StockEntryResponse]))) {
      replaceContent(entry, changed);
    }
    return jsonResponse(withClosing(state, entry));
  });
}
