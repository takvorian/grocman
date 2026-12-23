import type {
  ActionCreateRequest, ActionResponse, ActionUpdateRequest, StateCreateRequest, StateResponse, StateUpdateRequest,
} from '@/api';
import { ACTION_ICONS } from '@/shared/i18n/dynamicKeys';
import { comparisonKey } from '@/shared/list';
import { HEX_COLOR } from '@/shared/ui';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, NAME_LENGTH, nameViolation, page, problem, refusedVersion, replaceProperties, takenValue, versionOf,
  type SortKeys, type Violation,
} from '@/test/masterData/masterDataServer';

/**
 * Test support only: the states and actions API of the backend (StateController, ActionController and their services) as
 * a stand-in for `FakeServer`. Codes and the order of the checks are those of the backend. The state is plain data the
 * tests read and change.
 */
export const STATES_PATH = '/api/v1/states';
export const ACTIONS_PATH = '/api/v1/actions';

/** A state as stored; the actions that propose it are counted from the actions. */
export type StoredState = Omit<StateResponse, 'usage'> & { stockEntries: number; transitions: number };
/** An action as stored: its proposed state by id. */
export type StoredAction = Omit<ActionResponse, 'usage' | 'defaultState'> & { defaultStateId?: number; transitions: number };

export interface StatesState {
  states: StoredState[];
  actions: StoredAction[];
  nextId: number;
}

function state(id: number, name: string, color: string, extra: Partial<StoredState> = {}): StoredState {
  return { id, version: 0, name, color, active: true, stockEntries: 0, transitions: 0, ...extra };
}

function action(id: number, name: string, icon: ActionResponse['icon'], extra: Partial<StoredAction> = {}): StoredAction {
  return { id, version: 0, name, icon, active: true, transitions: 0, ...extra };
}

/** A household: states 1–5 and actions 1–4. */
export function household(): StatesState {
  return {
    states: [
      state(1, 'cooked', '#7A3E8E', { stockEntries: 3, transitions: 2 }),
      state(2, 'thawed', '#2E86C1'),
      state(3, 'sliced', '#F3C623'),
      state(4, 'pickled', '#6B8E23', { active: false }),
      state(5, 'dried', '#A0522D', { active: false }),
    ],
    actions: [
      action(1, 'Cook', 'COOK', { defaultStateId: 1, transitions: 2 }),
      action(2, 'Thaw', 'THAW', { defaultStateId: 2 }),
      action(3, 'Pickle', 'PICKLE', { defaultStateId: 4 }),
      action(4, 'Bless', 'OTHER', { active: false }),
    ],
    nextId: 100,
  };
}

interface Endpoints<R, B> {
  path: string;
  /** Read each time: the tests may replace the records. */
  records: () => R[];
  inUseCode: string;
  sortKeys: SortKeys<R>;
  /** Bean validation of the request. */
  violations: (body: B) => Violation[];
  /** The rules of the service after the name; `current` is the record that is changed. */
  refused: (body: B, current?: R) => Violation | undefined;
  store: (body: B) => Partial<R>;
  created: (id: number, body: B) => R;
  uses: (record: R) => number;
  response: (record: R) => unknown;
  nextId: () => number;
}

