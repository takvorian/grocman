import type {
  ContainerTypeCreateRequest, ContainerTypeResponse, ContainerTypeUpdateRequest, LocationCreateRequest, LocationResponse,
  LocationUpdateRequest, UnitRef,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, NAME_LENGTH, nameViolation, page, problem, refusedVersion, reorder, replaceProperties, takenValue,
  tooLong, versionOf, wholeList, type Violation,
} from '@/test/masterData/masterDataServer';
import { installUnitsServer, shippedUnits, type UnitsState } from '@/test/units/unitsServer';

/**
 * Test support only: the locations and container types API of the backend (LocationController, ContainerTypeController
 * and their services) as a stand-in for `FakeServer`, with the units a capacity is given in. Codes and the order of the
 * checks are those of the backend. The state is plain data the tests read and change.
 */
export const LOCATIONS_PATH = '/api/v1/locations';
export const CONTAINER_TYPES_PATH = '/api/v1/container-types';

export type StoredLocation = Omit<LocationResponse, 'usage'> & { usage: Omit<LocationResponse['usage'], 'total'> };
/** A container type as stored: its capacity unit by id. */
export type StoredContainerType = Omit<ContainerTypeResponse, 'capacityUnit'> & { capacityUnitId?: number };

export interface LocationsState {
  locations: StoredLocation[];
  containerTypes: StoredContainerType[];
  units: UnitsState;
  nextId: number;
}

function location(id: number, name: string, type: LocationResponse['type'], [stockEntries, consume, standard]:
  readonly [number, number, number], extra: Partial<StoredLocation> = {}): StoredLocation {
  return { id, version: 0, name, type, sortOrder: id, active: true, usage: { stockEntries,
    consumeLocationForProducts: consume, defaultLocationForProducts: standard }, ...extra };
}

function containerType(id: number, name: string, tareWeight: number, usageCount: number,
  extra: Partial<StoredContainerType> = {}): StoredContainerType {
  return { id, version: 0, name, tareWeight, usageCount, sortOrder: id, active: true, ...extra };
}

/** A household: locations 1–4 and container types 1–4, each in this order. */
export function household(): LocationsState {
  return {
    locations: [
      location(1, 'Fridge', 'COOLING', [24, 31, 12], { description: 'Kitchen' }),
      location(2, 'Freezer', 'FREEZER', [18, 0, 9]),
      location(3, 'Pantry', 'NORMAL', [0, 0, 0], { description: 'Tins, vegetables' }),
      location(4, 'Café shelf', 'NORMAL', [0, 0, 0], { active: false }),
    ],
    containerTypes: [
      containerType(1, 'Clip jar 1 l', 345, 12, { capacityAmount: 1000, capacityUnitId: 3, note: 'With a rubber ring' }),
      containerType(2, 'Screw jar', 240.5, 0),
      containerType(3, 'Émail bowl', 1188, 0, { capacityAmount: 2.5, capacityUnitId: 6 }),
      containerType(4, 'Box', 60, 0, { active: false }),
    ],
    units: shippedUnits(),
    nextId: 100,
  };
}

const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;

/** `@Amount`: at most 11 and 4 digits. */
function amountViolations(field: string, amount: number | undefined): Violation[] {
  return amount === undefined || AMOUNT.test(plainDecimal(amount)) ? [] : [{ field, code: 'AMOUNT' }];
}

function locationViolations(body: LocationCreateRequest): Violation[] {
  return [...missing(body, 'name', 'type', 'active'), ...tooLong('description', body.description)];
}

function containerTypeViolations(body: ContainerTypeCreateRequest): Violation[] {
  const { tareWeight, capacityAmount } = body;
  return [
    ...missing(body, 'name', 'tareWeight', 'active'),
    ...(tareWeight < 0 ? [{ field: 'tareWeight', code: 'POSITIVE_OR_ZERO' }] : []),
    ...amountViolations('tareWeight', tareWeight),
    ...(capacityAmount !== undefined && capacityAmount <= 0 ? [{ field: 'capacityAmount', code: 'POSITIVE' }] : []),
    ...amountViolations('capacityAmount', capacityAmount),
    ...tooLong('note', body.note),
  ];
}

function nameTaken(records: readonly { id: number; name: string }[], name: string, ownId?: number): Response | undefined {
  return records.some((entry) => entry.id !== ownId && comparisonKey(entry.name) === comparisonKey(name))
    ? takenValue('name', 'NAME_NOT_UNIQUE') : undefined;
}

const bySortOrder = <T extends { sortOrder: number; id: number }>(records: readonly T[]) =>
  [...records].sort((left, right) => left.sortOrder - right.sortOrder || left.id - right.id);

interface Endpoints<R extends { id: number; version: number; name: string; sortOrder: number }, B> {
  path: string;
  /** Property of the order request. */
  orderField: string;
  records: R[];
  inUseCode: string;
  violations: (body: B) => Violation[];
  /** The rules after the version, before the name is compared. */
  refused: (body: B) => Response | undefined;
  store: (body: B) => Partial<R>;
  uses: (record: R) => number;
  response: (record: R) => unknown;
  nextId: () => number;
  created: (id: number, sortOrder: number, body: B) => R;
}

