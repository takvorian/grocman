import type {
  FieldError, ProductResponse, StockBookingResponse, StockEntryPreviewResponse, StockEntriesPatchRequest,
  StockEntriesPatchResponse, StockEntryResponse, StockTransactionResponse,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, page, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { ENTRIES, entriesOf, headViolations, isBooking, once, refusal, replaceContent, type BookingState } from './bookingServer';
import {
  applied, chillFollowing, contentOf, found, NOTE_MAX_LENGTH, refusedClosed, withDetails, type Part,
} from './entryServer';
import {
  dayOf, find, isKeyRequired, recordsReader, transactionOf, withoutUndefined, without, type Records,
} from './stockInServer';

/**
 * Test support only: many stock entries at once, as the backend answers it (StockEntryBulkService, DateCorrection, StockEntryFilter),
 * beside `installEntryServer`, whose rules of single entries it uses: `PATCH /stock-entries` with its preview, and the filters and the order of
 * `GET /stock-entries`. The refusals come in the order of the backend: the form of the single values, closed entries, outdated
 * versions, then every other 400 together.
 */
const MAX_ENTRIES = 500;
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;

type Edit = StockEntriesPatchRequest['entries'][number];
type Dates = Pick<StockEntryResponse, 'dueDate' | 'chillFrom'>;

interface Planned {
  entry: StockEntryResponse;
  moved: Part | undefined;
  /** The dates after the correction; `undefined`: none. */
  corrected: Dates | undefined;
  /** The entry with its details as saved. */
  detailed: StockEntryResponse;
  notFreezable: boolean;
}

/** Bean validation of the request, before anything is looked up. */
function formViolations({ entries, note }: StockEntriesPatchRequest): Violation[] {
  const size = (field: string, length: number, max: number, min = 0): Violation[] =>
    (length > max ? [{ field, code: 'SIZE', args: [String(max), String(min)] }] : []);
  return [
    ...(entries.length === 0 ? [{ field: 'entries', code: 'NOT_EMPTY' }] : size('entries', entries.length, MAX_ENTRIES)),
    ...size('note', note?.length ?? 0, NOTE_MAX_LENGTH),
    ...entries.flatMap((edit, index): Violation[] => {
      const at = (field: string): string => `entries[${index}].${field}`;
      const { tareWeight } = edit;
      return [
        ...((edit.version as number | undefined) === undefined ? [{ field: at('version'), code: 'NOT_NULL' }] : []),
        ...((edit.locationId as number | null | undefined) === null ? [{ field: at('locationId'), code: 'NOT_NULL' }] : []),
        ...(typeof tareWeight === 'number' && tareWeight < 0 ? [{ field: at('tareWeight'), code: 'POSITIVE_OR_ZERO' }] : []),
        ...(typeof tareWeight === 'number' && !AMOUNT.test(plainDecimal(tareWeight)) ? [{ field: at('tareWeight'), code: 'AMOUNT' }] : []),
        ...size(at('note'), edit.note?.length ?? 0, NOTE_MAX_LENGTH),
      ];
    }),
  ];
}

/** DateCorrection.appliedTo: a date sent wins, `null` clears it; "chill from" follows a changed due date. */
function dated(product: ProductResponse, before: StockEntryResponse, dates: Pick<Edit, 'dueDate' | 'chillFrom'>): Dates {
  const dueDate = dates.dueDate === undefined ? before.dueDate : dates.dueDate ?? undefined;
  const chillFrom = dates.chillFrom === undefined ? chillFollowing(product, before, dueDate) : dates.chillFrom ?? undefined;
  return withoutUndefined({ dueDate, chillFrom });
}

const sameDates = (left: Dates, right: Dates): boolean => left.dueDate === right.dueDate && left.chillFrom === right.chillFrom;

function plan(edit: Edit, index: number, entry: StockEntryResponse, records: Records, rules: { day: string; useDefaults: boolean; isPreview: boolean },
  violations: Violation[]): Planned {
  const path = `entries[${index}].`;
  const product = records.products.get(entry.product.id) as ProductResponse;
  const detailed = withDetails(entry, edit, records.containerTypes, path, violations);
  if (edit.locationId === undefined) {
    const first = edit.dueDate !== undefined ? 'dueDate' : edit.chillFrom !== undefined ? 'chillFrom' : undefined;
    if (first === undefined) {
      return { entry, moved: undefined, corrected: undefined, detailed, notFreezable: false };
    }
    if (typeof edit.dueDate === 'string' && product.neverExpires) {
      violations.push({ field: `${path}dueDate`, code: 'NEVER_EXPIRES' });
    }
    const corrected = dated(product, entry, edit);
    if (sameDates(corrected, entry)) {
      violations.push({ field: path + first, code: 'NOTHING_CHANGED' });
    }
    return { entry, moved: undefined, corrected, detailed, notFreezable: false };
  }
  if (edit.locationId === entry.location.id) {
    violations.push({ field: `${path}locationId`, code: 'SAME_LOCATION' });
  }
  const location = edit.locationId === entry.location.id ? undefined
    : find(records.locations, edit.locationId, `${path}locationId`, violations);
  const moved = applied({ path, location, ...withoutUndefined({ dueDate: edit.dueDate ?? undefined, confirmNotFreezable: edit.confirmNotFreezable }) },
    entry, records, rules, violations);
  // what the transfer cannot say: a cleared due date, another day to chill from
  const after = dated(product, { ...without(entry, 'dueDate', 'chillFrom'), ...withoutUndefined({ dueDate: moved.content.dueDate,
    chillFrom: moved.content.chillFrom }) }, { ...(edit.dueDate === null ? { dueDate: null } : {}),
    ...(edit.chillFrom === undefined ? {} : { chillFrom: edit.chillFrom }) });
  return { entry, moved, corrected: sameDates(after, moved.content) ? undefined : after, detailed, notFreezable: moved.notFreezable };
}

/** The entry as it is saved. */
function saved({ entry, moved, corrected, detailed }: Planned): StockEntryResponse {
  const content = moved?.content ?? contentOf(entry);
  const { dueDate, chillFrom } = corrected ?? content;
  return { ...without(detailed, 'location', 'dueDate', 'chillFrom', 'frozenOn'), location: content.location,
    ...withoutUndefined({ dueDate, chillFrom, frozenOn: content.frozenOn }) };
}

function shown(planned: Planned): StockEntryPreviewResponse {
  const { entry, moved, corrected, notFreezable } = planned;
  const { location, dueDate, chillFrom, frozenOn, containerType, tareWeight, note } = saved(planned);
  return { stockEntryId: entry.id, product: entry.product, transferred: moved !== undefined, corrected: corrected !== undefined,
    locationFrom: entry.location, location, freezing: moved?.freezing === true, thawing: moved?.thawing === true, notFreezable,
    ...withoutUndefined({ dueDateOld: entry.dueDate, dueDate, chillFromOld: entry.chillFrom, chillFrom, frozenOn, containerType, tareWeight, note }) };
}

/** The transactions of a save: at most one per booking type, the transfer first. */
function book(state: BookingState, body: StockEntriesPatchRequest, planned: readonly Planned[]): StockTransactionResponse[] {
  const kinds = [
    { type: 'TRANSFER', of: planned.filter(({ moved }) => moved !== undefined), keyId: body.transferKeyId },
    { type: 'INVENTORY', of: planned.filter(({ corrected }) => corrected !== undefined), keyId: body.correctionKeyId },
  ] as const;
  return kinds.filter(({ of }) => of.length > 0).map(({ type, of, keyId }) => {
    const head = transactionOf(state, type, withoutUndefined({ keyId, note: body.note, occurredAt: body.occurredAt }));
    const rows = of.map(({ entry, moved, corrected, detailed }, index): StockBookingResponse => {
      // the correction starts from what the transfer has made; container, tare and note are no part of either (FM-CT-2)
      const before = { ...detailed, ...(type === 'INVENTORY' && moved !== undefined ? moved.content : contentOf(entry)) };
      state.contents.set(`${head.id}/${entry.id}`, structuredClone({ ...without(before, 'containerType', 'tareWeight'),
        ...withoutUndefined({ containerType: detailed.containerType, tareWeight: detailed.tareWeight }) }));
      const { amount, unit } = entry.stockAmount;
      return { id: head.id * 10 + index, stockEntryId: entry.id, product: entry.product, unit, entryCreated: false, amount: 0, amountOld: amount,
        amountNew: amount, locationFrom: before.location, locationTo: saved({ entry, moved, corrected, detailed, notFreezable: false }).location,
        openedOld: entry.opened, openedNew: entry.opened };
    });
    const transaction = { ...head, rows };
    state.transactions.push(transaction);
    return transaction;
  });
}

function change(state: BookingState, records: Records, body: StockEntriesPatchRequest, isPreview: boolean): Response {
  const form = formViolations(body);
  if (form.length > 0) {
    return invalid(...form);
  }
  const named = body.entries.map(({ stockEntryId }, index) => ({ path: `entries[${index}].`, id: stockEntryId }));
  const closed = refusedClosed(state, named);
  if (closed !== undefined) {
    return closed;
  }
  const all = entriesOf(state);
  const stale = body.entries.flatMap(({ stockEntryId, version }, index): FieldError[] => {
    const entry = all.find(({ id }) => id === stockEntryId);
    return entry === undefined || entry.version === version ? [] : [{ field: `entries[${index}].version`, code: 'CONCURRENT_MODIFICATION',
      message: serverText('server.validation.CONCURRENT_MODIFICATION') }];
  });
  if (stale.length > 0) {
    return refusal(409, 'CONCURRENT_MODIFICATION', [], { errors: stale });
  }
  const violations: Violation[] = [];
  const rules = { day: dayOf(body.occurredAt), useDefaults: body.useDefaults !== false, isPreview };
  const planned = found(state, named, violations).flatMap((entry, index) => (entry === undefined ? []
    : [plan(body.entries[index] as Edit, index, entry, records, rules, violations)]));
  const kinds = [{ type: 'TRANSFER', field: 'transferKeyId', isBooked: planned.some(({ moved }) => moved !== undefined) },
    { type: 'INVENTORY', field: 'correctionKeyId', isBooked: planned.some(({ corrected }) => corrected !== undefined) }] as const;
  violations.push(...headViolations(state, 'REVERSAL', withoutUndefined({ occurredAt: body.occurredAt }))
    .filter(({ field }) => field === 'occurredAt')); // whatever is booked
  for (const { type, field } of kinds.filter(({ isBooked }) => isBooked)) { // a key for what is not booked is not looked at
    violations.push(...headViolations(state, type, withoutUndefined({ keyId: body[field] }), isPreview).map(({ code }) => ({ field, code })));
  }
  if (violations.length > 0) {
    return invalid(...violations);
  }
  if (isPreview) {
    const [transfer, correction] = kinds.map(({ type, isBooked }) => (isBooked ? { keyRequired: isKeyRequired(state, type) } : undefined));
    return jsonResponse({ entries: [], transactions: [], preview: { occurredAt: body.occurredAt ?? new Date().toISOString(), entries: planned.map(shown),
      ...withoutUndefined({ transfer, correction }) } } satisfies StockEntriesPatchResponse);
  }
  const transactions = book(state, body, planned);
  for (const one of planned) {
    const after = saved(one);
    if (JSON.stringify(sortedFields(after)) !== JSON.stringify(sortedFields(one.entry))) { // Hibernate counts only a record that differs
      replaceContent(one.entry, after);
    }
  }
  return jsonResponse({ entries: planned.map(({ entry }) => entry), transactions } satisfies StockEntriesPatchResponse);
}

const sortedFields = (entry: StockEntryResponse): [string, unknown][] => Object.entries(entry).sort(([left], [right]) => (left < right ? -1 : 1));

type SortKey = (entry: StockEntryResponse) => string | number | boolean | undefined;
const SORT_KEYS: Readonly<Record<string, SortKey>> = {
  product: ({ product }) => comparisonKey(product.name), location: ({ location }) => comparisonKey(location.name),
  state: ({ state }) => (state === undefined ? undefined : comparisonKey(state.name)), amount: ({ stockAmount }) => stockAmount.amount,
  dueDate: ({ dueDate }) => dueDate, chillFrom: ({ chillFrom }) => chillFrom, purchasedOn: ({ purchasedOn }) => purchasedOn,
  createdAt: ({ createdAt }) => createdAt, closedAt: ({ closedAt }) => closedAt, tareWeight: ({ tareWeight }) => tareWeight,
  containerType: ({ containerType }) => (containerType === undefined ? undefined : comparisonKey(containerType.name)),
  opened: ({ opened }) => opened, id: ({ id }) => id,
};

/** GET /stock-entries: the filters; without a value of the property sorted by, an entry comes last either way. */
function list(state: BookingState, params: URLSearchParams): Response {
  const [dueFrom, dueTo] = [params.get('dueFrom'), params.get('dueTo')];
  if (dueFrom !== null && dueTo !== null && dueTo < dueFrom) {
    return invalid({ field: 'dueTo', code: 'PERIOD_REVERSED' });
  }
  const [field = '', direction] = (params.get('sort') ?? 'dueDate').split(',');
  const keyOf = SORT_KEYS[field];
  if (keyOf === undefined) {
    return invalid({ field: 'sort', code: 'NOT_SORTABLE', args: [field] });
  }
  const isWanted = (name: string, value: number | boolean | undefined): boolean => !params.has(name) || params.get(name) === String(value);
  const all = params.get('open') === 'false' ? [...state.closed.values()].map(({ entry }) => entry.entry) : entriesOf(state);
  const sorted = all.filter(({ product, location, state: of, containerType, opened, dueDate }) => isWanted('productId', product.id)
    && isWanted('locationId', location.id) && isWanted('stateId', of?.id) && isWanted('containerTypeId', containerType?.id) && isWanted('opened', opened)
    && (dueFrom === null || (dueDate !== undefined && dueDate >= dueFrom)) && (dueTo === null || (dueDate !== undefined && dueDate <= dueTo)))
    .sort((left, right) => {
      const [a, b] = [keyOf(left), keyOf(right)];
      return Number(a === undefined) - Number(b === undefined)
        || (a === undefined || b === undefined || a === b ? 0 : (a < b ? -1 : 1) * (direction === 'desc' ? -1 : 1)) || left.id - right.id;
    });
  const paging = new URLSearchParams([...params].filter(([name]) => name !== 'sort'));
  return page(sorted.map((entry, id) => ({ id, entry })), paging, {}, ({ entry }) => entry);
}

export function installEntriesServer(server: FakeServer, state: BookingState): void {
  const recordsOf = recordsReader(server);
  server.on('GET', ENTRIES, (request) => list(state, new URL(request.url).searchParams));
  server.on('PATCH', ENTRIES, async (request) => {
    const body = await request.clone().json() as StockEntriesPatchRequest;
    const ids = new Set(body.entries.map(({ stockEntryId }) => stockEntryId));
    const records = await recordsOf(entriesOf(state).filter(({ id }) => ids.has(id)).map(({ product }) => product.id));
    return isBooking(request) ? once(state, request, () => change(state, records, body, false)) : change(state, records, body, true);
  });
}
