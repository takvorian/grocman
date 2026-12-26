import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { installationCurrency, installationTimeZone, installationWeekStart, useFormat } from '@/shared/format';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage } from '@/test/events';
import { jsonResponse, problemResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import {
  generalSettings, installSettingsServer, type SettingsServer, type ValueCheck,
} from '@/test/settings/settingsServer';
import settingsFeature from './feature';

/** A page elsewhere in the application that shows a date-time, a price and today (Q-NF-5). */
const FormatsPage = defineComponent({
  setup() {
    const format = useFormat();
    return () => h('section', [
      h('p', { 'data-testid': 'date-time' }, format.dateTime('2026-12-18T23:30:00Z')),
      h('p', { 'data-testid': 'price' }, format.price(2.5)),
      h('p', { 'data-testid': 'today' }, format.today()),
    ]);
  },
});
const formatsFeature = defineFeature({ name: 'testFormats',
  routes: [{ path: 'formats', name: 'testFormats', component: FormatsPage }] });

const ADMIN = withPermissions('SETTINGS_ADMIN');
const STORED_ZONE = { value: 'Europe/Berlin', stored: true, version: 3 } as const;

async function openGeneral(options: { settings?: Parameters<typeof generalSettings>[0]; check?: ValueCheck } = {}) {
  let settingsServer: SettingsServer | undefined;
  const app = await renderApp('/settings/general', { user: ADMIN, features: [settingsFeature, formatsFeature],
    before: (server: FakeServer) => {
      settingsServer = installSettingsServer(server, generalSettings(options.settings), { check: options.check });
    } });
  await onPage(() => screen.queryByRole('heading', { name: 'General settings' }));
  return { ...app, settings: settingsServer as SettingsServer, user: userEvent.setup() };
}

function field(name: string): HTMLElement {
  return screen.getByRole('combobox', { name });
}

async function typeInto(user: ReturnType<typeof userEvent.setup>, name: string, value: string): Promise<void> {
  await user.clear(field(name));
  await user.type(field(name), value);
}

async function save(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.click(screen.getByRole('button', { name: 'Save' }));
  await settle();
}

/** Switches the language in the header, as the user does. */
async function switchLanguage(user: ReturnType<typeof userEvent.setup>, server: FakeServer, name: 'Deutsch' | 'English') {
  server.on('PATCH', '/api/v1/me', async (request) => {
    const { language } = await request.json() as { language: string };
    server.user = { ...ADMIN, language, version: (server.user?.version ?? 0) + 1 };
    return jsonResponse(server.user);
  });
  await user.click(screen.getByRole('radio', { name }));
  await onPage(() => screen.queryByRole('button', { name: name === 'Deutsch' ? 'Speichern' : 'Save' }));
}

afterEach(() => {
  vi.useRealTimers();
});

describe('settings: general (W23.1, FM-SET, Q-NF-5)', () => {
  it('FM-SET: the general settings with label, value, help and default; enums by their labels', async () => {
    await openGeneral({ settings: { 'general.timeZone': STORED_ZONE } });
    // FM-SET order, not the server's order by key
    expect(within(screen.getByRole('main')).getAllByRole('combobox').map((element) => element.id)).toEqual([
      'setting-general-timeZone', 'setting-general-currency', 'setting-general-weekStart',
      'setting-general-colorScheme']);
    expect(field('Time zone')).toHaveValue('Europe/Berlin');
    expect(field('Currency')).toHaveValue('EUR');
    expect(field('First day of the week')).toHaveDisplayValue('Saturday');
    expect(field('Default colour scheme')).toHaveDisplayValue('Follow the system');
    expect(screen.getByText('Prices are shown and entered in this currency (ISO code, e.g. EUR). Prices already stored are not '
      + 'converted. Default: EUR – Euro.'))
      .toBeInTheDocument();
    expect(within(field('First day of the week')).getAllByRole('option').map((option) => option.textContent.trim()))
      .toEqual(['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']);
    // only the stored time zone offers a reset; the others show their default
    expect(screen.getAllByRole('button', { name: /^Reset to default/ }).map((button) => button.getAttribute('aria-label')))
      .toEqual(['Reset to default: Time zone']);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('FM-SET, Q-NF-5: time zones and currencies are suggested; a historic currency or an alias can be typed (M1-W0b A3)',
    async () => {
      const { settings, user } = await openGeneral();
      const zones = document.getElementById(`${field('Time zone').id}-options`) as HTMLElement;
      expect(zones.querySelector('option[value="America/New_York"]')).not.toBeNull();
      // the server's `allowedValues`, not the browser's own list (which knows more)
      expect([...zones.querySelectorAll('option')].map((option) => option.value))
        .toEqual(['America/New_York', 'Asia/Tokyo', 'Europe/Berlin', 'UTC']);
      const currencies = document.getElementById(`${field('Currency').id}-options`) as HTMLElement;
      expect(currencies.querySelector('option[value="USD"]')).toHaveAttribute('label', 'USD – US Dollar');

      await typeInto(user, 'Currency', 'DEM');
      await typeInto(user, 'Time zone', 'Europe/Kiev');
      await save(user);
      expect(await settings.putBodies()).toEqual([{ settings: [
        { key: 'general.timeZone', value: 'Europe/Kiev' }, { key: 'general.currency', value: 'DEM' },
      ] }]);
    });

  it('Q-NF-5: after saving, date-times, prices and "today" elsewhere follow the new time zone and currency at once',
    async () => {
      vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-18T23:30:00Z') });
      const { router, user, settings } = await openGeneral({ settings: { 'general.timeZone': STORED_ZONE } });
      await typeInto(user, 'Time zone', 'America/New_York');
      await typeInto(user, 'Currency', 'USD');
      await user.selectOptions(field('First day of the week'), 'Monday');
      await save(user);

      expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
      expect(await settings.putBodies()).toEqual([{ settings: [
        { key: 'general.timeZone', value: 'America/New_York', version: 3 },
        { key: 'general.currency', value: 'USD' },
        { key: 'general.weekStart', value: 'MONDAY' },
      ] }]);
      expect(installationTimeZone.value).toBe('America/New_York');
      expect(installationCurrency.value).toBe('USD');
      expect(installationWeekStart.value).toBe('MONDAY');

      await router.push('/formats');
      expect(await screen.findByTestId('date-time')).toHaveTextContent('12/18/2026, 06:30 PM');
      expect(screen.getByTestId('price')).toHaveTextContent('$2.50');
      expect(screen.getByTestId('today')).toHaveTextContent('2026-12-18');
    });

  it('FM-SET: only changed entries are sent; nothing changed sends nothing', async () => {
    const { user, settings, server } = await openGeneral();
    await save(user);
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
    await user.selectOptions(field('Default colour scheme'), 'Dark');
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'general.colorScheme', value: 'DARK' }] }]);
  });

  it('FM-SET: "reset to default" sends null with the version; the field shows the default afterwards', async () => {
    const { user, settings, server } = await openGeneral({
      settings: { 'general.currency': { value: 'USD', stored: true, version: 5 } },
    });
    expect(field('Currency')).toHaveValue('USD');
    await user.click(screen.getByRole('button', { name: 'Reset to default: Currency' }));
    expect(field('Currency')).toHaveValue('EUR');
    expect(screen.getByText('Goes back to the default when you save.')).toBeInTheDocument();
    await save(user);

    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'general.currency', value: null, version: 5 }] }]);
    expect(server.settings.find((setting) => setting.key === 'general.currency')).toMatchObject({ version: 6 });
    expect(field('Currency')).toHaveValue('EUR');
    expect(screen.queryByRole('button', { name: 'Reset to default: Currency' })).not.toBeInTheDocument();
    expect(installationCurrency.value).toBe('EUR');
  });

  it('FM-SET: a typed value equal to the default can be reset back to the stored one by discarding', async () => {
    const { user } = await openGeneral();
    await typeInto(user, 'Currency', 'CHF');
    await user.click(screen.getByRole('button', { name: 'Reset to default: Currency' }));
    expect(field('Currency')).toHaveValue('EUR');
    expect(screen.getByRole('button', { name: 'Discard changes' })).toBeDisabled();

    await typeInto(user, 'Currency', 'CHF');
    await user.click(screen.getByRole('button', { name: 'Discard changes' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(field('Currency')).toHaveValue('EUR'));
  });

  it('FM-SET: a value the server refuses is shown at its entry and gets the focus', async () => {
    const { user } = await openGeneral({
      check: (key, value) => (key === 'general.timeZone' && value === 'Mars/Olympus'
        ? { code: 'TIME_ZONE_INVALID', message: 'Unknown time zone.' } : undefined),
    });
    await user.selectOptions(field('First day of the week'), 'Sunday');
    await typeInto(user, 'Time zone', 'Mars/Olympus');
    await save(user);

    expect(await screen.findByText('Unknown time zone.')).toBeInTheDocument();
    expect(field('Time zone')).toHaveAttribute('aria-invalid', 'true');
    expect(field('Time zone')).toHaveFocus();
    expect(field('First day of the week')).not.toHaveAttribute('aria-invalid');
    expect(screen.getByText('Please check the marked settings.')).toBeInTheDocument();
    await user.type(field('Time zone'), 'x');
    expect(screen.queryByText('Unknown time zone.')).not.toBeInTheDocument();
  });

  it('FM-SET: an empty required value is refused before sending', async () => {
    const { user, server } = await openGeneral();
    await user.clear(field('Currency'));
    await save(user);
    expect(screen.getByText('Please enter a value or reset to the default.')).toBeInTheDocument();
    expect(field('Currency')).toHaveFocus();
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
  });

  it('API-C-6: a 409 is resolved per entry: the setting changed elsewhere shows its current value, the other change stays',
    async () => {
      const { user, settings } = await openGeneral({ settings: { 'general.timeZone': STORED_ZONE } });
      await typeInto(user, 'Time zone', 'Asia/Tokyo');
      await typeInto(user, 'Currency', 'GBP');
      settings.changeElsewhere('general.currency', 'CHF'); // another browser saved meanwhile
      await save(user);

      expect(await screen.findByText(/^Some settings were changed by someone else meanwhile/)).toBeInTheDocument();
      expect(field('Currency')).toHaveValue('CHF');
      expect(field('Currency')).toHaveAttribute('aria-invalid', 'true');
      expect(screen.getByText(/^Someone else changed this setting meanwhile/)).toBeInTheDocument();
      expect(field('Time zone')).toHaveValue('Asia/Tokyo');
      expect(installationCurrency.value).toBe('CHF');

      await save(user);
      expect((await settings.putBodies())[1]).toEqual({ settings: [
        { key: 'general.timeZone', value: 'Asia/Tokyo', version: 3 },
      ] });
      expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
      expect(field('Currency')).toHaveValue('CHF');
      // the conflict is resolved: no mark is left at the field
      expect(field('Currency')).not.toHaveAttribute('aria-invalid');
      expect(screen.queryByText(/^Someone else changed this setting meanwhile/)).not.toBeInTheDocument();
    });

  it('API-C-6: the conflict mark goes when the user edits the setting again', async () => {
    const { user, settings } = await openGeneral();
    await typeInto(user, 'Currency', 'GBP');
    settings.changeElsewhere('general.currency', 'CHF');
    await save(user);
    expect(field('Currency')).toHaveAttribute('aria-invalid', 'true');
    await typeInto(user, 'Currency', 'NOK');
    expect(field('Currency')).not.toHaveAttribute('aria-invalid');
    await save(user);
    expect((await settings.putBodies())[1]).toEqual({ settings: [
      { key: 'general.currency', value: 'NOK', version: 0 }] });
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
  });

  it('API-C-6: a 409 without an entry changed in between asks to save again and keeps the input', async () => {
    const { user, server } = await openGeneral();
    let first = true;
    const original = server.handlerFor('PUT', '/api/v1/settings');
    server.on('PUT', '/api/v1/settings', (request) => {
      if (first) {
        first = false;
        return new Response(JSON.stringify({ code: 'CONCURRENT_MODIFICATION', detail: 'Changed.', status: 409 }),
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } });
      }
      return original(request);
    });
    await typeInto(user, 'Currency', 'NOK');
    await save(user);
    expect(await screen.findByText('The settings were changed by someone else meanwhile. Please save again.'))
      .toBeInTheDocument();
    expect(field('Currency')).toHaveValue('NOK');
    await save(user);
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
  });

  it('M1-W0 (9) FM-SET: a refusal by a business rule (422) shows the server\'s reason; the input stays', async () => {
    const { user, server } = await openGeneral();
    const original = server.handlerFor('PUT', '/api/v1/settings');
    server.on('PUT', '/api/v1/settings', () => problemResponse(422, 'BUSINESS_RULE_VIOLATED',
      'The currency cannot change while prices are open.'));
    await typeInto(user, 'Currency', 'NOK');
    await save(user);
    expect(await screen.findByText('The settings were not saved: The currency cannot change while prices are open.'))
      .toBeInTheDocument();
    expect(field('Currency')).toHaveValue('NOK');
    server.on('PUT', '/api/v1/settings', original);
    await save(user);
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
  });

  it('M1-W0 (6) Q-I18N-3: the reason of a 422 is not shown in the old language after a switch, and back it is',
    async () => {
      const { user, server } = await openGeneral();
      const reason = 'The settings were not saved: An English reason.';
      server.on('PUT', '/api/v1/settings', () => problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'An English reason.'));
      await typeInto(user, 'Currency', 'NOK');
      await save(user);
      expect(await screen.findByText(reason)).toBeInTheDocument();
      await switchLanguage(user, server, 'Deutsch');
      expect(screen.queryByText(/An English reason/)).toBeNull();
      expect(screen.getByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte speichern Sie '
        + 'erneut, um sie zu sehen.')).toBeInTheDocument();
      await switchLanguage(user, server, 'English');
      expect(screen.getByText(reason)).toBeInTheDocument();
    });

  it('M1-W0 (6) Q-I18N-3: a server message of a setting keeps its mark, not its old language, after a switch',
    async () => {
      const { user, server } = await openGeneral();
      server.on('PUT', '/api/v1/settings', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [
        { field: 'settings[0].value', code: 'INVALID', message: 'An English field message.' }] }));
      await typeInto(user, 'Currency', 'NOK');
      await save(user);
      expect(field('Currency')).toHaveAccessibleDescription(/An English field message\./);
      await switchLanguage(user, server, 'Deutsch');
      expect(field('Währung')).toHaveAttribute('aria-invalid', 'true');
      expect(field('Währung')).toHaveAccessibleDescription(/Bitte prüfen Sie diese Eingabe und speichern Sie erneut\./);
      expect(screen.queryByText('An English field message.')).toBeNull();
      await switchLanguage(user, server, 'English');
      expect(field('Currency')).toHaveAccessibleDescription(/An English field message\./);
    });

  it('M1-W0 (6) Q-I18N-3: the page\'s own messages of a setting (empty, conflict) are translated by a switch', async () => {
    const { user, server, settings } = await openGeneral();
    await user.clear(field('Currency'));
    await save(user);
    expect(field('Currency')).toHaveAccessibleDescription(/Please enter a value or reset to the default\./);
    await switchLanguage(user, server, 'Deutsch');
    expect(field('Währung')).toHaveAccessibleDescription(/Bitte geben Sie einen Wert ein/);
    await switchLanguage(user, server, 'English');
    expect(field('Currency')).toHaveAccessibleDescription(/Please enter a value or reset to the default\./);

    await typeInto(user, 'Currency', 'GBP');
    settings.changeElsewhere('general.currency', 'CHF');
    await save(user);
    expect(field('Currency')).toHaveAccessibleDescription(/Someone else changed this setting meanwhile/);
    await switchLanguage(user, server, 'Deutsch');
    expect(field('Währung')).toHaveAccessibleDescription(/Jemand anderes hat diese Einstellung inzwischen geändert/);
  });

  it('M1-W0 (6) Q-I18N-3: a switch while the save runs: the answer is in the language the save was sent in', async () => {
    const { user, server } = await openGeneral();
    let answer: () => void = () => undefined;
    server.on('PUT', '/api/v1/settings', () => new Promise<Response>((resolve) => {
      answer = () => resolve(problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'An English reason.'));
    }));
    await typeInto(user, 'Currency', 'NOK');
    await save(user);
    await switchLanguage(user, server, 'Deutsch');
    answer();
    expect(await screen.findByText(/^Die Begründung des Servers liegt in dieser Sprache nicht vor\./)).toBeInTheDocument();
    expect(screen.queryByText(/An English reason/)).toBeNull();
  });

  it('M1-W0 (6) Q-I18N-3: the same for the message of a setting (400): it is in the language the save was sent in',
    async () => {
      const { user, server } = await openGeneral();
      let answer: () => void = () => undefined;
      server.on('PUT', '/api/v1/settings', () => new Promise<Response>((resolve) => {
        answer = () => resolve(problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [
          { field: 'settings[0].value', code: 'INVALID', message: 'An English field message.' }] }));
      }));
      await typeInto(user, 'Currency', 'NOK');
      await save(user);
      await switchLanguage(user, server, 'Deutsch');
      answer();
      await vi.waitFor(() => expect(field('Währung'))
        .toHaveAccessibleDescription(/Bitte prüfen Sie diese Eingabe und speichern Sie erneut\./));
      expect(screen.queryByText('An English field message.')).toBeNull();
      await switchLanguage(user, server, 'English');
      expect(field('Currency')).toHaveAccessibleDescription(/An English field message\./);
    });

  it('W00.7: leaving the page with unsaved settings asks first', async () => {
    const { router, user } = await openGeneral();
    await typeInto(user, 'Currency', 'SEK');
    void router.push('/formats');
    expect(await screen.findByRole('alertdialog', { name: 'Discard changes?' })).toBeInTheDocument();
  });

  it('M1-W0b (C2) W23, Q-UX-1: after a save the focus is on "save", after a refusal without entry on the message, '
    + 'after discarding on the first field', async () => {
    const { user, server } = await openGeneral();
    const button = () => screen.getByRole('button', { name: 'Save' });
    await typeInto(user, 'Currency', 'NOK');
    await save(user);
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
    expect(button()).toHaveFocus();
    server.on('PUT', '/api/v1/settings', () => problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'Not possible now.'));
    await typeInto(user, 'Currency', 'EUR');
    await save(user);
    const message = await screen.findByText(/Not possible now\./);
    expect(document.activeElement).toHaveAttribute('tabindex', '-1');
    expect(document.activeElement).toContainElement(message);
    await user.click(screen.getByRole('button', { name: 'Discard changes' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await settle();
    expect(document.activeElement?.id).toMatch(/^setting-general-/);
  });
});
