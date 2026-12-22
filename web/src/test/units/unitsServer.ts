import type {
  ConversionCreateRequest, ConversionResponse, ConversionUpdateRequest, UnitCreateRequest, UnitRef, UnitResponse,
  UnitUpdateRequest,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { jsonResponse, noContent, problemResponse, type FakeServer } from '@/test/fakeServer';
import { shippedTexts } from '@/test/shippedTexts';

/**
 * Test support only: the units and conversions API of the backend (UnitController, UnitConversionController and their
 * services) as a stand-in for `FakeServer`: filters, sorting by the allowed fields, paging, versions, codes and the
 * order of the checks: the request itself (400), its version (400 when missing), the record (404), its version (409),
 * then the rules. The state is plain data the tests read and change; `usageCount` of a unit counts its
 * conversions plus the uses set in `otherUses` (container types, products), like the server.
 */
export const UNITS_PATH = '/api/v1/units';
export const CONVERSIONS_PATH = '/api/v1/unit-conversions';

export type StoredUnit = Omit<UnitResponse, 'usageCount'>;
/** A conversion as stored: its units by id, so that a renamed unit shows its new name. */
export interface StoredConversion {
  id: number;
  version: number;
  scope: ConversionResponse['scope'];
  fromUnitId: number;
  toUnitId: number;
  factor: number;
  note?: string;
}

export interface UnitsState {
  units: StoredUnit[];
  conversions: StoredConversion[];
  otherUses: Map<number, number>;
  nextId: number;
}

function unit(id: number, name: string, namePlural: string, abbreviation: string, kind: UnitResponse['kind'],
  extra: Partial<StoredUnit> = {}): StoredUnit {
  return { id, version: 0, name, namePlural, abbreviation, kind, decimals: 0, active: true, ...extra };
}

function conversion(id: number, fromUnitId: number, factor: number, toUnitId: number,
  extra: Partial<StoredConversion> = {}): StoredConversion {
  return { id, version: 0, scope: 'GLOBAL', fromUnitId, toUnitId, factor, ...extra };
}

/** Some shipped units and their conversions (FM-U-7), and conversions of a product and a barcode (FM-U-1). */
export function shippedUnits(): UnitsState {
  return {
    units: [
      unit(1, 'Gram', 'Grams', 'g', 'WEIGHT'),
      unit(2, 'Kilogram', 'Kilograms', 'kg', 'WEIGHT', { decimals: 3 }),
      unit(3, 'Millilitre', 'Millilitres', 'ml', 'VOLUME'),
      unit(4, 'Package', 'Packages', 'pkg', 'PACKAGE', { decimals: 1, description: 'Content differs per product' }),
      unit(5, 'Tablespoon', 'Tablespoons', 'tbsp', 'KITCHEN', { decimals: 1 }),
      unit(6, 'Pinch', 'Pinches', 'pn', 'KITCHEN', { active: false }),
      unit(7, 'Crème pot', 'Crème pots', 'pot', 'PACKAGE'),
    ],
    conversions: [
      conversion(21, 2, 1000, 1),
      conversion(22, 5, 15, 3, { note: 'Weight per product' }),
      conversion(23, 4, 500, 1, { scope: 'BARCODE' }),
      conversion(24, 4, 0.25, 2, { scope: 'PRODUCT' }),
    ],
    otherUses: new Map(),
    nextId: 100,
  };
}

/** The server's English text of a code, with its arguments. */
function serverText(key: string, ...args: string[]): string {
  const text = shippedTexts('en').get(key);
  if (text === undefined) {
    throw new Error(`no text ${key}`);
  }
  return args.reduce((filled, arg, index) => filled.replace(`{${index}}`, arg), text);
}

function problem(status: number, code: string): Response {
  return problemResponse(status, code, serverText(`server.error.${code}`));
}

interface Violation {
  field: string;
  code: string;
  args?: string[];
}

/** 409 for a value another record has: the server names its field (M1-B0). */
function takenValue(field: string, code: string): Response {
  const message = serverText(`server.error.${code}`);
  return problemResponse(409, code, message, { errors: [{ field, code, message }] });
}

export function invalid(...violations: Violation[]): Response {
  return problemResponse(400, 'VALIDATION_FAILED', serverText('server.error.VALIDATION_FAILED'), {
    errors: violations.map(({ field, code, args = [] }) => ({ field, code,
      message: serverText(`server.validation.${code}`, ...args) })),
  });
}

/** The comparison key of the backend (`UniqueNames.comparisonKey`), as far as the tests need it. */
function comparisonKey(text: string): string {
  return text.normalize('NFKD').toLowerCase().replaceAll('ß', 'ss').replaceAll('ς', 'σ').replace(/(\p{L})[\u0300-\u036f]+/gu, '$1').trim().replace(/\s+/g, ' ');
}

const NAME_LENGTH = 100;
const ABBREVIATION_LENGTH = 20;
const TEXT_LENGTH = 500;
const MAX_DECIMALS = 3;

/** Bean validation of a request (`@NotNull`): the missing properties. */
function missing<T extends object>(body: T, ...fields: (keyof T & string)[]): Violation[] {
  return fields.filter((field) => body[field] === undefined || body[field] === null)
    .map((field) => ({ field, code: 'NOT_NULL' }));
}

function tooLong(field: string, text: string | undefined): Violation[] {
  return (text ?? '').length > TEXT_LENGTH ? [{ field, code: 'SIZE', args: [String(TEXT_LENGTH), '0'] }] : [];
}

/** UnitCreateRequest, UnitUpdateRequest. */
function unitViolations(body: UnitCreateRequest): Violation[] {
  const { decimals } = body;
  return [
    ...missing(body, 'name', 'namePlural', 'abbreviation', 'kind', 'decimals', 'active'),
    ...(decimals < 0 ? [{ field: 'decimals', code: 'MIN', args: ['0'] }] : []),
    ...(decimals > MAX_DECIMALS ? [{ field: 'decimals', code: 'MAX', args: [String(MAX_DECIMALS)] }] : []),
    ...tooLong('description', body.description),
  ];
}

/** ConversionCreateRequest, ConversionUpdateRequest: the factor is positive with at most 12 and 6 digits. */
function conversionViolations(body: ConversionCreateRequest): Violation[] {
  const { factor } = body;
  const fits = factor === undefined || /^-?\d{1,12}(\.\d{1,6})?$/.test(plainDecimal(factor));
  return [
    ...missing(body, 'fromUnitId', 'toUnitId', 'factor'),
    ...(factor <= 0 ? [{ field: 'factor', code: 'POSITIVE' }] : []),
    ...(fits ? [] : [{ field: 'factor', code: 'FACTOR' }]),
    ...tooLong('note', body.note),
  ];
}

/** `UniqueNames.requireValidName`: the first violation, as the service throws them one by one. */
function nameViolation(field: string, text: string, maxLength: number): Violation[] {
  const name = text.trim();
  if (name === '') {
    return [{ field, code: 'REQUIRED' }];
  }
  return name.length > maxLength ? [{ field, code: 'NAME_TOO_LONG' }] : [];
}

type SortKeys<T> = Record<string, (entry: T) => string | number | boolean>;

/** One page (API-C-4): sorted by the allowed fields and always by id last; another field is a 400. */
function page<T extends { id: number }>(entries: readonly T[], params: URLSearchParams, sortKeys: SortKeys<T>,
  toResponse: (entry: T) => unknown): Response {
  const [field = 'id', direction] = (params.get('sort') ?? 'id').split(',');
  const keyOf = field === 'id' ? (entry: T) => entry.id : sortKeys[field];
  if (keyOf === undefined) {
    return invalid({ field: 'sort', code: 'NOT_SORTABLE', args: [field] });
  }
  const sign = direction === 'desc' ? -1 : 1;
  const sorted = [...entries].sort((left, right) => {
    const [a, b] = [keyOf(left), keyOf(right)];
    return (a < b ? -sign : a > b ? sign : 0) || left.id - right.id;
  });
  const number = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 50);
  return jsonResponse({ content: sorted.slice(number * size, (number + 1) * size).map(toResponse), page: number, size,
    totalElements: sorted.length });
}