/** Listing, creating, reading, changing and deleting: the same for both kinds of records. */
function installRecords<R extends { id: number; version: number; name: string; active: boolean },
  B extends { name: string }>(server: FakeServer, options: Endpoints<R, B>): void {
  const { path, records, response } = options;
  const RECORD = new RegExp(`^${path}/(\\d+)$`);
  const find = (match: RegExpExecArray) => records().find((entry) => entry.id === Number(match[1]));

  /** The name, whether it is free, then the rules of the record. */
  function refused(body: B, current?: R): Response | undefined {
    const [violation] = nameViolation('name', body.name, NAME_LENGTH);
    if (violation !== undefined) {
      return invalid(violation);
    }
    if (records().some((entry) => entry !== current && comparisonKey(entry.name) === comparisonKey(body.name))) {
      return takenValue('name', 'NAME_NOT_UNIQUE');
    }
    const further = options.refused(body, current);
    return further === undefined ? undefined : invalid(further);
  }

  server.on('GET', path, (request) => {
    const params = new URL(request.url).searchParams;
    const search = comparisonKey(params.get('q') ?? '');
    const active = params.get('active');
    return page(records().filter((entry) => (active === null || String(entry.active) === active)
      && comparisonKey(entry.name).includes(search)), params, { name: (entry) => comparisonKey(entry.name),
      active: (entry) => entry.active, ...options.sortKeys }, response, 'name');
  });
  server.on('POST', path, async (request) => {
    const body = await request.json() as B;
    const violations = options.violations(body);
    const refusal = violations.length > 0 ? invalid(...violations) : refused(body);
    if (refusal !== undefined) {
      return refusal;
    }
    const record = options.created(options.nextId(), { ...body, name: body.name.trim() });
    records().push(record);
    return jsonResponse(response(record), { status: 201 });
  });
  server.on('GET', RECORD, (_request, match) => {
    const record = find(match);
    return record === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(response(record));
  });
  server.on('PUT', RECORD, async (request, match) => {
    const { version, ...rest } = await request.json() as B & { version?: number };
    const body = rest as unknown as B;
    const violations = options.violations(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const record = find(match);
    const refusal = refusedVersion(version, record) ?? refused(body, record);
    if (record === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(record, options.store({ ...body, name: body.name.trim() }));
    return jsonResponse(response(record));
  });
  server.on('DELETE', RECORD, (request, match) => {
    const record = find(match);
    const refusal = refusedVersion(versionOf(request), record);
    if (record === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    if (options.uses(record) > 0) {
      return problem(409, options.inUseCode);
    }
    records().splice(records().indexOf(record), 1);
    return noContent();
  });
}

/** Installs both APIs on the fake server; returns the state they work on. */
export function installStatesServer(server: FakeServer, data: StatesState): StatesState {
  const nextId = () => {
    data.nextId += 1;
    return data.nextId - 1;
  };
  const stateUsage = ({ id, stockEntries, transitions }: StoredState): StateResponse['usage'] => {
    const actions = data.actions.filter(({ defaultStateId }) => defaultStateId === id).length;
    return { stockEntries, actions, transitions, total: stockEntries + actions + transitions };
  };
  const stateResponse = (entry: StoredState): StateResponse => {
    const { id, version, name, color, active } = entry;
    return { id, version, name, color, active, usage: stateUsage(entry) };
  };
  const actionResponse = ({ defaultStateId, transitions, ...entry }: StoredAction): ActionResponse => {
    const proposed = data.states.find(({ id }) => id === defaultStateId);
    return { ...entry, usage: { transitions, total: transitions },
      ...(proposed === undefined ? {} : { defaultState: { id: proposed.id, name: proposed.name } }) };
  };

  installRecords<StoredState, StateCreateRequest | StateUpdateRequest>(server, {
    path: STATES_PATH, records: () => data.states, inUseCode: 'STATE_IN_USE', sortKeys: {},
    violations: (body) => [...missing(body, 'name', 'color', 'active'),
      ...(HEX_COLOR.test(body.color) ? [] : [{ field: 'color', code: 'PATTERN' }])],
    refused: () => undefined,
    store: ({ name, color, active }) => ({ name, color: color.toUpperCase(), active }),
    created: (id, { name, color, active }) => state(id, name, color.toUpperCase(), { active }),
    uses: (entry) => stateUsage(entry).total, response: stateResponse, nextId,
  });
  installRecords<StoredAction, ActionCreateRequest | ActionUpdateRequest>(server, {
    path: ACTIONS_PATH, records: () => data.actions, inUseCode: 'ACTION_IN_USE', sortKeys: { icon: ({ icon }) => icon },
    violations: (body) => [...missing(body, 'name', 'icon', 'active'),
      ...(ACTION_ICONS.includes(body.icon) ? [] : [{ field: 'icon', code: 'INVALID' }])],
    /** ActionService.defaultState: it exists and is active, unless the action already has it. */
    refused: ({ defaultStateId }, current) => {
      if (defaultStateId === undefined) {
        return undefined;
      }
      const proposed = data.states.find(({ id }) => id === defaultStateId);
      if (proposed === undefined) {
        return { field: 'defaultStateId', code: 'UNKNOWN_ID' };
      }
      return proposed.active || current?.defaultStateId === defaultStateId ? undefined
        : { field: 'defaultStateId', code: 'REFERENCE_INACTIVE' };
    },
    store: ({ name, icon, defaultStateId, active }) => ({ name, icon, defaultStateId, active }),
    created: (id, { name, icon, defaultStateId, active }) => action(id, name, icon, { defaultStateId, active }),
    uses: ({ transitions }) => transitions, response: actionResponse, nextId,
  });
  return data;
}
