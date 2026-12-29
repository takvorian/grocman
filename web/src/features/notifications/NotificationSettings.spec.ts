import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { DEFAULT_REQUEST_TIMEOUT_MS, type MeResponse, type SettingResponse, type UserResponse } from '@/api';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage, pageBecomes, routeIs, titleShown } from '@/test/events';
import { problemResponse, testUser, withPermissions, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { expectBusyWithFocus, expectReady, holdAnswers, replace, type User } from '@/test/pageActions';
import { installMailRecipients, MAIL_RECIPIENTS } from '@/test/settings/notificationMails';
import {
  DELIVERY_FAILURES, installNotificationSettings, installTestMail, TEST_MAIL_PATH,
} from '@/test/settings/notificationSettings';
import type { SettingsServer, ValueCheck } from '@/test/settings/settingsServer';
import { shippedTexts } from '@/test/shippedTexts';
import { defaultState, user as userOf } from '@/test/usersServer';

const ADMIN = testUser({ email: 'alex@example.org', permissions: ['SETTINGS_ADMIN'] });
const PASSWORD = 'notifications.smtpPassword';
const STORED = { stored: true, version: 4 } as const;
/** A mail server that is set up, with a password. */
const CONFIGURED = {
  'notifications.smtpHost': { value: 'smtp.example.org', ...STORED },
  'notifications.senderAddress': { value: 'grocman@example.org', ...STORED },
  [PASSWORD]: STORED,
};

interface Options {
  settings?: Record<string, Partial<SettingResponse>>;
  me?: MeResponse;
  check?: ValueCheck;
  users?: UserResponse[];
  before?: (server: FakeServer) => void;
}

async function open({ settings = {}, me = ADMIN, check, users = [], before }: Options = {}) {
  let settingsServer: SettingsServer | undefined;
  const app = await renderApp('/settings/notifications', { user: me, before: (server) => {
    installMailRecipients(server, () => [...defaultState().users, userOf(4, 'former', { active: false }),
      userOf(5, 'moved', { active: false }), ...users]);
    settingsServer = installNotificationSettings(server, settings, check);
    installTestMail(server);
    before?.(server);
  } });
  await onPage(() => screen.queryByRole('group', { name: 'Mail server' }));
  return { ...app, settings: settingsServer as SettingsServer, user: userEvent.setup() };
}

const part = (name: string) => within(screen.getByRole('group', { name }));
const field = (name: string) => screen.getByRole('textbox', { name });
const box = (name: string) => screen.getByRole('checkbox', { name });
const secret = () => part('Password');
const testButton = () => screen.getByRole('button', { name: 'Send test mail' });

async function save(user: User): Promise<void> {
  await user.click(screen.getByRole('button', { name: 'Save' }));
  await settle();
}

describe('settings: notifications (W23.1, W23.2, FM-SET)', () => {
  it('W23.2, FM-SET: every setting in the groups of the sketch, with its default', async () => {
    await open();
    expect(await titleShown('Notifications')).toBeInTheDocument();
    const main = within(screen.getByRole('main'));
    expect(main.getAllByRole('group').map((group) => group.querySelector(':scope > legend')?.textContent.trim())
      .filter((legend) => legend !== undefined))
      .toEqual(['Mail server', 'Sender', 'Events', 'Delivery', 'Recipients', 'Recipients of mails']);
    expect(field('Mail server')).toHaveValue('');
    expect(field('Port')).toHaveValue('587');
    expect(screen.getByRole('combobox', { name: 'Encryption' })).toHaveDisplayValue('STARTTLS');
    expect(field('User name')).toHaveValue('');
    expect(secret().getByText('Not stored')).toBeInTheDocument();
    expect(field('Sender address')).toHaveValue('');
    expect(field('Sender name')).toHaveValue('GrocMan');
    expect(screen.getByLabelText('Daily mail at')).toHaveValue('07:00');
    expect(box('Report “To chill” also at once')).toBeChecked();
    expect(main.getByText('Time zone of the installation: Europe/Berlin. It is set under “General”.')).toBeInTheDocument();
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('D56 (a): a default of the environment is shown as the default, a stored value can be reset to it', async () => {
    const { user, settings } = await open({ settings: {
      'notifications.smtpHost': { defaultValue: 'mailpit', value: 'smtp.example.org', stored: true, version: 2 } } });
    expect(field('Mail server')).toHaveAccessibleDescription(/Default: mailpit\.$/);
    await user.click(screen.getByRole('button', { name: 'Reset to default: Mail server' }));
    expect(field('Mail server')).toHaveValue('mailpit');
    expect(field('Mail server')).toHaveFocus(); // Q-UX-1: its button is gone
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.smtpHost', value: null, version: 2 }] }]);
  });

  it('W23.2, FM-SET: values of every kind are saved together, each with its version', async () => {
    const { user, settings } = await open({ settings: { 'notifications.senderName': { value: 'Home', ...STORED } } });
    await user.type(field('Mail server'), 'smtp.example.org');
    await replace(user, field('Port'), '465');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Encryption' }), 'TLS');
    await user.type(field('User name'), 'grocman');
    await user.click(secret().getByRole('button', { name: 'Enter' }));
    await user.type(screen.getByLabelText('New value for Password'), 's3cret');
    await user.type(field('Sender address'), 'grocman@example.org');
    await replace(user, field('Sender name'), 'Kitchen');
    await user.click(box('Expired: App'));
    await user.clear(screen.getByLabelText('Daily mail at'));
    await user.type(screen.getByLabelText('Daily mail at'), '06:30');
    await user.click(box('Report “To chill” also at once'));
    await user.click(box('family Example'));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.smtpHost', value: 'smtp.example.org' },
      { key: 'notifications.smtpPort', value: 465 },
      { key: 'notifications.smtpSecurity', value: 'TLS' },
      { key: 'notifications.smtpUsername', value: 'grocman' },
      { key: PASSWORD, value: 's3cret' },
      { key: 'notifications.senderAddress', value: 'grocman@example.org' },
      { key: 'notifications.senderName', value: 'Kitchen', version: 4 },
      { key: 'notifications.expiredChannels', value: ['UI', 'EMAIL', 'APP'] },
      { key: 'notifications.dailyMailTime', value: '06:30' },
      { key: 'notifications.toChillAtOnce', value: false },
      { key: 'notifications.mailRecipients', value: '2' },
    ] }]);
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
    expect(settings.secrets.get(PASSWORD)).toBe('s3cret');
    expect(secret().getByText('Stored')).toBeInTheDocument();
  });

  it('FM-SET: a value the server refuses is shown at its setting', async () => {
    const { user } = await open({ check: (key) => (key === 'notifications.smtpHost'
      ? { code: 'HOST_NAME_INVALID', message: 'Only the name.' } : undefined) });
    await user.type(field('Mail server'), 'smtp://example.org');
    await save(user);
    expect(field('Mail server')).toHaveAccessibleDescription(/Only the name\./);
    expect(field('Mail server')).toHaveFocus();
  });

  it('Q-SEC-7: a setting the user may not change is only shown, its row in the table too', async () => {
    const { user, settings } = await open({ before: (server) => {
      for (const key of ['notifications.smtpHost', 'notifications.expiredChannels', 'notifications.mailRecipients']) {
        server.lockedSettings.add(key);
      }
    }, settings: { ...CONFIGURED, 'notifications.mailRecipients': { value: '2', ...STORED } } });
    expect(screen.queryByRole('textbox', { name: 'Mail server' })).toBeNull();
    expect(screen.getByText('smtp.example.org')).toBeInTheDocument();
    expect(within(screen.getByRole('row', { name: /^Expired/ })).getAllByRole('cell').map((cell) => cell.textContent.trim()))
      .toEqual(['Yes', 'Yes', 'No']);
    expect(screen.getByText('family Example')).toBeInTheDocument();
    await user.click(box('To chill: App'));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.toChillChannels', value: ['UI', 'EMAIL'] }] }]);
  });

  it('W23.1, Q-SEC-7: without SETTINGS_ADMIN there is no tab and no page', async () => {
    await renderApp('/settings/notifications', { user: withPermissions('USER_ADMIN') });
    expect(screen.queryByRole('group', { name: 'Mail server' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'Notifications' })).toBeNull();
  });

  it('W00.7: leaving with unsaved changes asks', async () => {
    const { user, router } = await open();
    await user.type(field('Sender address'), 'a@example.org');
    void router.push('/settings/stock');
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('settingsNotifications');
    void router.push('/settings/stock');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await routeIs(router, (route) => expect(route.name).toBe('settingsStock'));
  });

  it('W00.7: settings that cannot be loaded: no groups, no test mail, but "try again" with the focus in the first field',
    async () => {
      let fails = true;
      const app = await renderApp('/settings/notifications', { user: ADMIN, before: (server) => {
        installMailRecipients(server, () => defaultState().users);
        installNotificationSettings(server);
        const answer = server.handlerFor('GET', '/api/v1/settings');
        server.on('GET', '/api/v1/settings', (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.')
          : answer(request)));
      } });
      expect(await screen.findByText('The settings could not be loaded.')).toBeInTheDocument();
      const main = within(screen.getByRole('main'));
      expect(main.queryByRole('group')).toBeNull();
      expect(main.queryByRole('table')).toBeNull();
      expect(main.queryByRole('button', { name: 'Send test mail' })).toBeNull();
      expect(app.notices.notices).toEqual([]);
      fails = false;
      await userEvent.setup().click(main.getByRole('button', { name: 'Try again' }));
      await pageBecomes(() => expect(field('Mail server')).toHaveFocus());
      expect(main.queryByRole('button', { name: 'Try again' })).toBeNull();
    });

  it('FM-S-3: the lead times are named where they are set', async () => {
    await open();
    expect(part('Events').getByRole('link')).toHaveAttribute('href', '/settings/stock');
  });
});

