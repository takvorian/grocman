import { screen, waitFor, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { onPage } from '@/test/events';
import { button, openImports, overview, shown, step } from '@/test/imports/importPages';
import { CONNECTED, CONNECTION_PATH, grocySettings, PREVIEW_PATH } from '@/test/imports/importServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, replace } from '@/test/pageActions';
import type { ConnectionStatus } from './connectionTexts';

const save = (): HTMLElement => button('Save');

describe('import, step 1: the connection (W26.1, W26.2)', () => {
  it('W26.1: without a connection the page says where the user is and what is missing; nothing is asked of Grocy', async () => {
    const { server } = await openImports('/settings/import', { settings: grocySettings() });
    await onPage(() => screen.queryByRole('textbox', { name: 'Address of Grocy' }));
    expect(overview()).toEqual(['1. Connection You are here *', '2. Preview Not yet', '3. Import Not yet', '4. Log Not yet']);
    expect(step('1. Connection')).toHaveTextContent('Save the address and the API key of Grocy to go on.');
    expect(step('2. Preview')).toHaveTextContent('The preview needs the saved address and API key of Grocy (step 1).');
    expect(step('3. Import')).toHaveTextContent('Read the preview first (step 2).');
    expect(screen.queryByRole('button', { name: 'Read preview' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start import' })).not.toBeInTheDocument();
    expect(server.requestsTo('POST', CONNECTION_PATH)).toEqual([]);
  });

  it('W26.2: address and key are saved together, and the next step unlocks', async () => {
    const { user, imports } = await openImports('/settings/import', { settings: grocySettings() });
    await user.type(await onPage(() => screen.queryByRole('textbox', { name: 'Address of Grocy' })), 'https://grocy.example.org');
    await user.click(button('Enter'));
    await user.type(screen.getByLabelText('New value for API key of Grocy'), 'abc123');
    await user.click(save());
    await onPage(() => screen.queryByRole('button', { name: 'Read preview' }));
    expect(imports.settings.secrets.get('import.grocyApiKey')).toBe('abc123');
    expect(overview().slice(0, 2)).toEqual(['1. Connection Done', '2. Preview You are here *']);
  });

  it.each<[ConnectionStatus, RegExp]>([
    ['NO_ADDRESS', /^No address is saved/], ['NO_KEY', /^No API key is saved/], ['KEY_UNUSABLE', /Copy it from Grocy again/],
    ['ADDRESS_REFUSED', /"localhost" and other loopback addresses.*A name or address in your home network works, and so does a public one/],
    ['UNREACHABLE', /^No connection to this address/], ['TIMEOUT', /^No complete answer in time/],
    ['REDIRECTED', /enter the address you end up at/], ['ACCESS_REFUSED', /^Access was refused/],
    ['NOT_GROCY', /but not Grocy/], ['HTTP_ERROR', /^The server answered with an error/], ['TOO_LARGE', /larger than GrocMan reads/],
    ['VERSION_NOT_SUPPORTED', /GrocMan needs Grocy 4\.0\.0 or later/],
  ])('W26.2: %s says what the user can do and leads back to step 1', async (status, text) => {
    const { user } = await openImports('/settings/import', { state: { connection: { status, newerThanTested: false } } });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Check connection' })));
    expect(await onPage(() => screen.queryByRole('alert'))).toHaveTextContent(text);
    expect(overview()[0]).toBe('1. Connection You are here *');
  });

  it('W26.2: a connection names version, release and time zone; a newer Grocy is a note, no refusal', async () => {
    const { user } = await openImports('/settings/import', { state: { connection: { status: 'OK', version: '4.9.0',
      releaseDate: '2026-11-02', timeZone: 'Europe/Vienna', newerThanTested: true } } });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Check connection' })));
    await shown('GrocMan reaches Grocy and may read from it.');
    const facts = [...step('1. Connection').querySelectorAll('dd')].map((fact) => fact.textContent);
    expect(facts).toEqual(['4.9.0', '11/02/2026', 'Europe/Vienna']);
    expect(screen.getByText(/newer than the versions GrocMan was tested with/)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('W26.2: a version that is too old and an HTTP status are named', async () => {
    const { user, imports } = await openImports('/settings/import', { state: { connection: { status: 'VERSION_NOT_SUPPORTED',
      version: '3.3.2', newerThanTested: false } } });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Check connection' })));
    await shown('3.3.2');
    imports.connection = { status: 'HTTP_ERROR', httpStatus: 502, newerThanTested: false };
    await user.click(button('Check connection'));
    await shown('502');
  });

  it('W26.2, D69: unsaved changes are not checked, which the page says; the result goes when they are saved', async () => {
    const { user } = await openImports();
    const address = await onPage(() => screen.queryByRole('textbox', { name: 'Address of Grocy' }));
    await replace(user, address, 'https://other.example.org');
    expect(screen.getByText(/^You have not saved your changes yet/)).toBeInTheDocument();
    await user.click(button('Check connection'));
    await shown('GrocMan reaches Grocy and may read from it.');
    await user.click(button('Change'));
    await user.type(screen.getByLabelText('New value for API key of Grocy'), 'next');
    await user.click(save());
    await shown('Checks whether GrocMan reaches Grocy with the saved settings.');
    expect(screen.queryByText('GrocMan reaches Grocy and may read from it.')).not.toBeInTheDocument();
  });

  it('W26.2: an answer about settings saved over meanwhile is not shown', async () => {
    const hold = holdAnswers('POST', CONNECTION_PATH);
    const { user } = await openImports('/settings/import', { hold });
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Check connection' })));
    await shown(/^The connection is being checked/);
    await user.click(button('Change'));
    await user.type(screen.getByLabelText('New value for API key of Grocy'), 'next');
    await user.click(save());
    await onPage(() => screen.queryByRole('button', { name: 'Change' }));
    hold.open();
    await shown(/^The settings were changed during the check/);
    expect(screen.queryByText('GrocMan reaches Grocy and may read from it.')).not.toBeInTheDocument();
  });

  it('W26.2: scope and behaviour are explained; without a scope there is no preview', async () => {
    const { user } = await openImports();
    const scope = await onPage(() => screen.queryByRole('checkbox', { name: /^Master data/ }));
    expect(scope).toBeChecked();
    const stock = screen.getByRole('checkbox', { name: /^Stock/ });
    expect(stock).toBeChecked();
    expect(screen.getByText(/^The present stock .* The history of bookings and prices in Grocy is not imported\.$/)).toBeInTheDocument();
    const pictures = screen.getByRole('checkbox', { name: /^Product pictures/ });
    expect(pictures).toBeChecked();
    expect(screen.getAllByRole('checkbox')).toHaveLength(3);
    expect(screen.getByText(/^Units with their conversions, .+ products and their barcodes\.$/)).toBeInTheDocument();
    expect(screen.getByText(/^The pictures of the products\. They need products that are imported in the same run or were/))
      .toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Update' })).toBeChecked();
    expect(screen.getByRole('radio', { name: 'Leave as they are' }))
      .toHaveAccessibleDescription(/only new records are added/);
    expect(screen.getByText(/a record that GrocMan already had is only recognised by its name, and never changed\. For a unit the name in Grocy is compared with the names and the abbreviations in GrocMan\./)).toBeInTheDocument();
    await user.click(scope);
    expect(screen.queryByText('Choose at least one entry.')).not.toBeInTheDocument();
    await user.click(stock);
    await user.click(pictures);
    expect(screen.getByText('Choose at least one entry.')).toBeInTheDocument();
    expect(step('2. Preview')).toHaveTextContent('Choose in step 1 what is imported.');
    expect(screen.queryByRole('button', { name: 'Read preview' })).not.toBeInTheDocument();
  });

  it('Q-I18N-3: a language switch keeps the result of the check and translates it', async () => {
    const { server, user } = await openImports();
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Check connection' })));
    await shown('GrocMan reaches Grocy and may read from it.');
    await switchLanguage(server, user, 'Deutsch');
    await shown('GrocMan erreicht Grocy und darf daraus lesen.');
    expect(within(step('1. Verbindung')).getByText('Erledigt')).toBeInTheDocument();
    expect(server.requestsTo('POST', CONNECTION_PATH)).toHaveLength(1);
  });

  it('W26.2: an address the server refuses is said at its field', async () => {
    const { server, user } = await openImports('/settings/import', { settings: grocySettings() });
    const address = await onPage(() => screen.queryByRole('textbox', { name: 'Address of Grocy' }));
    await user.type(address, 'grocy');
    await user.click(save());
    await waitFor(() => expect(address).toHaveAccessibleDescription(/Enter a complete address/));
    expect(server.requestsTo('POST', PREVIEW_PATH)).toEqual([]);
    expect(CONNECTED.address).toContain('example.org');
  });
});
