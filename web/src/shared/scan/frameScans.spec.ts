import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { bookingDone } from '@/shared/booking';
import { confirm } from '@/shared/composables/confirmation';
import { textKey } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { reversalOf } from '@/test/booking/bookingServer';
import { findProduct, openedDialog, renderBooking, renderStockForBooking } from '@/test/booking/bookingPages';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { problemResponse, testUser } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { renderLabels, renderPrint } from '@/test/labels/labelPages';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import type { User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { installUsersServer } from '@/test/usersServer';

const keys = simulateKeys();
const MILK = '4001234567893';
/** With the clock of `keys`, so that a person can press something afterwards. */
async function scan(user: User, code: string): Promise<void> {
  keys.likeScanner();
  await user.keyboard(`${code}{Enter}`);
}
const LOGIN = '/api/v1/auth/login';

const area = () => document.querySelector<HTMLElement>('.notice-area') as HTMLElement;
const NOT_USED = 'The scanned code was not used: nothing is scanned here at the moment.';
/** Said in the notice area, which lies beside every dialog, politely and once. */
async function saidOnce(text: string): Promise<HTMLElement> {
  await onPage(() => within(area()).queryByText(text));
  await settle();
  const said = within(area()).getByText(text);
  expect(said.closest('[role="status"]')).not.toBeNull();
  expect(said.closest('[inert]')).toBeNull();
  return said;
}
const focus = (element: HTMLElement): void => {
  element.focus();
  expect(element).toHaveFocus();
};

const PASSWORD = 'Correct1Horse';
/** Nowhere in the document, attributes and live regions included, nor in a field; only that something was not used is said. */
async function expectSecret(): Promise<void> {
  await saidOnce(NOT_USED);
  expect(document.documentElement.outerHTML).not.toContain(PASSWORD);
  expect([...document.querySelectorAll('input')].map(({ value }) => value)).not.toContain(PASSWORD);
}

async function stockWithUndo() {
  const app = await renderStockForBooking();
  bookingDone('consumption', { transactionId: 501 });
  const undo = await onPage(() => screen.queryByRole('button', { name: 'Undo' }));
  return { ...app, undo };
}

/** Asks whether to empty the print list; `answer` is what came of it. */
async function askAbove() {
  const answer = vi.fn();
  void confirm({ title: textKey('web.labels.clear.title'), message: textKey('web.labels.clear.message'), args: [{ number: 1 }],
    confirm: textKey('web.labels.clear.confirm'), cancel: textKey('web.labels.clear.keep') }).then(answer);
  const question = await onPage(() => screen.queryByRole('alertdialog'));
  await pageBecomes(() => expect(question).toContainElement(document.activeElement as HTMLElement));
  await settle();
  return { answer, question, buttons: within(question).getAllByRole('button') };
}

describe('a scan that no place takes (W04.4, Q-UX-1)', () => {
  it('W04.4, W00.8: on a page without a place it does not press "Undo", and says once per scan that it was not used', async () => {
    const { user, server, undo } = await stockWithUndo();
    focus(undo);
    await scan(user, MILK);
    await saidOnce(NOT_USED);
    const before = await saidOnce(NOT_USED);
    await scan(user, MILK);
    expect(await saidOnce(NOT_USED)).not.toBe(before); // drawn anew, so that it is read out again
    expect(document.body).not.toHaveTextContent(MILK); // Q-SEC-9: it may have been a password
    expect(undo).toHaveFocus();
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
  });

  it('W04.4, W00.8: a code with a space as its second character does not press "Undo" either', async () => {
    const { user, server, undo } = await stockWithUndo();
    focus(undo);
    await scan(user, 'A 1234567');
    await saidOnce(NOT_USED);
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
  });

  it('W04.4, Q-UX-1: the next scan does not take the focus from the button of the message', async () => {
    const { user } = await stockWithUndo();
    await scan(user, MILK);
    const close = within((await saidOnce(NOT_USED)).closest('[role="status"]') as HTMLElement).getByRole('button');
    focus(close);
    await scan(user, '40012345');
    await saidOnce(NOT_USED);
    expect(close).toHaveFocus();
  });

  it('W00.8, Q-UX-1: of a person who has typed two keys at once only the first Enter on "Undo" is lost', async () => {
    const { user, server, undo } = await stockWithUndo();
    focus(undo);
    keys.likeScanner();
    await user.keyboard('or');
    keys.goOnLikePerson();
    await user.keyboard('{Enter}');
    await settle();
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
    await user.keyboard('{Enter}');
    await pageBecomes(() => expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1));
  });

  it('W00.8, Q-UX-5: Enter pressed by a person on "Undo" still undoes', async () => {
    const { user, server, undo } = await stockWithUndo();
    focus(undo);
    keys.likePerson();
    await user.keyboard('{Enter}');
    await pageBecomes(() => expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1));
  });

  it.each(['cancel', 'confirm'])('W04.4, W00.7: a question above a page that takes scans stays unanswered, with the focus on "%s"', async (which) => {
    const { user, server } = await renderPrint();
    const { answer, question, buttons } = await askAbove();
    focus(buttons.at(which === 'confirm' ? -1 : -2) as HTMLElement);
    await scan(user, MILK);
    await saidOnce(NOT_USED);
    expect(answer).not.toHaveBeenCalled();
    expect(question).toBeInTheDocument();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
    keys.likePerson();
    await user.keyboard('{Enter}');
    await pageBecomes(() => expect(answer.mock.calls).toEqual([[which === 'confirm']]));
  });

  it('W04.4, W00.7, W00.8: nor does it press "Undo" or answer a question above a booking dialog', async () => {
    const { user, server, undo } = await stockWithUndo();
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    await openedDialog('Consume');
    const { answer, buttons } = await askAbove();
    focus(undo);
    await scan(user, MILK);
    await saidOnce(NOT_USED);
    focus(buttons.at(-1) as HTMLElement);
    await scan(user, '40012345');
    await saidOnce(NOT_USED);
    expect(answer).not.toHaveBeenCalled();
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
  });

  it('W04.4, W00.2: a link of the navigation is not followed by a scan, but by a person', async () => {
    const { user, router } = await stockWithUndo();
    const link = within(screen.getByRole('navigation', { name: 'Navigation' })).getByRole('link', { name: 'Start' });
    focus(link);
    await scan(user, 'ABC 12345');
    await saidOnce(NOT_USED);
    expect(router.currentRoute.value.path).toBe('/stock');
    keys.likePerson();
    await user.keyboard('{Enter}');
    await routeIs(router, (route) => expect(route.path).toBe('/'));
  });

  it('W04.4, W27.1: a scan that the question covers midway is not used, and presses nothing', async () => {
    const { user, server } = await renderPrint();
    const button = screen.getByRole('button', { name: /^User menu/ });
    focus(button);
    keys.likeScanner();
    await user.keyboard(MILK.slice(0, 7));
    const { answer } = await askAbove();
    button.closest('[inert]')?.removeAttribute('inert');
    focus(button); // the rest arrives where the scan began
    await user.keyboard(`${MILK.slice(7)}{Enter}`);
    await saidOnce(NOT_USED);
    expect(answer).not.toHaveBeenCalled();
    expect(screen.queryByRole('menu')).toBeNull();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
  });

  it('W03, FM-QR-2: a search field keeps the scan: it finds the barcode of a product', async () => {
    const { user } = await stockWithUndo();
    const field = screen.getAllByRole('searchbox')[0] as HTMLElement;
    focus(field);
    await scan(user, MILK);
    await settle();
    expect(field).toHaveValue(MILK);
    expect(within(area()).queryByText(NOT_USED)).toBeNull();
  });
});