describe('channels per event (W23.2, FM-N-2)', () => {
  it('FM-N-2: a table of events and channels; a change sends the channels of that event only', async () => {
    const { user, settings } = await open();
    const table = within(screen.getByRole('table', { name: 'Events' }));
    expect(table.getAllByRole('columnheader').map((head) => head.textContent.trim())).toEqual(['Event', 'Web', 'E-mail', 'App']);
    expect(table.getAllByRole('rowheader').map((head) => head.getAttribute('aria-labelledby'))
      .map((id) => document.getElementById(id ?? '')?.textContent))
      .toEqual(['To chill', 'Expiring soon', 'Expired', 'Below minimum stock', 'Ingredients without product']);
    expect(box('Below minimum stock: Web')).toBeChecked();
    expect(box('Below minimum stock: E-mail')).not.toBeChecked();
    await user.click(box('Below minimum stock: App'));
    await user.click(box('Below minimum stock: Web'));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.belowMinChannels', value: ['APP'] }] }]);
  });

  it('FM-N-2: an event without any channel; back to the default with the focus in its row', async () => {
    const { user, settings } = await open();
    await user.click(box('Below minimum stock: Web'));
    await save(user);
    expect((await settings.putBodies())[0]).toEqual({ settings: [{ key: 'notifications.belowMinChannels', value: [] }] });
    await user.click(screen.getByRole('button', { name: 'Reset to default: Below minimum stock' }));
    expect(box('Below minimum stock: Web')).toBeChecked();
    expect(box('Below minimum stock: Web')).toHaveFocus();
    await save(user);
    expect((await settings.putBodies())[1]).toEqual({ settings: [
      { key: 'notifications.belowMinChannels', value: null, version: 0 }] });
  });

  it('API-C-6: a row changed elsewhere shows the current channels with the reason at its boxes', async () => {
    const { user, settings } = await open();
    await user.click(box('Expired: App'));
    settings.changeElsewhere('notifications.expiredChannels', ['EMAIL']);
    await save(user);
    expect(box('Expired: Web')).not.toBeChecked();
    expect(box('Expired: Web')).toHaveAccessibleDescription(/^Someone else changed this setting meanwhile/);
    expect(box('Expired: Web')).toHaveAttribute('aria-invalid', 'true');
    expect(box('Expired: Web')).toHaveFocus();
  });
});

