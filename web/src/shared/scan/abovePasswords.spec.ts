import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { settle } from '@/test/app';
import { chooseAnother, openedDialog, said } from '@/test/booking/bookingPages';
import { bookingsTo, CONSUMPTIONS } from '@/test/booking/bookingServer';
import { onPage, pageBecomes } from '@/test/events';
import { bell, HOLDER, itemOf, panel, renderNotified } from '@/test/notifications/notificationPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { simulateKeys } from '@/test/products/scannerKeys';
import { installNotificationSettings } from '@/test/settings/notificationSettings';

/**
 * Q-SEC-9, W04.4: a page with a password field below a dialog takes nothing from the dialog, neither its scans nor the rules of its keys.
 */
const keys = simulateKeys();
const MILK = '4001234567893';
const passwordFields = () => document.querySelectorAll('input[type="password"]').length;
const area = () => document.querySelector<HTMLElement>('.notice-area') as HTMLElement;

async function openProfile() {
  const app = await renderNotified({ path: '/profile', permissions: [...HOLDER, 'MASTERDATA_WRITE'] });
  await pageBecomes(() => expect(passwordFields()).toBeGreaterThan(0));
  return app;
}
async function openSettings() {
  const app = await renderNotified({ path: '/settings/notifications', permissions: [...HOLDER, 'MASTERDATA_WRITE', 'SETTINGS_ADMIN'],
    arrange: (_state, server) => installNotificationSettings(server) });
  const secret = await onPage(() => screen.queryByRole('group', { name: 'Password' }));
  await app.user.click(within(secret).getByRole('button'));
  await pageBecomes(() => expect(passwordFields()).toBe(1));
  return app;
}

describe.each([['the profile', openProfile], ['settings with an open secret', openSettings]])('a booking opened from the bell above %s', (_page, openPage) => {
  async function openDialog() {
    const app = await openPage();
    await app.user.click(await bell());
    const list = await panel();
    await onPage(() => within(list).queryAllByRole('listitem')[0] ?? null);
    await app.user.click(within(itemOf(list, 'Expiring soon')).getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await openedDialog('Consume');
    await settle();
    expect(passwordFields()).toBeGreaterThan(0);
    return { ...app, dialog };
  }
  const amountIn = (dialog: HTMLElement) => within(dialog).getByRole('textbox', { name: 'Amount' });

  it('W19, W04.4, FM-BK-6: Enter of a person in the amount books nothing', async () => {
    const { user, server, dialog } = await openDialog();
    keys.likePerson();
    await user.clear(amountIn(dialog));
    await user.type(amountIn(dialog), '100');
    await settle();
    await user.keyboard('{Enter}');
    await settle();
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
    expect(dialog).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Consume' })); // the button does
    await pageBecomes(() => expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(1));
  });

  it('W19, W04.4: a scan into the amount gets the message of the dialog, and the field what it had', async () => {
    const { user, server, dialog } = await openDialog();
    amountIn(dialog).focus();
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(dialog).toContainElement(await said(`The scanned code ${MILK} was not used because this booking was opened for one product.`));
    expect(amountIn(dialog)).toHaveValue('');
    expect(area()).not.toHaveTextContent('scanned');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('W19, W04.4: after "Choose another product" a scan chooses the product', async () => {
    const { user, dialog } = await openDialog();
    await chooseAnother(user);
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(dialog).toContainElement(await onPage(() => screen.queryByText('Milk', { selector: 'strong' })));
    expect(area()).not.toHaveTextContent('scanned');
  });

  it('W05.5, W04.4: in a creation opened from the dialog Enter saves nothing, Ctrl+Enter does, and a scan is its own', async () => {
    const { user, server } = await openDialog();
    const search = await chooseAnother(user);
    keys.likePerson();
    await user.type(search, 'Quinoa{Enter}');
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Create product' })));
    const name = await onPage(() => screen.queryByRole('textbox', { name: /^Name/ }));
    expect(name).toHaveValue('Quinoa');
    await settle();
    const creations = () => server.requestsTo('POST', PRODUCTS_PATH);
    name.focus();
    await user.keyboard('{Enter}');
    await settle();
    expect(creations()).toHaveLength(0);
    expect(screen.queryByText('Please fill in this field.')).toBeNull();
    keys.likeScanner();
    await user.keyboard(`grocman:p:2{Enter}`);
    await onPage(() => screen.queryByText(/^Scanned, but not used: grocman:p:2/));
    expect(name).toHaveValue('Quinoa');
    keys.likePerson();
    const unit = screen.getByRole('combobox', { name: 'Stock unit' });
    await user.selectOptions(unit, 'Gram');
    name.focus();
    await user.keyboard('{Control>}{Enter}{/Control}');
    await pageBecomes(() => expect(creations()).toHaveLength(1));
  });
});
