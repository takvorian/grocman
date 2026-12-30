import type {
  FieldError, ProductResponse, StateChangeLineRequest, StateChangePreviewLineResponse, StateChangeRequest, StateChangeResponse, StockBookingResponse,
  StockEntryResponse, UnitRef,
} from '@/api';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold } from '@/test/labels/labelsServer';
import { invalid, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { completeProducts } from '@/test/products/productsServer';
import { household as statesHousehold, installStatesServer, type StatesState } from '@/test/states/statesServer';
import { householdTransitions, installTransitionsServer, type StoredTransition } from '@/test/states/transitionsServer';
import { entriesOf, headViolations, refusal, replaceContent, type BookingState } from './bookingServer';
import { chillFollowing, contentOf, found, previewed, refusedClosed, refusedStale, take, withContent, type Part, type Taken } from './entryServer';
import {
  bookingInstaller, converted, dayOf, dueProposal, earlier, find, isKeyRequired, isStorableAmount, isStorablePrice, leftEmpty, nextEntryId, passageOf, plusDays, priced, putEntry, refOf, round, transactionOf,
  unitNamed, without, withoutUndefined, type Records,
} from './stockInServer';

/**
 * Test support only: state changes as the backend answers them (StateChangeService, StateChange), beside `installEntryServer`, by the transitions
 * maintained: closed entries first, then stale versions, then actions that do not exist for an entry, every 400 together, then stock that is not there.
 */
export const STATE_CHANGES = '/api/v1/stock/state-changes';

export interface StateChangesState {
  states: StatesState;
  transitions: StoredTransition[];
}

interface Planned {
  entry: StockEntryResponse;
  line: StateChangeLineRequest;
  transition: StoredTransition;
  part: Part;
  taken: Taken;
  amount: number;
  entered?: { amount: number; unit: UnitRef } | undefined;
}

/** StateChange.applied */
function applied(path: string, line: StateChangeLineRequest, entry: StockEntryResponse, transition: StoredTransition, records: Records, body: StateChangeRequest,
  isPreview: boolean, violations: Violation[]): Part {
  const product = records.products.get(entry.product.id) as ProductResponse;
  const useDefaults = body.useDefaults !== false;
  const { dueMode, dueDays = 0, targetLocationId } = transition;
  const isEmpty = leftEmpty(line, ['CHILL_FROM'], path, violations);
  const from = records.locations.find(({ id }) => id === entry.location.id);
  const proposed = records.locations.find(({ id, active }) => id === targetLocationId && active);
  const location = (line.locationId === undefined ? (useDefaults ? proposed : undefined)
    : line.locationId === from?.id ? from : find(records.locations, line.locationId, `${path}locationId`, violations)) ?? from;
  const passage = passageOf(from, location);
  const notFreezable = passage === 'FREEZING' && !product.freezable;
  if (notFreezable && !isPreview && line.confirmNotFreezable !== true) {
    violations.push({ field: `${path}confirmNotFreezable`, code: 'NOT_FREEZABLE', args: [product.name] });
  }
  if (line.dueDate !== undefined && dueMode === 'KEEP' && product.neverExpires && line.dueDate !== entry.dueDate) {
    violations.push({ field: `${path}dueDate`, code: 'NEVER_EXPIRES' });
  }
  const day = dayOf(body.occurredAt);
  const byTransition = dueMode === 'KEEP' ? entry.dueDate : dueMode === 'REPLACE' ? plusDays(day, dueDays) : earlier(entry.dueDate, plusDays(day, dueDays));
  const isFrozenByUser = passage === 'FREEZING' && location?.id !== targetLocationId;
  const dueDate = line.dueDate ?? (!useDefaults ? entry.dueDate
    : dueMode === 'KEEP' || isFrozenByUser ? dueProposal(product, byTransition, passage, false, undefined, day) : byTransition);
  const chillFrom = line.chillFrom ?? (isEmpty('CHILL_FROM') ? undefined : chillFollowing(product, entry, dueDate));
  return { notFreezable, freezing: passage === 'FREEZING', thawing: passage === 'THAWING', content: { location: location === undefined ? entry.location : refOf(location), opened: false,
    ...withoutUndefined({ dueDate, chillFrom, containerType: entry.containerType, tareWeight: entry.tareWeight,
      frozenOn: passage === 'FREEZING' ? day : passage === 'THAWING' ? undefined : entry.frozenOn }) } };
}

/** StateChangeService.plan */
function planned(state: BookingState, { states, transitions }: StateChangesState, records: Records, body: StateChangeRequest, isPreview: boolean): Response | Planned[] {
  const named = body.lines.map(({ stockEntryId, version }, index) => ({ path: `lines[${index}].`, id: stockEntryId, version }));
  const refused = refusedClosed(state, named) ?? refusedStale(state, named);
  if (refused !== undefined) {
    return refused;
  }
  const violations = headViolations(state, 'STATE_CHANGE', body, isPreview);
  const impossible: FieldError[] = [];
  const possible = found(state, named, violations).flatMap((entry, index) => {
    const line = body.lines[index] as StateChangeLineRequest;
    const path = `lines[${index}].`;
    const transition = transitions.find((one) => one.actionId === line.actionId && one.productId === entry?.product.id && one.fromStateId === entry.state?.id);
    if (entry !== undefined && transition === undefined) {
      impossible.push({ field: `${path}actionId`, code: 'STATE_CHANGE_NOT_POSSIBLE', message: serverText('server.validation.STATE_CHANGE_NOT_POSSIBLE', entry.product.name) });
    }
    return entry === undefined || transition === undefined ? [] : [{ entry, line, path, transition }];
  });
  if (impossible.length > 0) {
    return refusal(422, 'STATE_CHANGE_NOT_POSSIBLE', [], { errors: impossible });
  }
  const parts = possible.map(({ entry, line, path, transition }) => {
    const isActive = (list: readonly { id: number; active: boolean }[], id: number): boolean => list.some((one) => one.id === id && one.active);
    if (!isActive(states.actions, transition.actionId)) {
      violations.push({ field: `${path}actionId`, code: 'REFERENCE_INACTIVE' });
    } else if (!isActive(states.states, transition.toStateId)) {
      violations.push({ field: `${path}actionId`, code: 'TARGET_STATE_INACTIVE' });
    }
    return applied(path, line, entry, transition, records, body, isPreview, violations);
  });
  const results = possible.map(({ entry, line: { resultAmount }, path }) => {
    const product = records.products.get(entry.product.id) as ProductResponse;
    const unit = resultAmount === undefined ? undefined : unitNamed(resultAmount.unit, product, `${path}resultAmount.unit`, violations);
    return resultAmount === undefined || unit === undefined ? undefined : { entered: { amount: resultAmount.amount, unit },
      amount: converted(resultAmount.amount, unit, product, `${path}resultAmount.unit`, violations, state.barcodes.find(({ id }) => id === entry.productBarcodeId)) };
  });
  const taken = take(state, possible.map(({ entry, line: { amount, unit }, path }) => ({ path, entry, amount, unit })), records, violations);
  if (taken instanceof Response) {
    return taken;
  }
  const plans = possible.map(({ entry, line, path, transition }, index): Planned => {
    const given = results[index];
    const out = taken[index] as Taken;
    const amount = given?.amount ?? round(out.stockAmount * transition.yieldFactor);
    const value = entry.value === undefined ? 0 : entry.value * out.stockAmount / entry.stockAmount.amount;
    if (amount === 0 || !isStorableAmount(amount)) {
      violations.push({ field: `${path}resultAmount`, code: 'RESULT_AMOUNT_OUT_OF_RANGE' });
    } else if (!isStorablePrice(value / amount)) {
      violations.push({ field: `${path}resultAmount`, code: 'PRICE_OUT_OF_RANGE' });
    }
    return { entry, line, transition, part: parts[index] as Part, taken: out, amount, entered: given?.entered };
  });
  return violations.length > 0 ? invalid(...violations) : plans;
}

/** FM-ST-4: the value is that of what went in, whatever comes out. */
const valueOfTaken = ({ entry: { value, stockAmount }, taken }: Planned): { value?: number } =>
  (value === undefined ? {} : { value: round(value * taken.stockAmount / stockAmount.amount) });
const restOf = ({ entry, taken }: Planned): Part & Taken => ({ content: contentOf(entry), freezing: false, thawing: false, notFreezable: false,
  stockAmount: round(entry.stockAmount.amount - taken.stockAmount) });

function change(state: BookingState, changes: StateChangesState, records: Records, body: StateChangeRequest, isPreview: boolean): Response {
  const plans = planned(state, changes, records, body, isPreview);
  if (plans instanceof Response) {
    return plans;
  }
  const toState = ({ transition }: Planned) => {
    const { id, name, color } = changes.states.states.find((one) => one.id === transition.toStateId) as StatesState['states'][number];
    return { id, name, color };
  };
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, 'STATE_CHANGE'), occurredAt: body.occurredAt ?? new Date().toISOString(),
      lines: plans.map((plan): StateChangePreviewLineResponse => {
        const { entry, transition: { actionId, dueMode, dueDays, yieldFactor }, taken, amount } = plan;
        const rest = restOf(plan);
        const action = changes.states.actions.find(({ id }) => id === actionId) as { id: number; name: string };
        return { stockEntryId: entry.id, product: entry.product, action: refOf(action), dueMode, yieldFactor, stateTo: toState(plan),
          takenAmount: { amount: taken.stockAmount, unit: entry.stockAmount.unit }, priceMissing: entry.value === undefined,
          ...withoutUndefined({ dueDays, stateFrom: entry.state }),
          result: { ...without(previewed(entry, { ...plan.part, stockAmount: amount }, rest.stockAmount > 0), 'value', 'pricePerUnit'),
            ...priced(valueOfTaken(plan).value, amount) },
          ...(rest.stockAmount === 0 ? {} : { rest: previewed(entry, rest, false) }) };
      }) } } satisfies StateChangeResponse);
  }
  const transaction = transactionOf(state, 'STATE_CHANGE', body);
  const rows: StockBookingResponse[] = [];
  const entries: StockEntryResponse[] = [];
  const add = (entry: StockEntryResponse, before: StockEntryResponse, more: Pick<StockBookingResponse, 'entryCreated' | 'amount'> & Partial<StockBookingResponse>,
    entered?: Taken['entered']): void => {
    rows.push({ id: transaction.id * 10 + rows.length, stockEntryId: entry.id, product: entry.product, unit: entry.stockAmount.unit, amountNew: entry.stockAmount.amount,
      locationFrom: before.location, locationTo: entry.location, openedOld: before.opened, openedNew: entry.opened,
      ...withoutUndefined({ stateFrom: before.state, stateTo: entry.state }),
      ...(entered === undefined ? {} : { enteredAmount: entered.amount, enteredUnit: entered.unit }), ...more });
    entries.push(entry);
  };
  for (const plan of plans) {
    const { entry, part, taken, amount, entered } = plan;
    const before = structuredClone(entry);
    const rest = restOf(plan);
    const changed = { ...without(withContent(before, { ...part, stockAmount: amount }), 'value', 'pricePerUnit'), ...valueOfTaken(plan), state: toState(plan) };
    state.contents.set(`${transaction.id}/${entry.id}`, before);
    if (rest.stockAmount === 0) {
      replaceContent(entry, changed);
      add(entry, before, { entryCreated: false, amount: round(amount - before.stockAmount.amount), amountOld: before.stockAmount.amount }, taken.entered);
    } else {
      replaceContent(entry, withContent(before, rest));
      add(entry, before, { entryCreated: false, amount: -taken.stockAmount, amountOld: before.stockAmount.amount }, taken.entered);
      const made = { ...without(changed, 'externalRef'), id: nextEntryId(state), version: 0 };
      putEntry(state, made, records);
      add(made, before, { entryCreated: true, amount }, entered);
    }
  }
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries, transaction: { ...transaction, rows } } satisfies StateChangeResponse);
}

/** With the states, actions and state changes of the household, which the test may change. */
export function installStateChangeServer(server: FakeServer, state: BookingState): StateChangesState {
  const { products } = labelsHousehold();
  products.products.push(completeProducts()[0]);
  const changes = { states: installStatesServer(server, statesHousehold()), transitions: householdTransitions() };
  installTransitionsServer(server, changes.states, products, changes.transitions);
  bookingInstaller(server, state)<StateChangeRequest>(STATE_CHANGES, ({ lines }) => entriesOf(state)
    .filter(({ id }) => lines.some(({ stockEntryId }) => stockEntryId === id)).map(({ product }) => product.id), (...of) => change(state, changes, ...of));
  return changes;
}