describe('scans on the page of the sign-in (W01, W04.4)', () => {
  async function openLogin() {
    const app = await renderApp('/login');
    app.server.on('POST', LOGIN, () => problemResponse(401, 'INVALID_CREDENTIALS', 'The user name or the password is wrong.'));
    return { ...app, user: userEvent.setup({ delay: null }) };
  }

  it.each<[string, () => HTMLElement]>([
    ['the button', () => screen.getByRole('button', { name: 'Sign in' })],
    ['the user name', () => screen.getByLabelText('User name')],
  ])('W04.4: a scan with the focus on %s sends nothing, leaves the field as it was and is said, in the language of the page', async (_place, target) => {
    const { user, server } = await openLogin();
    keys.likePerson();
    await user.type(screen.getByLabelText('User name'), 'alex');
    focus(target());
    await scan(user, MILK);
    await saidOnce(NOT_USED);
    expect(server.requestsTo('POST', LOGIN)).toHaveLength(0);
    expect(screen.getByLabelText('User name')).toHaveValue('alex');
    await switchLanguage(server, user, 'Deutsch');
    await saidOnce('Der gescannte Code wurde nicht verwendet: Hier wird im Moment nichts gescannt.');
  });

  it('W01.1, Q-SEC-9: a password typed by a program as fast as a scanner signs in and is never shown', async () => {
    const { user, server } = await openLogin();
    keys.likePerson();
    await user.type(screen.getByLabelText('User name'), 'alex');
    focus(screen.getByLabelText('Password'));
    await scan(user, 'Correct1Horse');
    await pageBecomes(() => expect(server.requestsTo('POST', LOGIN)).toHaveLength(1));
    await settle();
    expect(document.body).not.toHaveTextContent(PASSWORD);
  });

  it('W01.1, W04.4: an event without a key, as browsers send it when they fill in a field, disturbs nothing', async () => {
    const { user } = await openLogin();
    const failed = vi.fn((event: Event) => event.preventDefault());
    window.addEventListener('error', failed);
    const field = screen.getByLabelText('User name');
    focus(field);
    field.dispatchEvent(new Event('keydown', { bubbles: true }));
    keys.likeScanner();
    await user.keyboard(MILK.slice(0, 6));
    field.dispatchEvent(new Event('keydown', { bubbles: true }));
    await user.keyboard(`${MILK.slice(6)}{Enter}`);
    await saidOnce(NOT_USED);
    window.removeEventListener('error', failed);
    expect(failed).not.toHaveBeenCalled();
  });

  it('W01.1, Q-SEC-9: a password that a program types beside its field is neither shown nor read out, and sends nothing', async () => {
    const { user, server } = await openLogin();
    focus(screen.getByLabelText('Password'));
    keys.likeScanner();
    await user.keyboard('alex{Tab}');
    expect(document.activeElement).toHaveAttribute('type', 'checkbox');
    await scan(user, PASSWORD);
    await expectSecret();
    focus(screen.getByLabelText('User name'));
    await scan(user, PASSWORD);
    await expectSecret();
    expect(server.requestsTo('POST', LOGIN)).toHaveLength(0);
  });
});

