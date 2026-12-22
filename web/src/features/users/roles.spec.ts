import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { jsonResponse, withPermissions } from '@/test/fakeServer';
import { ADMIN_ROLE_ID, defaultState, HOUSEHOLD_ROLE_ID, installUsersServer, type UsersState } from '@/test/usersServer';

async function renderRoles(path = '/settings/users/roles') {
  let state: UsersState = defaultState();
  const app = await renderApp(path, {
    user: withPermissions('USER_ADMIN'),
    before: (server) => {
      state = installUsersServer(server);
    },
  });
  return { ...app, state, user: userEvent.setup() };
}

async function renderRole(id: number | 'new') {
  const app = await renderRoles(`/settings/users/roles/${id}`);
  await screen.findByRole('table', { name: 'Permissions' });
  return app;
}

function rowOf(name: string): HTMLElement {
  return screen.getByRole('rowheader', { name }).closest('tr') as HTMLElement;
}

async function lastBody(server: { requestsTo(method: string, path: string): Request[] }, method: string,
  path: string): Promise<unknown> {
  return server.requestsTo(method, path).at(-1)?.clone().json();
}

describe('roles (W24.3, Q-SEC-5, Q-SEC-6)', () => {
  it('W24.3: lists the roles with their user count; shipped roles are marked and offer no "delete"', async () => {
    const { user } = await renderRoles();
    await screen.findByRole('link', { name: 'Household' });
    expect(within(rowOf('Administrator')).getAllByRole('cell').map((cell) => cell.textContent.trim()).slice(0, 2))
      .toEqual(['1', 'Yes']);
    expect(within(rowOf('Guests')).getAllByRole('cell').map((cell) => cell.textContent.trim()).slice(0, 2))
      .toEqual(['0', 'No']);
    await user.click(within(rowOf('Household')).getByRole('button', { name: 'Actions for Household' }));
    expect(await screen.findByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await user.keyboard('{Escape}');
    await user.click(within(rowOf('Administrator')).getByRole('button', { name: 'Actions for Administrator' }));
    expect(await screen.findByRole('menuitem', { name: 'Show' })).toBeInTheDocument();
  });

  it('W24: the sub-navigation leads between users and roles and marks the current part', async () => {
    const { user, router } = await renderRoles();
    const navigation = screen.getByRole('navigation', { name: 'Users and roles' });
    expect(within(navigation).getByRole('link', { name: 'Roles' })).toHaveAttribute('aria-current', 'page');
    await user.click(within(navigation).getByRole('link', { name: 'Users' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsers'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Users' })).toBeInTheDocument();
  });

  it('W24.3, Q-SEC-5, D3: the matrix is a table with area rows and kind columns; only existing permissions',
    async () => {
      await renderRole(HOUSEHOLD_ROLE_ID);
      const table = screen.getByRole('table', { name: 'Permissions' });
      expect(within(table).getAllByRole('columnheader').map((head) => head.textContent.trim()))
        .toEqual(['Area', 'Read', 'Book', 'Reverse', 'Write', 'Manage']);
      expect(within(table).getAllByRole('rowheader').map((head) => head.textContent.trim())).toEqual(['Stock', 'Shopping',
        'Stocktaking', 'Recipes', 'Meal plan', 'Master data', 'Keys', 'Journal', 'Settings', 'Users & roles']);
      expect(within(table).getAllByRole('checkbox')).toHaveLength(17);
      expect(within(table).getByRole('checkbox', { name: 'View stock' })).toBeChecked();
      expect(within(table).getByRole('checkbox', { name: 'Edit keys' })).toBeChecked();
      expect(within(table).getByRole('checkbox', { name: 'Manage users' })).not.toBeChecked();
      // keys can only be written (D3): the read cell says that no such permission exists
      const keys = within(rowOf('Keys')).getAllByRole('cell');
      expect(keys[0]?.textContent).toContain('Does not exist');
      expect(within(keys[3] as HTMLElement).getByRole('checkbox')).toBeInTheDocument();
    });

  it('W24.3: changing a shipped role (Household) sends name and permissions with the version', async () => {
    const { server, user, router, state } = await renderRole(HOUSEHOLD_ROLE_ID);
    expect(screen.getByText(/Shipped role: it can be renamed and changed, but not deleted/)).toBeInTheDocument();
    expect(screen.getByText(/Users with this role: 2/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).toBeNull();
    await user.click(screen.getByRole('checkbox', { name: 'Edit shopping lists' }));
    await user.click(screen.getByRole('checkbox', { name: 'Edit keys' }));
    await user.clear(screen.getByLabelText('Name'));
    await user.type(screen.getByLabelText('Name'), 'Family');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsersRoles'));
    expect(await lastBody(server, 'PATCH', `/api/v1/roles/${HOUSEHOLD_ROLE_ID}`)).toEqual({ name: 'Family',
      permissions: ['STOCK_READ', 'STOCK_BOOK', 'SHOPPING_WRITE'], version: 0 });
    expect(state.roles[1]?.name).toBe('Family');
  });

  it('M1-W0 (4) W24.3, W00.7: a link clicked while the role is saved wins over the way back to the list', async () => {
    const { server, user, router, state } = await renderRole(HOUSEHOLD_ROLE_ID);
    let answer: (response: Response) => void = () => undefined;
    server.on('PATCH', `/api/v1/roles/${HOUSEHOLD_ROLE_ID}`, () => new Promise<Response>((resolve) => {
      answer = resolve;
    }));
    await user.click(screen.getByRole('checkbox', { name: 'Edit keys' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', `/api/v1/roles/${HOUSEHOLD_ROLE_ID}`)).toHaveLength(1));
    await user.click(screen.getByRole('link', { name: 'Start' }));
    answer(jsonResponse({ ...state.roles[1], version: 1 }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('home'));
    await settle();
    expect(router.currentRoute.value.name).toBe('home');
  });

  it('Q-SEC-6, D22 c: the administrator role is shown read-only, not hidden', async () => {
    const { server } = await renderRole(ADMIN_ROLE_ID);
    expect(screen.getByText('The administrator role always has every permission and cannot be changed.'))
      .toBeInTheDocument();
    const boxes = within(screen.getByRole('table', { name: 'Permissions' })).getAllByRole('checkbox');
    expect(boxes.every((box) => (box as HTMLInputElement).checked && (box as HTMLInputElement).disabled)).toBe(true);
    expect(screen.getByLabelText('Name')).toHaveAttribute('readonly');
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Delete' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Back to the roles' })).toBeInTheDocument();
    expect(server.requestsTo('PATCH', `/api/v1/roles/${ADMIN_ROLE_ID}`)).toHaveLength(0);
  });

  it('W24.3: a new role; a taken name (NAME_NOT_UNIQUE) stands at the name, the input is kept', async () => {
    const { server, user, router } = await renderRole('new');
    expect(screen.getByRole('heading', { level: 1, name: 'New role' })).toBeInTheDocument();
    await user.type(screen.getByLabelText('Name'), 'guests');
    await user.click(screen.getByRole('checkbox', { name: 'View recipes' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/This name is already used/)).toBeInTheDocument();
    expect(screen.getByLabelText('Name')).toHaveAttribute('aria-invalid', 'true'); // at the field the page knows
    expect(screen.getByLabelText('Name')).toHaveAccessibleDescription(/This name is already used/);
    await user.clear(screen.getByLabelText('Name'));
    await user.type(screen.getByLabelText('Name'), 'Cooks');
    await user.click(screen.getByRole('checkbox', { name: 'View meal plan' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsersRoles'));
    expect(await lastBody(server, 'POST', '/api/v1/roles'))
      .toEqual({ name: 'Cooks', permissions: ['RECIPE_READ', 'MEALPLAN_READ'] });
    expect(await screen.findByRole('link', { name: 'Cooks' })).toBeInTheDocument();
  });

  it('W24.3: a role still assigned is not deleted (the reason is shown); an unused one is', async () => {
    const { user, state } = await renderRoles();
    await screen.findByRole('link', { name: 'Guests' });
    Object.assign(state.roles[2] ?? {}, { userCount: 1 });
    await user.click(within(rowOf('Guests')).getByRole('button', { name: 'Actions for Guests' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('The role is still assigned to users (1).')).toBeInTheDocument();

    Object.assign(state.roles[2] ?? {}, { userCount: 0 });
    await user.click(within(rowOf('Guests')).getByRole('button', { name: 'Actions for Guests' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Delete' })).getByText('Delete'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'Guests' })).toBeNull());
  });

  it('W24.3: an own role is deleted from its page, which then leads back to the list', async () => {
    const { user, router } = await renderRole(3);
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsersRoles'));
  });

  it('W24.3: the matrix is used by keyboard: Tab reaches the check boxes, Space ticks them', async () => {
    const { user } = await renderRole(3);
    screen.getByLabelText('Name').focus();
    await user.tab();
    expect(screen.getByRole('checkbox', { name: 'View stock' })).toHaveFocus();
    await user.tab();
    expect(screen.getByRole('checkbox', { name: 'Book stock' })).toHaveFocus();
    await user.keyboard(' ');
    expect(screen.getByRole('checkbox', { name: 'Book stock' })).toBeChecked();
  });
});
