import type { TransitionCreateRequest, TransitionResponse, TransitionUpdateRequest } from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, problemResponse, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, page, problem, refusedVersion, replaceProperties, serverText, takenValue,
  versionOf, type SortKeys, type Violation,
} from '@/test/masterData/masterDataServer';
import type { ProductsState } from '@/test/products/productsServer';
import type { StatesState } from './statesServer';

/**
 * Test support only: the state transitions of the backend (ProductTransitionController, ProductTransitionService) as a
 * stand-in for `FakeServer`. Codes and the order of the checks are those of the backend. The transitions are plain data
 * the tests read and change; states, actions, products and locations are those of their own test servers.
 */
export const TRANSITIONS_PATH = '/api/v1/product-transitions';

export interface StoredTransition {
  id: number;
  version: number;
  productId: number;
  actionId: number;
  fromStateId?: number;
  toStateId: number;
  dueMode: TransitionResponse['dueMode'];
  dueDays?: number;
  targetLocationId?: number;
  yieldFactor: number;
}

type Draft = Omit<StoredTransition, 'id' | 'version' | 'productId'>;

const MAX_COPIES = 500;
const MAX_DAYS = 36_500;
/** Behind every text: values that are absent come last in the ascending order. */
const LAST = '\uffff';

export function transition(id: number, productId: number, actionId: number, toStateId: number,
  extra: Partial<StoredTransition> = {}): StoredTransition {
  return { id, version: 0, productId, actionId, toStateId, dueMode: 'KEEP', yieldFactor: 1, ...extra };
}

/**
 * Milk is cooked (31) and thawed once it is sliced (32), Cheese is cooked (33). With the states and actions of
 * `statesServer` and the products of `productsServer`.
 */
export function householdTransitions(): StoredTransition[] {
  return [
    transition(31, 1, 1, 1, { dueMode: 'REPLACE', dueDays: 3, targetLocationId: 2, yieldFactor: 0.95 }),
    transition(32, 1, 2, 2, { fromStateId: 3, dueMode: 'EARLIEST', dueDays: 1 }),
    transition(33, 3, 1, 1),
  ];
}

const draftOf = (body: Draft): Draft => ({ actionId: body.actionId, fromStateId: body.fromStateId,
  toStateId: body.toStateId, dueMode: body.dueMode, dueDays: body.dueDays, targetLocationId: body.targetLocationId,
  yieldFactor: body.yieldFactor });

/** Bean validation of the request, before anything is read. */
function malformed(body: Draft): Violation[] {
  return [
    ...missing(body, 'actionId', 'toStateId', 'dueMode', 'yieldFactor'),
    ...(body.dueDays !== undefined && body.dueDays < 0 ? [{ field: 'dueDays', code: 'POSITIVE_OR_ZERO' }] : []),
    ...(body.dueDays !== undefined && body.dueDays > MAX_DAYS
      ? [{ field: 'dueDays', code: 'MAX', args: [String(MAX_DAYS)] }] : []),
    ...(body.yieldFactor <= 0 ? [{ field: 'yieldFactor', code: 'POSITIVE' }] : []),
  ];
}

const same = (left: Pick<Draft, 'actionId' | 'fromStateId'>, right: Pick<Draft, 'actionId' | 'fromStateId'>): boolean =>
  left.actionId === right.actionId && left.fromStateId === right.fromStateId;

