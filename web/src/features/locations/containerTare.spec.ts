import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Permission, StockEntryResponse } from '@/api';
import { useStockRevision } from '@/shared/booking';
import { renderApp } from '@/test/app';
import { onPage, pageBecomes, removed } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { installContainerTares, tareUsePath } from '@/test/locations/containerTares';
import { CONTAINER_TYPES_PATH, household, installLocationsServer } from '@/test/locations/locationsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { plain, replace, sent } from '@/test/pageActions';
import { MILLILITRE, stockedEntry } from '@/test/stock/stockServer';

const BOTH: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_BOOK'];
const JAR = `${CONTAINER_TYPES_PATH}/1`;
const inJar = (id: number, tareWeight?: number): StockEntryResponse => stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge',
  { amount: 1, unit: MILLILITRE }, { containerType: { id: 1, name: 'Clip jar 1 l' }, tareWeight }).entry;

/** The panel of a jar of 345 g: three entries have its tare, one has another, one has none. */
async function renderJar({ permissions = BOTH, before, german = false }: { permissions?: Permission[]; before?: (server: FakeServer) => void; german?: boolean } = {}) {
  const state = household();
  const entries = [inJar(1, 345), inJar(2, 345), inJar(3, 345), inJar(4, 350), inJar(5)];
  const revision = useStockRevision();
  const revisionBefore = revision.value;
  const changes = () => revision.value - revisionBefore;
  const app = await renderApp('/locations?containerType=1', { user: withPermissions(...permissions), storedLanguage: german ? 'de' : 'en', before: (server) => {
    installLocationsServer(server, state);
    installContainerTares(server, state, { entries: () => entries, permissions });
    before?.(server);
  } });
  const region = await onPage(() => screen.queryByRole('region', { name: /“Clip jar 1 l”|„Clip jar 1 l“/ }));
  const tare = await onPage(() => within(region).queryByRole('textbox', { name: german ? 'Leergewicht (g)' : 'Empty weight (g)' }));
  const user = userEvent.setup({ delay: null });
  const save = async () => {
    const button = within(region).getByRole('button', { name: german ? 'Speichern' : 'Save' });
    await pageBecomes(() => expect(button).not.toHaveAttribute('aria-disabled')); // the save before has ended
    await user.click(button);
  };
  return { ...app, state, entries, user, region: within(region), tare, save, changes,
    puts: () => app.server.requestsTo('PUT', JAR), asked: () => app.server.requestsTo('GET', tareUsePath(1)) };
}
const question = () => onPage(() => screen.queryByRole('alertdialog'));
const lines = (dialog: HTMLElement) => [...dialog.querySelectorAll('p')].map(({ textContent }) => plain(textContent).trim());

