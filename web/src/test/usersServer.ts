import type {
  AccessTokenResponse, Permission, PermissionsResponse, RoleResponse, UserResponse,
} from '@/api';
import { jsonResponse, noContent, problemResponse, type FakeServer } from '@/test/fakeServer';

/**
 * Test support (never part of the build: only spec files import it; used by the users and the profile features): the user administration of the server in memory
 * – users, roles, permissions and access tokens – served by the FakeServer like the real endpoints (paging, versions,
 * NAME_NOT_UNIQUE, LAST_ADMINISTRATOR, field errors). A change of the signed-in user (`server.user`, same id) reaches
 * `/me` as on the server: name and permissions follow, deactivating, deleting and a password set or removed by an
 * administrator end the session (`/me` answers 401).
 */
export const ADMIN_ROLE_ID = 1;
export const HOUSEHOLD_ROLE_ID = 2;
export const ADMIN_USER_ID = 1;
/** A password the fake server refuses with a field error (D13). */
export const SHORT_PASSWORD = 'short';
/** A user name the fake server refuses with a field error (D11). */
export const INVALID_USERNAME = 'no spaces';
/** The token value the server shows once. */
export const ISSUED_TOKEN = 'gms_example-token-value';

const TAKEN = 'This name is already used (capitalisation and accents are ignored).';

/** As the server: 409 `NAME_NOT_UNIQUE`, naming the field that caused it (M1-B0). */
function nameTaken(field: string): Response {
  return problemResponse(409, 'NAME_NOT_UNIQUE', TAKEN,
    { errors: [{ field, code: 'NAME_NOT_UNIQUE', message: TAKEN }] });
}

export const PERMISSION_MATRIX: PermissionsResponse = {
  kinds: ['READ', 'BOOK', 'REVERSE', 'WRITE', 'ADMIN'],
  areas: [
    { area: 'STOCK', permissions: [{ kind: 'READ', permission: 'STOCK_READ' }, { kind: 'BOOK', permission: 'STOCK_BOOK' },
      { kind: 'REVERSE', permission: 'STOCK_REVERSE' }] },
    { area: 'SHOPPING', permissions: [{ kind: 'READ', permission: 'SHOPPING_READ' },
      { kind: 'WRITE', permission: 'SHOPPING_WRITE' }] },
    { area: 'INVENTORY', permissions: [{ kind: 'READ', permission: 'INVENTORY_READ' },
      { kind: 'WRITE', permission: 'INVENTORY_WRITE' }] },
    { area: 'RECIPE', permissions: [{ kind: 'READ', permission: 'RECIPE_READ' }, { kind: 'WRITE', permission: 'RECIPE_WRITE' }] },
    { area: 'MEALPLAN', permissions: [{ kind: 'READ', permission: 'MEALPLAN_READ' },
      { kind: 'WRITE', permission: 'MEALPLAN_WRITE' }] },
    { area: 'MASTERDATA', permissions: [{ kind: 'READ', permission: 'MASTERDATA_READ' },
      { kind: 'WRITE', permission: 'MASTERDATA_WRITE' }] },
    { area: 'KEYS', permissions: [{ kind: 'WRITE', permission: 'KEYS_WRITE' }] },
    { area: 'JOURNAL', permissions: [{ kind: 'READ', permission: 'JOURNAL_READ' }] },
    { area: 'SETTINGS', permissions: [{ kind: 'ADMIN', permission: 'SETTINGS_ADMIN' }] },
    { area: 'USER', permissions: [{ kind: 'ADMIN', permission: 'USER_ADMIN' }] },
  ],
};

const ALL_PERMISSIONS = PERMISSION_MATRIX.areas.flatMap((area) => area.permissions.map((entry) => entry.permission));

export interface UsersState {
  users: UserResponse[];
  roles: RoleResponse[];
  tokens: Map<number, AccessTokenResponse[]>;
}

export function role(id: number, name: string, permissions: Permission[], overrides: Partial<RoleResponse> = {}):
  RoleResponse {
  return { id, version: 0, name, permissions, userCount: 0, editable: true, deletable: true, ...overrides };
}

export function user(id: number, username: string, overrides: Partial<UserResponse> = {}): UserResponse {
  return {
    id, version: 0, username, displayName: `${username} Example`, email: `${username}@example.org`, active: true,
    passwordSet: true, mustChangePassword: false, roles: [{ id: HOUSEHOLD_ROLE_ID, name: 'Household' }],
    lastLoginAt: '2026-12-18T10:38:00Z', ...overrides,
  };
}

