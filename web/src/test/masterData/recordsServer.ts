import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, NAME_LENGTH, nameViolation, problem, refusedVersion, reorder, replaceProperties, takenValue, versionOf,
  wholeList, type Violation,
} from './masterDataServer';

/**
 * Test support only: the endpoints of one kind of ordered master data (backend `NamedRecords`, `Reordering`), shared by
 * the test servers of the pages (locations and container types, stores and product groups).
 */

/** The answer to an invalid name, which the services check before anything else of a record. */
export function refusedName(name: string): Response | undefined {
  const [violation] = nameViolation('name', name, NAME_LENGTH);
  return violation === undefined ? undefined : invalid(violation);
}

function nameTaken(records: readonly { id: number; name: string }[], name: string, ownId?: number): Response | undefined {
  return records.some((entry) => entry.id !== ownId && comparisonKey(entry.name) === comparisonKey(name))
    ? takenValue('name', 'NAME_NOT_UNIQUE') : undefined;
}

export const bySortOrder = <T extends { sortOrder: number; id: number }>(records: readonly T[]) =>
  [...records].sort((left, right) => left.sortOrder - right.sortOrder || left.id - right.id);

export interface Endpoints<R extends { id: number; version: number; name: string; sortOrder: number }, B> {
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

/** Creating, reading, changing, deleting and ordering: the same for every kind of ordered records. */
export function installRecords<R extends { id: number; version: number; name: string; sortOrder: number },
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
