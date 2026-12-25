import type {
  BarcodeProviderCreateRequest, BarcodeProviderOrderRequest, BarcodeProviderResponse, BarcodeProviderUpdateRequest,
  ProviderHeaderRequest, ProviderPathRequest, ProviderTestResponse,
} from '@/api';
import { comparisonKey } from '@/shared/list';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, nameViolation, problem, refusedVersion, reorder, replaceProperties, takenValue, versionOf, wholeList,
  type Violation,
} from '@/test/masterData/masterDataServer';
import { bySortOrder } from '@/test/masterData/recordsServer';

/**
 * Test support only: the barcode services API of the backend (BarcodeProviderController, BarcodeProviderService,
 * ProviderDraftRules, ProviderTestService) as a stand-in for `FakeServer`. Codes, the order of the checks and what is
 * kept of the credentials are those of the backend. The state is plain data the tests read and change; it holds the
 * credentials in plain text, the answers never do.
 */
export const SERVICES_PATH = '/api/v1/barcode-providers';
export const SERVICES_ORDER_PATH = `${SERVICES_PATH}/order`;

const PROJECT_ADDRESS = 'https://example.org/grocman';

/** A stored credential; `readable: false`: it no longer decrypts. */
export interface StoredSecret {
  value: string;
  readable: boolean;
}

export interface StoredService {
  id: number;
  version: number;
  name: string;
  /** Only a shipped one. */
  service?: string;
  /** A shipped one that answers only with a key. */
  requiresKey?: boolean;
  active: boolean;
  sortOrder: number;
  timeoutSeconds: number;
  contact?: string | undefined;
  address?: string;
  key?: StoredSecret | undefined;
  headers: (StoredSecret & { name: string })[];
  paths: ProviderPathRequest[];
}

export interface ServicesState {
  services: StoredService[];
  /** What the services answer to a test. */
  answer: (service: StoredService, barcode: string) => ProviderTestResponse;
  nextId: number;
}

function shipped(id: number, service: string, name: string, extra: Partial<StoredService> = {}): StoredService {
  return { id, version: 0, name, service, active: true, sortOrder: id, timeoutSeconds: 3, headers: [], paths: [], ...extra };
}

/** Two shipped services and an own one with a key and two headers; versions that cannot be mistaken for each other. */
export function household(): ServicesState {
  return {
    services: [
      shipped(1, 'openFoodFacts', 'Open Food Facts', { version: 4 }),
      shipped(2, 'openBeautyFacts', 'Open Beauty Facts', { version: 2, active: false, contact: 'me@example.org' }),
      { id: 3, version: 7, name: 'Village shop', active: true, sortOrder: 3, timeoutSeconds: 5,
        address: 'https://api.example.org/items/{barcode}?key={key}',
        key: { value: 'stored-key', readable: true },
        headers: [{ name: 'X-Token', value: 'stored-token', readable: true },
          { name: 'Accept-Language', value: 'de', readable: true }],
        paths: [{ lookupField: 'NAME', path: '$.name' }, { lookupField: 'BRAND', path: '$.brand' }] },
    ],
    answer: () => ({ result: 'NOT_FOUND', values: [], raw: { status: 404, body: '{}', truncated: false } }),
    nextId: 100,
  };
}

const LICENCE = { name: 'ODbL 1.0', address: 'https://opendatacommons.org/licenses/odbl/1-0/' };
const PICTURE_LICENCE = { name: 'CC BY-SA 3.0', address: 'https://creativecommons.org/licenses/by-sa/3.0/' };

const needsKey = ({ address, requiresKey }: StoredService) => address?.includes('{key}') ?? requiresKey ?? false;

function response(stored: StoredService): BarcodeProviderResponse {
  const { id, version, name, service, active, sortOrder, timeoutSeconds, contact, address, key, headers, paths } = stored;
  return JSON.parse(JSON.stringify({
    id, version, name, service, active, sortOrder, timeoutSeconds, contact, contactUsed: contact ?? PROJECT_ADDRESS,
    address, needsKey: needsKey(stored), keyStored: key?.readable === true,
    headers: headers.map((header) => ({ name: header.name, valueStored: header.readable })), paths,
    ...(service === undefined ? {} : { dataLicence: LICENCE, pictureLicence: PICTURE_LICENCE }),
  })) as BarcodeProviderResponse;
}

