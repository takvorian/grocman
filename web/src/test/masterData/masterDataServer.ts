import { jsonResponse, problemResponse } from '@/test/fakeServer';
import { shippedTexts } from '@/test/shippedTexts';

/**
 * Test support only: what the master-data services of the backend have in common – problem answers with their shipped
 * texts, names, versions, paging, and the order of all records – for the test servers of the pages (units, locations).
 */

/** The server's English text of a code, with its arguments. */
export function serverText(key: string, ...args: string[]): string {
  const text = shippedTexts('en').get(key);
  if (text === undefined) {
    throw new Error(`no text ${key}`);
  }
  return args.reduce((filled, arg, index) => filled.replaceAll(`{${index}}`, () => arg), text);
}

export function problem(status: number, code: string): Response {
  return problemResponse(status, code, serverText(`server.error.${code}`));
}

/** A problem whose text names something (the units of a conversion). */
export function problemWith(status: number, code: string, ...args: string[]): Response {
  return problemResponse(status, code, serverText(`server.error.${code}`, ...args));
}

export interface Violation {
  field: string;
  code: string;
  args?: string[];
}

/** 409 for a value another record has: the server names its field (M1-B0). */
export function takenValue(field: string, code: string): Response {
  const message = serverText(`server.error.${code}`);
  return problemResponse(409, code, message, { errors: [{ field, code, message }] });
}

export function invalid(...violations: Violation[]): Response {
  return problemResponse(400, 'VALIDATION_FAILED', serverText('server.error.VALIDATION_FAILED'), {
    errors: violations.map(({ field, code, args = [] }) => ({ field, code,
      message: serverText(`server.validation.${code}`, ...args) })),
  });
}

export const NAME_LENGTH = 100;
const TEXT_LENGTH = 500;

/** Bean validation of a request (`@NotNull`): the missing properties. */
export function missing<T extends object>(body: T, ...fields: (keyof T & string)[]): Violation[] {
  return fields.filter((field) => body[field] === undefined || body[field] === null)
    .map((field) => ({ field, code: 'NOT_NULL' }));
}

export function tooLong(field: string, text: string | undefined): Violation[] {
  return (text ?? '').length > TEXT_LENGTH ? [{ field, code: 'SIZE', args: [String(TEXT_LENGTH), '0'] }] : [];
}

/** `UniqueNames.requireValidName`: the first violation, as the service throws them one by one. */
export function nameViolation(field: string, text: string, maxLength: number): Violation[] {
  const name = text.trim();
  if (name === '') {
    return [{ field, code: 'REQUIRED' }];
  }
  return name.length > maxLength ? [{ field, code: 'NAME_TOO_LONG' }] : [];
}

export type SortKeys<T> = Record<string, (entry: T) => string | number | boolean>;

/**
 * One page (API-C-4): sorted by the allowed fields and always by id last; another field is a 400. `defaultField`: the
 * order without a sort parameter.
 */
export function page<T extends { id: number }>(entries: readonly T[], params: URLSearchParams, sortKeys: SortKeys<T>,
  toResponse: (entry: T) => unknown, defaultField = 'id'): Response {
  const [field = defaultField, direction] = (params.get('sort') ?? defaultField).split(',');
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

export const NO_VERSION: Violation = { field: 'version', code: 'REQUIRED' };

export function versionOf(request: Request): number | undefined {
  const header = request.headers.get('If-Match');
  return header === null ? undefined : Number(header.replaceAll('"', ''));
}

/** The answer to a missing (400) or outdated (409) version, or to a record that does not exist (404), in this order. */
export function refusedVersion(version: number | undefined, record: { version: number } | undefined): Response | undefined {
  if (version === undefined) {
    return invalid(NO_VERSION);
  }
  if (record === undefined) {
    return problem(404, 'NOT_FOUND');
  }
  return version === record.version ? undefined : problem(409, 'CONCURRENT_MODIFICATION');
}

/**
 * Replaces properties of a stored record. Its version is raised only if one of them really changes: Hibernate writes, and
 * counts, only a record that differs (`BaseEntity.version`), so saving an unchanged form answers the same version.
 */
export function replaceProperties<T extends { version: number }>(record: T, values: Partial<T>): void {
  const keys = Object.keys(values) as (keyof T)[];
  if (keys.some((key) => JSON.stringify(record[key]) !== JSON.stringify(values[key]))) {
    Object.assign(record, values, { version: record.version + 1 });
  }
}

export interface OrderedRecord {
  id: number;
  version: number;
  sortOrder: number;
}

/**
 * `PUT …/order` (backend `Reordering`): the list names every record once with its version; a record whose place changes
 * gets a new version. Answers the refusal, or `undefined` once the order is set.
 */
export function reorder(field: string, records: readonly OrderedRecord[],
  order: readonly { id: number; version: number }[]): Response | undefined {
  const named = new Set(order.map(({ id }) => id));
  if (named.size !== order.length) {
    return invalid({ field, code: 'DUPLICATE' });
  }
  const current = new Map(records.map((record) => [record.id, record]));
  if (named.size !== current.size || [...named].some((id) => !current.has(id))) {
    return problem(409, 'ORDER_MISMATCH');
  }
  if (order.some(({ id, version }) => current.get(id)?.version !== version)) {
    return problem(409, 'CONCURRENT_MODIFICATION');
  }
  order.forEach(({ id }, index) => {
    replaceProperties(current.get(id) as OrderedRecord, { sortOrder: index + 1 });
  });
  return undefined;
}

/** The answer of a list endpoint with every record at once (the order endpoints). */
export function wholeList(content: readonly unknown[]): Response {
  return jsonResponse({ content, page: 0, size: content.length, totalElements: content.length });
}