describe('a password typed as fast as a scan, beside its field (Q-SEC-9, W04.4)', () => {
  it.each([
    ['takes scans', async () => renderPrint()],
    ['says itself what it does not use', async () => renderLabels('/labels/formats')],
  ])('Q-SEC-9, W04.4: a page that %s gets and names none while it asks for a password', async (_what, render) => {
    const { user, server } = await render();
    const field = Object.assign(document.createElement('input'), { type: 'password' }); // no page with a place has one yet
    screen.getByRole('main').append(field);
    await scan(user, PASSWORD);
    await expectSecret();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
    focus(field);
    await scan(user, 'Other2Horses'); // into its field: a password like any other
    await settle();
    expect(field).toHaveValue('Other2Horses');
    expect(document.documentElement.outerHTML).not.toContain('Other2Horses');
    field.remove();
    await scan(user, MILK);
    await pageBecomes(() => expect(screen.getByRole('main')).toHaveTextContent(/Added: Milk|“4001234567893” was not used/));
  });

  it('W01.3, Q-SEC-9: on the page of the forced password change it appears nowhere, and nothing is sent', async () => {
    const { server } = await renderApp('/', { user: testUser({ mustChangePassword: true }) });
    const user = userEvent.setup({ delay: null });
    focus(screen.getByRole('button', { name: 'Change password' }));
    await scan(user, PASSWORD);
    await expectSecret();
    expect(server.requests.filter(({ method }) => method !== 'GET')).toHaveLength(0);
  });

  it('W24.1, Q-SEC-9: in the dialog that sets the password of a user it appears nowhere, and the dialog stays', async () => {
    const { server } = await renderApp('/settings/users/2', { user: testUser({ id: 90, username: 'operator', permissions: ['USER_ADMIN'] }),
      before: installUsersServer });
    const user = userEvent.setup({ delay: null });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Set password' })));
    const dialog = await onPage(() => screen.queryByRole('dialog'));
    focus(within(dialog).getByRole('button', { name: 'Cancel' }));
    await scan(user, PASSWORD);
    await expectSecret();
    expect(dialog).toBeInTheDocument();
    expect(server.requests.filter(({ method }) => method !== 'GET')).toHaveLength(0);
  });
});

