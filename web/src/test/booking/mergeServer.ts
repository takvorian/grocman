import type {
  FieldError, LocationResponse, MergePreviewResponse, MergeRequest, MergeResponse, ProductResponse, StockBookingResponse, StockEntryResponse,
} from '@/api';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { entriesOf, headViolations, refusal, replaceContent, setAmount, type BookingState } from './bookingServer';
import { found, refusedClosed, refusedStale, withClosing } from './entryServer';
import {
  bookingInstaller, chillDay, dayOf, dueProposal, find, isKeyRequired, isStorableAmount, leftEmpty, passageOf, refOf, round, transactionOf, without, withoutUndefined, type Records,
} from './stockInServer';

/**
 * Test support only: merges as the backend answers them (MergeService, EntryMerge), beside `installEntryServer`: the order of the refusals (closed
 * entries, stale versions, entries that do not belong together, then every 400), the target that is proposed, and what the mixture inherits.
 */
export const MERGES = '/api/v1/stock/merges';

const earliest = (dates: readonly (string | undefined)[]): string | undefined => dates.flatMap((date) => date ?? []).sort()[0];
const errorsAt = (at: readonly { path: string }[], field: string, code: string, ...args: string[]): FieldError[] =>
  at.map(({ path }) => ({ field: path + field, code, message: serverText(`server.validation.${code}`, ...args) }));

interface Mixture {
  target: StockEntryResponse;
  entries: StockEntryResponse[];
  result: MergePreviewResponse['result'];
  earliest: string | undefined;
  latest: string | undefined;
}

/** EntryMerge */
function mixed(target: StockEntryResponse, entries: StockEntryResponse[], location: LocationResponse | undefined, body: MergeRequest, records: Records): Mixture {
  const product = records.products.get(target.product.id) as ProductResponse;
  const day = dayOf(body.occurredAt);
  const hasOpened = entries.some((entry) => entry.opened);
  const opened = hasOpened || body.opened === true;
  const openedNow = opened && !hasOpened ? day : undefined; // poured together and opened by it: what an opening gives
  const passages = entries.map((entry) => passageOf(records.locations.find(({ id }) => id === entry.location.id), location));
  const proposed = entries.flatMap(({ dueDate }, index) => (body.useDefaults === false ? dueDate
    : dueProposal(product, dueDate, passages[index] ?? 'NONE', opened, openedNow, day)) ?? []).sort();
  const [first, last] = [proposed[0], proposed.at(-1)];
  const dueDate = body.dueDate ?? (body.dueDateRule === 'LATEST' ? last : first);
  const purchasedOn = earliest(entries.map((entry) => entry.purchasedOn));
  // ChillDates.following: a due date other than the earliest one takes "chill from" along
  const following = product.chillMode !== 'DAYS_BEFORE_DUE' || dueDate === earliest(entries.map((entry) => entry.dueDate))
    ? earliest(entries.map((entry) => entry.chillFrom)) : chillDay(product, dueDate, purchasedOn);
  const chillFrom = body.chillFrom ?? (body.leaveEmpty?.includes('CHILL_FROM') === true ? undefined : following);
  const frozenOn = earliest(entries.map((entry, index) => (passages[index] === 'FREEZING' ? day : passages[index] === 'THAWING' ? undefined : entry.frozenOn)));
  const amount = round(entries.reduce((sum, { stockAmount }) => sum + stockAmount.amount, 0));
  const isPriced = entries.every(({ value }) => value !== undefined);
  const value = isPriced ? round(entries.reduce((sum, entry) => sum + (entry.value ?? 0), 0)) : undefined;
  const agreed = <T>(property: (entry: StockEntryResponse) => T, id: (of: T) => unknown): T | undefined =>
    (entries.every((entry) => id(property(entry)) === id(property(target))) ? property(target) : undefined);
  const freezing = passages.includes('FREEZING');
  return { target, entries, earliest: first, latest: last, result: { stockAmount: { amount, unit: target.stockAmount.unit },
    location: location === undefined ? target.location : refOf(location), opened, freezing, thawing: passages.includes('THAWING'), notFreezable: freezing && !product.freezable,
    priceMissing: !isPriced && entries.some((entry) => entry.value !== undefined), ...withoutUndefined({ dueDate, chillFrom, purchasedOn, frozenOn, value,
      pricePerUnit: value === undefined ? undefined : round(value / amount), openedOn: openedNow ?? earliest(entries.map((entry) => entry.openedOn)),
      store: agreed(({ store }) => store, (store) => store?.id), productBarcodeId: agreed((entry) => entry.productBarcodeId, (id) => id),
      containerType: target.containerType, tareWeight: target.tareWeight, note: target.note }) } };
}

