import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { MeResponse, SettingResponse } from '@/api';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage } from '@/test/events';
import { problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, type User } from '@/test/pageActions';
import { installNotificationSettings, ownSettings } from '@/test/settings/notificationSettings';
import { installOwnSettingsServer, type SettingsServer } from '@/test/settings/settingsServer';
import { installTokenEndpoints } from '@/test/usersServer';

const KEY = 'user.unsubscribedNotifications';
const ME = testUser({ email: 'alex@example.org' });
const ADMINISTRATOR = testUser({ email: 'alex@example.org', permissions: ['SETTINGS_ADMIN'] });

async function open({ me = ME, unsubscribed, recipients = '', before }: { me?: MeResponse;
  unsubscribed?: Partial<SettingResponse>; recipients?: string; before?: (server: FakeServer) => void } = {}) {
  let own: Pick<SettingsServer, 'changeElsewhere' | 'putBodies'> | undefined;
  const app = await renderApp('/profile', { user: me, before: (server) => {
    installTokenEndpoints(server, /^\/api\/v1\/me\/tokens$/, /^\/api\/v1\/me\/tokens\/(\d+)$/, new Map());
    installNotificationSettings(server, { 'notifications.mailRecipients': { value: recipients, stored: true } });
    if (!me.permissions.includes('SETTINGS_ADMIN')) {
      // as the server: the mail settings are for SETTINGS_ADMIN only
      server.settings = server.settings.filter(({ key }) => !key.startsWith('notifications.'));
    }
    own = installOwnSettingsServer(server, ownSettings(unsubscribed));
    before?.(server);
  } });
  await onPage(() => screen.queryByRole('group', { name: 'Notify me about' }));
  return { ...app, own: own as Pick<SettingsServer, 'changeElsewhere' | 'putBodies'>, user: userEvent.setup() };
}

const section = () => within(screen.getByRole('region', { name: 'Notifications' }));
const wanted = () => section().getAllByRole('checkbox').filter((entry) => (entry as HTMLInputElement).checked)
  .map((entry) => entry.closest('label')?.textContent.trim());

async function save(user: User): Promise<void> {
  await user.click(section().getByRole('button', { name: 'Save' }));
  await settle();
}

