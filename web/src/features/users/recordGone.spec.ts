import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { defaultState, installUsersServer, type UsersState } from '@/test/usersServer';

/** W00.7, W24.1, W24.3: a user or role that does not exist (any more) on its edit page. */
const ADMIN = testUser({ id: 90, username: 'operator', permissions: ['USER_ADMIN'] });

async function renderPage(path: string, before?: (server: FakeServer) => void) {
  const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined);
  let state: UsersState = defaultState();
  const app = await renderApp(path, {
    user: ADMIN,
    before: (server) => {
      state = installUsersServer(server);
      before?.(server);
    },
  });
  return { ...app, state, errors, user: userEvent.setup() };
}

async function expectGone(app: Awaited<ReturnType<typeof renderPage>>, list: string): Promise<void> {
  expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  expect(screen.getByText('This entry does not exist (any more); someone may have deleted it.')).toBeInTheDocument();
  // W00.7, H5: the breadcrumb and the document title say what the page says
  expect(within(screen.getAllByRole('navigation', { name: 'Path' }).at(-1) as HTMLElement).getAllByRole('listitem').at(-1))
    .toHaveTextContent('Not found');
  expect(document.title).toBe('Not found – GrocMan');
  expect(screen.queryByText(/^Loading the/)).toBeNull();
  expect(app.notices.notices).toEqual([]);
  expect(app.errors).not.toHaveBeenCalled();
  await app.user.click(screen.getByRole('link', { name: 'Back to the list' }));
  await vi.waitFor(() => expect(app.router.currentRoute.value.name).toBe(list));
  expect(screen.queryByRole('dialog')).toBeNull(); // nothing to discard: no question
  expect(document.title).not.toContain('Not found');
}

const USER_PATH = /^\/api\/v1\/users\/2$/;

async function openUser(id: number) {
  const app = await renderPage(`/settings/users/${id}`);
  await screen.findByRole('heading', { level: 1, name: /^User “/ });
  return app;
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('edit pages of records that are gone (W00.7, W24)', () => {
  it('W00.7, W24.1: a user that does not exist shows "not found" with the way back to the list', async () => {
    await expectGone(await renderPage('/settings/users/9999'), 'settingsUsers');
  });

  it('W00.7, W24.3: a role that does not exist shows "not found" with the way back to the roles', async () => {
    await expectGone(await renderPage('/settings/users/roles/9999'), 'settingsUsersRoles');
  });

  it('W00.7, W24.1: saving a user someone else deleted meanwhile ends in "not found", not in a dead form',
    async () => {
      const app = await openUser(2);
      await app.user.type(screen.getByRole('textbox', { name: 'Display name' }), ' changed');
      app.state.users = app.state.users.filter((entry) => entry.id !== 2);
      await app.user.click(screen.getByRole('button', { name: 'Save' }));
      await expectGone(app, 'settingsUsers');
    });

  it('W00.7, W24.1: removing or setting the password of a user deleted meanwhile ends in "not found"', async () => {
    const app = await openUser(2);
    app.state.users = app.state.users.filter((entry) => entry.id !== 2);
    await app.user.click(screen.getByRole('button', { name: 'Remove password' }));
    await app.user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
    await expectGone(app, 'settingsUsers');

    const again = await openUser(3);
    again.state.users = again.state.users.filter((entry) => entry.id !== 3);
    await again.user.click(screen.getByRole('button', { name: 'Set password' }));
    const dialog = await screen.findByRole('dialog', { name: 'Set the password of “mealplan”' });
    await again.user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
    await again.user.type(within(dialog).getByLabelText('Repeat the new password'), 'a-good-password');
    await again.user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    await expectGone(again, 'settingsUsers');
  });

  it('W00.7, W24.3: saving a role someone else deleted meanwhile ends in "not found"', async () => {
    const app = await renderPage('/settings/users/roles/3');
    const name = await screen.findByRole('textbox', { name: 'Name' });
    await app.user.type(name, ' renamed');
    app.state.roles = app.state.roles.filter((entry) => entry.id !== 3);
    await app.user.click(screen.getByRole('button', { name: 'Save' }));
    await expectGone(app, 'settingsUsersRoles');
  });

  it('W00.7: an id the server rejects as invalid (400) is "not found" too', async () => {
    await expectGone(await renderPage('/settings/users/9007199254740991', (server) => {
      server.on('GET', /^\/api\/v1\/users\/\d{15,}$/, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.',
        { errors: [{ field: 'id', code: 'INVALID', message: 'Invalid.' }] }));
    }), 'settingsUsers');
  });

  it.each([
    ['/settings/users/99999999999999999999', 'settingsUsers', /^\/api\/v1\/users\/\d+$/],
    ['/settings/users/007', 'settingsUsers', /^\/api\/v1\/users\/\d+$/],
    ['/settings/users/roles/99999999999999999999', 'settingsUsersRoles', /^\/api\/v1\/roles\/\d+$/],
  ])('M1-W0 (8) W00.7: an id that is no canonical safe integer (%s) is "not found" at once, without a request',
    async (path, list, endpoint) => {
      const app = await renderPage(path);
      expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
      expect(app.server.requests.filter((request) => endpoint.test(new URL(request.url).pathname))).toEqual([]);
      await expectGone(app, list);
    });

  it.each([
    ['403', () => problemResponse(403, 'FORBIDDEN', 'Forbidden.')],
    ['500', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')],
    ['no connection', () => Promise.reject(new TypeError('offline'))],
  ])('W00.7: a user that cannot be loaded (%s) says so with "try again", which loads it', async (_case, answer) => {
    let failing = true;
    const app = await renderPage('/settings/users/2', (server) => {
      const original = server.handlerFor('GET', '/api/v1/users/2');
      server.on('GET', USER_PATH, (request) => (failing ? answer() : original(request)));
    });
    expect(await screen.findByRole('heading', { level: 1, name: 'Could not be loaded' })).toBeInTheDocument();
    expect(screen.getByText('This entry could not be loaded. Please try again.')).toBeInTheDocument();
    expect(screen.queryByText('Loading the user')).toBeNull();
    expect(screen.getByRole('link', { name: 'Back to the list' })).toBeInTheDocument();
    expect(document.title).toBe('Could not be loaded – GrocMan');
    expect(app.notices.notices).toEqual([]);
    expect(app.errors).not.toHaveBeenCalled();
    failing = false;
    await app.user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'User “family”' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Display name' })).toHaveValue('family Example');
    expect(document.title).not.toContain('Could not be loaded');
  });

  it('W00.7, W24.3: a role page whose permissions cannot be loaded says so instead of loading forever', async () => {
    const app = await renderPage('/settings/users/roles/new', (server) => {
      server.on('GET', '/api/v1/permissions', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.'));
    });
    expect(await screen.findByRole('heading', { level: 1, name: 'Could not be loaded' })).toBeInTheDocument();
    expect(app.notices.notices).toEqual([]);
  });
});
