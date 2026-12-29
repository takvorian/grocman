import type { NutritionRequest, ProductResponse } from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, problemResponse, type FakeServer } from '@/test/fakeServer';
import {
  invalid, NAME_LENGTH, nameViolation, replaceProperties, serverText, type Violation,
} from '@/test/masterData/masterDataServer';
import type { StoredProduct } from './productsServer';
import { refusedStockUnit, type StockUnits } from './stockUnits';

type Body = Omit<StoredProduct, 'id' | 'version' | 'pictureFileId' | 'stockEntries'>;
type Change = Record<string, unknown> & { id?: number; version?: number; nutrition?: NutritionRequest | null };

export interface BulkChangeOptions {
  products: () => StoredProduct[];
  /** Bean validation of the values. */
  violations: (body: Body) => Violation[];
  violationsAfterName: (body: Body, current: StoredProduct, products: StoredProduct[]) => Violation[];
  store: (body: Body) => Body;
  changed: (id: number) => void;
  response: (entry: StoredProduct) => ProductResponse;
  stockUnits: StockUnits;
}

const MAX_PRODUCTS = 500;
const TEXT_LENGTH = 100;
const CONFLICTS = ['CONCURRENT_MODIFICATION', 'NAME_NOT_UNIQUE'];
const BOOLEANS = ['active', 'stockTracked', 'checkStockInRecipes', 'freezable', 'openedCountsAsMissing', 'moveOnOpen',
  'neverExpires'];

/** Stage 1: the JSON types; the server stops at the first wrong one. */
function wrongType(changes: readonly Change[]): Violation | undefined {
  return changes.flatMap((change, index) => Object.entries(change)
    .filter(([field, value]) => BOOLEANS.includes(field) && value !== null && typeof value !== 'boolean')
    .map(([field]) => ({ field: `products[${index}].${field}`, code: 'INVALID' })))[0];
}

const OWN_FIELDS = ['id', 'version', 'pictureFileId', 'stockEntries', 'nutrition'];
const withoutOwn = (record: object): object =>
  Object.fromEntries(Object.entries(record).filter(([field]) => !OWN_FIELDS.includes(field)));

/** What a change makes of a product: absent = unchanged, `null` = cleared, the nutrition table value by value. */
function applied(change: Change, current: StoredProduct): Body {
  const { nutrition } = change;
  const table = nutrition === undefined ? current.nutrition
    : nutrition === null ? undefined : cleared({ ...current.nutrition, ...nutrition });
  return { ...cleared({ ...withoutOwn(current), ...withoutOwn(change) }),
    nutrition: table !== undefined && Object.keys(table).length > 0 ? table : undefined } as Body;
}

function cleared<T extends object>(values: T): T {
  return Object.fromEntries(Object.entries(values).filter(([, value]) => value !== null && value !== undefined)) as T;
}

function textViolations({ labelText }: Body): Violation[] {
  return (labelText ?? '').length > TEXT_LENGTH
    ? [{ field: 'labelText', code: 'TEXT_TOO_LONG', args: [String(TEXT_LENGTH)] }] : [];
}

/**
 * Test support only: `PATCH /products` as `ProductBulkService` answers it (FM-P-7): JSON types, then each value by
 * itself, then ids, versions, names and the rules of every row together; all of it or nothing is saved.
 */