describe('profile: notifications (W23.5, FM-N-2)', () => {
  it('W23.5, D56 (e): asks what is wanted and stores what is not', async () => {
    const { own, user } = await open({ unsubscribed: { value: ['EXPIRED'], stored: true, version: 2 } });
    expect(wanted()).toEqual(['To chill', 'Expiring soon', 'Below minimum stock', 'Ingredients without product']);
    expect(section().getByText(/^This applies everywhere: in the web app, by e-mail and in the Android app/))
      .toBeInTheDocument();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    await user.click(section().getByRole('checkbox', { name: 'Below minimum stock' }));
    await save(user);
    expect(await own.putBodies()).toEqual([{ settings: [{ key: KEY, value: ['TO_CHILL', 'BELOW_MIN'], version: 2 }] }]);
    expect(section().getByText('The settings have been saved.')).toBeInTheDocument();
    expect(wanted()).toEqual(['Expiring soon', 'Expired', 'Ingredients without product']);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W23.5: by default everything is wanted; a choice can be reset to that', async () => {
    const { own, user } = await open({ unsubscribed: { value: ['EXPIRED'], stored: true, version: 0 } });
    await user.click(section().getByRole('button', { name: 'Reset to default: Notify me about' }));
    expect(wanted()).toHaveLength(5);
    expect(section().getByRole('checkbox', { name: 'To chill' })).toHaveFocus();
    await save(user);
    expect(await own.putBodies()).toEqual([{ settings: [{ key: KEY, value: null, version: 0 }] }]);
  });

  it('API-C-6: changed in another browser meanwhile: the current choice with the reason', async () => {
    const { own, user } = await open();
    await user.click(section().getByRole('checkbox', { name: 'To chill' }));
    own.changeElsewhere(KEY, ['EXPIRING']);
    await save(user);
    expect(section().getByText(/^Someone else changed this setting meanwhile/)).toBeInTheDocument();
    expect(wanted()).toEqual(['To chill', 'Expired', 'Below minimum stock', 'Ingredients without product']);
    expect(section().getByRole('checkbox', { name: 'To chill' })).toHaveFocus();
  });

  it('W23.5: who may not read the recipients learns only that an administrator chooses them', async () => {
    const { server } = await open({ recipients: '1' });
    const before = server.requestsTo('GET', '/api/v1/settings').length;
    expect(section().getByText('You receive mails only if an administrator has chosen you as a recipient.'))
      .toBeInTheDocument();
    expect(before).toBe(1); // that of the preferences
  });

  it('W23.5: an administrator is told whether the own user is a recipient', async () => {
    const { view } = await open({ me: ADMINISTRATOR, recipients: '1,2' });
    expect(await section().findByText('You are among the recipients of mails.')).toBeInTheDocument();
    view.unmount();
    await open({ me: ADMINISTRATOR, recipients: '11,2' });
    expect(await section().findByText(/^You are not among the recipients of mails/)).toBeInTheDocument();
  });

  it('W23.5: until it is known whether an administrator is a recipient nothing is said about it', async () => {
    const held = holdAnswers('GET', '/api/v1/settings');
    let isHeld = false;
    await open({ me: ADMINISTRATOR, recipients: '1', before: (server) => {
      const answer = server.handlerFor('GET', '/api/v1/settings');
      held.before(server);
      const later = server.handlerFor('GET', '/api/v1/settings');
      // the first reading is that of the preferences at the start
      server.on('GET', '/api/v1/settings', (request) => {
        const respond = isHeld ? later : answer;
        isHeld = true;
        return respond(request);
      });
    } });
    expect(section().queryByText(/receive mails|recipient/)).toBeNull();
    held.open();
    expect(await section().findByText('You are among the recipients of mails.')).toBeInTheDocument();
  });

  it('W23.5: an administrator whose reading failed gets the sentence that is true for everybody', async () => {
    let readings = 0;
    await open({ me: ADMINISTRATOR, recipients: '1', before: (server) => {
      const answer = server.handlerFor('GET', '/api/v1/settings');
      server.on('GET', '/api/v1/settings', (request) => {
        readings += 1;
        return readings === 1 ? answer(request) : problemResponse(500, 'INTERNAL', 'Broken.');
      });
    } });
    expect(await section().findByText('You receive mails only if an administrator has chosen you as a recipient.'))
      .toBeInTheDocument();
  });

  it('W23.5: without an e-mail address no mails, whoever is a recipient', async () => {
    await open({ me: testUser(), recipients: '1' });
    expect(section().getByText(/^You have no e-mail address, so you receive no mails/)).toBeInTheDocument();
  });

  it('W00.7: leaving with an unsaved choice asks', async () => {
    const { user, router } = await open();
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    void router.push('/');
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.name).toBe('profile');
  });

  it('Q-I18N-3: follows a language switch and keeps the choice', async () => {
    const { user, server } = await open();
    await user.click(section().getByRole('checkbox', { name: 'Expired' }));
    await switchLanguage(server, user, 'Deutsch', within(screen.getAllByRole('banner')[0] as HTMLElement));
    const german = await onPage(() => screen.queryByRole('group', { name: 'Benachrichtigen Sie mich über' }));
    expect(within(german).getByRole('checkbox', { name: 'Abgelaufen' })).not.toBeChecked();
  });

  it('W23.5: a failure of reading the own settings leaves the rest of the profile', async () => {
    await renderApp('/profile', { user: ME, before: (server) => server.on('GET', '/api/v1/me/settings',
      () => problemResponse(500, 'INTERNAL', 'Broken.')) });
    await onPage(() => screen.queryByRole('region', { name: 'Notifications' }));
    expect(await section().findByText('The settings could not be loaded.')).toBeInTheDocument();
    expect(section().getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(section().queryByRole('group')).toBeNull();
    expect(section().queryByRole('button', { name: 'Save' })).toBeNull();
    expect(screen.getByRole('region', { name: 'Personal data' })).toBeInTheDocument();
  });
});
