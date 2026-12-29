import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { DailyMailPreviewResponse, MeResponse, SettingResponse } from '@/api';
import { reportedMissingKeys } from '@/shared/i18n';
import { renderApp, settle } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { jsonResponse, problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { expectBusyWithFocus, expectReady, holdAnswers } from '@/test/pageActions';
import { DAILY_MAIL_PREVIEW, installDailyMailPreview, installMailRecipients } from '@/test/settings/notificationMails';
import { installNotificationSettings, ownSettings } from '@/test/settings/notificationSettings';
import { installOwnSettingsServer } from '@/test/settings/settingsServer';
import { defaultState } from '@/test/usersServer';

const ADMIN = testUser({ email: 'alex@example.org', permissions: ['SETTINGS_ADMIN'] });
const STORED = { stored: true, version: 4 } as const;
const CONFIGURED = {
  'notifications.smtpHost': { value: 'smtp.example.org', ...STORED },
  'notifications.senderAddress': { value: 'grocman@example.org', ...STORED },
  'notifications.mailRecipients': { value: '1', ...STORED },
};
const MAIL = { language: 'de', subject: 'GrocMan: <b>Hinweise</b>',
  paragraphs: [['Abgelaufen:', 'Milch: 1 l, Kühlschrank'], ['Sie erhalten diese E-Mail als Empfänger.']] };

interface Options {
  settings?: Record<string, Partial<SettingResponse>>;
  me?: MeResponse;
  unsubscribed?: string[];
  mail?: DailyMailPreviewResponse['mail'];
  before?: (server: FakeServer) => void;
}

async function open(options: Options = {}) {
  const { settings = CONFIGURED, me = ADMIN, unsubscribed = [], before } = options;
  const mail = 'mail' in options ? options.mail : MAIL;
  const app = await renderApp('/settings/notifications', { user: me, before: (server) => {
    installMailRecipients(server, () => defaultState().users);
    installNotificationSettings(server, settings);
    installOwnSettingsServer(server, ownSettings({ value: unsubscribed, stored: true, version: 0 }));
    installDailyMailPreview(server, mail);
    before?.(server);
  } });
  await onPage(() => screen.queryByRole('group', { name: 'Mail server' }));
  return { ...app, user: userEvent.setup() };
}

const button = () => screen.getByRole('button', { name: 'Preview the daily mail' });
const shownMail = () => screen.queryByRole('region', { name: 'The daily mail' });
const verdict = (text: string | RegExp) => screen.findByText(text);
const WOULD_BE_SENT = 'As far as is known now, the next daily mail to you would be sent. It would say this:';

describe('preview of the daily mail (W23.2, W23.5, D69 (b))', () => {
  it('W23.2: shows the mail as plain text in its own language, and that it would be sent', async () => {
    const { user, server } = await open();
    expect(server.requestsTo('GET', DAILY_MAIL_PREVIEW)).toHaveLength(0);
    await user.click(button());
    const said = await verdict(WOULD_BE_SENT);
    expect(said.closest('[role="status"]')).toHaveAttribute('aria-live', 'polite');
    const mail = shownMail() as HTMLElement;
    const subject = within(mail).getByText('GrocMan: <b>Hinweise</b>');
    expect(subject).toHaveAttribute('lang', 'de');
    expect(mail.querySelector('b')).toBeNull();
    const [, first, second] = [...mail.querySelectorAll('p')];
    expect(first?.textContent).toBe('Abgelaufen:\nMilch: 1 l, Kühlschrank');
    expect(first).toHaveAttribute('lang', 'de');
    expect(second?.textContent).toBe('Sie erhalten diese E-Mail als Empfänger.');
    expect(button()).toHaveFocus();
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W23.2: says beside the button what the preview leaves out', async () => {
    await open();
    expect(button()).toHaveAccessibleDescription(/with the saved settings and the stock as it is now\. Nothing is sent\./);
    expect(button()).toHaveAccessibleDescription(/does not consider the time of day, nor that there is at most one daily mail a day/);
    expect(button()).toHaveAccessibleDescription(/after today’s mail it is about tomorrow’s\.$/);
  });

  it('W23.2: nothing is in the way, but there is nothing new to say', async () => {
    const { user } = await open({ mail: undefined });
    await user.click(button());
    expect(await verdict('There is nothing new to tell you at present, so no daily mail would be sent to you.')).toBeInTheDocument();
    expect(shownMail()).toBeNull();
  });

  const ALL_UI = Object.fromEntries(['toChill', 'expiring', 'expired'].map((event) =>
    [`notifications.${event}Channels`, { value: ['UI'], ...STORED }]));
  it.each<[string, Options, string]>([
    ['NOT_A_RECIPIENT', { settings: {} }, 'Your user is not marked as a recipient of mails'],
    ['ADDRESS_MISSING', { me: testUser({ permissions: ['SETTINGS_ADMIN'] }) }, 'Your user has no e-mail address'],
    ['EVENT_NOT_MAILED', { settings: { ...CONFIGURED, ...ALL_UI } }, 'No event is sent by e-mail to anybody'],
    ['UNSUBSCRIBED', { unsubscribed: ['TO_CHILL', 'EXPIRING', 'EXPIRED'] },
      'You have unsubscribed from all events that are sent by e-mail'],
    ['NO_MAIL_SERVER', { settings: { 'notifications.mailRecipients': CONFIGURED['notifications.mailRecipients'] }, mail: undefined },
      'Mail server or sender address are not set'],
  ])('W23.5: %s: no mail, and why', async (_obstacle, options, reason) => {
    const { user } = await open(options);
    await user.click(button());
    expect(await verdict(`No daily mail would be sent to you. Reason: ${reason}.`)).toBeInTheDocument();
    expect(shownMail()).toBeNull();
  });

  it.each<[string, Options, string]>([
    ['NO_MAIL_SERVER', { settings: { 'notifications.mailRecipients': CONFIGURED['notifications.mailRecipients'] } },
      'Mail server or sender address are not set'],
    ['ADDRESS_INVALID', { me: { ...ADMIN, email: 'jörg@example.org' } }, 'No mail can be sent to your e-mail address'],
  ])('W23.5: %s: what it would say, and that it could not be sent', async (_obstacle, options, reason) => {
    const { user } = await open(options);
    await user.click(button());
    expect(await verdict(`The daily mail to you would say this, but it could not be sent. Reason: ${reason}.`)).toBeInTheDocument();
    expect(shownMail()).toHaveTextContent('Milch: 1 l, Kühlschrank');
  });

  it('W23.2, D69: unsaved changes are not in it, and the page says so; saving them ends what was shown', async () => {
    const { user } = await open();
    await user.click(button());
    await verdict(WOULD_BE_SENT);
    await user.click(screen.getByRole('checkbox', { name: 'Expired: App' }));
    expect(button()).toHaveAccessibleDescription(/You have unsaved changes on this page\. The preview does not use them/);
    expect(shownMail()).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await pageBecomes(() => expect(shownMail()).toBeNull());
    expect(screen.queryByText(WOULD_BE_SENT)).toBeNull();
    expect(button()).not.toHaveAccessibleDescription(/unsaved/);
  });

  it('W23.2: settings saved while it is read: the answer about those before is not shown', async () => {
    const held = holdAnswers('GET', DAILY_MAIL_PREVIEW);
    const { user, server } = await open({ before: held.before });
    await user.click(button());
    await vi.waitFor(() => expect(server.requestsTo('GET', DAILY_MAIL_PREVIEW)).toHaveLength(1));
    await user.click(screen.getByRole('checkbox', { name: 'Expired: App' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await pageBecomes(() => expect(server.requestsTo('GET', DAILY_MAIL_PREVIEW)[0]?.signal.aborted).toBe(true));
    held.open();
    await settle();
    expect(shownMail()).toBeNull();
    expectReady(button());
  });

  it('Q-UX-1: the button is busy meanwhile and keeps the focus; a second press asks nothing more', async () => {
    const held = holdAnswers('GET', DAILY_MAIL_PREVIEW);
    const { user, server } = await open({ before: held.before });
    await user.click(button());
    expectBusyWithFocus(button());
    await user.click(button());
    held.open();
    await verdict(WOULD_BE_SENT);
    expectReady(button());
    expect(server.requestsTo('GET', DAILY_MAIL_PREVIEW)).toHaveLength(1);
  });

  it('W00.7: a failure stands at its place, the settings stay, and trying again shows the mail', async () => {
    const { user, server, notices } = await open();
    const answer = server.handlerFor('GET', DAILY_MAIL_PREVIEW);
    server.on('GET', DAILY_MAIL_PREVIEW, () => problemResponse(500, 'INTERNAL', 'Broken.'));
    await user.click(button());
    expect(await verdict('The preview could not be loaded.')).toBeInTheDocument();
    expect(notices.notices).toEqual([]);
    expect(screen.getByRole('textbox', { name: 'Mail server' })).toHaveValue('smtp.example.org');
    server.on('GET', DAILY_MAIL_PREVIEW, answer);
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await verdict(WOULD_BE_SENT);
    await pageBecomes(() => expect(button()).toHaveFocus());
  });

  it('Q-I18N-3: in German; the mail of the language before goes with the switch', async () => {
    const { user, server } = await open({ before: (fake) => fake.on('PATCH', '/api/v1/me', async (request) => {
      const { language } = await request.json() as { language: string };
      fake.user = { ...ADMIN, language, version: 1 };
      return jsonResponse(fake.user);
    }) });
    await user.click(button());
    await verdict(WOULD_BE_SENT);
    await switchLanguage(server, user, 'Deutsch');
    await pageBecomes(() => expect(screen.queryByText('GrocMan: <b>Hinweise</b>')).toBeNull());
    await user.click(screen.getByRole('button', { name: 'Vorschau der täglichen Sammelmail' }));
    expect(await verdict('Soweit es jetzt bekannt ist, würde die nächste tägliche Sammelmail an Sie gesendet. Darin stünde:'))
      .toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Die tägliche Sammelmail' })).toHaveTextContent('Betreff: GrocMan: <b>Hinweise</b>');
  });
});
