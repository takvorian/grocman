import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp, type AppOptions } from '@/test/app';
import { testUser, withPermissions } from '@/test/fakeServer';
import {
  ADMIN_USER_ID, defaultState, INVALID_USERNAME, installUsersServer, SHORT_PASSWORD, type UsersState,
} from '@/test/usersServer';

const ADMIN = withPermissions('USER_ADMIN');

async function renderUsers(path = '/settings/users', options: AppOptions = {}) {
  let state: UsersState = defaultState();
  const app = await renderApp(path, {
    user: ADMIN, ...options,
    before: (server) => {
      state = installUsersServer(server);
      options.before?.(server);
    },
  });
  return { ...app, state, user: userEvent.setup() };
}

async function renderUserList() {
  const app = await renderUsers();
  await screen.findByRole('link', { name: 'admin' });
  return app;
}

async function renderUser(id: number) {
  const app = await renderUsers(`/settings/users/${id}`);
  await screen.findByRole('heading', { level: 1, name: /^User “/ });
  return app;
}

function rowOf(name: string): HTMLElement {
  return screen.getByRole('rowheader', { name: new RegExp(`^${name}`) }).closest('tr') as HTMLElement;
}

async function lastBody(server: { requestsTo(method: string, path: string): Request[] }, method: string,
  path: string): Promise<unknown> {
  const request = server.requestsTo(method, path).at(-1);
  return request === undefined ? undefined : request.clone().json();
}