/** MergeService.plan */
function planned(state: BookingState, records: Records, body: MergeRequest, isPreview: boolean): Response | Mixture {
  const named = body.entries.map(({ stockEntryId, version }, index) => ({ path: `entries[${index}].`, id: stockEntryId, version }));
  const closed = refusedClosed(state, named);
  if (closed !== undefined) {
    return closed;
  }
  const violations: Violation[] = headViolations(state, 'MERGE', body, isPreview);
  const all = found(state, named, violations);
  const known = named.flatMap((one) => {
    const entry = entriesOf(state).find(({ id }) => id === one.id);
    return entry === undefined ? [] : [{ ...one, entry }];
  });
  const stale = refusedStale(state, named);
  if (stale !== undefined) {
    return stale;
  }
  const entries = all.filter((entry) => entry !== undefined);
  const largest = [...entries].sort((left, right) => right.stockAmount.amount - left.stockAmount.amount || left.id - right.id)[0];
  const asked = entries.find(({ id }) => id === body.targetEntryId);
  if (body.targetEntryId !== undefined && !named.some(({ id }) => id === body.targetEntryId)) {
    violations.push({ field: 'targetEntryId', code: 'MERGE_TARGET_UNKNOWN' });
  }
  const target = asked ?? largest;
  if (target === undefined) {
    return invalid(...violations);
  }
  const others = known.filter(({ entry }) => entry.product.id !== target.product.id);
  const unlike = known.filter(({ entry }) => entry.product.id === target.product.id && entry.state?.id !== target.state?.id);
  if (others.length + unlike.length > 0) {
    return refusal(422, 'MERGE_NOT_POSSIBLE', [], { errors: [...errorsAt(others, 'stockEntryId', 'MERGE_PRODUCT_DIFFERS', target.product.name),
      ...errorsAt(unlike, 'stockEntryId', 'MERGE_STATE_DIFFERS')] });
  }
  const own = records.locations.find(({ id }) => id === target.location.id);
  const location = body.locationId === undefined || body.locationId === own?.id ? own : find(records.locations, body.locationId, 'locationId', violations);
  const product = records.products.get(target.product.id) as ProductResponse;
  if (body.dueDate !== undefined && body.dueDateRule !== undefined) {
    violations.push({ field: 'dueDate', code: 'INVALID' });
  } else if (body.dueDate !== undefined && product.neverExpires && !entries.some(({ dueDate }) => dueDate === body.dueDate)) {
    violations.push({ field: 'dueDate', code: 'NEVER_EXPIRES' });
  }
  leftEmpty(body, ['CHILL_FROM'], '', violations);
  if (body.opened === false && entries.some(({ opened }) => opened)) {
    violations.push({ field: 'opened', code: 'MERGE_HAS_OPENED' });
  }
  const mixture = mixed(target, entries, location, body, records);
  if (!isStorableAmount(mixture.result.stockAmount.amount)) {
    violations.push({ field: 'entries', code: 'RESULT_AMOUNT_OUT_OF_RANGE' });
  }
  if (mixture.result.notFreezable && !isPreview && body.confirmNotFreezable !== true) {
    violations.push({ field: 'confirmNotFreezable', code: 'NOT_FREEZABLE', args: [product.name] });
  }
  return violations.length > 0 ? invalid(...violations) : mixture;
}

function merge(state: BookingState, records: Records, body: MergeRequest, isPreview: boolean): Response {
  const mixture = planned(state, records, body, isPreview);
  if (mixture instanceof Response) {
    return mixture;
  }
  const { target, entries, result } = mixture;
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, 'MERGE'), occurredAt: body.occurredAt ?? new Date().toISOString(), product: target.product,
      targetEntryId: target.id, result, ...withoutUndefined({ state: target.state, dueDateEarliest: mixture.earliest, dueDateLatest: mixture.latest }) } } satisfies MergeResponse);
  }
  const transaction = transactionOf(state, 'MERGE', body);
  const ordered = [target, ...entries.filter((entry) => entry !== target)];
  const rows = ordered.map((entry, index): StockBookingResponse => {
    const amountNew = entry === target ? result.stockAmount.amount : 0;
    return { id: transaction.id * 10 + index, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, entryCreated: false,
      amount: round(amountNew - entry.stockAmount.amount), amountOld: entry.stockAmount.amount, amountNew, locationFrom: entry.location,
      locationTo: entry === target ? result.location : entry.location, openedOld: entry.opened, openedNew: entry === target ? result.opened : entry.opened };
  });
  for (const entry of ordered) {
    state.contents.set(`${transaction.id}/${entry.id}`, structuredClone(entry));
    if (entry === target) {
      const kept = without(entry, 'dueDate', 'chillFrom', 'purchasedOn', 'openedOn', 'frozenOn', 'store', 'productBarcodeId', 'value', 'pricePerUnit');
      replaceContent(entry, { ...kept, ...without(result, 'priceMissing', 'freezing', 'thawing', 'notFreezable') });
    } else {
      setAmount(state, entry, 0);
    }
  }
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries: ordered.map((entry) => withClosing(state, entry)), transaction: { ...transaction, rows } } satisfies MergeResponse);
}

export function installMergeServer(server: FakeServer, state: BookingState): void {
  bookingInstaller(server, state)<MergeRequest>(MERGES, ({ entries }) => entriesOf(state)
    .filter(({ id }) => entries.some(({ stockEntryId }) => stockEntryId === id)).map(({ product }) => product.id), (...of) => merge(state, ...of));
}