describe('what a page says of a scan while the drawer of the navigation lies above it (W27.1, W04.4, Q-UX-1)', () => {
  const page = () => within(screen.getByRole('main', { hidden: true }));
  async function openDrawer(user: User): Promise<void> {
    await user.click(screen.getByRole('button', { name: 'Open navigation' }));
    await onPage(() => screen.queryByRole('dialog', { name: 'Navigation' }));
    await pageBecomes(() => expect(screen.getByRole('main', { hidden: true }).closest('[inert]')).not.toBeNull());
  }

  it('W27.1: the page of the labels says what was added, and what was not, in the notice area, too', async () => {
    const { user } = await renderPrint();
    await scan(user, MILK);
    await onPage(() => page().queryByText('Added: Milk. Labels: 1.'));
    expect(within(area()).queryByText(/^Added/)).toBeNull(); // without the drawer the page is enough
    await openDrawer(user);
    await scan(user, MILK);
    await saidOnce('Added: Milk. Labels: 2.');
    await scan(user, '40012345');
    await onPage(() => within(area()).queryByText(/40012345/));
  });

  it('W19, W04.4: so does the page of a booking of an unknown barcode', async () => {
    const { user } = await renderBooking('/bookings/purchase');
    await onPage(() => screen.queryByRole('searchbox'));
    await openDrawer(user);
    await scan(user, '40012345');
    await onPage(() => within(area()).queryByText(/40012345/));
  });

  it('W19, W04.4: so does the form of a booking that has input, of a scan it does not use', async () => {
    const { user, server } = await renderBooking('/bookings/consumption');
    await findProduct(user, 'Milk');
    await user.type(await onPage(() => screen.queryByRole('textbox', { name: 'Amount' })), '2');
    const lookedUp = server.requestsTo('GET', SCAN_PATH).length;
    await openDrawer(user);
    await scan(user, MILK);
    await saidOnce(`The scanned code ${MILK} was not used because this booking has already been filled in. Book or cancel it first.`);
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(lookedUp);
  });

  it('W27.5: so does a page that takes no scan, of every scan, also of the same code again', async () => {
    const { user } = await renderLabels('/labels/formats');
    const said = `The scanned code “${MILK}” was not used. Scanning works on the page “Print QR labels”.`;
    await scan(user, MILK);
    const onThePage = await onPage(() => page().queryByText(said));
    await scan(user, MILK);
    expect(await onPage(() => page().queryByText(said))).not.toBe(onThePage); // drawn anew, so that it is read out again
    await openDrawer(user);
    await scan(user, MILK);
    const before = await saidOnce(said);
    await scan(user, MILK);
    const again = await saidOnce(said);
    expect(again).not.toBe(before);
    await user.click(within(again.closest('[role="status"]') as HTMLElement).getByRole('button'));
    expect(within(area()).queryByText(said)).toBeNull();
    await scan(user, MILK);
    await saidOnce(said);
  });
});