describe('the mail password (W23.4, Q-SEC-9, D56 (b))', () => {
  const NOTE = /^You are changing where the stored value is sent/;

  it('D56 (b): changing the server asks for the password at once; saving without it is refused before it is sent',
    async () => {
      const { user, settings, server } = await open({ settings: CONFIGURED });
      expect(screen.queryByText(NOTE)).toBeNull();
      await replace(user, field('Port'), '2525');
      expect(screen.getByText(NOTE)).toBeInTheDocument();
      await save(user);
      expect(server.requestsTo('PUT', '/api/v1/settings')).toHaveLength(0);
      const input = screen.getByLabelText('New value for Password');
      expect(input).toHaveFocus();
      expect(input).toHaveAccessibleDescription(/Please enter the value again, or delete it when saving\./);
      await user.type(input, 'n3w');
      await save(user);
      expect(await settings.putBodies()).toEqual([{ settings: [
        { key: 'notifications.smtpPort', value: 2525 }, { key: PASSWORD, value: 'n3w', version: 4 }] }]);
      expect(settings.secrets.get(PASSWORD)).toBe('n3w');
      expect(screen.queryByText(NOTE)).toBeNull();
    });

  it('Q-SEC-9, D56 (b): what the password is bound to is what the server says, not the page', async () => {
    const { user, settings } = await open({ settings: { ...CONFIGURED,
      [PASSWORD]: { ...STORED, destinationKeys: ['notifications.smtpUsername'] } } });
    await replace(user, field('Port'), '2525');
    expect(screen.queryByText(NOTE)).toBeNull();
    await user.type(field('User name'), 'alex');
    expect(screen.getByText(NOTE)).toBeInTheDocument();
    await save(user);
    expect(await settings.putBodies()).toEqual([]);
    expect(screen.getByLabelText('New value for Password')).toHaveFocus();
  });

  it('D56 (b): the old server typed back after a refused save: the opened field asks for nothing any more', async () => {
    const { user } = await open({ settings: CONFIGURED });
    await replace(user, field('Port'), '2525');
    await save(user);
    expect(screen.getByLabelText('New value for Password')).toHaveAttribute('aria-invalid', 'true');
    await replace(user, field('Port'), '587');
    expect(screen.queryByText(NOTE)).toBeNull();
    expect(screen.queryByText('Please enter the value again, or delete it when saving.')).toBeNull();
    expect(screen.getByLabelText('New value for Password')).not.toHaveAttribute('aria-invalid', 'true');
    await replace(user, field('Port'), '2525');
    await save(user);
    await user.click(screen.getByRole('button', { name: 'Reset to default: Port' })); // the other way back
    expect(screen.queryByText('Please enter the value again, or delete it when saving.')).toBeNull();
  });

  it('D56 (b): the password can be deleted together with the change, and kept after all', async () => {
    const { user, settings } = await open({ settings: CONFIGURED });
    await user.selectOptions(screen.getByRole('combobox', { name: 'Encryption' }), 'TLS');
    await user.click(secret().getByRole('button', { name: 'Delete when saving' }));
    expect(secret().getByText('Will be deleted when you save.')).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Password' })).toHaveFocus(); // Q-UX-1: the button is gone
    await user.selectOptions(screen.getByRole('combobox', { name: 'Encryption' }), 'STARTTLS');
    await user.click(secret().getByRole('button', { name: 'Keep the stored value' }));
    expect(screen.getByRole('group', { name: 'Password' })).toHaveFocus(); // Q-UX-1
    expect(screen.getByRole('button', { name: 'Discard changes' })).toBeDisabled();

    await user.selectOptions(screen.getByRole('combobox', { name: 'Encryption' }), 'TLS');
    await user.click(secret().getByRole('button', { name: 'Change' }));
    await user.click(secret().getByRole('button', { name: 'Delete when saving' }));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.smtpSecurity', value: 'TLS' }, { key: PASSWORD, value: null, version: 4 }] }]);
    expect(secret().getByText('Not stored')).toBeInTheDocument();
  });

  it('D56 (b): the server typed back, or another user name, asks for nothing', async () => {
    const { user, settings } = await open({ settings: CONFIGURED });
    await user.type(field('Mail server'), 'x');
    expect(screen.getByText(NOTE)).toBeInTheDocument();
    await user.type(field('Mail server'), '{Backspace}');
    expect(screen.queryByText(NOTE)).toBeNull();
    await user.type(field('User name'), 'alex');
    expect(screen.queryByText(NOTE)).toBeNull();
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'notifications.smtpUsername', value: 'alex' }] }]);
  });

  it('D56 (b): a password stored meanwhile: the refusal stands at the server, and the page now asks for it', async () => {
    const { user, settings } = await open();
    settings.changeElsewhere(PASSWORD, 'from-elsewhere');
    await user.type(field('Mail server'), 'smtp.example.org');
    await save(user);
    expect(field('Mail server')).toHaveAccessibleDescription(/the stored password would be sent to another server/);
    expect(field('Mail server')).toHaveValue('smtp.example.org');
    expect(field('Mail server')).toHaveFocus();
    expect(secret().getByText('Stored')).toBeInTheDocument();
    expect(screen.getByText(NOTE)).toBeInTheDocument();
    await user.click(secret().getByRole('button', { name: 'Change' }));
    await user.type(screen.getByLabelText('New value for Password'), 'mine');
    await save(user);
    expect((await settings.putBodies())[1]).toEqual({ settings: [
      { key: 'notifications.smtpHost', value: 'smtp.example.org' }, { key: PASSWORD, value: 'mine', version: 0 }] });
    expect(await screen.findByText('The settings have been saved.')).toBeInTheDocument();
  });

  it('D56 (b): a refusal although the settings cannot be read again stays at the server', async () => {
    const { user, settings, server } = await open();
    settings.changeElsewhere(PASSWORD, 'from-elsewhere');
    server.on('GET', '/api/v1/settings', () => problemResponse(500, 'INTERNAL', 'Broken.'));
    await user.type(field('Mail server'), 'smtp.example.org');
    await save(user);
    expect(field('Mail server')).toHaveAccessibleDescription(/the stored password would be sent to another server/);
  });

  it('D56 (b), API-C-6: another server saved elsewhere at the same time refuses a password typed for the old one',
    async () => {
      const { user, settings } = await open({ settings: CONFIGURED });
      await user.click(secret().getByRole('button', { name: 'Change' }));
      await user.type(screen.getByLabelText('New value for Password'), 'typed');
      settings.changeElsewhere('notifications.smtpHost', 'other.example.org');
      await save(user);
      expect(secret().getByText(/^Someone else changed this secret or where it is sent meanwhile/)).toBeInTheDocument();
      expect(secret().getByText('Stored')).toBeInTheDocument();
      expect(field('Mail server')).toHaveValue('other.example.org');
      expect(document.activeElement).not.toBe(document.body);
      expect(settings.secrets.has(PASSWORD)).toBe(false);
    });

  it('W23.4, API-C-6: a deletion refused because of a change elsewhere speaks of deleting, not of entering', async () => {
    const { user, settings } = await open({ settings: CONFIGURED });
    settings.changeElsewhere(PASSWORD, 'from-elsewhere');
    await user.click(secret().getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await secret().findByText(/nothing was deleted\. .+ then delete it again/)).toBeInTheDocument();
    expect(secret().queryByText(/enter it again if/)).toBeNull();
    expect(settings.secrets.get(PASSWORD)).toBe('from-elsewhere');
  });

  it('W23.4: the stored password alone can be deleted at once', async () => {
    const { user, settings } = await open({ settings: CONFIGURED });
    await user.click(secret().getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await pageBecomes(() => expect(secret().getByText('Not stored')).toBeInTheDocument());
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: PASSWORD, value: null, version: 4 }] }]);
  });
});