export function token(id: number, name: string, overrides: Partial<AccessTokenResponse> = {}): AccessTokenResponse {
  return { id, name, createdAt: '2026-12-01T09:00:00Z', current: false, ...overrides };
}

export function defaultState(): UsersState {
  return {
    roles: [
      role(ADMIN_ROLE_ID, 'Administrator', [...ALL_PERMISSIONS],
        { systemKey: 'ADMINISTRATOR', editable: false, deletable: false, userCount: 1 }),
      role(HOUSEHOLD_ROLE_ID, 'Household', ['STOCK_READ', 'STOCK_BOOK', 'KEYS_WRITE'],
        { systemKey: 'HOUSEHOLD', deletable: false, userCount: 2 }),
      role(3, 'Guests', ['STOCK_READ']),
    ],
    users: [
      user(ADMIN_USER_ID, 'admin', { roles: [{ id: ADMIN_ROLE_ID, name: 'Administrator' }], language: 'en' }),
      user(2, 'family', { language: 'de' }),
      user(3, 'mealplan', { passwordSet: false, email: undefined, lastLoginAt: undefined }),
    ],
    tokens: new Map([[3, [token(11, 'Script PC', { lastUsedAt: '2026-12-14T16:30:00Z' }),
      token(12, 'Old phone', { expiresAt: '2026-01-01T00:00:00Z' })]]]),
  };
}

type Json = Record<string, unknown>;

function idOf(match: RegExpExecArray, group = 1): number {
  return Number(match[group]);
}

function sortRows<T>(rows: T[], url: URL): T[] {
  const [field, direction] = (url.searchParams.get('sort') ?? 'id,asc').split(',');
  const sign = direction === 'desc' ? -1 : 1;
  return [...rows].sort((left, right) => {
    const a = String((left as Record<string, string | number | undefined>)[field ?? 'id'] ?? '');
    const b = String((right as Record<string, string | number | undefined>)[field ?? 'id'] ?? '');
    return sign * a.localeCompare(b);
  });
}

function paged<T>(rows: T[], url: URL): Response {
  const page = Number(url.searchParams.get('page') ?? 0);
  const size = Number(url.searchParams.get('size') ?? 50);
  const sorted = sortRows(rows, url);
  return jsonResponse({ content: sorted.slice(page * size, (page + 1) * size), page, size, totalElements: rows.length });
}

function versionOf(request: Request, body: Json): number | undefined {
  const header = request.headers.get('If-Match');
  if (header !== null) {
    return Number(header.replaceAll('"', ''));
  }
  return typeof body.version === 'number' ? body.version : undefined;
}

function conflict(): Response {
  return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
}

function lastAdministrator(): Response {
  return problemResponse(422, 'LAST_ADMINISTRATOR',
    'This is the last active administrator who can sign in. Make another user administrator first.');
}

function fieldError(field: string, code: string, message: string): Response {
  return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [{ field, code, message }] });
}

async function bodyOf(request: Request): Promise<Json> {
  const text = await request.text();
  return text === '' ? {} : JSON.parse(text) as Json;
}

/** Whether, after the change, an active administrator with a password is left (W24.4). */
function administratorLeft(users: readonly UserResponse[]): boolean {
  return users.some((entry) => entry.active && entry.passwordSet
    && entry.roles.some((held) => held.id === ADMIN_ROLE_ID));
}