export function installTransitionsServer(server: FakeServer, states: StatesState, products: ProductsState,
  rows: StoredTransition[]): void {
  states.assigned = rows;
  const productOf = (id: number) => products.products.find((entry) => entry.id === id);
  const locationOf = (id: number | undefined) => products.locations.locations.find((entry) => entry.id === id);
  const stateOf = (id: number | undefined) => states.states.find((entry) => entry.id === id);
  const actionOf = (id: number) => states.actions.find((entry) => entry.id === id);
  const nameOf = (record: { name: string } | undefined): string => (record === undefined ? LAST : comparisonKey(record.name));
  const find = (match: RegExpExecArray) => rows.find(({ id }) => id === Number(match[1]));
  const nextId = () => {
    states.nextId += 1;
    return states.nextId - 1;
  };

  function response(entry: StoredTransition): TransitionResponse {
    const { id, version, dueMode, dueDays, yieldFactor } = entry;
    const [product, action, toState] = [productOf(entry.productId), actionOf(entry.actionId), stateOf(entry.toStateId)];
    const [fromState, location] = [stateOf(entry.fromStateId), locationOf(entry.targetLocationId)];
    if (product === undefined || action === undefined || toState === undefined) {
      throw new Error(`transition ${id} names a record that does not exist`);
    }
    return { id, version, dueMode, yieldFactor, ...(dueDays === undefined ? {} : { dueDays }),
      product: { id: product.id, name: product.name }, action: { id: action.id, name: action.name, icon: action.icon, active: action.active },
      toState: { id: toState.id, name: toState.name, color: toState.color, active: toState.active },
      ...(fromState === undefined ? {}
        : { fromState: { id: fromState.id, name: fromState.name, color: fromState.color, active: fromState.active } }),
      ...(location === undefined ? {} : { targetLocation: { id: location.id, name: location.name, active: location.active } }) };
  }

  /** A record chosen anew exists and is active; one the transition has already may be inactive. */
  function reference(field: string, id: number | undefined, record: { active: boolean } | undefined,
    current: number | undefined): Violation[] {
    return id === undefined ? [] : record === undefined ? [{ field, code: 'UNKNOWN_ID' }]
      : record.active || id === current ? [] : [{ field, code: 'REFERENCE_INACTIVE' }];
  }
  const references = (draft: Draft, current?: StoredTransition): Violation[] => [
    ...reference('actionId', draft.actionId, actionOf(draft.actionId), current?.actionId),
    ...reference('fromStateId', draft.fromStateId, stateOf(draft.fromStateId), current?.fromStateId),
    ...reference('toStateId', draft.toStateId, stateOf(draft.toStateId), current?.toStateId),
    ...reference('targetLocationId', draft.targetLocationId, locationOf(draft.targetLocationId), current?.targetLocationId),
  ];
  function refused(productId: number, draft: Draft, before: Violation[], current?: StoredTransition): Response | undefined {
    const violations = [...before, ...references(draft, current),
      ...(draft.fromStateId === draft.toStateId ? [{ field: 'toStateId', code: 'STATE_UNCHANGED' }] : []),
      ...(draft.dueMode === 'KEEP' && draft.dueDays !== undefined ? [{ field: 'dueDays', code: 'DUE_DATE_KEPT' }] : []),
      ...(draft.dueMode !== 'KEEP' && draft.dueDays === undefined ? [{ field: 'dueDays', code: 'NOT_NULL' }] : [])];
    if (violations.length > 0) {
      return invalid(...violations);
    }
    return rows.some((entry) => entry !== current && entry.productId === productId && same(entry, draft))
      ? takenValue('actionId', 'TRANSITION_EXISTS') : undefined;
  }
  const productViolations = (field: string, id: number): Violation[] =>
    reference(field, id, productOf(id), undefined);

  const sortKeys: SortKeys<StoredTransition> = {
    product: ({ productId }) => nameOf(productOf(productId)), action: ({ actionId }) => nameOf(actionOf(actionId)),
    fromState: ({ fromStateId }) => nameOf(stateOf(fromStateId)), toState: ({ toStateId }) => nameOf(stateOf(toStateId)),
    targetLocation: ({ targetLocationId }) => nameOf(locationOf(targetLocationId)), dueMode: ({ dueMode }) => dueMode,
    dueDays: ({ dueDays }) => dueDays ?? Infinity, yieldFactor: ({ yieldFactor }) => yieldFactor,
  };
  server.on('GET', TRANSITIONS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const wanted = (name: string, ...ids: (number | undefined)[]): boolean =>
      params.get(name) === null || ids.includes(Number(params.get(name)));
    return page(rows.filter((entry) => nameOf(productOf(entry.productId)).includes(comparisonKey(params.get('q') ?? ''))
      && wanted('productId', entry.productId) && wanted('actionId', entry.actionId)
      && wanted('stateId', entry.fromStateId, entry.toStateId)), params, sortKeys, response);
  });
  server.on('POST', TRANSITIONS_PATH, async (request) => {
    const { productId, ...sent } = await request.json() as TransitionCreateRequest;
    const body = { ...sent, yieldFactor: sent.yieldFactor ?? 1 };
    const violations = [...missing({ productId }, 'productId'), ...malformed(body)];
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const refusal = refused(productId, body, productViolations('productId', productId));
    if (refusal !== undefined) {
      return refusal;
    }
    const created: StoredTransition = { ...draftOf(body), id: nextId(), version: 0, productId };
    rows.push(created);
    return jsonResponse(response(created), { status: 201 });
  });

  const ONE = new RegExp(`^${TRANSITIONS_PATH}/(\\d+)$`);
  server.on('GET', ONE, (_request, match) => {
    const found = find(match);
    return found === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(response(found));
  });
  server.on('PUT', ONE, async (request, match) => {
    const { version, ...body } = await request.json() as TransitionUpdateRequest;
    const violations = malformed(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const found = find(match);
    const refusal = refusedVersion(version, found)
      ?? (found === undefined ? undefined : refused(found.productId, body, [], found));
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(found, draftOf(body));
    return jsonResponse(response(found));
  });
  server.on('DELETE', ONE, (request, match) => {
    const found = find(match);
    const refusal = refusedVersion(versionOf(request), found);
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    rows.splice(rows.indexOf(found), 1);
    return noContent();
  });

  server.on('POST', new RegExp(`^${TRANSITIONS_PATH}/(\\d+)/copies$`), async (request, match) => {
    const { productIds } = await request.json() as { productIds: number[] };
    if (productIds.length === 0 || productIds.length > MAX_COPIES) {
      return invalid({ field: 'productIds', code: 'SIZE', args: [String(MAX_COPIES), '1'] });
    }
    const source = find(match);
    if (source === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const at = (index: number): string => `productIds[${index}]`;
    const violations = [...productIds.flatMap((id, index) => (productIds.indexOf(id) < index
      ? [{ field: at(index), code: 'DUPLICATE' }] : productViolations(at(index), id))), ...references(source)];
    const taken = productIds.flatMap((id, index) => (rows.some((entry) => entry.productId === id && same(entry, source))
      ? [{ field: at(index), code: 'TRANSITION_EXISTS' }] : []));
    if (violations.length > 0) {
      return invalid(...violations, ...taken);
    }
    if (taken.length > 0) {
      return problemResponse(409, 'TRANSITION_EXISTS', serverText('server.error.TRANSITION_EXISTS'), {
        errors: taken.map(({ field, code }) => ({ field, code, message: serverText(`server.validation.${code}`) })) });
    }
    const copies = productIds.map((productId): StoredTransition => ({ ...draftOf(source), id: nextId(), version: 0, productId }));
    rows.push(...copies);
    return jsonResponse({ transitions: copies.map(response) }, { status: 201 });
  });
}