describe('test mail (W23.2, D56 (g))', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('W23.2: waits longer than for other requests: a hanging mail server takes the backend 25 seconds', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    const held = holdAnswers('POST', TEST_MAIL_PATH);
    const { user, server } = await open({ settings: CONFIGURED, before: held.before });
    await user.click(testButton());
    await vi.waitFor(() => expect(server.requestsTo('POST', TEST_MAIL_PATH)).toHaveLength(1));
    await vi.advanceTimersByTimeAsync(DEFAULT_REQUEST_TIMEOUT_MS + 5000);
    expectBusyWithFocus(testButton());
    held.open();
    expect(await screen.findByText('The test mail was sent to alex@example.org.')).toBeInTheDocument();
  });

  it('W23.2: sends it to the own address; the button is busy meanwhile and keeps the focus', async () => {
    const held = holdAnswers('POST', TEST_MAIL_PATH);
    const { user, server } = await open({ settings: CONFIGURED, before: held.before });
    await user.click(testButton());
    expectBusyWithFocus(testButton());
    expect(screen.getByText(/^The test mail is being sent/)).toBeInTheDocument();
    await user.click(testButton());
    held.open();
    const sent = await screen.findByText('The test mail was sent to alex@example.org.');
    expect(sent.closest('[role="alert"]')).toBeNull(); // no failure: read when the screen reader is idle
    expect(sent.closest('[role="status"]')).toHaveAttribute('aria-live', 'polite');
    expectReady(testButton());
    expect(testButton()).toHaveFocus();
    expect(server.requestsTo('POST', TEST_MAIL_PATH)).toHaveLength(1);
  });

  it.each<[string, Options]>([
    ['MAIL_NOT_CONFIGURED', {}],
    ['MAIL_ADDRESS_MISSING', { settings: CONFIGURED, me: testUser({ permissions: ['SETTINGS_ADMIN'] }) }],
    ...DELIVERY_FAILURES.map((failure): [string, Options] => [failure,
      { settings: CONFIGURED, before: (server) => installTestMail(server, failure) }]),
  ])('D56 (g): %s is said in words, in English and in German', async (failure, options) => {
    const { user, server } = await open(options);
    await user.click(testButton());
    const reason = await screen.findByText(shippedTexts('en').get(`server.error.${failure}`) ?? '');
    expect(reason.closest('[role="alert"]')).not.toBeNull();
    await switchLanguage(server, user, 'Deutsch');
    // Q-I18N-3: the English reason does not stay on a German page
    expect(screen.queryByText(shippedTexts('en').get(`server.error.${failure}`) ?? '')).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Testmail senden' }));
    expect(await screen.findByText(shippedTexts('de').get(`server.error.${failure}`) ?? '')).toBeInTheDocument();
  });

  it('W23.2: with unsaved mail settings the page says that they are not tested; other changes do not matter', async () => {
    const { user } = await open({ settings: CONFIGURED });
    await user.click(box('Expired: App'));
    expect(testButton()).toHaveAccessibleDescription(/uses the saved settings\.$/);
    await user.type(field('User name'), 'alex');
    expect(testButton()).toHaveAccessibleDescription(/^You have unsaved changes to the mail settings/);
    await user.click(testButton());
    expect(await screen.findByText('The test mail was sent to alex@example.org.')).toBeInTheDocument();
    expect(field('User name')).toHaveValue('alex');
    await save(user);
    // the result was that of the settings before
    expect(screen.queryByText('The test mail was sent to alex@example.org.')).toBeNull();
    expect(testButton()).toHaveAccessibleDescription(/uses the saved settings\.$/);
  });

  it.each(['Sender address', 'Sender name'])('W23.2: an unsaved change of "%s" is not tested either', async (name) => {
    const { user } = await open({ settings: CONFIGURED });
    await user.type(field(name), 'x');
    expect(testButton()).toHaveAccessibleDescription(/^You have unsaved changes to the mail settings/);
  });

  it('W23.2: settings saved while it runs: the result is not shown as theirs', async () => {
    const held = holdAnswers('POST', TEST_MAIL_PATH);
    const { user } = await open({ settings: CONFIGURED, before: held.before });
    await user.click(testButton());
    await user.type(field('User name'), 'alex');
    await save(user);
    held.open();
    expect(await screen.findByText(/^The mail settings were changed while the test mail was being sent/))
      .toBeInTheDocument();
  });

  it('W23.2, W00.7: leaving while it runs neither asks nor reports anything later', async () => {
    const held = holdAnswers('POST', TEST_MAIL_PATH);
    const { user, router, server, notices } = await open({ settings: CONFIGURED, before: held.before });
    await user.click(testButton());
    await vi.waitFor(() => expect(server.requestsTo('POST', TEST_MAIL_PATH)).toHaveLength(1));
    await router.push('/settings/stock');
    expect(router.currentRoute.value.name).toBe('settingsStock');
    held.open();
    await settle();
    expect(server.requestsTo('POST', TEST_MAIL_PATH)[0]?.signal.aborted).toBe(true);
    expect(notices.notices).toEqual([]);
  });

  it('W23.2: any other failure goes to the global handler, and it can be sent again', async () => {
    const { user, notices } = await open({ before: (server) => server.on('POST', TEST_MAIL_PATH,
      () => problemResponse(500, 'INTERNAL', 'Broken.')) });
    await user.click(testButton());
    await pageBecomes(() => expect(notices.notices).toHaveLength(1));
    expectReady(testButton());
  });
});