/** Installs the endpoints on the fake server; the state is changed in place and can be inspected by the test. */
export function installUsersServer(server: FakeServer, state: UsersState = defaultState()): UsersState {
  let nextId = 100;
  const findUser = (id: number) => state.users.find((entry) => entry.id === id);
  const findRole = (id: number) => state.roles.find((entry) => entry.id === id);
  const replaceUser = (changed: UserResponse) => {
    state.users = state.users.map((entry) => (entry.id === changed.id ? changed : entry));
  };
  const refs = (ids: number[]) => ids.map((id) => ({ id, name: findRole(id)?.name ?? '' }));
  /** The signed-in user changed: `/me` follows, or the session ends. */
  const followSignedIn = (changed: UserResponse, endsSession: boolean) => {
    const me = server.user;
    if (me === null || me.id !== changed.id) {
      return;
    }
    if (endsSession || !changed.active) {
      server.user = null;
      return;
    }
    const permissions = [...new Set(changed.roles.flatMap((held) => findRole(held.id)?.permissions ?? []))];
    server.user = { ...me, displayName: changed.displayName, roles: changed.roles, permissions, version: changed.version };
  };

  server.on('GET', '/api/v1/permissions', () => jsonResponse(PERMISSION_MATRIX));

  server.on('GET', '/api/v1/users', (request) => {
    const url = new URL(request.url);
    const q = url.searchParams.get('q')?.toLowerCase();
    const active = url.searchParams.get('active');
    const roleIds = url.searchParams.getAll('roleId').map(Number);
    return paged(state.users.filter((entry) => (q === undefined || entry.username.includes(q)
      || entry.displayName.toLowerCase().includes(q)) && (active === null || String(entry.active) === active)
      && (roleIds.length === 0 || entry.roles.some((role) => roleIds.includes(role.id)))), url);
  });
  server.on('POST', '/api/v1/users', async (request) => {
    const body = await bodyOf(request);
    const username = String(body.username);
    if (username.includes(' ')) {
      return fieldError('username', 'USERNAME_INVALID', 'The user name must have 3 to 50 characters.');
    }
    if (state.users.some((entry) => entry.username.toLowerCase() === username.toLowerCase())) {
      return nameTaken('username');
    }
    if (body.password === SHORT_PASSWORD) {
      return fieldError('password', 'PASSWORD_TOO_SHORT', 'The password must have at least 8 characters.');
    }
    nextId += 1;
    const created = user(nextId, username, {
      displayName: String(body.displayName), email: body.email as string | undefined,
      language: body.language as string | undefined, roles: refs(body.roleIds as number[]),
      passwordSet: body.password !== undefined, mustChangePassword: body.password !== undefined, lastLoginAt: undefined,
    });
    state.users.push(created);
    return jsonResponse(created, { status: 201 });
  });
  server.on('GET', /^\/api\/v1\/users\/(\d+)$/, (_request, match) => {
    const found = findUser(idOf(match));
    return found === undefined ? problemResponse(404, 'NOT_FOUND', 'Not found') : jsonResponse(found);
  });
  server.on('PATCH', /^\/api\/v1\/users\/(\d+)$/, async (request, match) => {
    const found = findUser(idOf(match));
    const body = await bodyOf(request);
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (versionOf(request, body) !== found.version) {
      return conflict();
    }
    const changed: UserResponse = { ...found, version: found.version + 1 };
    if (typeof body.displayName === 'string') {
      changed.displayName = body.displayName;
    }
    if ('email' in body) {
      if (body.email === null) {
        delete changed.email;
      } else if ((body.email as string).includes('@')) {
        changed.email = body.email as string;
      } else {
        return fieldError('email', 'EMAIL', 'Please enter a valid e-mail address.');
      }
    }
    if ('language' in body) {
      if (body.language === null) {
        delete changed.language;
      } else {
        changed.language = body.language as string;
      }
    }
    if (typeof body.active === 'boolean') {
      changed.active = body.active;
    }
    if (Array.isArray(body.roleIds)) {
      changed.roles = refs(body.roleIds as number[]);
    }
    if (!administratorLeft(state.users.map((entry) => (entry.id === changed.id ? changed : entry)))) {
      return lastAdministrator();
    }
    replaceUser(changed);
    followSignedIn(changed, false);
    return jsonResponse(changed);
  });
  server.on('DELETE', /^\/api\/v1\/users\/(\d+)$/, (request, match) => {
    const found = findUser(idOf(match));
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (versionOf(request, {}) !== found.version) {
      return conflict();
    }
    if (!administratorLeft(state.users.filter((entry) => entry.id !== found.id))) {
      return lastAdministrator();
    }
    state.users = state.users.filter((entry) => entry.id !== found.id);
    followSignedIn(found, true);
    return noContent();
  });
  server.on('PUT', /^\/api\/v1\/users\/(\d+)\/password$/, async (request, match) => {
    const found = findUser(idOf(match));
    const body = await bodyOf(request);
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (versionOf(request, body) !== found.version) {
      return conflict();
    }
    if (body.password === SHORT_PASSWORD) {
      return fieldError('password', 'PASSWORD_TOO_SHORT', 'The password must have at least 8 characters.');
    }
    const changed = { ...found, version: found.version + 1, passwordSet: true, mustChangePassword: true };
    replaceUser(changed);
    followSignedIn(changed, true);
    return jsonResponse(changed);
  });
  server.on('DELETE', /^\/api\/v1\/users\/(\d+)\/password$/, (request, match) => {
    const found = findUser(idOf(match));
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (versionOf(request, {}) !== found.version) {
      return conflict();
    }
    const changed = { ...found, version: found.version + 1, passwordSet: false, mustChangePassword: false };
    if (!administratorLeft(state.users.map((entry) => (entry.id === changed.id ? changed : entry)))) {
      return lastAdministrator();
    }
    replaceUser(changed);
    followSignedIn(changed, true);
    return jsonResponse(changed);
  });

  installTokenEndpoints(server, /^\/api\/v1\/users\/(\d+)\/tokens$/, /^\/api\/v1\/users\/(\d+)\/tokens\/(\d+)$/, state.tokens);

  server.on('GET', '/api/v1/roles', (request) => paged(state.roles, new URL(request.url)));
  server.on('GET', /^\/api\/v1\/roles\/(\d+)$/, (_request, match) => {
    const found = findRole(idOf(match));
    return found === undefined ? problemResponse(404, 'NOT_FOUND', 'Not found') : jsonResponse(found);
  });
  server.on('POST', '/api/v1/roles', async (request) => {
    const body = await bodyOf(request);
    if (state.roles.some((entry) => entry.name.toLowerCase() === String(body.name).toLowerCase())) {
      return nameTaken('name');
    }
    nextId += 1;
    const created = role(nextId, String(body.name), body.permissions as Permission[]);
    state.roles.push(created);
    return jsonResponse(created, { status: 201 });
  });
  server.on('PATCH', /^\/api\/v1\/roles\/(\d+)$/, async (request, match) => {
    const found = findRole(idOf(match));
    const body = await bodyOf(request);
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (!found.editable) {
      return problemResponse(422, 'ROLE_NOT_EDITABLE', 'The administrator role cannot be changed.');
    }
    if (versionOf(request, body) !== found.version) {
      return conflict();
    }
    if (typeof body.name === 'string' && state.roles.some((entry) => entry.id !== found.id
      && entry.name.toLowerCase() === String(body.name).toLowerCase())) {
      return nameTaken('name');
    }
    const changed: RoleResponse = { ...found, version: found.version + 1,
      ...(typeof body.name === 'string' ? { name: body.name } : {}),
      ...(Array.isArray(body.permissions) ? { permissions: body.permissions as Permission[] } : {}) };
    state.roles = state.roles.map((entry) => (entry.id === changed.id ? changed : entry));
    return jsonResponse(changed);
  });
  server.on('DELETE', /^\/api\/v1\/roles\/(\d+)$/, (request, match) => {
    const found = findRole(idOf(match));
    if (found === undefined) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    if (!found.deletable) {
      return problemResponse(422, 'ROLE_NOT_DELETABLE', 'Shipped roles cannot be deleted.');
    }
    if (found.userCount > 0) {
      return problemResponse(409, 'ROLE_IN_USE', `The role is still assigned to users (${found.userCount}).`);
    }
    if (versionOf(request, {}) !== found.version) {
      return conflict();
    }
    state.roles = state.roles.filter((entry) => entry.id !== found.id);
    return noContent();
  });
  return state;
}

