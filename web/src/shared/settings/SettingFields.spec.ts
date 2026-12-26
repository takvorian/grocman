import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h, onMounted } from 'vue';
import type { SettingResponse } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { useNoticeStore } from '@/app/stores/notices';
import { reportedMissingKeys, textKey } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage } from '@/test/events';
import { problemResponse, withPermissions } from '@/test/fakeServer';
import { installSettingsServer, type SettingsServer } from '@/test/settings/settingsServer';
import SettingEntriesForm from './SettingEntriesForm.vue';
import type { SettingText } from './settingTexts';
import { useSettingEntries, type SettingEntriesOptions } from './useSettingEntries';

/**
 * The setting fields of every value type (FM-SET) and secrets (W23.4, Q-SEC-9), on test-only tabs: M0 has neither
 * settings of most types nor a secret, so these tests prove the pieces later tabs build on.
 */
const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const SETTINGS: SettingResponse[] = [
  { key: 'test.greeting', type: 'TEXT', defaultValue: 'Hello', secret: false, stored: false, changeable: true },
  { key: 'test.count', type: 'INTEGER', defaultValue: 3, value: 5, secret: false, stored: true, changeable: true, version: 1 },
  { key: 'test.factor', type: 'DECIMAL', defaultValue: 1.5, secret: false, stored: false, changeable: true },
  { key: 'test.enabled', type: 'BOOLEAN', defaultValue: false, secret: false, stored: false, changeable: true },
  { key: 'test.encryption', type: 'CHOICE', allowedValues: ['STARTTLS', 'SSL', 'NONE'], defaultValue: 'STARTTLS',
    secret: false, stored: false, changeable: true },
  { key: 'test.days', type: 'ENUM_SET', enumName: 'DayOfWeek', allowedValues: DAYS, defaultValue: ['MONDAY'],
    secret: false, stored: false, changeable: true },
  { key: 'test.digestAt', type: 'TIME_OF_DAY', defaultValue: '07:00', secret: false, stored: false, changeable: true },
  { key: 'test.password', type: 'SECRET', secret: true, stored: true, changeable: true, version: 2 },
  { key: 'test.withoutTexts', type: 'TEXT', defaultValue: 'x', secret: false, stored: false, changeable: true },
  // an enum the web app does not declare (dynamicKeys.ts), and a declared one with a value it does not know
  { key: 'test.unknownEnum', type: 'ENUM', enumName: 'ChronoUnit', allowedValues: ['DAYS'], defaultValue: 'DAYS',
    secret: false, stored: false, changeable: true },
  { key: 'test.unknownDay', type: 'ENUM_SET', enumName: 'DayOfWeek', allowedValues: [...DAYS, 'HOLIDAY'],
    defaultValue: [], secret: false, stored: false, changeable: true },
];
/** What the page handed on after saving (the settings pages pass it to the preferences, Q-NF-5). */
const applied: (readonly SettingResponse[])[] = [];
const NAMES: Record<string, string> = { greeting: 'Greeting', count: 'Count', factor: 'Factor', enabled: 'Enabled',
  encryption: 'Encryption', days: 'Days', digestAt: 'Digest at', password: 'Mail password' };
const TEXTS: Record<string, SettingText> = {
  'test.greeting': { label: textKey('web.test.greeting.label'), help: textKey('web.test.greeting.help') },
  'test.count': { label: textKey('web.test.count.label'), help: textKey('web.test.count.help') },
  'test.factor': { label: textKey('web.test.factor.label'), help: textKey('web.test.factor.help') },
  'test.enabled': { label: textKey('web.test.enabled.label'), help: textKey('web.test.enabled.help') },
  'test.encryption': { label: textKey('web.test.encryption.label'), help: textKey('web.test.encryption.help') },
  'test.days': { label: textKey('web.test.days.label'), help: textKey('web.test.days.help') },
  'test.digestAt': { label: textKey('web.test.digestAt.label'), help: textKey('web.test.digestAt.help') },
  'test.password': { label: textKey('web.test.password.label'), help: textKey('web.test.password.help') },
  'test.unknownEnum': { label: textKey('web.test.unknownEnum.label'), help: textKey('web.test.unknownEnum.help') },
  'test.unknownDay': { label: textKey('web.test.unknownDay.label'), help: textKey('web.test.unknownDay.help') },
};
const EXTRA_TEXTS = Object.fromEntries(Object.entries(NAMES).flatMap(([name, label]) => [
  [`web.test.${name}.label`, label], [`web.test.${name}.help`, `Help for ${label}.`]]));

