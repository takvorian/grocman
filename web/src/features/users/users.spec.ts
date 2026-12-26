import { cleanup, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, routeIs, titleShown } from '@/test/events';
import { testUser, withPermissions } from '@/test/fakeServer';
import { DIALOG_ACTIONS_CLASS } from '@/shared/ui';
import { switchLanguage } from '@/test/languageSwitch';
import { expectReady, lastQuery } from '@/test/pageActions';
import {
  ADMIN_ROLE_ID, ADMIN_USER_ID, defaultState, INVALID_USERNAME, installUsersServer, SHORT_PASSWORD, user as listedUser,
  type UsersState,
} from '@/test/usersServer';
import feature from './feature';

/** The signed-in administrator: none of the users listed (the own account has tests of its own below). */
const ADMIN = testUser({ id: 90, username: 'operator', permissions: ['USER_ADMIN'] });
/** The signed-in administrator is the listed user "admin". */
const SELF = testUser({ id: ADMIN_USER_ID, username: 'admin', displayName: 'admin Example', permissions: ['USER_ADMIN'] });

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
  await onPage(() => screen.queryByRole('link', { name: 'admin' }));
  return app;
}

async function renderUser(id: number) {
  const app = await renderUsers(`/settings/users/${id}`);
  await titleShown(/^User “/);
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
        'Active', 'Web sign-in', 'Last sign-in']));
      const family = within(rowOf('family')).getAllByRole('cell').map((cell) => cell.textContent.trim());
      expect(family.slice(0, 7)).toEqual(['family Example', 'family@example.org', 'Household', 'Deutsch', 'Yes', 'Yes',
        '12/18/2026, 11:38 AM']);
      // the technical user (no password) is told apart in a column of its own, so also in the CSV export
      expect(within(rowOf('mealplan')).getAllByRole('cell')[5]).toHaveTextContent('No');
      expect(screen.getByRole('navigation', { name: 'Users and roles' })).toBeInTheDocument();
    });

  it('W24.1, W00.6: search and the filter "active" go to the server', async () => {
    const { server, user } = await renderUserList();
    await user.type(screen.getByRole('searchbox', { name: 'Search users' }), 'fam');
    // on a busy machine a part of the word is searched first
    await pageBecomes(() => expect(lastQuery(server, '/api/v1/users')).toMatchObject({ q: 'fam' }));
    await pageBecomes(() => expect(screen.queryByRole('link', { name: 'admin' })).toBeNull());
    expect(screen.getByRole('link', { name: 'family' })).toBeInTheDocument();

    await user.selectOptions(screen.getByRole('combobox', { name: 'Active' }), 'false');
    await pageBecomes(() => expect(screen.queryByRole('link', { name: 'family' })).toBeNull());
    const query = new URL(server.requestsTo('GET', '/api/v1/users').at(-1)?.url ?? '').searchParams;
    expect([query.get('q'), query.get('active')]).toEqual(['fam', 'false']);
  });

  it('M1-W0b (A1) W24, W24.1: the filter "roles" sends the chosen roles and shows the users holding any of them',
    async () => {
      const { server, user } = await renderUserList();
      const lastQuery = () => new URL(server.requestsTo('GET', '/api/v1/users').at(-1)?.url ?? '').searchParams;
      expect(lastQuery().has('roleId')).toBe(false);
      const filter = await screen.findByRole('group', { name: 'Roles' });
      await user.click(within(filter).getByRole('checkbox', { name: 'Household' }));
      await vi.waitFor(() => expect(lastQuery().getAll('roleId')).toEqual(['2']));
      await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'admin' })).toBeNull());
      expect(screen.getByRole('link', { name: 'family' })).toBeInTheDocument();
      await user.click(within(filter).getByRole('checkbox', { name: 'Administrator' }));
      await vi.waitFor(() => expect(lastQuery().getAll('roleId').toSorted()).toEqual([String(ADMIN_ROLE_ID), '2']));
      expect(await screen.findByRole('link', { name: 'admin' })).toBeInTheDocument();
    });

  it('M1-W0b (C2) W24.1, Q-UX-1: after deleting a user from the list the focus is on the list, after a refusal on the '
    + 'row menu', async () => {
    const { user } = await renderUserList();
    async function remove(name: string): Promise<void> {
      await user.click(screen.getByRole('button', { name: `Actions for ${name}` }));
      await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    }
    await remove('admin'); // the last administrator (W24.4)
    expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Actions for admin' })).toHaveFocus());
    await user.click(screen.getByRole('button', { name: 'Close message' })); // N2: closing the message returns there
    await vi.waitFor(() => expect(screen.queryByText(/This is the last active administrator/)).toBeNull());
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Actions for admin' })).toHaveFocus());
    await remove('family');
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'family' })).toBeNull());
    await vi.waitFor(() => expect(screen.getByRole('region', { name: 'Users' })).toHaveFocus());
  });

  it('M1-W0b (C2) W24.1, W24.4, Q-UX-1: after a refused "remove password" the reason has the focus, after a removal '
    + 'its section', async () => {
    const { user } = await renderUser(ADMIN_USER_ID);
    async function removePassword(): Promise<void> {
      await user.click(screen.getByRole('button', { name: 'Remove password' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
    }
    await removePassword();
    const reason = await screen.findByText(/This is the last active administrator/);
    await vi.waitFor(() => expect(document.activeElement).toContainElement(reason));
    expect(document.activeElement).toHaveAttribute('id', 'user-password-message');
    cleanup();
    const { user: other } = await renderUser(2);
    await other.click(screen.getByRole('button', { name: 'Remove password' }));
    await other.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
    await vi.waitFor(() => expect(screen.queryByRole('button', { name: 'Remove password' })).toBeNull());
    await vi.waitFor(() => expect(screen.getByRole('region', { name: 'Password' })).toHaveFocus());
  });

  it('M1-W0b (D) Q-I18N-3, W24.4: the reasons of refused actions follow a language switch', async () => {
    const { server, user } = await renderUser(ADMIN_USER_ID);
    await user.click(screen.getByRole('button', { name: 'Remove password' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Remove password' }));
    expect(await screen.findByText(/This is the last active administrator/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(screen.getAllByText(/This is the last active administrator/)).toHaveLength(2));
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.queryByText(/This is the last active administrator/)).toBeNull();
    expect(screen.getAllByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.')).toHaveLength(2);
  });

  it('Q-SEC-7: without USER_ADMIN every page of the feature opens "no access" and asks the server nothing',
    async () => {
      const { server, router } = await renderUsers('/', { user: withPermissions('SETTINGS_ADMIN') });
      const paths = feature.routes.map((route) => `/${route.path.replace(/:\w+(\([^)]*\))?/g, '2')}`);
      expect(paths).toEqual(expect.arrayContaining(['/settings/users', '/settings/users/roles/new']));
      for (const path of paths) {
        await router.push(path);
        expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
        expect(router.currentRoute.value.fullPath).toBe(path);
      }
      expect(server.requestsTo('GET', '/api/v1/users')).toHaveLength(0);
      expect(server.requestsTo('GET', '/api/v1/roles')).toHaveLength(0);
      expect(server.requestsTo('GET', '/api/v1/permissions')).toHaveLength(0);
    });

  it('Q-SEC-7: a signed-in user without any admin permission gets "no access" too', async () => {
    await renderUsers('/settings/users/roles', { user: testUser() });
    expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
  });

  it('W24.1: a new user with roles and initial password; the server\'s field error stands at the field', async () => {
    const { server, user, router, state } = await renderUserList();
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = await screen.findByRole('dialog', { name: 'New user' });
    // W00.7: the actions stay visible while the content of the dialog scrolls
    expect(within(dialog).getByRole('button', { name: 'Create user' }).parentElement).toHaveClass(DIALOG_ACTIONS_CLASS);
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(within(dialog).getAllByText('Please fill in this field.')).toHaveLength(3);
    expect(server.requestsTo('POST', '/api/v1/users')).toHaveLength(0);
    expect(within(dialog).getByLabelText('Initial password')).toHaveAccessibleDescription(expect.stringMatching(
      /must change it at the first sign-in\..* At least 8 characters and at most 72 bytes .*; not the user name\.$/));

    await user.type(within(dialog).getByLabelText('User name'), INVALID_USERNAME);
    await user.type(within(dialog).getByLabelText('Display name'), 'Robin Example');
    await user.type(within(dialog).getByLabelText('E-mail'), 'robin@example.org');
    await user.selectOptions(within(dialog).getByLabelText('Language'), 'de');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Guests' }));
    await user.type(within(dialog).getByLabelText('Initial password'), 'first-password-1');
    await user.type(within(dialog).getByLabelText('Repeat the password'), 'first-password-2');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(await within(dialog).findByText('The two new passwords differ.')).toBeInTheDocument();
    expect(server.requestsTo('POST', '/api/v1/users')).toHaveLength(0);
    await user.clear(within(dialog).getByLabelText('Repeat the password'));
    await user.type(within(dialog).getByLabelText('Repeat the password'), 'first-password-1');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    expect(await within(dialog).findByText('The user name must have 3 to 50 characters.')).toBeInTheDocument();
    expect(within(dialog).getByLabelText('User name')).toHaveAttribute('aria-invalid', 'true');

    await user.clear(within(dialog).getByLabelText('User name'));
    await user.type(within(dialog).getByLabelText('User name'), 'robin');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    await routeIs(router, (route) => expect(route.name).toBe('settingsUsersEdit'));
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
    // the server names the field
    expect(within(dialog).getByLabelText('User name')).toHaveAttribute('aria-invalid', 'true');
    expect(within(dialog).getByLabelText('User name')).toHaveAccessibleDescription(/This name is already used/);
    expect(within(dialog).getByLabelText('User name')).toHaveValue('FAMILY');
    expect(within(dialog).queryByLabelText('Repeat the password')).toBeNull(); // no password: no repetition

    await user.clear(within(dialog).getByLabelText('User name'));
    await user.type(within(dialog).getByLabelText('User name'), 'script');
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    await titleShown('User “script”');
    expect(await lastBody(server, 'POST', '/api/v1/users')).toEqual({ username: 'script', displayName: 'Script',
      roleIds: [2] });
    expect(screen.getByText(/Technical user without a password/)).toBeInTheDocument();
  });

  it('M1-W0 (4) W00.7: a link clicked while a new user is saved wins over opening the new user', async () => {
    let answer: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      answer = resolve;
    });
    const { server, user, router } = await renderUsers('/settings/users', { before: (fake) => {
      const original = fake.handlerFor('POST', '/api/v1/users');
      fake.on('POST', '/api/v1/users', async (request) => {
        await gate;
        return original(request);
      });
    } });
    await screen.findByRole('link', { name: 'admin' });
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = await screen.findByRole('dialog', { name: 'New user' });
    await user.type(within(dialog).getByLabelText('User name'), 'robot');
    await user.type(within(dialog).getByLabelText('Display name'), 'Robot');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Household' }));
    await user.click(within(dialog).getByRole('button', { name: 'Create user' }));
    await vi.waitFor(() => expect(server.requestsTo('POST', '/api/v1/users')).toHaveLength(1));
    await user.click(screen.getByRole('link', { name: 'Start' }));
    expect(router.currentRoute.value.name).not.toBe('home'); // waits for the save
    answer();
    await routeIs(router, (route) => expect(route.name).toBe('home'));
    await settle();
    expect(router.currentRoute.value.name).toBe('home');
  });

  it('W24.1, W00.7: a new user given up after a lost answer is listed: the server may have created it', async () => {
    const { user } = await renderUsers('/settings/users', { before: (server) => {
      const create = server.handlerFor('POST', '/api/v1/users');
      server.on('POST', '/api/v1/users', async (request) => {
        await create(request);
        throw new TypeError('connection lost');
      });
    } });
    await screen.findByRole('link', { name: 'admin' });
    await user.click(screen.getByRole('button', { name: 'New user' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New user' }));
    await user.type(dialog.getByLabelText('User name'), 'robot');
    await user.type(dialog.getByLabelText('Display name'), 'Robot');
    await user.click(dialog.getByRole('checkbox', { name: 'Household' }));
    await user.click(dialog.getByRole('button', { name: 'Create user' }));
    await dialog.findByText(/cannot be reached/);
    expect(screen.queryByRole('link', { name: 'robot', hidden: true })).toBeNull();
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
    expect(await screen.findByRole('link', { name: 'robot' })).toBeInTheDocument();
    await settle();
    expect(document.body).not.toHaveFocus();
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
    await routeIs(router, (route) => expect(route.name).toBe('settingsUsers'));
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
    await user.type(within(dialog).getByLabelText('Repeat the new password'), SHORT_PASSWORD);
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(await within(dialog).findByText('The password must have at least 8 characters.')).toBeInTheDocument();
    await user.clear(within(dialog).getByLabelText('New password'));
    await user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(await within(dialog).findByText('The two new passwords differ.')).toBeInTheDocument();
    await user.clear(within(dialog).getByLabelText('Repeat the new password'));
    await user.type(within(dialog).getByLabelText('Repeat the new password'), 'a-good-password');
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

  it('W24.1, W00.7, D13: the password dialog names the rules and sends nothing while a field is empty', async () => {
    const { server, user } = await renderUser(2);
    await user.click(screen.getByRole('button', { name: 'Set password' }));
    const dialog = await screen.findByRole('dialog', { name: 'Set the password of “family”' });
    expect(within(dialog).getByLabelText('New password')).toHaveAccessibleDescription('At least 8 characters and at '
      + 'most 72 bytes – letters such as ä, ö, ü and emoji count as more than one byte; not the user name.');
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(within(dialog).getAllByText('Please fill in this field.')).toHaveLength(2);
    expect(within(dialog).getByLabelText('New password')).toHaveFocus();
    expect(server.requestsTo('PUT', '/api/v1/users/2/password')).toHaveLength(0);
  });

  it('W24.1: a password set while the form has unsaved input keeps the input and saves with the new version',
    async () => {
      const { server, user } = await renderUser(2);
      await user.clear(screen.getByLabelText('Display name'));
      await user.type(screen.getByLabelText('Display name'), 'Kept');
      await user.click(screen.getByRole('button', { name: 'Set password' }));
      const dialog = await screen.findByRole('dialog', { name: /Set the password/ });
      await user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
      await user.type(within(dialog).getByLabelText('Repeat the new password'), 'a-good-password');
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
    expectReady(screen.getByRole('button', { name: 'Save' }));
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
    await titleShown('User “family”');
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await routeIs(router, (route) => expect(route.name).toBe('settingsUsers'));
  });

  it('W00.7, W24.1: a 409 in the password dialog discards the page\'s unsaved input only after asking', async () => {
    const { server, user, state } = await renderUser(2);
    Object.assign(state.users[1] ?? {}, { displayName: 'Changed elsewhere', version: 5 });
    await user.clear(screen.getByLabelText('Display name'));
    await user.type(screen.getByLabelText('Display name'), 'Typed here');
    const setPassword = async () => {
      await user.click(screen.getByRole('button', { name: 'Set password' }));
      const dialog = await screen.findByRole('dialog', { name: /Set the password/ });
      await user.type(within(dialog).getByLabelText('New password'), 'a-good-password');
      await user.type(within(dialog).getByLabelText('Repeat the new password'), 'a-good-password');
      await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
      await user.click(await within(dialog).findByRole('button', { name: 'Reload' }));
    };

    await setPassword();
    await user.click(within(await screen.findByRole('alertdialog', { name: 'Discard changes?' }))
      .getByRole('button', { name: 'Keep editing' }));
    expect(await screen.findByText(/The user was changed in the meantime/)).toBeInTheDocument();
    expect(screen.getByLabelText('Display name')).toHaveValue('Typed here');
    expect(server.requestsTo('GET', '/api/v1/users/2')).toHaveLength(1); // nothing reloaded over the input

    await setPassword();
    await user.click(within(await screen.findByRole('alertdialog', { name: 'Discard changes?' }))
      .getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.getByLabelText('Display name')).toHaveValue('Changed elsewhere'));
  });
});

describe('the own account in the user administration (W24.1, W24.4)', () => {
  async function renderOwn(path = `/settings/users/${ADMIN_USER_ID}`) {
    const app = await renderUsers(path, { user: SELF });
    // a second administrator, so that the server accepts what the signed-in one gives up (W24.4)
    app.state.users.push(listedUser(4, 'second', { roles: [{ id: ADMIN_ROLE_ID, name: 'Administrator' }] }));
    await onPage(() => screen.queryByRole(path.endsWith('/users') ? 'table' : 'heading', path.endsWith('/users') ? {}
      : { level: 1, name: 'User “admin”' }));
    return app;
  }

  it('W24.1: a changed own display name reaches the user menu at once', async () => {
    const { user, router } = await renderOwn();
    await user.clear(screen.getByLabelText('Display name'));
    await user.type(screen.getByLabelText('Display name'), 'Chief');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await routeIs(router, (route) => expect(route.name).toBe('settingsUsers'));
    expect(screen.getByRole('button', { name: 'User menu of Chief' })).toBeInTheDocument();
    expect(screen.queryByRole('alertdialog')).toBeNull(); // nothing to ask: the access stays
  });

  it('W24.1, Q-SEC-7: giving up the own administrator role asks first; afterwards the page is "no access"',
    async () => {
      const { server, user, router } = await renderOwn();
      await user.click(screen.getByRole('checkbox', { name: 'Administrator' }));
      await user.click(screen.getByRole('checkbox', { name: 'Household' }));
      await user.click(screen.getByRole('button', { name: 'Save' }));
      const question = await screen.findByRole('alertdialog', { name: 'Give up the user administration?' });
      expect(question).toHaveTextContent(/you no longer have access to this page/);
      await user.click(within(question).getByRole('button', { name: 'Cancel' }));
      expect(server.requestsTo('PATCH', `/api/v1/users/${ADMIN_USER_ID}`)).toHaveLength(0);

      await user.click(screen.getByRole('button', { name: 'Save' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Continue' }));
      expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
      expect(router.currentRoute.value.name).toBe('settingsUsers');
      expect(screen.queryByRole('button', { name: 'New user' })).toBeNull();
    });

  it('W24.1: deactivating the own account asks first and then signs out', async () => {
    const { user, router } = await renderOwn();
    await user.click(screen.getByRole('checkbox', { name: 'Active' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    const question = await screen.findByRole('alertdialog', { name: 'Deactivate your own account?' });
    expect(question).toHaveTextContent(/You will be signed out at once/);
    await user.click(within(question).getByRole('button', { name: 'Deactivate my account' }));
    await routeIs(router, (route) => expect(route.name).toBe('login'));
  });

  it('W24.1: setting the own password here asks first: it signs out (the profile does not)', async () => {
    const { user } = await renderOwn();
    await user.click(screen.getByRole('button', { name: 'Set password' }));
    const question = await screen.findByRole('alertdialog', { name: 'Change the password of your own account here?' });
    expect(question).toHaveTextContent(/use your profile/);
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog', { name: /Set the password/ })).toBeNull();

    await user.click(screen.getByRole('button', { name: 'Remove password' }));
    expect(await screen.findByRole('alertdialog', { name: 'Change the password of your own account here?' }))
      .toBeInTheDocument();
  });

  it('W24.1: deleting the own account from the list says what it means, then signs out', async () => {
    const { user, router, state } = await renderOwn('/settings/users');
    await user.click(within(rowOf('admin')).getByRole('button', { name: 'Actions for admin' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
    const question = await screen.findByRole('alertdialog', { name: 'Delete your own account?' });
    await user.click(within(question).getByRole('button', { name: 'Continue' }));
    await user.click(within(await screen.findByRole('alertdialog', { name: /Delete/ }))
      .getByRole('button', { name: 'Delete' }));
    await routeIs(router, (route) => expect(route.name).toBe('login'));
    expect(state.users.some((entry) => entry.id === ADMIN_USER_ID)).toBe(false);
  });
});