/**
 * The token endpoints of one place (`/users/{id}/tokens` or `/me/tokens`): the list path and the path of one token
 * (its last group is the token id; a first group, if any, is the owner). `tokens` maps owner → tokens (`/me`: 0).
 */
export function installTokenEndpoints(server: FakeServer, listPath: RegExp, itemPath: RegExp,
  tokens: Map<number, AccessTokenResponse[]>): void {
  let nextId = 200;
  const ownerOf = (match: RegExpExecArray) => (match[1] === undefined ? 0 : idOf(match));
  server.on('GET', listPath, (request, match) => paged(tokens.get(ownerOf(match)) ?? [], new URL(request.url)));
  server.on('POST', listPath, async (request, match) => {
    const body = await bodyOf(request);
    const expiresAt = body.expiresAt as string | undefined;
    if (expiresAt !== undefined && Date.parse(expiresAt) <= Date.now()) {
      return fieldError('expiresAt', 'NOT_IN_FUTURE', 'The point in time must lie in the future.');
    }
    nextId += 1;
    const created = token(nextId, String(body.name), { createdAt: new Date().toISOString(),
      ...(expiresAt === undefined ? {} : { expiresAt }) });
    const owner = ownerOf(match);
    tokens.set(owner, [...(tokens.get(owner) ?? []), created]);
    return jsonResponse({ accessToken: created, token: ISSUED_TOKEN }, { status: 201 });
  });
  server.on('DELETE', itemPath, (_request, match) => {
    const owner = match.length > 2 ? idOf(match) : 0;
    const tokenId = idOf(match, match.length - 1);
    const list = tokens.get(owner) ?? [];
    if (!list.some((entry) => entry.id === tokenId)) {
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    }
    tokens.set(owner, list.filter((entry) => entry.id !== tokenId));
    return noContent();
  });
}
