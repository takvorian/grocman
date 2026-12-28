import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Permission, SettingResponse } from '@/api';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { problemResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { household, installLocationsServer } from '@/test/locations/locationsServer';
import { replace, type User } from '@/test/pageActions';
import { stockSettings } from '@/test/settings/notificationSettings';
import { installSettingsServer, type SettingsServer } from '@/test/settings/settingsServer';
import { installUnitsServer, UNITS_PATH } from '@/test/units/unitsServer';

async function open(options: { settings?: Record<string, Partial<SettingResponse>>; permissions?: Permission[];
  before?: (server: FakeServer) => void } = {}) {
  let settingsServer: SettingsServer | undefined;
  const app = await renderApp('/settings/stock', {
    user: withPermissions(...options.permissions ?? ['SETTINGS_ADMIN', 'MASTERDATA_READ']),
    before: (server) => {
      const state = household();
      installLocationsServer(server, state);
      installUnitsServer(server, state.units);
      settingsServer = installSettingsServer(server, stockSettings(options.settings));
      options.before?.(server);
    } });
  await onPage(() => screen.queryByRole('group', { name: 'Advance notice' }));
  return { ...app, settings: settingsServer as SettingsServer, user: userEvent.setup() };
}

const days = (name: RegExp) => screen.getByRole('textbox', { name });
const UNIT = 'Unit for new products';
const LOCATION = 'Location for new products';
const choice = (name: string) => screen.getByRole('combobox', { name });

async function save(user: User): Promise<void> {
  await user.click(screen.getByRole('button', { name: 'Save' }));
  await settle();
}

describe('settings: stock & shelf life (W23.1, FM-SET)', () => {
  it('FM-S-3, FM-CH-2: the lead times with their defaults; changed ones are saved', async () => {
    const { user, settings } = await open();
    expect(await titleShown('Stock & shelf life')).toBeInTheDocument();
    expect(days(/best-before date/)).toHaveValue('5');
    expect(days(/use-by date/)).toHaveValue('2');
    expect(days(/“To chill” in advance/)).toHaveValue('2');
    expect(choice(UNIT)).toHaveDisplayValue('None');
    await replace(user, days(/best-before date/), '7');
    await replace(user, days(/“To chill” in advance/), '0');
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'stock.bestBeforeLeadDays', value: 7 }, { key: 'stock.chillLeadDays', value: 0 }] }]);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('FM-P-1, D36 (a): unit and location of new products are chosen by name and sent as ids', async () => {
    const { user, settings } = await open();
    expect(within(choice(LOCATION)).getAllByRole('option').map((option) => option.textContent.trim()))
      .toEqual(['None', 'Fridge', 'Freezer', 'Pantry']);
    await user.selectOptions(choice(LOCATION), 'Pantry');
    const unit = within(choice(UNIT)).getAllByRole('option')[1] as HTMLOptionElement;
    await user.selectOptions(choice(UNIT), unit);
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'stock.defaultUnitId', value: Number(unit.value) }, { key: 'stock.defaultLocationId', value: 3 }] }]);
  });

  it('D36 (a): an inactive or deleted record stays named and says that it counts as none; back to the default', async () => {
    const { user, settings } = await open({ settings: {
      'stock.defaultUnitId': { value: 999, stored: true, version: 1 },
      'stock.defaultLocationId': { value: 4, stored: true, version: 2 } } });
    expect(choice(UNIT)).toHaveDisplayValue('Deleted (number 999), counts as none');
    expect(choice(LOCATION)).toHaveDisplayValue('Café shelf (inactive, counts as none)');
    await user.click(screen.getByRole('button', { name: `Reset to default: ${LOCATION}` }));
    expect(choice(LOCATION)).toHaveDisplayValue('None');
    expect(choice(LOCATION)).toHaveFocus();
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'stock.defaultLocationId', value: null, version: 2 }] }]);
  });

  it('Q-SEC-7: without MASTERDATA_READ the records are not asked for and are named by their numbers', async () => {
    const { user, settings, server } = await open({ permissions: ['SETTINGS_ADMIN'],
      settings: { 'stock.defaultUnitId': { value: 3, stored: true, version: 1 } } });
    expect(server.requestsTo('GET', UNITS_PATH)).toHaveLength(0);
    expect(choice(UNIT)).toHaveDisplayValue('Number 3');
    expect(screen.getByText(/^Units and locations can be seen and chosen by name only with the permission/))
      .toBeInTheDocument();
    await replace(user, days(/use-by date/), '3');
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'stock.useByLeadDays', value: 3 }] }]);
  });

  it('W00.7: settings that cannot be loaded: no empty groups, but "try again" with the focus in the first field', async () => {
    let fails = true;
    await renderApp('/settings/stock', { user: withPermissions('SETTINGS_ADMIN'), before: (server) => {
      installSettingsServer(server, stockSettings());
      const answer = server.handlerFor('GET', '/api/v1/settings');
      server.on('GET', '/api/v1/settings', (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.')
        : answer(request)));
    } });
    expect(await screen.findByText('The settings could not be loaded.')).toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByRole('group')).toBeNull();
    expect(screen.queryByText(/^Units and locations can be seen/)).toBeNull();
    fails = false;
    await userEvent.setup().click(screen.getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(days(/best-before date/)).toHaveFocus());
  });

  it('D36 (a), Q-I18N-3: the default "none" reads as a sentence in German', async () => {
    const { user, server } = await open();
    await switchLanguage(server, user, 'Deutsch');
    const unit = await onPage(() => screen.queryByRole('combobox', { name: 'Einheit für neue Lebensmittel' }));
    expect(unit).toHaveDisplayValue('Nicht festgelegt');
    expect(screen.getAllByText(/ Vorgabe: Nicht festgelegt\.$/)).toHaveLength(2);
  });

  it('W00.7: units that cannot be loaded are named with "try again"; the lead times can be changed all the same',
    async () => {
      let fails = true;
      const { user } = await open({ settings: { 'stock.defaultUnitId': { value: 3, stored: true, version: 1 } },
        before: (server) => {
          const answer = server.handlerFor('GET', UNITS_PATH);
          server.on('GET', UNITS_PATH, (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.') : answer(request)));
        } });
      expect(screen.getByText('These choices could not be loaded: Units.')).toBeInTheDocument();
      expect(choice(UNIT)).toHaveDisplayValue('Number 3');
      await replace(user, days(/use-by date/), '9');
      fails = false;
      await user.click(screen.getByRole('button', { name: 'Try again' }));
      await pageBecomes(() => expect(choice(UNIT)).toHaveFocus());
      expect(choice(UNIT)).not.toHaveDisplayValue('Number 3');
      expect(days(/use-by date/)).toHaveValue('9');
    });

  it('Q-SEC-7, W00.7: a locked setting is only shown; leaving with changes asks', async () => {
    const { user, router } = await open({ before: (server) => server.lockedSettings.add('stock.defaultLocationId') });
    expect(screen.queryByRole('combobox', { name: LOCATION })).toBeNull();
    await replace(user, days(/use-by date/), '9');
    void router.push('/settings/notifications');
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('settingsStock');
  });

  it('W23.1, Q-SEC-7: without SETTINGS_ADMIN there is no page', async () => {
    await renderApp('/settings/stock', { user: withPermissions('STOCK_READ') });
    expect(screen.queryByRole('group', { name: 'Advance notice' })).toBeNull();
  });
});