/** The records `test.count` names in the tests of `choices`; without them it is a number. */
let choices: SettingEntriesOptions['choices'];
afterEach(() => {
  choices = undefined;
});

const TestPage = defineComponent({
  setup() {
    const settings = useSettingEntries({ include: (setting) => setting.key.startsWith('test.'), texts: TEXTS,
      applied: (answer) => applied.push(answer), ...(choices === undefined ? {} : { choices }) });
    onMounted(() => settings.load());
    return () => [h('h1', '–'), settings.loading.value ? h('p', '…') : h(SettingEntriesForm, { settings, legend: '–' })];
  },
});
const testFeature = defineFeature({ name: 'testSettings', routes: [
  { path: 'settings/stock', name: 'settingsStock', component: TestPage },
] });

/** `locked`: the settings the signed-in user may not change (`changeable: false`). */
async function open(locked: readonly string[] = []) {
  applied.length = 0;
  let settingsServer: SettingsServer | undefined;
  const app = await renderApp('/settings/stock', { user: withPermissions('SETTINGS_ADMIN'), features: [testFeature],
    before: (server) => {
      settingsServer = installSettingsServer(server, SETTINGS);
      settingsServer.secrets.set('test.password', 'old-secret');
      locked.forEach((key) => server.lockedSettings.add(key));
      server.extraTexts = { en: EXTRA_TEXTS, de: EXTRA_TEXTS };
    } });
  await onPage(() => screen.queryByRole('group', { name: '–' }));
  return { ...app, settings: settingsServer as SettingsServer, user: userEvent.setup() };
}

async function save(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.click(screen.getByRole('button', { name: 'Save' }));
  await settle();
}