describe('users (W24.1)', () => {
  it('W24.1: lists user name, display name, e-mail, roles, language, active and last sign-in; technical users marked',
    async () => {
      const { server } = await renderUserList();
      expect(new URL(server.requestsTo('GET', '/api/v1/users')[0]?.url ?? '').searchParams.get('sort'))
        .toBe('username,asc');
      const heads = screen.getAllByRole('columnheader').map((head) => head.textContent.trim());
      expect(heads).toEqual(expect.arrayContaining(['User name', 'Display name', 'E-mail', 'Roles', 'Language',
        'Active', 'Last sign-in']));
      const family = within(rowOf('family')).getAllByRole('cell').map((cell) => cell.textContent.trim());
      expect(family.slice(0, 6)).toEqual(['family Example', 'family@example.org', 'Household', 'Deutsch', 'Yes',
        '12/18/2026, 11:38 AM']);
      expect(within(rowOf('mealplan')).getByText('technical')).toBeInTheDocument();
      expect(screen.getByRole('navigation', { name: 'Users and roles' })).toBeInTheDocument();
    });

  it('W24.1, W00.6: search and the filter "active" go to the server', async () => {
    const { server, user } = await renderUserList();
    await user.type(screen.getByRole('searchbox', { name: 'Search users' }), 'fam');
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'admin' })).toBeNull());
    expect(new URL(server.requestsTo('GET', '/api/v1/users').at(-1)?.url ?? '').searchParams.get('q')).toBe('fam');
    expect(screen.getByRole('link', { name: 'family' })).toBeInTheDocument();
  });

  it('Q-SEC-7: without USER_ADMIN the users and roles open "no access" and ask the server nothing', async () => {
    const { server, router } = await renderUsers('/settings/users', { user: withPermissions('SETTINGS_ADMIN') });
    expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
    for (const path of ['/settings/users/roles', '/settings/users/2', '/settings/users/roles/1']) {
      await router.push(path);
      expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
    }
    expect(server.requestsTo('GET', '/api/v1/users')).toHaveLength(0);
    expect(server.requestsTo('GET', '/api/v1/roles')).toHaveLength(0);
  });

  it('Q-SEC-7: a signed-in user without any admin permission gets "no access" too', async () => {
    await renderUsers('/settings/users/roles', { user: testUser() });
    expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
  });

  it('W24.1: a new user with roles and initial password; the server\'s field error stands at the field', async () => {
    const { server, user, router, state } = await renderUserList();
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = await screen.findByRole('dialog', { name: 'New user' });
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(within(dialog).getAllByText('Please fill in this field.')).toHaveLength(3);
    expect(server.requestsTo('POST', '/api/v1/users')).toHaveLength(0);

    await user.type(within(dialog).getByLabelText('User name'), INVALID_USERNAME);
    await user.type(within(dialog).getByLabelText('Display name'), 'Robin Example');
    await user.type(within(dialog).getByLabelText('E-mail'), 'robin@example.org');
    await user.selectOptions(within(dialog).getByLabelText('Language'), 'de');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Guests' }));
    await user.type(within(dialog).getByLabelText('Initial password'), 'first-password-1');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(await within(dialog).findByText('The user name must have 3 to 50 characters.')).toBeInTheDocument();
    expect(within(dialog).getByLabelText('User name')).toHaveAttribute('aria-invalid', 'true');

    await user.clear(within(dialog).getByLabelText('User name'));
    await user.type(within(dialog).getByLabelText('User name'), 'robin');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsersEdit'));
    expect(await lastBody(server, 'POST', '/api/v1/users')).toEqual({ username: 'robin', displayName: 'Robin Example',
      email: 'robin@example.org', language: 'de', roleIds: [3], password: 'first-password-1' });
    expect(state.users.at(-1)?.mustChangePassword).toBe(true);
    expect(await screen.findByText('The user signs in with a password and must change it at the next sign-in.'))
      .toBeInTheDocument();
  });

  it('W24.1: a technical user is created without password; NAME_NOT_UNIQUE is shown and the input kept', async () => {
    const { server, user } = await renderUserList();
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = await screen.findByRole('dialog', { name: 'New user' });
    await user.type(within(dialog).getByLabelText('User name'), 'FAMILY');
    await user.type(within(dialog).getByLabelText('Display name'), 'Script');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Household' }));
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(await within(dialog).findByText(/This name is already used/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('User name')).toHaveValue('FAMILY');

    await user.clear(within(dialog).getByLabelText('User name'));
    await user.type(within(dialog).getByLabelText('User name'), 'script');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    await screen.findByRole('heading', { level: 1, name: 'User “script”' });
    expect(await lastBody(server, 'POST', '/api/v1/users')).toEqual({ username: 'script', displayName: 'Script',
      roleIds: [2] });
    expect(screen.getByText(/Technical user without a password/)).toBeInTheDocument();
  });

  it('W00.7: closing the create dialog with input asks first', async () => {
    const { user } = await renderUserList();
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = await screen.findByRole('dialog', { name: 'New user' });
    await user.type(within(dialog).getByLabelText('Display name'), 'x');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog', { name: 'New user' })).toBeNull());
  });

  it('W24.1: editing sends only the changes with the version; a cleared e-mail and language are null', async () => {
    const { server, user, router } = await renderUser(2);
    expect(screen.getByText('family')).toBeInTheDocument(); // the user name is final (D22 d): shown, not editable
    expect(screen.queryByRole('textbox', { name: 'User name' })).toBeNull();
    await user.clear(screen.getByLabelText('Display name'));
    await user.type(screen.getByLabelText('Display name'), 'The family');
    await user.clear(screen.getByLabelText('E-mail'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Language' }), '');
    await user.click(screen.getByRole('checkbox', { name: 'Guests' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsers'));
    expect(await lastBody(server, 'PATCH', '/api/v1/users/2')).toEqual({ displayName: 'The family', email: null,
      language: null, roleIds: [3, 2], version: 0 }); // in the order of the choices (by name)
  });

  it('W24.1: an invalid e-mail of the server stands at the field', async () => {
    const { user } = await renderUser(2);
    await user.clear(screen.getByLabelText('E-mail'));
    await user.type(screen.getByLabelText('E-mail'), 'not-an-address');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Please enter a valid e-mail address.')).toBeInTheDocument();
    expect(screen.getByLabelText('E-mail')).toHaveAttribute('aria-invalid', 'true');
  });

  it('W00.7: a 409 offers "reload", which shows the state saved meanwhile', async () => {
    const { user, state } = await renderUser(2);
    Object.assign(state.users[1] ?? {}, { displayName: 'Changed elsewhere', version: 5 });
    await user.type(screen.getByLabelText('Display name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/Someone else has changed this entry/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(screen.getByLabelText('Display name')).toHaveValue('Changed elsewhere'));
  });

  it('W00.7: leaving the user with unsaved changes asks first', async () => {
    const { user, router } = await renderUser(2);
    await user.type(screen.getByLabelText('Display name'), '!');
    await user.click(screen.getByRole('link', { name: 'Roles' }));
    expect(await screen.findByRole('alertdialog', { name: 'Discard changes?' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('settingsUsersEdit');
  });

  it('W24.1: the administrator sets a password (field error first) and removes it (technical user)', async () => {
    const { server, user } = await renderUser(2);
    await user.click(screen.getByRole('button', { name: 'Set password' }));
    const dialog = await screen.findByRole('dialog', { name: 'Set the password of “family”' });
    await user.type(within(dialog).getByLabelText('New password'), SHORT_PASSWORD);
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(await within(dialog).findByText('The password must have at least 8 characters.')).toBeInTheDocument();
    await user.clear(within(dialog).getByLabelText('New password'));
    await user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(await lastBody(server, 'PUT', '/api/v1/users/2/password'))
      .toEqual({ password: 'a-good-password', version: 0 });
    expect(screen.getByText(/must change it at the next sign-in/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Remove password' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
    expect(await screen.findByText(/Technical user without a password/)).toBeInTheDocument();
    expect(server.requestsTo('DELETE', '/api/v1/users/2/password')[0]?.headers.get('If-Match')).toBe('"1"');
  });

  it('W24.1: a password set while the form has unsaved input keeps the input and saves with the new version',
    async () => {
      const { server, user } = await renderUser(2);
      await user.clear(screen.getByLabelText('Display name'));
      await user.type(screen.getByLabelText('Display name'), 'Kept');
      await user.click(screen.getByRole('button', { name: 'Set password' }));
      const dialog = await screen.findByRole('dialog', { name: /Set the password/ });
      await user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
      await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(screen.getByLabelText('Display name')).toHaveValue('Kept');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/users/2')).toHaveLength(1));
      expect(await lastBody(server, 'PATCH', '/api/v1/users/2')).toEqual({ displayName: 'Kept', version: 1 });
    });

  it('W24.4: deactivating or demoting the last administrator is refused; the form stays usable', async () => {
    const { server, user } = await renderUser(ADMIN_USER_ID);
    await user.click(screen.getByRole('checkbox', { name: 'Active' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Active' })).not.toBeChecked();

    await user.click(screen.getByRole('checkbox', { name: 'Active' }));
    await user.click(screen.getByRole('checkbox', { name: 'Administrator' }));
    await user.click(screen.getByRole('checkbox', { name: 'Household' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', `/api/v1/users/${ADMIN_USER_ID}`)).toHaveLength(2));
    expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });

  it('W24.4: removing the password or deleting the last administrator is refused with the server\'s reason',
    async () => {
      const { user, state } = await renderUser(ADMIN_USER_ID);
      await user.click(screen.getByRole('button', { name: 'Remove password' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
      expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();
      expect(screen.getByText('The user signs in with a password.')).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Delete' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
      await vi.waitFor(() => expect(screen.getAllByText(/This is the last active administrator/)).toHaveLength(2));
      expect(state.users.some((entry) => entry.id === ADMIN_USER_ID)).toBe(true);
    });

  it('W24.4: deleting the last administrator from the list is refused; another user is deleted', async () => {
    const { user, state } = await renderUserList();
    await user.click(within(rowOf('admin')).getByRole('button', { name: 'Actions for admin' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();

    await user.click(within(rowOf('family')).getByRole('button', { name: 'Actions for family' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'family' })).toBeNull());
    expect(state.users.map((entry) => entry.username)).toEqual(['admin', 'mealplan']);
  });

  it('W24.1: "edit" in the row menu opens the user; deleting from the page leads back to the list', async () => {
    const { user, router } = await renderUserList();
    await user.click(within(rowOf('family')).getByRole('button', { name: 'Actions for family' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Edit' })).getByText('Edit'));
    await screen.findByRole('heading', { level: 1, name: 'User “family”' });
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsers'));
  });
});
