import { screen, within } from '@testing-library/vue';
import type userEvent from '@testing-library/user-event';
import { expect } from 'vitest';
import { attributeSet, onPage, removed } from './events';
import type { FakeServer } from './fakeServer';

/** Test support only: what the tests of list pages do and read again and again. */

export type User = ReturnType<typeof userEvent.setup>;

/** Text as read: a value and its unit are joined by a no-break space. */
export function plain(text: string | null | undefined): string {
  return (text ?? '').replaceAll('\u00a0', ' ').trim();
}

/** The rows of a table, each as the texts of its cells (without the action menu). */
export function rowsOf(table: HTMLElement): string[][] {
  return within(table).getAllByRole('row').slice(1).map((row) => [...row.querySelectorAll('th, td')]
    .filter((cell) => !cell.classList.contains('data-table__actions')).map((cell) => plain(cell.textContent)));
}

export function sent(request: Request | undefined): Promise<unknown> {
  return request === undefined ? Promise.resolve(undefined) : request.clone().json();
}

/** The query of the last `GET` of a path. */
export function lastQuery(server: FakeServer, path: string): Record<string, string> {
  return Object.fromEntries(new URL(server.requestsTo('GET', path).at(-1)?.url ?? '').searchParams);
}

/**
 * Opens the menu of a button and returns it, found through the button: a menu closed just before stays on the page
 * until its closing transition has ended, and its entries can have the same names.
 */
export async function openMenu(user: User, button: HTMLElement): Promise<HTMLElement> {
  await user.click(button);
  await attributeSet(button, 'aria-expanded', 'true');
  const menu = document.getElementById(button.getAttribute('aria-controls') ?? '');
  if (menu === null) {
    throw new Error(`no menu of the button "${plain(button.getAttribute('aria-label') ?? button.textContent)}"`);
  }
  return menu;
}

/** Closes an open menu and waits until it has left the page. */
export async function closeMenu(user: User, menu: HTMLElement): Promise<void> {
  await user.keyboard('{Escape}');
  await removed(menu);
}

/** Chooses an entry of a button's menu and waits until the menu has left the page. */
export async function chooseFrom(user: User, button: HTMLElement, entry: string): Promise<void> {
  const menu = await openMenu(user, button);
  await user.click(within(within(menu).getByRole('menuitem', { name: entry })).getByText(entry));
  await removed(menu);
}

/** A row's action, chosen from its menu; `name` is what the menu says it is for. */
export async function chooseAction(user: User, within_: HTMLElement, name: string, action: string): Promise<void> {
  await chooseFrom(user, within(within_).getByRole('button', {
    name: (accessibleName) => plain(accessibleName) === `Actions for ${name}` }), action);
}

/** A button that can be pressed: neither disabled nor busy with its action (`aria-disabled`, it keeps the focus). */
export function expectReady(button: HTMLElement): void {
  expect(button).toBeEnabled();
  expect(button).not.toHaveAttribute('aria-disabled');
}

/** A button whose own action runs: it says so, takes no press and keeps the focus (Q-UX-1). */
export function expectBusyWithFocus(button: HTMLElement): void {
  expect(button).toHaveAttribute('aria-busy', 'true');
  expect(button).toHaveAttribute('aria-disabled', 'true');
  expect(button).toHaveFocus();
}

export async function answerDeletion(user: User, name: string): Promise<void> {
  const question = await onPage(() => screen.queryByRole('alertdialog', { name: (title) => plain(title) === `Delete “${name}”?` }));
  await user.click(within(question).getByRole('button', { name: 'Delete' }));
}

/** Holds the answers of `GET`/`POST … path` until `open()`; `only` picks the requests held. */
export function holdAnswers(method: string, path: string, only: (request: Request) => boolean = () => true) {
  let open: () => void = () => undefined;
  const gate = new Promise<void>((resolve) => {
    open = resolve;
  });
  return {
    open: () => open(),
    before: (server: FakeServer) => {
      const answer = server.handlerFor(method, path);
      server.on(method, path, async (request) => {
        if (only(request)) {
          await gate;
        }
        return answer(request);
      });
    },
  };
}

export async function replace(user: User, field: HTMLElement, text: string): Promise<void> {
  await user.clear(field);
  await user.type(field, text);
}