describe('setting fields (FM-SET)', () => {
  it('W00.7: leaving while the settings are being saved waits for the answer; a refused save (400) then asks', async () => {
    for (const refused of [false, true]) {
      const { user, server, router, view } = await open();
      const original = server.handlerFor('PUT', '/api/v1/settings');
      let answer: () => void = () => undefined;
      server.on('PUT', '/api/v1/settings', (request) => new Promise<Response>((resolve) => {
        answer = () => resolve(refused ? problemResponse(400, 'VALIDATION_FAILED', 'Invalid.', {
          errors: [{ field: 'settings[0].value', code: 'INVALID', message: 'Invalid.' }] }) : original(request));
      }));
      await user.type(screen.getByRole('textbox', { name: 'Greeting' }), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(1));
      const leaving = router.push('/');
      await settle();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      expect(router.currentRoute.value.name).toBe('settingsStock');
      answer();
      if (refused) {
        await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
        await leaving;
        expect(router.currentRoute.value.name).toBe('settingsStock');
      } else {
        await leaving;
        expect(router.currentRoute.value.path).toBe('/');
        expect(screen.queryByRole('alertdialog')).toBeNull();
      }
      view.unmount();
    }
  });

  it('FM-SET: every value type is a field of its kind; changes are sent with the JSON type of the setting',
    async () => {
      const { user, settings } = await open();
      expect(screen.getByRole('textbox', { name: 'Greeting' })).toHaveValue('Hello');
      expect(screen.getByRole('textbox', { name: 'Count' })).toHaveValue('5');
      expect(screen.getByRole('textbox', { name: 'Factor' })).toHaveValue('1.5');
      expect(screen.getByRole('checkbox', { name: 'Enabled' })).not.toBeChecked();
      expect(screen.getByRole('combobox', { name: 'Encryption' })).toHaveDisplayValue('STARTTLS');
      expect(within(screen.getByRole('group', { name: 'Days' })).getByRole('checkbox', { name: 'Monday' }))
        .toBeChecked();
      expect(screen.getByLabelText('Digest at')).toHaveValue('07:00');
      expect(screen.getByText('Help for Count. Default: 3.')).toBeInTheDocument();

      await user.clear(screen.getByRole('textbox', { name: 'Greeting' }));
      await user.type(screen.getByRole('textbox', { name: 'Greeting' }), 'Hi there');
      await user.clear(screen.getByRole('textbox', { name: 'Count' }));
      await user.type(screen.getByRole('textbox', { name: 'Count' }), '7');
      await user.clear(screen.getByRole('textbox', { name: 'Factor' }));
      await user.type(screen.getByRole('textbox', { name: 'Factor' }), '2.25');
      await user.click(screen.getByRole('checkbox', { name: 'Enabled' }));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Encryption' }), 'SSL');
      await user.click(within(screen.getByRole('group', { name: 'Days' })).getByRole('checkbox', { name: 'Friday' }));
      await user.clear(screen.getByLabelText('Digest at'));
      await user.type(screen.getByLabelText('Digest at'), '08:15');
      await save(user);

      expect(await settings.putBodies()).toEqual([{ settings: [
        { key: 'test.greeting', value: 'Hi there' },
        { key: 'test.count', value: 7, version: 1 },
        { key: 'test.factor', value: 2.25 },
        { key: 'test.enabled', value: true },
        { key: 'test.encryption', value: 'SSL' },
        { key: 'test.days', value: ['MONDAY', 'FRIDAY'] },
        { key: 'test.digestAt', value: '08:15' },
      ] }]);
      expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
      expect(screen.getByRole('textbox', { name: 'Count' })).toHaveValue('7');
      expect(applied).toHaveLength(1);
      expect(applied[0]?.find((setting) => setting.key === 'test.count')).toMatchObject({ value: 7, version: 2 });
      expect(reportedMissingKeys()).toEqual(new Set());
    });

  /** 0 = none, two records, and whatever else is named. */
  const recordChoices = (named: readonly string[]) => {
    const known = [{ value: '0', label: 'None' }, { value: '3', label: 'Third' }, { value: '4', label: 'Fourth' }];
    return [...known, ...named.filter((id) => !known.some(({ value }) => value === id))
      .map((value) => ({ value, label: `Gone ${value}` }))];
  };

  it('W27.5, FM-SET: a setting that names a record is a choice of records, sent as a number, also in its default',
    async () => {
      choices = { 'test.count': recordChoices };
      const { user, settings } = await open();
      const field = screen.getByRole('combobox', { name: 'Count' });
      expect(screen.queryByRole('textbox', { name: 'Count' })).toBeNull();
      expect(field).toHaveDisplayValue('Gone 5'); // what it has stays named
      expect(screen.getByText('Help for Count. Default: Third.')).toBeInTheDocument();
      expect(screen.getByRole('textbox', { name: 'Factor' })).toBeInTheDocument(); // the others stay as they are
      await user.selectOptions(field, 'Fourth');
      await save(user);
      expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'test.count', value: 4, version: 1 }] }]);
      expect(within(screen.getByRole('combobox', { name: 'Count' })).queryByText('Gone 5')).toBeNull();
    });

  it('W27.5, FM-SET: a setting that names a record and may not be changed is shown by its name', async () => {
    choices = { 'test.count': recordChoices };
    await open(['test.count']);
    expect(screen.queryByRole('combobox', { name: 'Count' })).toBeNull();
    expect(screen.getByText('Gone 5')).toBeInTheDocument();
  });

  it('FM-SET: every type can be reset to its default', async () => {
    const { user, settings } = await open();
    await user.click(screen.getByRole('checkbox', { name: 'Enabled' }));
    await user.click(within(screen.getByRole('group', { name: 'Days' })).getByRole('checkbox', { name: 'Monday' }));
    for (const name of ['Count', 'Enabled', 'Days']) {
      await user.click(screen.getByRole('button', { name: `Reset to default: ${name}` }));
    }
    expect(screen.getByRole('textbox', { name: 'Count' })).toHaveValue('3');
    expect(screen.getByRole('checkbox', { name: 'Enabled' })).not.toBeChecked();
    expect(within(screen.getByRole('group', { name: 'Days' })).getByRole('checkbox', { name: 'Monday' })).toBeChecked();
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'test.count', value: null, version: 1 }] }]);
  });

  it('FM-SET: numbers that cannot be sent are refused at their field before saving', async () => {
    const { user, server } = await open();
    await user.clear(screen.getByRole('textbox', { name: 'Count' }));
    await user.type(screen.getByRole('textbox', { name: 'Count' }), '1.5');
    await user.clear(screen.getByRole('textbox', { name: 'Factor' }));
    await user.type(screen.getByRole('textbox', { name: 'Factor' }), 'abc');
    await save(user);
    expect(screen.getByText('Please enter a whole number.')).toBeInTheDocument();
    expect(screen.getByText('Please enter a number.')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Count' })).toHaveFocus();
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
  });

  it('FM-SET, W00.7: a number a JSON number would change is refused at its field, never rounded or sent', async () => {
    const { user, server } = await open();
    await user.clear(screen.getByRole('textbox', { name: 'Count' }));
    await user.type(screen.getByRole('textbox', { name: 'Count' }), '12345678901234567890');
    await user.clear(screen.getByRole('textbox', { name: 'Factor' }));
    await user.type(screen.getByRole('textbox', { name: 'Factor' }), '1.23456789012345678');
    await save(user);
    expect(screen.getByText('Please enter at most 15 digits before the decimal point.')).toBeInTheDocument();
    expect(screen.getByText(/^This number has too many digits to be stored exactly/)).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Count' })).toHaveFocus();
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
    expect(useNoticeStore().notices).toEqual([]); // nothing went to the global handler
  });

  it('FM-SET: a setting without texts or with an enum the web app does not know is not shown (never a raw key)',
    async () => {
      await open();
      expect(screen.queryByText(/test\.|web\.test|common\.enum|Unknown|HOLIDAY|DAYS/)).not.toBeInTheDocument();
      expect(screen.queryByDisplayValue('x')).not.toBeInTheDocument();
      expect(reportedMissingKeys()).toEqual(new Set());
    });

  it('Q-SEC-7: settings the user may not change are shown read-only and nothing can be saved', async () => {
    await open(SETTINGS.map((setting) => setting.key));
    const form = within(screen.getByRole('main'));
    expect(form.queryByRole('textbox')).not.toBeInTheDocument();
    expect(form.queryByRole('checkbox')).not.toBeInTheDocument();
    expect(form.queryByRole('button')).not.toBeInTheDocument();
    expect(screen.getByText('Count')).toBeInTheDocument();
    expect(screen.getByText('5')).toBeInTheDocument();
    expect(screen.getByText('No')).toBeInTheDocument();
    expect(screen.getByText('Monday')).toBeInTheDocument();
    expect(screen.getByText('Stored')).toBeInTheDocument();
  });

  it('M1-W0b (A3) W23, Q-SEC-7: the server says per setting who may change it; the others stay changeable', async () => {
    const { user, settings } = await open(['test.count', 'test.password']);
    expect(screen.queryByRole('textbox', { name: 'Count' })).toBeNull();
    expect(screen.getByText('5')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Change' })).toBeNull();
    await user.type(screen.getByRole('textbox', { name: 'Greeting' }), '!');
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'test.greeting', value: 'Hello!' }] }]);
  });

  it('M1-W0b (A3) FM-SET, API-C-6: a 409 that names an entry whose version is still the one sent shows the reason '
    + 'there; the input stays', async () => {
    const { user, server } = await open();
    server.on('PUT', '/api/v1/settings', () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.', { errors: [
      { field: 'settings[1].version', code: 'CONCURRENT_MODIFICATION', message: 'Saved by someone else just now.' }] }));
    await user.type(screen.getByRole('textbox', { name: 'Greeting' }), '!');
    await user.clear(screen.getByRole('textbox', { name: 'Count' }));
    await user.type(screen.getByRole('textbox', { name: 'Count' }), '7');
    await save(user);
    const count = screen.getByRole('textbox', { name: 'Count' });
    expect(count).toHaveAccessibleDescription(/Saved by someone else just now\./);
    expect(count).toHaveValue('7');
    expect(count).toHaveFocus();
    expect(screen.getByRole('textbox', { name: 'Greeting' })).not.toHaveAttribute('aria-invalid');
    expect(screen.getByText(/^Some settings were changed by someone else meanwhile/)).toBeInTheDocument();
  });

  it('M1-W0b (A3) FM-SET: a 422 that names an entry shows the reason there', async () => {
    const { user, server } = await open();
    server.on('PUT', '/api/v1/settings', () => problemResponse(422, 'BUSINESS_RULE_VIOLATED', 'Refused.', { errors: [
      { field: 'settings[0].value', code: 'BUSINESS_RULE_VIOLATED', message: 'Not while bookings are open.' }] }));
    await user.type(screen.getByRole('textbox', { name: 'Greeting' }), '!');
    await save(user);
    expect(screen.getByRole('textbox', { name: 'Greeting' }))
      .toHaveAccessibleDescription(/Not while bookings are open\./);
    expect(screen.getByRole('textbox', { name: 'Greeting' })).toHaveValue('Hello!');
  });
});