describe('recipients (W23.2, FM-N-2, D56 (e))', () => {
  const NAMED = { 'notifications.mailRecipients': { value: '3,4,17', ...STORED } };
  const boxes = () => part('Recipients of mails').getAllByRole('checkbox')
    .map((entry) => [entry.closest('label')?.textContent.trim(), (entry as HTMLInputElement).checked]);

  it('FM-N-2: users by name; inactive, deleted and without address are marked; ids are sent in one order', async () => {
    const { user, settings } = await open({ settings: NAMED });
    expect(boxes()).toEqual([
      ['admin Example', false],
      ['family Example', false],
      ['former Example – inactive, receives no mails', true],
      ['mealplan Example – no e-mail address, receives no mails', true],
      ['Deleted user (number 17) – receives no mails', true],
    ]);
    await user.click(box('Deleted user (number 17) – receives no mails'));
    await user.click(box('admin Example'));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [
      { key: 'notifications.mailRecipients', value: '1,3,4', version: 4 }] }]);
    expect(screen.queryByText(/^Deleted user/)).toBeNull();
  });

  it('FM-N-2: an inactive user who is no recipient is not offered', async () => {
    await open({ settings: NAMED });
    expect(boxes().map(([label]) => label).filter((label) => String(label).startsWith('moved'))).toEqual([]);
  });

  it('FM-N-2: choosing and taking back is no change', async () => {
    const { user } = await open({ settings: NAMED });
    await user.click(box('former Example – inactive, receives no mails'));
    await user.click(box('former Example – inactive, receives no mails'));
    expect(screen.getByRole('button', { name: 'Discard changes' })).toBeDisabled();
  });

  it('W23.2, D69 (e): names come from the choices for SETTINGS_ADMIN; the administration of users is not asked', async () => {
    const { server } = await open({ settings: NAMED });
    expect(server.requestsTo('GET', MAIL_RECIPIENTS)).toHaveLength(1);
    expect(server.requestsTo('GET', '/api/v1/users')).toHaveLength(0);
    expect(document.body.textContent).not.toMatch(/admin@example\.org|mealplan@example\.org/);
  });

  it('FM-N-2: users of one name are told apart by their numbers', async () => {
    const { user, settings } = await open({ users: [userOf(8, 'anna', { displayName: 'Anna' }),
      userOf(9, 'anna2', { displayName: 'Anna', email: undefined })] });
    expect(boxes().slice(1, 3)).toEqual([['Anna (user number 8)', false],
      ['Anna (user number 9) – no e-mail address, receives no mails', false]]);
    await user.click(box('Anna (user number 8)'));
    await save(user);
    expect(await settings.putBodies()).toEqual([{ settings: [{ key: 'notifications.mailRecipients', value: '8' }] }]);
  });

  it('Q-I18N-3: says in German who gets no mails', async () => {
    const { user, server } = await open({ settings: NAMED });
    await switchLanguage(server, user, 'Deutsch');
    expect(box('former Example – inaktiv, erhält keine E-Mails')).toBeChecked();
    expect(box('mealplan Example – keine E-Mail-Adresse, erhält keine E-Mails')).toBeChecked();
    expect(box('Gelöschter Benutzer (Nummer 17) – erhält keine E-Mails')).toBeChecked();
  });

  it('W00.7: users that cannot be loaded do not block the page; trying again names them', async () => {
    let fails = true;
    const { user } = await open({ settings: NAMED, before: (server) => {
      const answer = server.handlerFor('GET', MAIL_RECIPIENTS);
      server.on('GET', MAIL_RECIPIENTS, (request) => (fails ? problemResponse(500, 'INTERNAL', 'Broken.') : answer(request)));
    } });
    expect(screen.getByText('The users to choose from could not be loaded.')).toBeInTheDocument();
    expect(boxes()).toEqual([['Alex Example', false], ['User number 3', true], ['User number 4', true], ['User number 17', true]]);
    await user.type(field('Mail server'), 'kept');
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(box('Deleted user (number 17) – receives no mails')).toBeChecked());
    expect(field('Mail server')).toHaveValue('kept');
    expect(document.activeElement).toHaveAttribute('id', 'setting-notifications-mailRecipients');
  });
});