export function installBulkChange(server: FakeServer, path: string, options: BulkChangeOptions): void {
  const { products, stockUnits } = options;
  const at = (index: number) => (violation: Violation): Violation =>
    ({ ...violation, field: `products[${index}].${violation.field}` });

  function valueViolations(change: Change): Violation[] {
    const sent = (field: string): boolean => field.startsWith('nutrition.')
      ? Object.hasOwn(change.nutrition ?? {}, field.substring('nutrition.'.length)) : Object.hasOwn(change, field);
    const nulls = Object.entries(change).filter(([, value]) => value === null).map(([field]) => field);
    const required = ['name', 'kind', 'keyIds', 'dueType', 'chillMode', 'stockUnitId', ...BOOLEANS];
    return [
      ...nulls.filter((field) => required.includes(field)).map((field) => ({ field, code: 'NOT_NULL' })),
      ...options.violations(cleared({ ...change, nutrition: change.nutrition === undefined || change.nutrition === null
        ? undefined : cleared(change.nutrition) }) as Body)
        .filter(({ field, code }) => code !== 'NOT_NULL' && sent(field)),
    ];
  }

  function nameViolations(changes: readonly Change[], after: readonly StoredProduct[]): Violation[] {
    return changes.flatMap((change, index) => {
      const current = products().find(({ id }) => id === change.id);
      if (current === undefined || typeof change.name !== 'string') {
        return [];
      }
      const key = comparisonKey(change.name);
      const wrong = nameViolation('name', change.name, NAME_LENGTH);
      const taken = key !== comparisonKey(current.name)
        && after.some(({ id, name }) => id !== change.id && comparisonKey(name) === key);
      return [...wrong, ...(wrong.length === 0 && taken ? [{ field: 'name', code: 'NAME_NOT_UNIQUE' }] : [])].map(at(index));
    });
  }

  /** `ProductBatch.releaseNames`: a name one row gives up and another takes is let go of first, which counts too. */
  function releaseNames(changes: readonly Change[]): void {
    const renamed = changes.flatMap(({ id, name }) => {
      const current = products().find((entry) => entry.id === id);
      return current === undefined || typeof name !== 'string' || comparisonKey(name) === comparisonKey(current.name)
        ? [] : [{ current, key: comparisonKey(name) }];
    });
    const claimed = new Set(renamed.map(({ key }) => key));
    renamed.filter(({ current }) => claimed.has(comparisonKey(current.name))).forEach(({ current }) => {
      current.version += 1;
    });
  }

  server.on('PATCH', path, async (request) => {
    const { products: changes = [] } = await request.json() as { products?: Change[] };
    if (changes.length === 0 || changes.length > MAX_PRODUCTS) {
      return invalid({ field: 'products', code: 'SIZE', args: [String(MAX_PRODUCTS), '1'] });
    }
    const type = wrongType(changes);
    if (type !== undefined) {
      return invalid(type);
    }
    const values = changes.flatMap((change, index) => valueViolations(change).map(at(index)));
    if (values.length > 0) {
      return invalid(...values);
    }
    const currentOf = ({ id }: Change) => products().find((entry) => entry.id === id);
    const unconverted: Violation[] = [];
    const bodies = changes.map((change, index) => {
      const current = currentOf(change);
      if (current === undefined) {
        return undefined;
      }
      const converted = stockUnits.converted(current, applied(change, current), (field) => Object.hasOwn(change, field));
      unconverted.push(...converted.violations.map(at(index)));
      return converted.after;
    });
    const after = products().map((entry) => {
      const index = changes.findIndex(({ id }) => id === entry.id);
      return { ...entry, ...(bodies[index] ?? {}), ...(bodies[index] === undefined ? {}
        : { parentProductId: bodies[index]?.parentProductId }) };
    });
    const found = [
      ...changes.flatMap((change, index) => {
        const current = currentOf(change);
        return current === undefined ? [at(index)({ field: 'id', code: 'UNKNOWN_ID' })]
          : current.version === change.version ? [] : [at(index)({ field: 'version', code: 'CONCURRENT_MODIFICATION' })];
      }),
      ...unconverted, ...nameViolations(changes, after),
      ...changes.flatMap((change, index) => {
        const [current, body] = [currentOf(change), bodies[index]];
        return current === undefined || body === undefined ? []
          : [...stockUnits.violations(current, body), ...textViolations(body), ...options.violationsAfterName(body, current, after)].map(at(index));
      }),
    ];
    if (found.length > 0) {
      return refusedStockUnit(found) ?? refusal(found);
    }
    releaseNames(changes);
    changes.forEach((change, index) => {
      const current = currentOf(change) as StoredProduct;
      stockUnits.restate(current, (bodies[index] as Body).stockUnitId);
      replaceProperties(current, options.store(bodies[index] as Body));
      options.changed(change.id as number);
    });
    return jsonResponse({ products: changes.map((change) => options.response(currentOf(change) as StoredProduct)) });
  });
}

/** 409 when only the state of the records stands against the change, else 400. */
function refusal(violations: readonly Violation[]): Response {
  if (violations.some(({ code }) => !CONFLICTS.includes(code))) {
    return invalid(...violations);
  }
  const code = violations.some((violation) => violation.code === 'CONCURRENT_MODIFICATION')
    ? 'CONCURRENT_MODIFICATION' : 'NAME_NOT_UNIQUE';
  return problemResponse(409, code, serverText(`server.error.${code}`), { errors: violations.map((violation) => ({
    field: violation.field, code: violation.code, message: serverText(`server.validation.${violation.code}`) })) });
}