/** Creating, reading, changing, deleting and ordering: the same for both kinds of records. */
function installRecords<R extends { id: number; version: number; name: string; sortOrder: number },
  B extends { name: string }>(server: FakeServer, options: Endpoints<R, B>): void {
  const { path, records, response } = options;
  const find = (match: RegExpExecArray) => records.find((entry) => entry.id === Number(match[1]));
  const refused = (body: B, ownId?: number) => options.refused(body) ?? nameTaken(records, body.name, ownId);
  const RECORD = new RegExp(`^${path}/(\\d+)$`);

  server.on('POST', path, async (request) => {
    const body = await request.json() as B;
    const violations = options.violations(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const refusal = refused(body);
    if (refusal !== undefined) {
      return refusal;
    }
    const record = options.created(options.nextId(), Math.max(0, ...records.map(({ sortOrder }) => sortOrder)) + 1, body);
    records.push(record);
    return jsonResponse(response(record), { status: 201 });
  });
  server.on('GET', RECORD, (_request, match) => {
    const record = find(match);
    return record === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(response(record));
  });
  server.on('PUT', RECORD, async (request, match) => {
    const { version, ...body } = await request.json() as B & { version?: number };
    const violations = options.violations(body as unknown as B);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const record = find(match);
    const refusal = refusedVersion(version, record) ?? refused(body as unknown as B, record?.id);
    if (record === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(record, options.store(body as unknown as B));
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
    records.splice(records.indexOf(record), 1);
    return noContent();
  });
  server.on('PUT', `${path}/order`, async (request) => {
    const body = await request.json() as Record<string, { id: number; version: number }[]>;
    return reorder(options.orderField, records, body[options.orderField] ?? [])
      ?? wholeList(bySortOrder(records).map(response));
  });
}

/** Installs both APIs and that of the units on the fake server; returns the state they work on. */
export function installLocationsServer(server: FakeServer, state: LocationsState): LocationsState {
  installUnitsServer(server, state.units);
  const nextId = () => {
    state.nextId += 1;
    return state.nextId - 1;
  };
  const usesOf = ({ usage }: StoredLocation) => usage.stockEntries + usage.consumeLocationForProducts
    + usage.defaultLocationForProducts;
  const locationResponse = (entry: StoredLocation): LocationResponse => ({ ...entry,
    usage: { ...entry.usage, total: usesOf(entry) } });
  const unitRef = (id: number | undefined): UnitRef | undefined => {
    const unit = state.units.units.find((entry) => entry.id === id);
    return unit === undefined ? undefined : { id: unit.id, name: unit.name, namePlural: unit.namePlural,
      abbreviation: unit.abbreviation, decimals: unit.decimals };
  };
  const containerTypeResponse = ({ capacityUnitId, ...entry }: StoredContainerType): ContainerTypeResponse => ({ ...entry,
    capacityUnit: unitRef(capacityUnitId) });
  const refusedName = (name: string): Response | undefined => {
    const [violation] = nameViolation('name', name, NAME_LENGTH);
    return violation === undefined ? undefined : invalid(violation);
  };

  server.on('GET', LOCATIONS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const search = comparisonKey(params.get('q') ?? '');
    const type = params.get('type');
    const active = params.get('active');
    return page(state.locations.filter((entry) => (type === null || entry.type === type)
      && (active === null || String(entry.active) === active) && comparisonKey(entry.name).includes(search)), params, {
      name: (entry) => comparisonKey(entry.name), type: (entry) => entry.type, sortOrder: (entry) => entry.sortOrder,
      active: (entry) => entry.active,
    }, locationResponse, 'sortOrder');
  });
  installRecords<StoredLocation, LocationCreateRequest | LocationUpdateRequest>(server, {
    path: LOCATIONS_PATH, orderField: 'locations', records: state.locations, inUseCode: 'LOCATION_IN_USE',
    violations: locationViolations, refused: (body) => refusedName(body.name),
    store: ({ name, type, description, active }) => ({ name, type, description, active }),
    uses: usesOf, response: locationResponse, nextId,
    created: (id, sortOrder, { name, type, description, active }) =>
      location(id, name, type, [0, 0, 0], { description, active, sortOrder }),
  });

  server.on('GET', CONTAINER_TYPES_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const active = params.get('active');
    return page(state.containerTypes.filter((entry) => active === null || String(entry.active) === active), params, {
      name: (entry) => comparisonKey(entry.name), sortOrder: (entry) => entry.sortOrder,
      tareWeight: (entry) => entry.tareWeight, active: (entry) => entry.active,
    }, containerTypeResponse, 'sortOrder');
  });
  /** ContainerTypeService.validate: the name, then the capacity. */
  function refusedContainerType({ name, capacityAmount, capacityUnitId }: ContainerTypeCreateRequest): Response | undefined {
    const refusal = refusedName(name);
    if (refusal !== undefined || (capacityAmount === undefined && capacityUnitId === undefined)) {
      return refusal;
    }
    if (capacityAmount === undefined || capacityUnitId === undefined) {
      return invalid({ field: capacityAmount === undefined ? 'capacityAmount' : 'capacityUnitId',
        code: 'CAPACITY_INCOMPLETE' });
    }
    return unitRef(capacityUnitId) === undefined ? invalid({ field: 'capacityUnitId', code: 'UNIT_UNKNOWN' }) : undefined;
  }
  installRecords<StoredContainerType, ContainerTypeCreateRequest | ContainerTypeUpdateRequest>(server, {
    path: CONTAINER_TYPES_PATH, orderField: 'containerTypes', records: state.containerTypes,
    inUseCode: 'CONTAINER_TYPE_IN_USE', violations: containerTypeViolations, refused: refusedContainerType,
    store: ({ name, tareWeight, capacityAmount, capacityUnitId, note, active }) =>
      ({ name, tareWeight, capacityAmount, capacityUnitId, note, active }),
    uses: ({ usageCount }) => usageCount, response: containerTypeResponse, nextId,
    created: (id, sortOrder, { name, tareWeight, capacityAmount, capacityUnitId, note, active }) =>
      containerType(id, name, tareWeight, 0, { capacityAmount, capacityUnitId, note, active, sortOrder }),
  });
  return state;
}
