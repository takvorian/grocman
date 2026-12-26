import type {
  ActionCreateRequest, ActionResponse, ActionUpdateRequest, StateCreateRequest, StateResponse, StateUpdateRequest,
} from '@/api';
import { ACTION_ICONS } from '@/shared/i18n/dynamicKeys';
import { comparisonKey } from '@/shared/list';
import { HEX_COLOR } from '@/shared/ui';
import type { FakeServer } from '@/test/fakeServer';
import { invalid, missing, page, type SortKeys } from '@/test/masterData/masterDataServer';
import { installNamedRecords, refusedName } from '@/test/masterData/recordsServer';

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
  /** The state changes of products there are as records, beside those only counted at a state or an action. */
  assigned?: { actionId: number; fromStateId?: number; toStateId: number }[];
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

/** The list of one kind, searched by name and filtered by "active". */
function installList<R extends { id: number; name: string; active: boolean }>(server: FakeServer, path: string,
  records: () => R[], sortKeys: SortKeys<R>, response: (record: R) => unknown): void {
  server.on('GET', path, (request) => {
    const params = new URL(request.url).searchParams;
    const search = comparisonKey(params.get('q') ?? '');
    const active = params.get('active');
    return page(records().filter((entry) => (active === null || String(entry.active) === active)
      && comparisonKey(entry.name).includes(search)), params, { name: (entry) => comparisonKey(entry.name),
      active: (entry) => entry.active, ...sortKeys }, response, 'name');
  });
}

/** Installs both APIs on the fake server; returns the state they work on. */
export function installStatesServer(server: FakeServer, data: StatesState): StatesState {
  const nextId = () => {
    data.nextId += 1;
    return data.nextId - 1;
  };
  const stateUsage = ({ id, stockEntries, transitions: counted }: StoredState): StateResponse['usage'] => {
    const actions = data.actions.filter(({ defaultStateId }) => defaultStateId === id).length;
    const transitions = counted + (data.assigned ?? []).filter(({ fromStateId, toStateId }) => fromStateId === id
      || toStateId === id).length;
    return { stockEntries, actions, transitions, total: stockEntries + actions + transitions };
  };
  const stateResponse = (entry: StoredState): StateResponse => {
    const { id, version, name, color, active } = entry;
    return { id, version, name, color, active, usage: stateUsage(entry) };
  };
  const actionUses = ({ id, transitions }: StoredAction): number => transitions
    + (data.assigned ?? []).filter(({ actionId }) => actionId === id).length;
  const actionResponse = (stored: StoredAction): ActionResponse => {
    const { id, version, name, icon, active, defaultStateId } = stored;
    const transitions = actionUses(stored);
    const proposed = data.states.find(({ id }) => id === defaultStateId);
    return { id, version, name, icon, active, usage: { transitions, total: transitions },
      ...(proposed === undefined ? {} : { defaultState: { id: proposed.id, name: proposed.name } }) };
  };

  installList(server, STATES_PATH, () => data.states, {}, stateResponse);
  installNamedRecords<StoredState, StateCreateRequest | StateUpdateRequest>(server, {
    path: STATES_PATH, records: () => data.states, inUseCode: 'STATE_IN_USE',
    violations: (body) => [...missing(body, 'name', 'color', 'active'),
      ...(HEX_COLOR.test(body.color) ? [] : [{ field: 'color', code: 'PATTERN' }])],
    refused: ({ name }) => refusedName(name),
    store: ({ name, color, active }) => ({ name: name.trim(), color: color.toUpperCase(), active }),
    created: (id, { name, color, active }) => state(id, name.trim(), color.toUpperCase(), { active }),
    uses: (entry) => stateUsage(entry).total, response: stateResponse, nextId,
  });
  installList(server, ACTIONS_PATH, () => data.actions, { icon: ({ icon }) => icon }, actionResponse);
  installNamedRecords<StoredAction, ActionCreateRequest | ActionUpdateRequest>(server, {
    path: ACTIONS_PATH, records: () => data.actions, inUseCode: 'ACTION_IN_USE',
    violations: (body) => [...missing(body, 'name', 'icon', 'active'),
      ...(ACTION_ICONS.includes(body.icon) ? [] : [{ field: 'icon', code: 'INVALID' }])],
    refused: ({ name }) => refusedName(name),
    /** ActionService.defaultState: it exists and is active, unless the action already has it. */
    refusedAfterName: ({ defaultStateId }, current) => {
      if (defaultStateId === undefined) {
        return undefined;
      }
      const proposed = data.states.find(({ id }) => id === defaultStateId);
      if (proposed === undefined) {
        return invalid({ field: 'defaultStateId', code: 'UNKNOWN_ID' });
      }
      return proposed.active || current?.defaultStateId === defaultStateId ? undefined
        : invalid({ field: 'defaultStateId', code: 'REFERENCE_INACTIVE' });
    },
    store: ({ name, icon, defaultStateId, active }) => ({ name: name.trim(), icon, defaultStateId, active }),
    created: (id, { name, icon, defaultStateId, active }) => action(id, name.trim(), icon, { defaultStateId, active }),
    uses: actionUses, response: actionResponse, nextId,
  });
  return data;
}