describe('secrets (W23.4, Q-SEC-9)', () => {
  function secretGroup(): HTMLElement {
    return screen.getByRole('group', { name: 'Mail password' });
  }

  it('W23.4, Q-SEC-9: a secret is never shown; leaving it alone sends nothing (the stored value stays)', async () => {
    const { user, settings, view } = await open();
    expect(within(secretGroup()).getByText('Stored')).toBeInTheDocument();
    expect(view.container.querySelector('input[type="password"]')).toBeNull();
    expect(view.container.innerHTML).not.toContain('old-secret');

    await user.clear(screen.getByRole('textbox', { name: 'Greeting' }));
    await user.type(screen.getByRole('textbox', { name: 'Greeting' }), 'Hi');
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'test.greeting', value: 'Hi' }] }]);
    expect(settings.secrets.get('test.password')).toBe('old-secret');
  });

  it('W23.4, Q-SEC-9: "Change" opens an input the browser does not fill; save sends it, then it is "stored" again',
    async () => {
      const { user, settings, router, view } = await open();
      await user.click(within(secretGroup()).getByRole('button', { name: 'Change' }));
      const input = screen.getByLabelText('New value for Mail password');
      expect(input).toHaveAttribute('type', 'password');
      expect(input).toHaveAttribute('autocomplete', 'new-password');
      await vi.waitFor(() => expect(input).toHaveFocus());
      await user.type(input, 'n3w-s3cret');
      await save(user);

      expect(await settings.putBodies()).toEqual([{ settings: [
        { key: 'test.password', value: 'n3w-s3cret', version: 2 }] }]);
      expect(settings.secrets.get('test.password')).toBe('n3w-s3cret');
      expect(within(secretGroup()).getByText('Stored')).toBeInTheDocument();
      expect(view.container.querySelector('input[type="password"]')).toBeNull();
      expect(view.container.innerHTML).not.toContain('n3w-s3cret');
      expect(router.currentRoute.value.fullPath).not.toContain('n3w');
      expect(JSON.stringify({ ...window.localStorage })).not.toContain('n3w');
    });

  it('W23.4: a change opened and abandoned sends nothing; an empty input keeps the secret too', async () => {
    const { user, server } = await open();
    await user.click(within(secretGroup()).getByRole('button', { name: 'Change' }));
    await user.type(screen.getByLabelText('New value for Mail password'), 'abc');
    await user.click(within(secretGroup()).getByRole('button', { name: 'Keep the stored value' }));
    await user.click(within(secretGroup()).getByRole('button', { name: 'Change' }));
    await save(user);
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
  });

  it('W23.4, Q-SEC-9, Q-UX-1: "Delete" asks, then sends null with the version; cancelling sends nothing', async () => {
    const { user, settings, server } = await open();
    await user.click(within(secretGroup()).getByRole('button', { name: 'Delete' }));
    const question = await screen.findByRole('alertdialog', { name: 'Delete the stored value?' });
    expect(within(question).getByText('The stored value of "Mail password" will be deleted at once.'))
      .toBeInTheDocument();
    await user.click(within(question).getByRole('button', { name: 'Keep' }));
    await settle();
    expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);

    await user.click(within(secretGroup()).getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(within(secretGroup()).getByText('Not stored')).toBeInTheDocument());
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'test.password', value: null, version: 2 }] }]);
    expect(settings.secrets.has('test.password')).toBe(false);
    expect(within(secretGroup()).queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    // M1-W0b (C2) Q-UX-1: the button is gone, its secret has the focus
    await settle();
    expect(secretGroup()).toHaveFocus();
    expect(within(secretGroup()).getByRole('button', { name: 'Enter' })).toBeInTheDocument();
  });

  it('W23.4: deleting a secret keeps the other unsaved changes of the page', async () => {
    const { user } = await open();
    await user.clear(screen.getByRole('textbox', { name: 'Greeting' }));
    await user.type(screen.getByRole('textbox', { name: 'Greeting' }), 'Kept');
    await user.click(within(secretGroup()).getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(within(secretGroup()).getByText('Not stored')).toBeInTheDocument());
    expect(screen.getByRole('textbox', { name: 'Greeting' })).toHaveValue('Kept');
  });

  it('M1-W0b (N7) FM-SET, Q-UX-1: after "discard" the first setting the user may change has the focus', async () => {
    const { user } = await open(['test.greeting']);
    const count = screen.getByRole('textbox', { name: 'Count' });
    await user.type(count, '1');
    await user.click(screen.getByRole('button', { name: 'Discard changes' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Count' })).toHaveFocus());
  });

  it('M1-W0b (N7) FM-SET, Q-UX-1: without a field to go to (only a secret can change) the heading has it', async () => {
    const { user } = await open(SETTINGS.map((setting) => setting.key).filter((key) => key !== 'test.password'));
    await user.click(within(screen.getByRole('group', { name: 'Mail password' })).getByRole('button', { name: 'Change' }));
    await user.keyboard('new-secret');
    await user.click(screen.getByRole('button', { name: 'Discard changes' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(document.activeElement?.tagName).toBe('H1'));
  });
});
