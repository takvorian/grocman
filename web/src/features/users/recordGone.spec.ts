import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { defaultState, installUsersServer, type UsersState } from '@/test/usersServer';

/** W00.7, W24.1, W24.3: a user or role that does not exist (any more) on its edit page. */
const ADMIN = testUser({ id: 90, username: 'operator', permissions: ['USER_ADMIN'] });

async function renderPage(path: string) {
  const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined);
  let state: UsersState = defaultState();
  const app = await renderApp(path, {
    user: ADMIN,
    before: (server) => {
      state = installUsersServer(server);
    },
  });
  return { ...app, state, errors, user: userEvent.setup() };
}

async function expectGone(app: Awaited<ReturnType<typeof renderPage>>, list: string): Promise<void> {
  expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  expect(screen.getByText('This entry does not exist (any more); someone may have deleted it.')).toBeInTheDocument();
  expect(screen.queryByText(/^Loading the/)).toBeNull();
  expect(app.notices.notices).toEqual([]);
  expect(app.errors).not.toHaveBeenCalled();
  await app.user.click(screen.getByRole('link', { name: 'Back to the list' }));
  await vi.waitFor(() => expect(app.router.currentRoute.value.name).toBe(list));
  expect(screen.queryByRole('dialog')).toBeNull(); // nothing to discard: no question
}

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
});