describe('the tare of a container type and the stock entries (W08.4, FM-CT-2)', () => {
  it('W08.4, FM-CT-2: asks with the numbers of the server; the entries with the old tare follow', async () => {
    const { user, tare, save, puts, asked, entries, changes } = await renderJar();
    expect(tare).toHaveAccessibleDescription(/you are asked when saving whether they change too/);
    expect(asked()).toHaveLength(0); // read only when it is needed
    await replace(user, tare, '360.5');
    await save();
    const dialog = await question();
    expect(dialog).toHaveAccessibleName('Change stock entries too?');
    expect(lines(dialog)).toEqual(['The empty weight changes from 345 g to 360.5 g.',
      'Stock entries with the old empty weight: 3. They can get the new one or keep the old one.',
      'Stock entries with an empty weight of their own, or none: 2. They stay as they are in any case.',
      'An entry that is booked or changed at this very moment can keep the old empty weight.']);
    expect(puts()).toHaveLength(0);
    await user.click(within(dialog).getByRole('button', { name: 'Change entries too' }));
    await pageBecomes(() => expect(tare).toHaveValue('360.5'));
    await vi.waitFor(() => expect(changes()).toBe(1));
    expect(await sent(puts()[0])).toMatchObject({ tareWeight: 360.5, version: 0, stockEntriesFollow: true });
    expect(entries.map(({ tareWeight }) => tareWeight)).toEqual([360.5, 360.5, 360.5, 350, undefined]);
  });

  it('W08.4, FM-CT-2: the entries keep theirs: the type alone is saved, and the stock counts as unchanged', async () => {
    const { user, tare, save, puts, entries, changes, region } = await renderJar();
    await replace(user, tare, '360');
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Leave entries unchanged' }));
    await pageBecomes(() => expect(region.queryByText('Unsaved changes')).toBeNull());
    await vi.waitFor(() => expect(puts()).toHaveLength(1));
    expect(await sent(puts()[0])).not.toHaveProperty('stockEntriesFollow');
    expect(entries[0]?.tareWeight).toBe(345);
    expect(changes()).toBe(0);
  });

  it('W08.4, Q-UX-1: cancel and Escape save nothing; the input stays and the focus is on the page', async () => {
    const { user, tare, save, puts } = await renderJar();
    await replace(user, tare, '360');
    for (const cancel of [async (dialog: HTMLElement) => user.click(within(dialog).getByRole('button', { name: 'Cancel' })), async () => user.keyboard('{Escape}')]) {
      await save();
      const dialog = await question();
      await cancel(dialog);
      await removed(dialog);
      await pageBecomes(() => expect(document.activeElement).not.toBe(document.body));
      expect(tare).toHaveValue('360');
    }
    expect(puts()).toHaveLength(0);
  });

  it('W08.4: nobody is asked when the tare stays, or when no entry has the old one', async () => {
    const { user, tare, save, puts, asked, entries, region } = await renderJar();
    await user.type(region.getByRole('textbox', { name: 'Note' }), 'Blue');
    await save();
    await vi.waitFor(() => expect(puts()).toHaveLength(1));
    expect(asked()).toHaveLength(0);
    entries.splice(0, 3);
    await replace(user, tare, '360');
    await save();
    await vi.waitFor(() => expect(puts()).toHaveLength(2));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W08.4, Q-SEC-7: without STOCK_BOOK nobody is asked, and the field says that existing entries keep theirs', async () => {
    const { user, tare, save, puts, asked, entries } = await renderJar({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] });
    expect(tare).toHaveAccessibleDescription(/existing stock entries keep theirs/);
    await replace(user, tare, '360');
    await save();
    await vi.waitFor(() => expect(puts()).toHaveLength(1));
    expect(asked()).toHaveLength(0);
    expect(entries[0]?.tareWeight).toBe(345);
  });

  it('W08.4, FM-CT-2: an entry turned up meanwhile: said here, the input stays, and the next save asks with the new numbers', async () => {
    let turnsUp = true;
    const { user, tare, save, puts, entries, region, server } = await renderJar({ before: (fake) => {
      const answer = fake.handlerFor('PUT', JAR);
      fake.on('PUT', JAR, (request) => (turnsUp ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    } });
    await replace(user, tare, '360');
    await save();
    const reads = server.requestsTo('GET', JAR).length;
    await user.click(within(await question()).getByRole('button', { name: 'Change entries too' }));
    await onPage(() => region.queryByText(/^Nothing was saved: The stock entries could not be changed together with the container type, because they have changed in the meantime or were in use just now/));
    expect(region.queryByRole('button', { name: 'Reload' })).toBeNull();
    expect(server.requestsTo('GET', JAR).length).toBe(reads + 1);
    expect(tare).toHaveValue('360');
    turnsUp = false;
    entries.push(inJar(6, 345));
    await save();
    const again = await question();
    expect(again).toHaveTextContent('Stock entries with the old empty weight: 4.');
    await user.click(within(again).getByRole('button', { name: 'Change entries too' }));
    await vi.waitFor(() => expect(entries[0]?.tareWeight).toBe(360));
    expect(puts()).toHaveLength(2);
  });

  it('W08.4, W00.7: someone else changed the type: the usual conflict, which offers "Reload"', async () => {
    const { user, tare, save, state, region } = await renderJar();
    await replace(user, tare, '360');
    state.containerTypes[0]!.version += 1;
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Change entries too' }));
    await onPage(() => region.queryByRole('button', { name: 'Reload' }));
    expect(region.queryByText(/could not be changed together/)).toBeNull();
    expect(tare).toHaveValue('360');
  });

  it('W08.4: the numbers cannot be read: nothing is saved, the form says so, and saving again asks', async () => {
    let fails = true;
    const { user, tare, save, puts, region } = await renderJar({ before: (fake) => {
      const answer = fake.handlerFor('GET', tareUsePath(1));
      fake.on('GET', tareUsePath(1), (request) => (fails ? Promise.reject(new TypeError('offline')) : answer(request)));
    } });
    await replace(user, tare, '360');
    await save();
    await onPage(() => region.queryByText(/server/i));
    expect(puts()).toHaveLength(0);
    fails = false;
    await save();
    await question();
  });

  it('W08.4: a lost answer: the entries may have followed, so what shows the stock reads it again', async () => {
    const { user, tare, save, changes } = await renderJar({ before: (fake) => {
      const answer = fake.handlerFor('PUT', JAR);
      fake.on('PUT', JAR, async (request) => {
        await answer(request);
        throw new TypeError('connection lost');
      });
    } });
    await replace(user, tare, '360');
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Change entries too' }));
    await vi.waitFor(() => expect(changes()).toBe(1));
  });

  it('Q-I18N-1, W08.4: in German', async () => {
    const { user, tare, save } = await renderJar({ german: true });
    await replace(user, tare, '360,5');
    await save();
    expect(lines(await question())[0]).toBe('Das Leergewicht ändert sich von 345 g auf 360,5 g.');
  });
});