const NO_VERSION: Violation = { field: 'version', code: 'REQUIRED' };

function versionOf(request: Request): number | undefined {
  const header = request.headers.get('If-Match');
  return header === null ? undefined : Number(header.replaceAll('"', ''));
}

/** Installs the units and conversions API on the fake server; returns the state it works on. */
export function installUnitsServer(server: FakeServer, state: UnitsState): UnitsState {
  const unitOf = (id: number) => state.units.find((entry) => entry.id === id);
  const usesOf = (id: number) => (state.otherUses.get(id) ?? 0)
    + state.conversions.filter((entry) => entry.fromUnitId === id || entry.toUnitId === id).length;
  const unitResponse = (entry: StoredUnit): UnitResponse => ({ ...entry, usageCount: usesOf(entry.id) });
  const unitRef = (id: number): UnitRef => {
    const { name, namePlural, abbreviation, decimals } = unitOf(id) as StoredUnit;
    return { id, name, namePlural, abbreviation, decimals };
  };
  const conversionResponse = ({ fromUnitId, toUnitId, ...entry }: StoredConversion): ConversionResponse => ({ ...entry,
    fromUnit: unitRef(fromUnitId), toUnit: unitRef(toUnitId) });

  /** UnitService: names and lengths, the abbreviation's form, then the name, then the abbreviation taken by another unit. */
  function refusedUnit(body: UnitCreateRequest, ownId?: number): Response | undefined {
    const taken = (property: 'name' | 'abbreviation') => state.units.some((entry) => entry.id !== ownId
      && comparisonKey(entry[property]) === comparisonKey(body[property]));
    const [violation] = [...nameViolation('name', body.name, NAME_LENGTH),
      ...nameViolation('namePlural', body.namePlural, NAME_LENGTH),
      ...nameViolation('abbreviation', body.abbreviation, ABBREVIATION_LENGTH)];
    if (violation !== undefined) {
      return invalid(violation);
    }
    if (/^[0-9]+$/.test(comparisonKey(body.abbreviation))) {
      return invalid({ field: 'abbreviation', code: 'ABBREVIATION_NUMERIC' });
    }
    if (taken('name')) {
      return takenValue('name', 'NAME_NOT_UNIQUE');
    }
    return taken('abbreviation') ? takenValue('abbreviation', 'ABBREVIATION_NOT_UNIQUE') : undefined;
  }

  /** UnitConversionService: unknown units, the same unit twice, then a conversion of the pair in either direction. */
  function refusedConversion(body: ConversionCreateRequest, scope: StoredConversion['scope'], ownId?: number):
    Response | undefined {
    const violations: Violation[] = [];
    if (unitOf(body.fromUnitId) === undefined) {
      violations.push({ field: 'fromUnitId', code: 'UNIT_UNKNOWN' });
    }
    if (unitOf(body.toUnitId) === undefined) {
      violations.push({ field: 'toUnitId', code: 'UNIT_UNKNOWN' });
    } else if (body.fromUnitId === body.toUnitId) {
      violations.push({ field: 'toUnitId', code: 'SAME_UNIT' });
    }
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const pair = [body.fromUnitId, body.toUnitId];
    return state.conversions.some((entry) => entry.id !== ownId && entry.scope === scope
      && pair.includes(entry.fromUnitId) && pair.includes(entry.toUnitId)) ? problem(409, 'CONVERSION_EXISTS') : undefined;
  }

  server.on('GET', UNITS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const search = comparisonKey(params.get('q') ?? '');
    const kind = params.get('kind');
    const active = params.get('active');
    return page(state.units.filter((entry) => (kind === null || entry.kind === kind)
      && (active === null || String(entry.active) === active)
      && (comparisonKey(entry.name).includes(search) || comparisonKey(entry.abbreviation).includes(search))), params, {
      name: (entry) => comparisonKey(entry.name), abbreviation: (entry) => comparisonKey(entry.abbreviation),
      kind: (entry) => entry.kind, decimals: (entry) => entry.decimals, active: (entry) => entry.active,
    }, unitResponse);
  });
  server.on('POST', UNITS_PATH, async (request) => {
    const body = await request.json() as UnitCreateRequest;
    const violations = unitViolations(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const refused = refusedUnit(body);
    if (refused !== undefined) {
      return refused;
    }
    const created: StoredUnit = { ...body, id: state.nextId, version: 0 };
    state.nextId += 1;
    state.units.push(created);
    return jsonResponse(unitResponse(created), { status: 201 });
  });
  const UNIT = /^\/api\/v1\/units\/(\d+)$/;
  server.on('GET', UNIT, (_request, match) => {
    const entry = unitOf(Number(match[1]));
    return entry === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(unitResponse(entry));
  });
  server.on('PUT', UNIT, async (request, match) => {
    const { version, ...body } = await request.json() as UnitUpdateRequest;
    const violations = unitViolations(body);
    if (violations.length > 0 || version === undefined) {
      return invalid(...(violations.length > 0 ? violations : [NO_VERSION]));
    }
    const entry = unitOf(Number(match[1]));
    if (entry === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (version !== entry.version) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    const refused = refusedUnit(body, entry.id);
    if (refused !== undefined) {
      return refused;
    }
    // every field is replaced: an absent description is cleared
    Object.assign(entry, { ...body, description: body.description, version: entry.version + 1 });
    return jsonResponse(unitResponse(entry));
  });
  server.on('DELETE', UNIT, (request, match) => {
    if (versionOf(request) === undefined) {
      return invalid(NO_VERSION);
    }
    const entry = unitOf(Number(match[1]));
    if (entry === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (versionOf(request) !== entry.version) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    if (usesOf(entry.id) > 0) {
      return problem(409, 'UNIT_IN_USE');
    }
    state.units.splice(state.units.indexOf(entry), 1);
    return noContent();
  });

  server.on('GET', CONVERSIONS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const unitId = params.get('unitId');
    const scope = params.get('scope');
    return page(state.conversions.filter((entry) => (scope === null || entry.scope === scope)
      && (unitId === null || [entry.fromUnitId, entry.toUnitId].includes(Number(unitId)))), params, {
      factor: (entry) => entry.factor, fromUnit: (entry) => comparisonKey(unitRef(entry.fromUnitId).name),
      toUnit: (entry) => comparisonKey(unitRef(entry.toUnitId).name),
    }, conversionResponse);
  });
  server.on('POST', CONVERSIONS_PATH, async (request) => {
    const body = await request.json() as ConversionCreateRequest;
    const violations = conversionViolations(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const refused = refusedConversion(body, 'GLOBAL');
    if (refused !== undefined) {
      return refused;
    }
    const created: StoredConversion = { ...body, id: state.nextId, version: 0, scope: 'GLOBAL' };
    state.nextId += 1;
    state.conversions.push(created);
    return jsonResponse(conversionResponse(created), { status: 201 });
  });
  const CONVERSION = /^\/api\/v1\/unit-conversions\/(\d+)$/;
  const conversionOf = (match: RegExpExecArray) => state.conversions.find((entry) => entry.id === Number(match[1]));
  server.on('GET', CONVERSION, (_request, match) => {
    const entry = conversionOf(match);
    return entry === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(conversionResponse(entry));
  });
  server.on('PUT', CONVERSION, async (request, match) => {
    const { version, ...body } = await request.json() as ConversionUpdateRequest;
    const violations = conversionViolations(body);
    if (violations.length > 0 || version === undefined) {
      return invalid(...(violations.length > 0 ? violations : [NO_VERSION]));
    }
    const entry = conversionOf(match);
    if (entry === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (version !== entry.version) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    const refused = refusedConversion(body, entry.scope, entry.id);
    if (refused !== undefined) {
      return refused;
    }
    Object.assign(entry, { ...body, note: body.note, version: entry.version + 1 });
    return jsonResponse(conversionResponse(entry));
  });
  server.on('DELETE', CONVERSION, (request, match) => {
    if (versionOf(request) === undefined) {
      return invalid(NO_VERSION);
    }
    const entry = conversionOf(match);
    if (entry === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    if (versionOf(request) !== entry.version) {
      return problem(409, 'CONCURRENT_MODIFICATION');
    }
    state.conversions.splice(state.conversions.indexOf(entry), 1);
    return noContent();
  });
  return state;
}
