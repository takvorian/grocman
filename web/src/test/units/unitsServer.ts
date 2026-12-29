import type {
  ConversionCreateRequest, ConversionResponse, ConversionUpdateRequest, UnitCreateRequest, UnitRef, UnitResponse,
  UnitUpdateRequest,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, NAME_LENGTH, nameViolation, page, problem, refusedVersion, replaceProperties, takenValue, tooLong,
  versionOf, type Violation,
} from '@/test/masterData/masterDataServer';
import { resolve } from './resolution';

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
  /** The owner of a conversion of a product or of a barcode, where the test server knows products. */
  productId?: number;
  barcodeId?: number;
}

/** The products and barcodes that conversions can belong to (`installProductsServer`). */
export interface ConversionOwners {
  product(id: number): { id: number; name: string; parentProductId?: number | undefined } | undefined;
  barcode(id: number): { id: number; barcode: string; productId: number } | undefined;
  barcodeWithCode(code: string): { id: number; barcode: string; productId: number } | undefined;
}

const NO_OWNERS: ConversionOwners = { product: () => undefined, barcode: () => undefined,
  barcodeWithCode: () => undefined };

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

const ABBREVIATION_LENGTH = 20;
const MAX_DECIMALS = 3;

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

/** Installs the units and conversions API on the fake server; returns the state it works on. */
export function installUnitsServer(server: FakeServer, state: UnitsState, owners = NO_OWNERS): UnitsState {
  const unitOf = (id: number) => state.units.find((entry) => entry.id === id);
  const usesOf = (id: number) => (state.otherUses.get(id) ?? 0)
    + state.conversions.filter((entry) => entry.fromUnitId === id || entry.toUnitId === id).length;
  const unitResponse = (entry: StoredUnit): UnitResponse => ({ ...entry, usageCount: usesOf(entry.id) });
  const unitRef = (id: number): UnitRef => {
    const { name, namePlural, abbreviation, decimals, kind } = unitOf(id) as StoredUnit;
    return { id, name, namePlural, abbreviation, decimals, kind };
  };
  const productIdOf = ({ productId, barcodeId }: StoredConversion) => (barcodeId === undefined ? productId
    : owners.barcode(barcodeId)?.productId);
  const conversionResponse = (stored: StoredConversion): ConversionResponse => {
    const { id, version, scope, fromUnitId, toUnitId, factor, note, barcodeId } = stored;
    const product = owners.product(productIdOf(stored) ?? 0);
    const barcode = barcodeId === undefined ? undefined : owners.barcode(barcodeId);
    return { id, version, scope, factor, note, fromUnit: unitRef(fromUnitId), toUnit: unitRef(toUnitId),
      product: product === undefined ? undefined : { id: product.id, name: product.name },
      barcode: barcode === undefined ? undefined : { id: barcode.id, name: barcode.barcode } };
  };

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
  function refusedConversion(body: ConversionCreateRequest, { scope, productId }: Pick<StoredConversion, 'scope' | 'productId'>,
    ownId?: number): Response | undefined {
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
      && entry.productId === productId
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
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const entry = unitOf(Number(match[1]));
    const outdated = refusedVersion(version, entry);
    if (entry === undefined || outdated !== undefined) {
      return outdated ?? problem(404, 'NOT_FOUND');
    }
    const refused = refusedUnit(body, entry.id);
    if (refused !== undefined) {
      return refused;
    }
    // every field is replaced: an absent description is cleared
    replaceProperties(entry, { ...body, description: body.description });
    return jsonResponse(unitResponse(entry));
  });
  server.on('DELETE', UNIT, (request, match) => {
    const entry = unitOf(Number(match[1]));
    const outdated = refusedVersion(versionOf(request), entry);
    if (entry === undefined || outdated !== undefined) {
      return outdated ?? problem(404, 'NOT_FOUND');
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
    const [productId, barcodeId] = [params.get('productId'), params.get('barcodeId')];
    return page(state.conversions.filter((entry) => (scope === null || entry.scope === scope)
      && (productId === null || productIdOf(entry) === Number(productId))
      && (barcodeId === null || entry.barcodeId === Number(barcodeId))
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
    if (body.productId !== undefined && owners.product(body.productId) === undefined) {
      return invalid({ field: 'productId', code: 'UNKNOWN_ID' });
    }
    const scope = body.productId === undefined ? 'GLOBAL' : 'PRODUCT';
    const refused = refusedConversion(body, { scope, productId: body.productId });
    if (refused !== undefined) {
      return refused;
    }
    const created: StoredConversion = { ...body, id: state.nextId, version: 0, scope };
    state.nextId += 1;
    state.conversions.push(created);
    return jsonResponse(conversionResponse(created), { status: 201 });
  });
  server.on('GET', `${CONVERSIONS_PATH}/resolve`, (request) =>
    resolve(state, owners, unitRef, new URL(request.url).searchParams));
  const CONVERSION = /^\/api\/v1\/unit-conversions\/(\d+)$/;
  const conversionOf = (match: RegExpExecArray) => state.conversions.find((entry) => entry.id === Number(match[1]));
  server.on('GET', CONVERSION, (_request, match) => {
    const entry = conversionOf(match);
    return entry === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(conversionResponse(entry));
  });
  server.on('PUT', CONVERSION, async (request, match) => {
    const { version, ...body } = await request.json() as ConversionUpdateRequest;
    const violations = conversionViolations(body);
    if (violations.length > 0) {
      return invalid(...violations);
    }
    const entry = conversionOf(match);
    if (entry?.scope === 'BARCODE') {
      return problem(422, 'BARCODE_CONVERSION_READ_ONLY');
    }
    const outdated = refusedVersion(version, entry);
    if (entry === undefined || outdated !== undefined) {
      return outdated ?? problem(404, 'NOT_FOUND');
    }
    const refused = refusedConversion(body, entry, entry.id);
    if (refused !== undefined) {
      return refused;
    }
    replaceProperties(entry, { ...body, note: body.note });
    return jsonResponse(conversionResponse(entry));
  });
  server.on('DELETE', CONVERSION, (request, match) => {
    const entry = conversionOf(match);
    const version = versionOf(request);
    if (version !== undefined && entry?.scope === 'BARCODE') {
      return problem(422, 'BARCODE_CONVERSION_READ_ONLY');
    }
    const outdated = refusedVersion(version, entry);
    if (entry === undefined || outdated !== undefined) {
      return outdated ?? problem(404, 'NOT_FOUND');
    }
    state.conversions.splice(state.conversions.indexOf(entry), 1);
    return noContent();
  });
  return state;
}
