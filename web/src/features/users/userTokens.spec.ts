import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { onPage } from '@/test/events';
import { withPermissions } from '@/test/fakeServer';
import { defaultState, installUsersServer, ISSUED_TOKEN, type UsersState } from '@/test/usersServer';

const TOKENS_PATH = '/api/v1/users/3/tokens';

async function renderTokens() {
  let state: UsersState = defaultState();
  const app = await renderApp('/settings/users/3', {
    user: withPermissions('USER_ADMIN'),
    before: (server) => {
      state = installUsersServer(server);
    },
  });
  await onPage(() => screen.queryByRole('rowheader', { name: 'Script PC' }));
  return { ...app, state, user: userEvent.setup() };
}

function tokenTable(): HTMLElement {
  return screen.getByRole('table', { name: 'Access tokens' });
}

function rowOf(name: string): HTMLElement {
  return within(tokenTable()).getByRole('rowheader', { name }).closest('tr') as HTMLElement;
}

afterEach(() => {
  vi.useRealTimers();
});

describe('access tokens of a user (W24.2, Q-SEC-3)', () => {
  it('W24.2: lists label, created, last use and the last valid day; never used, never expiring and expired are said',
    async () => {
    const { server } = await renderTokens();
    expect(new URL(server.requestsTo('GET', TOKENS_PATH)[0]?.url ?? '').searchParams.get('sort'))
      .toBe('createdAt,desc');
    expect(within(rowOf('Script PC')).getAllByRole('cell').map((cell) => cell.textContent.trim()).slice(0, 3))
      .toEqual(['12/01/2026, 10:00 AM', '12/14/2026, 05:30 PM', 'Never']);
    // expires 2026-01-01T00:00Z = 01:00 in Berlin: it worked until then, on 1 January
    expect(within(rowOf('Old phone')).getAllByRole('cell').map((cell) => cell.textContent.trim()).slice(1, 3))
      .toEqual(['Not used yet', '01/01/2026 (expired)']);
    expect(within(tokenTable()).getByRole('columnheader', { name: /^Valid until/ })).toBeInTheDocument();
  });

  it('Q-SEC-3, W24.2: a new token is shown once – copy, warning – and is gone for good when the dialog closes',
    async () => {
      const { server, user, pinia, router, state } = await renderTokens();
      await user.click(screen.getByRole('button', { name: 'Create token' }));
      const dialog = await screen.findByRole('dialog', { name: 'New access token' });
      await user.type(within(dialog).getByLabelText('Label'), '  Backup script ');
      await user.type(within(dialog).getByLabelText(/^Expires/), '2099-06-30');
      await user.click(within(dialog).getByRole('button', { name: 'Create token' }));

      const issued = await screen.findByRole('dialog', { name: 'Access token created' });
      expect(await server.requestsTo('POST', TOKENS_PATH)[0]?.json())
        .toEqual({ name: 'Backup script', expiresAt: '2099-06-30T22:00:00.000Z' }); // end of the day in Berlin
      expect(within(issued).getByText(/it is shown only this once/)).toBeInTheDocument();
      const field = within(issued).getByLabelText('Access token “Backup script”');
      expect(field).toHaveValue(ISSUED_TOKEN);
      await vi.waitFor(() => expect(field).toHaveFocus()); // the focus stays in the dialog (Escape keeps working)
      expect(field).toHaveAttribute('readonly');
      await user.click(within(issued).getByRole('button', { name: 'Copy token' }));
      expect(await within(issued).findByText('The token was copied to the clipboard.')).toBeInTheDocument();
      expect(await navigator.clipboard.readText()).toBe(ISSUED_TOKEN);
      // the list shows the new token, but never its value
      await within(tokenTable()).findByRole('rowheader', { name: 'Backup script' });
      expect(tokenTable().textContent).not.toContain(ISSUED_TOKEN);
      // valid until the end of the day chosen: the list shows that day, not the instant after it
      expect(within(rowOf('Backup script')).getAllByRole('cell')[2]).toHaveTextContent('06/30/2099');

      await user.keyboard('{Escape}'); // copied: closes without a question
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(screen.queryByRole('alertdialog')).toBeNull();
      expect(document.body.textContent).not.toContain(ISSUED_TOKEN);
      expect(JSON.stringify(pinia.state.value)).not.toContain(ISSUED_TOKEN);
      expect(router.currentRoute.value.fullPath).not.toContain(ISSUED_TOKEN);
      expect(JSON.stringify({ ...window.localStorage })).not.toContain(ISSUED_TOKEN);
      // opened again, the dialog asks for a new token: the old one cannot be shown any more
      await user.click(screen.getByRole('button', { name: 'Create token' }));
      const again = await screen.findByRole('dialog', { name: 'New access token' });
      expect(within(again).getByLabelText('Label')).toHaveValue('');
      expect(state.tokens.get(3)).toHaveLength(3);
    });

  it('Q-SEC-3: where the browser cannot copy, the token is selected by hand; Escape before copying asks first',
    async () => {
      const { user } = await renderTokens();
      await user.click(screen.getByRole('button', { name: 'Create token' }));
      const dialog = await screen.findByRole('dialog', { name: 'New access token' });
      await user.type(within(dialog).getByLabelText('Label'), 'Phone');
      await user.click(within(dialog).getByRole('button', { name: 'Create token' }));
      const issued = await screen.findByRole('dialog', { name: 'Access token created' });
      vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('not allowed'));
      await user.click(within(issued).getByRole('button', { name: 'Copy token' }));
      expect(await within(issued).findByText(/could not be copied/)).toBeInTheDocument();
      expect(within(issued).getByLabelText('Access token “Phone”')).toHaveFocus();
      await user.keyboard('{Escape}');
      const question = await screen.findByRole('alertdialog', { name: 'Close without copying?' });
      expect(question).toHaveTextContent('it cannot be shown again');
      await user.click(within(question).getByRole('button', { name: 'Back to the token' }));
      expect(within(screen.getByRole('dialog', { name: 'Access token created' })).getByLabelText('Access token “Phone”'))
        .toHaveValue(ISSUED_TOKEN);

      await user.click(within(screen.getByRole('dialog', { name: 'Access token created' }))
        .getByRole('button', { name: 'Close dialog' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Close' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(document.body.textContent).not.toContain(ISSUED_TOKEN);
    });

  it('Q-SEC-3: "done" closes the token display without a question', async () => {
    const { user } = await renderTokens();
    await user.click(screen.getByRole('button', { name: 'Create token' }));
    const dialog = await screen.findByRole('dialog', { name: 'New access token' });
    await user.type(within(dialog).getByLabelText('Label'), 'Phone');
    await user.click(within(dialog).getByRole('button', { name: 'Create token' }));
    const issued = await screen.findByRole('dialog', { name: 'Access token created' });
    await user.click(within(issued).getByRole('button', { name: 'Done' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W24.2: an expiry in the past is refused at the field; the server\'s NOT_IN_FUTURE too', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-20T12:00:00Z') });
    const { server, user } = await renderTokens();
    await user.click(screen.getByRole('button', { name: 'Create token' }));
    const dialog = await screen.findByRole('dialog', { name: 'New access token' });
    await user.type(within(dialog).getByLabelText('Label'), 'Late');
    await user.type(within(dialog).getByLabelText(/^Expires/), '2026-12-19');
    await user.click(within(dialog).getByRole('button', { name: 'Create token' }));
    expect(await within(dialog).findByText('The expiry date must not lie in the past.')).toBeInTheDocument();
    expect(server.requestsTo('POST', TOKENS_PATH)).toHaveLength(0);

    // today is allowed in the browser (valid until the day ends); the server is the judge
    await user.clear(within(dialog).getByLabelText(/^Expires/));
    await user.type(within(dialog).getByLabelText(/^Expires/), '2026-12-20');
    server.on('POST', TOKENS_PATH, () => new Response(JSON.stringify({ type: 'about:blank', status: 400,
      code: 'VALIDATION_FAILED', detail: 'Invalid input.',
      errors: [{ field: 'expiresAt', code: 'NOT_IN_FUTURE', message: 'The point in time must lie in the future.' }] }),
    { status: 400, headers: { 'Content-Type': 'application/problem+json' } }));
    await user.click(within(dialog).getByRole('button', { name: 'Create token' }));
    expect(await within(dialog).findByText('The point in time must lie in the future.')).toBeInTheDocument();
  });

  it('W24.2, D14: revoking asks first and sends no version; "cancel" keeps the token', async () => {
    const { server, user, state } = await renderTokens();
    await user.click(within(rowOf('Script PC')).getByRole('button', { name: 'Actions for Script PC' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Revoke' })).getByText('Revoke'));
    const question = await screen.findByRole('alertdialog', { name: 'Revoke “Script PC”?' });
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    expect(server.requestsTo('DELETE', `${TOKENS_PATH}/11`)).toHaveLength(0);

    await user.click(within(rowOf('Script PC')).getByRole('button', { name: 'Actions for Script PC' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Revoke' })).getByText('Revoke'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Revoke token' }));
    await vi.waitFor(() => expect(within(tokenTable()).queryByRole('rowheader', { name: 'Script PC' })).toBeNull());
    expect(server.requestsTo('DELETE', `${TOKENS_PATH}/11`)[0]?.headers.get('If-Match')).toBeNull();
    expect(state.tokens.get(3)?.map((entry) => entry.name)).toEqual(['Old phone']);
  });

  it('W24.2, Q-UX-1: a token revoked elsewhere meanwhile (404) simply disappears; the focus goes to the list', async () => {
    const { user, state } = await renderTokens();
    state.tokens.set(3, (state.tokens.get(3) ?? []).filter((entry) => entry.id !== 12));
    await user.click(within(rowOf('Old phone')).getByRole('button', { name: 'Actions for Old phone' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Revoke' })).getByText('Revoke'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Revoke token' }));
    await vi.waitFor(() => expect(within(tokenTable()).queryByRole('rowheader', { name: 'Old phone' })).toBeNull());
    expect(screen.queryByRole('alert')).toBeNull();
    // M1-W0b (C2) Q-UX-1: the row is gone, the list has the focus
    await vi.waitFor(() => expect(document.activeElement).toHaveAttribute('data-focus-home'));
  });
});