type Draft = BarcodeProviderCreateRequest & Pick<BarcodeProviderUpdateRequest, 'version'>;

const NAME_LENGTH = 100;
const CONTACT_LENGTH = 200;
const ADDRESS_LENGTH = 1000;
const SECRET_LENGTH = 4096;
const HEADER_NAME_LENGTH = 100;
const MOST_HEADERS = 10;
const MOST_PATHS = 20;
const TEST_CODE_LENGTH = 200;
const BARCODE_LENGTH = 64;
const PATH_LENGTH = 300;
const TIMEOUT = { min: 1, max: 10 };

const PRINTABLE = /^[\x21-\x7e](?:[\x20-\x7e]*[\x21-\x7e])?$/;
const HEADER_NAME = /^[A-Za-z0-9!#$%&'*+.^_`|~-]{1,100}$/;
const OWN_HEADERS = ['host', 'content-length', 'content-type', 'transfer-encoding', 'te', 'trailer', 'connection',
  'upgrade', 'expect', 'keep-alive', 'user-agent', 'accept-encoding', 'range', 'proxy-authorization',
  'proxy-connection'];
const JSON_PATH = new RegExp('^\\$(?:\\.[\\p{L}\\p{N}_$-]+|\\[\'[^\']+\'\\]|\\[\\d{1,6}\\]'
  + '|\\[\\?\\(@\\.[\\p{L}\\p{N}_$-]+\\s*==\\s*(?:\'[^\']*\'|-?\\d+(?:\\.\\d+)?)\\)\\])*$', 'u');

/** `@Size(max)` of a text or a list. */
const tooMany = (field: string, { length }: { length: number }, max: number): Violation[] =>
  (length > max ? [{ field, code: 'SIZE', args: [String(max), '0'] }] : []);
const size = (field: string, text: string | null | undefined, max: number): Violation[] =>
  tooMany(field, text ?? '', max);

/** Bean validation of the request. */
function requestViolations(body: Draft): Violation[] {
  const { timeoutSeconds } = body;
  return [
    ...missing(body, 'name', 'active', 'timeoutSeconds'),
    ...size('name', body.name, NAME_LENGTH),
    ...(timeoutSeconds < TIMEOUT.min ? [{ field: 'timeoutSeconds', code: 'MIN', args: [String(TIMEOUT.min)] }] : []),
    ...(timeoutSeconds > TIMEOUT.max ? [{ field: 'timeoutSeconds', code: 'MAX', args: [String(TIMEOUT.max)] }] : []),
    ...size('contact', body.contact, CONTACT_LENGTH),
    ...size('address', body.address, ADDRESS_LENGTH),
    ...size('key', body.key, SECRET_LENGTH),
    ...tooMany('headers', body.headers ?? [], MOST_HEADERS),
    ...(body.headers ?? []).flatMap(({ name, value }, index) => [
      ...size(`headers[${index}].name`, name, HEADER_NAME_LENGTH),
      ...size(`headers[${index}].value`, value, SECRET_LENGTH)]),
    ...tooMany('paths', body.paths ?? [], MOST_PATHS),
    ...(body.paths ?? []).flatMap(({ path }, index) => size(`paths[${index}].path`, path, PATH_LENGTH)),
  ];
}

const violation = (field: string, code: string, broken: boolean): Violation[] => (broken ? [{ field, code }] : []);

/** `ServiceAddress`: scheme, host and port, or `undefined` for what is no address of a service. */
function originOf(address: string): string | undefined {
  const parts = /^(https?):\/\/([^/?{}@#\s]+)(?:[/?][^\s#]*)?$/i.exec(address);
  return parts === null ? undefined : new URL(`${parts[1]}://${parts[2]}`).origin;
}

const contactAndKey = ({ contact, key }: Draft): Violation[] => [
  ...violation('contact', 'NOT_PRINTABLE_ASCII', contact !== undefined && !PRINTABLE.test(contact)),
  ...violation('key', 'NOT_PRINTABLE_ASCII', typeof key === 'string' && !PRINTABLE.test(key)),
];

function headerViolations(headers: ProviderHeaderRequest[], stored: StoredService | undefined,
  sameServer: boolean): Violation[] {
  const names = headers.map(({ name }) => name.toLowerCase());
  return headers.flatMap(({ name, value }, index) => {
    const place = `headers[${index}]`;
    const known = stored?.headers.some((header) => header.name.toLowerCase() === names[index]) ?? false;
    return [
      ...violation(`${place}.name`, 'HEADER_NAME_INVALID',
        !HEADER_NAME.test(name) || OWN_HEADERS.includes(names[index] ?? '')),
      ...violation(`${place}.name`, 'DUPLICATE', names.indexOf(names[index] ?? '') < index),
      ...(value === undefined ? [...violation(`${place}.value`, 'REQUIRED', !known),
        ...violation(`${place}.value`, 'SECRET_REENTER', known && !sameServer)]
        : violation(`${place}.value`, 'NOT_PRINTABLE_ASCII', !PRINTABLE.test(value))),
    ];
  });
}

/** `ProviderDraftRules.checkConfigured`. */
function configuredViolations(body: Draft, stored?: StoredService): Violation[] {
  const { address, key, headers = [], paths = [] } = body;
  const origin = address === undefined ? undefined : originOf(address);
  const sameServer = stored?.address !== undefined && origin !== undefined && origin === originOf(stored.address);
  const keeps = key === undefined && stored?.key !== undefined;
  const fields = paths.map(({ lookupField }) => lookupField);
  return [
    ...contactAndKey(body),
    ...(address === undefined ? [{ field: 'address', code: 'REQUIRED' }] : [
      ...(!address.includes('{barcode}') ? [{ field: 'address', code: 'BARCODE_PLACEHOLDER_MISSING' }]
        : violation('address', 'SERVICE_ADDRESS_INVALID', origin === undefined)),
      ...violation('key', 'REQUIRED', address.includes('{key}') && typeof key !== 'string' && !keeps),
      ...violation('key', 'SECRET_REENTER', keeps && !sameServer),
    ]),
    ...headerViolations(headers, stored, sameServer),
    ...paths.flatMap(({ lookupField, path }, index) => [
      ...violation(`paths[${index}].lookupField`, 'DUPLICATE', fields.indexOf(lookupField) < index),
      ...violation(`paths[${index}].path`, 'JSON_PATH_INVALID', !JSON_PATH.test(path)),
    ]),
    ...violation('paths', 'REQUIRED', !fields.includes('NAME')),
  ];
}

/** `ProviderDraftRules.checkShipped`. */
function shippedViolations(body: Draft, stored: StoredService): Violation[] {
  const fixed = (field: string, changed: boolean) => violation(field, 'PROVIDER_VALUE_FIXED', changed);
  return [
    ...contactAndKey(body),
    ...fixed('name', body.name.trim() !== stored.name),
    ...fixed('address', body.address !== undefined),
    ...fixed('key', !needsKey(stored) && typeof body.key === 'string'),
    ...fixed('headers', (body.headers ?? []).length > 0),
    ...fixed('paths', (body.paths ?? []).length > 0),
  ];
}

const refusal = (violations: Violation[]) => (violations.length > 0 ? invalid(...violations) : undefined);

function keyOf({ key }: Draft, stored?: StoredService): StoredSecret | undefined {
  if (key === undefined) {
    return stored?.key;
  }
  return key === null ? undefined : { value: key, readable: true };
}

function configuration(body: Draft, stored?: StoredService): Partial<StoredService> {
  return {
    name: body.name.trim(), address: body.address ?? '', key: keyOf(body, stored),
    headers: (body.headers ?? []).map(({ name, value }) => {
      const old = stored?.headers.find((header) => header.name.toLowerCase() === name.toLowerCase());
      return value === undefined ? { value: '', readable: false, ...old, name } : { name, value, readable: true };
    }),
    paths: body.paths ?? [],
  };
}

/** `BarcodeCodes.isArticleNumber` (FM-BC-4). */
function isArticleNumber(code: string): boolean {
  const digits = [...code].reverse().map(Number);
  return /^(?:\d{8}|\d{12,14})$/.test(code)
    && digits.reduce((sum, digit, index) => sum + digit * (index % 2 === 0 ? 1 : 3), 0) % 10 === 0;
}

/** `ProviderTestRequest`, then `ScannedCode.of` and FM-BC-4: the first reason why a code is not looked up. */
function testViolation(barcode: string | undefined): Violation | undefined {
  if (barcode === undefined) {
    return { field: 'barcode', code: 'NOT_NULL' };
  }
  const [long] = size('barcode', barcode, TEST_CODE_LENGTH);
  if (long !== undefined) {
    return long;
  }
  const code = barcode.replaceAll(/\s+/g, '');
  if (code === '') {
    return { field: 'barcode', code: 'REQUIRED' };
  }
  if (code.length > BARCODE_LENGTH || !/^(?=.*[0-9A-Za-z])[!-~]+$/.test(code) || /[/\\;%]/.test(code)) {
    return { field: 'barcode', code: 'BARCODE_INVALID', args: [String(BARCODE_LENGTH)] };
  }
  if (/^(?:grocman|grcy):/i.test(code)) {
    return { field: 'barcode', code: 'BARCODE_IS_LABEL' };
  }
  return isArticleNumber(code) ? undefined : { field: 'barcode', code: 'BARCODE_NOT_SEARCHABLE' };
}

export function installServicesServer(server: FakeServer, state: ServicesState): ServicesState {
  const RECORD = new RegExp(`^${SERVICES_PATH}/(\\d+)$`);
  const find = (match: RegExpExecArray) => state.services.find(({ id }) => id === Number(match[1]));
  const list = () => wholeList(bySortOrder(state.services).map(response));

  function refusedName(name: string, ownId?: number): Response | undefined {
    return refusal(nameViolation('name', name, NAME_LENGTH))
      ?? (state.services.some((other) => other.id !== ownId && comparisonKey(other.name) === comparisonKey(name))
        ? takenValue('name', 'NAME_NOT_UNIQUE') : undefined);
  }

  server.on('GET', SERVICES_PATH, list);
  server.on('GET', RECORD, (_request, match) => {
    const stored = find(match);
    return stored === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(response(stored));
  });
  server.on('POST', SERVICES_PATH, async (request) => {
    const body = await request.json() as Draft;
    const refused = refusal(requestViolations(body)) ?? refusedName(body.name) ?? refusal(configuredViolations(body));
    if (refused !== undefined) {
      return refused;
    }
    const { active, timeoutSeconds, contact } = body;
    const created: StoredService = { id: state.nextId, version: 1, name: '', headers: [], paths: [],
      sortOrder: Math.max(0, ...state.services.map(({ sortOrder }) => sortOrder)) + 1, active, timeoutSeconds, contact,
      ...configuration(body) };
    state.nextId += 1;
    state.services.push(created);
    return jsonResponse(response(created), { status: 201 });
  });
  server.on('PUT', SERVICES_ORDER_PATH, async (request) => {
    const { providers } = await request.json() as BarcodeProviderOrderRequest;
    return reorder('providers', state.services, providers) ?? list();
  });
  server.on('PUT', RECORD, async (request, match) => {
    const body = await request.json() as Draft;
    const stored = find(match);
    const early = refusal(requestViolations(body)) ?? refusedVersion(body.version, stored);
    if (stored === undefined || early !== undefined) {
      return early ?? problem(404, 'NOT_FOUND');
    }
    const refused = stored.service === undefined
      ? refusedName(body.name, stored.id) ?? refusal(configuredViolations(body, stored))
      : refusal(shippedViolations(body, stored));
    if (refused !== undefined) {
      return refused;
    }
    const { active, timeoutSeconds, contact } = body;
    replaceProperties(stored, { active, timeoutSeconds, contact,
      ...(stored.service === undefined ? configuration(body, stored) : { key: keyOf(body, stored) }) });
    return jsonResponse(response(stored));
  });
  server.on('DELETE', RECORD, (request, match) => {
    const stored = find(match);
    const refused = refusedVersion(versionOf(request), stored);
    if (stored === undefined || refused !== undefined) {
      return refused ?? problem(404, 'NOT_FOUND');
    }
    if (stored.service !== undefined) {
      return problem(422, 'BARCODE_PROVIDER_NOT_DELETABLE');
    }
    state.services.splice(state.services.indexOf(stored), 1);
    return noContent();
  });
  server.on('POST', new RegExp(`^${SERVICES_PATH}/(\\d+)/test$`), async (request, match) => {
    const { barcode } = await request.json() as { barcode?: string };
    const violated = testViolation(barcode);
    if (violated !== undefined) {
      return invalid(violated);
    }
    const code = (barcode ?? '').replaceAll(/\s+/g, '');
    const stored = find(match);
    return stored === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(state.answer(stored, code));
  });
  return state;
}
